import { DurableObject } from "cloudflare:workers";

// Passes HTTP requests to the phone and its answers back. Sign-in, approvals and tools are in the app.
// Nothing is stored here.

const PATH = /^(?:\/\.well-known\/[a-z-]+)?\/p\/([0-9a-f]{40})\/?(.*)$/;
const PASSED = ["accept", "authorization", "content-type", "cookie", "mcp-protocol-version"];
const MAX_BODY = 64 * 1024;
/** The phone connects when its screen turns on, so a request can come a moment too early. */
const CONNECT_WAIT_MS = 6_000;
/** Longer than the time that the phone gives the owner for a Confirmation. */
const ANSWER_WAIT_MS = 50_000;

export default {
  fetch(request, env) {
    const id = new URL(request.url).pathname.match(PATH)?.[1];
    // PHONE_ID is optional: the address or the ID of the only phone that this relay serves.
    if (!id || (env.PHONE_ID && !env.PHONE_ID.includes(id))) return new Response("Not found", { status: 404 });
    return env.PHONE.get(env.PHONE.idFromName(id)).fetch(request);
  },
};

/** One phone. The socket hibernates between requests, so an open connection uses no compute time. */
export class Phone extends DurableObject {
  answers = new Map();
  arrivals = new Set();

  async fetch(request) {
    const { pathname, search } = new URL(request.url);
    const [, id, action] = pathname.match(PATH);
    if (action === "phone") return this.connect(request, id);

    const body = await bodyOf(request);
    if (body === null) return new Response("Too large", { status: 413 });
    const socket = this.socket() ?? (await this.arrival());
    if (!socket) return unreachable(body, "Das Handy ist nicht verbunden. Mach den Bildschirm an und öffne die App „Assistant“.");

    const key = crypto.randomUUID();
    let timer;
    try {
      const answer = new Promise((resolve) => {
        this.answers.set(key, resolve);
        timer = setTimeout(resolve, ANSWER_WAIT_MS);
      });
      const headers = Object.fromEntries(PASSED.map((name) => [name, request.headers.get(name)]).filter(([, value]) => value));
      socket.send(JSON.stringify({ id: key, method: request.method, path: pathname, query: search.slice(1), headers, body }));
      const reply = await answer;
      if (!reply) return unreachable(body, "Das Handy hat nicht rechtzeitig geantwortet. Ob die Aktion ausgeführt wurde, ist unklar.");
      return new Response(reply.body || null, { status: reply.status, headers: reply.headers });
    } catch {
      return unreachable(body, "Die Verbindung zum Handy ist abgebrochen.");
    } finally {
      clearTimeout(timer);
      this.answers.delete(key);
    }
  }

  /** The ID is the hash of the secret, so only the phone that made the ID can connect to it. */
  async connect(request, id) {
    const secret = request.headers.get("authorization")?.replace(/^Bearer /, "") ?? "";
    const hash = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(secret)));
    if ([...hash].map((byte) => byte.toString(16).padStart(2, "0")).join("").slice(0, 40) !== id) {
      return new Response("Forbidden", { status: 403 });
    }
    if (request.headers.get("upgrade") !== "websocket") return new Response("WebSocket expected", { status: 426 });
    for (const old of this.ctx.getWebSockets()) old.close(1000, "replaced");
    const { 0: client, 1: server } = new WebSocketPair();
    this.ctx.acceptWebSocket(server);
    for (const arrived of this.arrivals) arrived(server);
    return new Response(null, { status: 101, webSocket: client });
  }

  webSocketMessage(socket, text) {
    const reply = JSON.parse(text);
    this.answers.get(reply.id)?.(reply);
  }

  webSocketClose(socket) {
    socket.close();
  }

  socket() {
    return this.ctx.getWebSockets().find((socket) => socket.readyState === WebSocket.OPEN);
  }

  arrival() {
    return new Promise((resolve) => {
      const done = (socket) => {
        clearTimeout(timer);
        this.arrivals.delete(done);
        resolve(socket);
      };
      const timer = setTimeout(done, CONNECT_WAIT_MS);
      this.arrivals.add(done);
    });
  }
}

/** The body as text, or null if it is too large. It never holds more than the limit in memory. */
async function bodyOf(request) {
  const decoder = new TextDecoder();
  let size = 0;
  let text = "";
  for await (const chunk of request.body ?? []) {
    size += chunk.byteLength;
    if (size > MAX_BODY) return null;
    text += decoder.decode(chunk, { stream: true });
  }
  return text + decoder.decode();
}

/** The phone cannot tell an AI client that it is away, so the relay does. All others get plain text. */
function unreachable(body, text) {
  const call = parse(body);
  if (call?.jsonrpc === "2.0" && call.id !== undefined) {
    const reason =
      call.method === "tools/call"
        ? { result: { content: [{ type: "text", text }], isError: true } }
        : { error: { code: -32000, message: text } };
    return Response.json({ jsonrpc: "2.0", id: call.id, ...reason });
  }
  // A browser on the sign-in page tries again by itself.
  return new Response(text, { status: 503, headers: { "content-type": "text/plain; charset=utf-8", "retry-after": "5", refresh: "3" } });
}

function parse(text) {
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}
