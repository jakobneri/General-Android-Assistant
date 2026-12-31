import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { after, before, test } from "node:test";
import { createTestHarness } from "wrangler";

const SECRET = "secret-of-the-phone";
const ID = createHash("sha256").update(SECRET).digest("hex").slice(0, 40);
const BASE = `http://relay.example/p/${ID}`;

const relay = createTestHarness({ workers: [{ configPath: new URL("../wrangler.jsonc", import.meta.url) }] });
before(() => relay.listen());
after(() => relay.close());

const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

/** A phone that sends back what it got. */
async function phone() {
  const response = await relay.fetch(`${BASE}/phone`, { headers: { upgrade: "websocket", authorization: `Bearer ${SECRET}` } });
  assert.equal(response.status, 101);
  const socket = response.webSocket;
  const closed = new Promise((resolve) => socket.addEventListener("close", resolve));
  socket.addEventListener("message", ({ data }) => {
    const { id, ...request } = JSON.parse(data);
    socket.send(JSON.stringify({ id, status: 201, headers: { "x-from": "phone" }, body: JSON.stringify(request) }));
  });
  socket.accept();
  return { closed, close: () => socket.close() };
}

test("unknown addresses give nothing", async () => {
  assert.equal((await relay.fetch("http://relay.example/")).status, 404);
  assert.equal((await relay.fetch("http://relay.example/p/123/mcp")).status, 404);
});

test("only the owner of the secret connects as the phone", async () => {
  const response = await relay.fetch(`${BASE}/phone`, { headers: { upgrade: "websocket", authorization: "Bearer wrong" } });
  assert.equal(response.status, 403);
});

test("a request reaches the phone and its answer comes back", async () => {
  const device = await phone();
  const response = await relay.fetch(`${BASE}/mcp?a=1`, {
    method: "POST",
    body: "{}",
    headers: { authorization: "Bearer t", "content-type": "application/json", cookie: "a=b", "x-other": "private" },
  });
  assert.equal(response.status, 201);
  assert.equal(response.headers.get("x-from"), "phone");
  const seen = await response.json();
  assert.deepEqual([seen.method, seen.path, seen.query, seen.body], ["POST", `/p/${ID}/mcp`, "a=1", "{}"]);
  assert.equal(seen.headers.authorization, "Bearer t");
  assert.equal(seen.headers.cookie, "a=b");
  assert.equal(seen.headers["x-other"], undefined);
  const known = await relay.fetch(`http://relay.example/.well-known/oauth-protected-resource/p/${ID}/mcp`);
  assert.equal((await known.json()).path, `/.well-known/oauth-protected-resource/p/${ID}/mcp`);
  device.close();
});

test("the connection survives the sleep of the relay", async () => {
  const device = await phone();
  await relay.getWorker().evictDurableObject("PHONE", { name: ID, webSockets: "hibernate" });
  assert.equal((await relay.fetch(`${BASE}/mcp`)).status, 201);
  device.close();
});

test("a new connection replaces the old one", async () => {
  const old = await phone();
  const next = await phone();
  await old.closed;
  assert.equal((await relay.fetch(`${BASE}/mcp`)).status, 201);
  next.close();
});

test("a request waits a moment for the phone", async () => {
  await pause(100);
  const early = relay.fetch(`${BASE}/mcp`);
  await pause(300);
  const device = await phone();
  assert.equal((await early).status, 201);
  device.close();
});

test("without a phone the answer gives the reason", async () => {
  await pause(100);
  const response = await relay.fetch(`${BASE}/mcp`);
  assert.equal(response.status, 503);
  assert.match(await response.text(), /nicht verbunden/);
  const rpc = async (method) => {
    const answer = await relay.fetch(`${BASE}/mcp`, { method: "POST", body: JSON.stringify({ jsonrpc: "2.0", id: 5, method }) });
    assert.equal(answer.status, 200);
    return answer.json();
  };
  const [call, start] = await Promise.all([rpc("tools/call"), rpc("initialize")]);
  assert.equal(call.id, 5);
  assert.equal(call.result.isError, true);
  assert.match(call.result.content[0].text, /nicht verbunden/);
  assert.match(start.error.message, /nicht verbunden/);
});

test("a body that is too large does not reach the phone", async () => {
  assert.equal((await relay.fetch(`${BASE}/mcp`, { method: "POST", body: "x".repeat(70_000) })).status, 413);
});

test("a relay for one phone serves no other", async () => {
  const single = createTestHarness({
    workers: [{ configPath: new URL("../wrangler.jsonc", import.meta.url), vars: { PHONE_ID: `https://relay.example/p/${ID}/mcp` } }],
  });
  await single.listen();
  try {
    const known = await single.fetch(`${BASE}/phone`, { headers: { authorization: `Bearer ${SECRET}` } });
    assert.equal(known.status, 426);
    const secret = "secret-of-another-phone";
    const id = createHash("sha256").update(secret).digest("hex").slice(0, 40);
    const other = await single.fetch(`http://relay.example/p/${id}/phone`, { headers: { authorization: `Bearer ${secret}` } });
    assert.equal(other.status, 404);
  } finally {
    await single.close();
  }
});
