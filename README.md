# General Android Assistant

Android-App, die Handyfunktionen per MCP an Claude und andere KI-Modelle gibt.

Stand: Testversion 0.7.0 mit Aktivierungswort, Headunit-Server von Android Auto und den Handyfunktionen für Claude.

- Spec (freigegeben): [specs/001-android-phone-functions/spec.md](specs/001-android-phone-functions/spec.md)
- App: `android/`, Kotlin und Jetpack Compose, ein Modul `app`
- Vermittlung: `relay/`, ein kleiner Cloudflare Worker ohne Speicher
- Regeln für die Arbeit mit Claude: [CLAUDE.md](CLAUDE.md)

## Oberfläche

Der Startbildschirm hat vier Farbfelder für den Alltag, jedes mit seinem aktuellen Stand: Claude, Abläufe, Briefing und Auto. Ein Tipp öffnet ein Feld über den ganzen Bildschirm. Alles, was man nur einmal einstellt, liegt hinter dem Punkt „Mehr“: Was Claude darf, Verbindung, Hey Claude, Licht und Steckdosen, Rechte und Protokoll. „Suche“ unten rechts führt von überall direkt zur passenden Einstellung, neue Einstellungen gehören deshalb auch in `searchEntries` (`ui/Search.kt`). Der Code liegt in `ui/`.

## Handysteuerung

Claude läuft in der Cloud und erreicht ein Handy nicht direkt. Deshalb hält die App eine Verbindung nach außen zur Vermittlung (`relay/`), und die reicht Anfragen durch:

```
Claude  →  Cloudflare Worker  →  App auf dem Handy
```

Alles andere passiert in der App: MCP-Server, Anmeldung (OAuth 2.1 mit PKCE), Freigaben, Funktionen und Protokoll.

- **Freigabe:** Eine neue Anmeldung geht nur in den fünf Minuten, nachdem man in der App „Anmeldung zulassen“ getippt hat. Dann zeigen Browser und Handy dieselbe Zahl. Erst nach „Erlauben“ auf dem Handy bekommt es Zugriff. Entfernen geht jederzeit in der App.
- **Funktionen** (`tools/`): Jede steht auf „Aus“, „Fragen“ oder „Erlauben“. Anrufe und Antworten bestätigt man immer auf dem Handy.
  - Wecker und Timer in Google Uhr: stellen, auflisten, an, aus und löschen
  - Anrufe mit Suche in den Kontakten
  - Benachrichtigungen ausgewählter Apps lesen und beantworten, WhatsApp-Entwurf öffnen
  - Philips Hue über die Bridge im selben WLAN: Räume, Lampen, Szenen, Automatisierungen
  - Tapo-Steckdosen im selben WLAN, ohne Cloud: Zustand, an, aus. Die Anmeldung prüft die Steckdose selbst, die App speichert nur einen Prüfwert statt des Passworts.
  - Taschenlampe, WLAN, Bluetooth, Medienlautstärke
  - YouTube Music und Navigation mit Google Maps
  - Freihändig bedienen: Bildschirm der offenen App lesen, antippen, scrollen, zurück, Video anhalten. Banking- und Passwort-Apps, die SMS-App, der Startbildschirm, die Einstellungen und die App selbst sind gesperrt. Senden, Kaufen, Löschen und Ähnliches bestätigt man auf dem Handy, in Apps für Anrufe und Nachrichten jedes Tippen
  - Jede installierte App per Namen starten. Das Handy sucht selbst, die App-Liste geht nicht an Claude
- **Abläufe** (`routine/`): Eine oder mehrere Funktionen, gestartet per Tippen, im Widget, zu einer Uhrzeit oder wenn sich ein Bluetooth-Gerät verbindet oder trennt. Claude kann sie anlegen und ändern, der Nutzer bestätigt sie auf dem Handy. Bei solchen Abläufen gelten „Aus“ und „Fragen“ auch später bei jedem Start. Sie laufen ohne Claude und ohne Internet.
- **Morgen-Briefing** (`briefing/`): Schaltet man den ersten Wecker des Tages aus, liest das Handy Datum, Wetter, Termine und neue WhatsApp-Nachrichten vor. Das Wetter kommt von [Open-Meteo](https://open-meteo.com/), kostenlos und ohne Konto, dorthin gehen nur die gerundeten Koordinaten des eingetragenen Orts. Mit `briefing_set` kann Claude etwas ergänzen. Dass der Wecker aus ist, erkennt die App an den Benachrichtigungen von Google Uhr.
- **Fremde Apps:** Für die Weckerliste, WLAN und Bluetooth tippt die Bedienungshilfe in Google Uhr und den Einstellungen. Das braucht ein entsperrtes Handy. Findet sie etwas nicht, steht im Protokoll, was zu sehen war.
- **Adresse:** Sie enthält den Hash eines Geheimnisses, das nur auf dem Handy liegt. Deshalb kann sich kein anderes Gerät als dieses Handy ausgeben.
- **Akku:** Die Verbindung steht nur, solange der Bildschirm an ist oder das Handy lädt, und endet zwei Minuten danach. Dafür muss die Bedienungshilfe der App an sein, sie hält die App wach.

### Vermittlung einrichten

Braucht ein kostenloses Cloudflare-Konto und Node.js. Der Befehl legt den Worker `assistant-relay` mit einem Durable Object an. Er speichert keine Daten.

```bash
cd relay
npm install
npx wrangler login
npx wrangler deploy
```

Ohne Rechner geht es im Cloudflare-Dashboard: unter „Workers & Pages“ das Repo verbinden, Name `assistant-relay`, Pfad `/relay`, Deploy-Befehl `npx wrangler deploy`, Preview builds aus. Dann rollt jeder Push auf `main` den Worker neu aus.

Die ausgegebene Adresse (`assistant-relay.….workers.dev`) in der App unter „Mehr“, „Verbindung“ eintragen. Die App zeigt danach die Adresse für Claude, die dort als eigener Connector hinzukommt.

**Nur für ein Handy:** Ohne weitere Einstellung nimmt die Vermittlung jedes Handy an, das die App nutzt. Damit sie nur dem eigenen dient, im Cloudflare-Dashboard beim Worker unter „Settings“, „Variables and Secrets“ ein Secret `PHONE_ID` anlegen und als Wert die Adresse einfügen, die die App für Claude zeigt. Nach einer Neuinstallation der App ändert sich die Adresse, dann auch das Secret ändern.

Test der Vermittlung: `npm test`

## Testversion

- **Hey Claude** (`wake/`): Ein Vordergrunddienst hört über das Mikrofon mit. Das Sprachmodell läuft nur, wenn es lauter ist als der Hintergrund. Nach der Erkennung gibt die App das Mikrofon frei und ruft den Standard-Assistenten so auf wie Android beim langen Druck auf Ein/Aus (`SearchManager.launchAssist`, nicht im öffentlichen SDK). Ersatzwege sind `Activity.showAssist` und das Antippen des Sprachmodus in der Claude-App. Der Ton bleibt auf dem Handy.
- **Auto** (`car/`): Verbindet sich das gewählte Bluetooth-Gerät, startet die Bedienungshilfe den Headunit-Server über das Entwicklermenü von Android Auto. 60 Sekunden nach dem Trennen stoppt sie ihn. Ein Server, der ohne Auto läuft, stoppt nach 5 Minuten (einstellbar). Beides braucht ein entsperrtes Handy.
- **Akku** (`battery/`): Lauschen und Pause wechseln sich alle 30 Minuten ab. Der Unterschied im Verbrauch ergibt den Anteil am Tag.
- **Protokoll**: bleibt auf dem Handy, bis man es teilt.

Die Erkennung nutzt [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) und das Modell `sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01` (beide Apache 2.0). Das Modell liegt in `assets/wake/`. Die Schreibweisen in `keywords.txt` sind mit dem `bpe.model` des Modells zerlegt.

## Installieren

Play Protect kann die APK blockieren, wenn man sie aus Browser, Messenger oder Dateimanager öffnet („App wurde zum Schutz deines Geräts blockiert“). Auslöser ist die Bedienungshilfe. Google sperrt so installierte Apps mit SMS-, Benachrichtigungs- oder Bedienungshilfe-Zugriff [pauschal](https://developers.google.com/android/play-protect/warning-dev-guidance), das ist kein Fund in der App.

Die Installation vom PC gehört nicht zu den Quellen, die Google dafür nennt. Am Handy „USB-Debugging“ einschalten, per USB verbinden und mit den Android Platform Tools ausführen:

```bash
adb install -r assistant-0.7.0-debug.apk
```

## Bauen

Braucht JDK 17 oder neuer und das Android SDK (Platform 37.1). Den Pfad zum SDK setzt `ANDROID_HOME` oder `sdk.dir` in `android/local.properties`.

```bash
cd android
./gradlew testDebugUnitTest lintDebug
./gradlew assembleDebug      # app/build/outputs/apk/debug/
./gradlew assembleRelease    # app/build/outputs/apk/release/
```

Der Release-Build nimmt den Schlüssel aus `ASSISTANT_KEYSTORE` und `ASSISTANT_KEYSTORE_PASSWORD` (Alias `assistant`). Ohne diese Variablen signiert er mit dem Debug-Schlüssel des Rechners. Ein Update lässt sich nur mit demselben Schlüssel über eine installierte App spielen.

## Schriften

Blossom Heros (aus TeX Gyre Heros) und Atkinson Hyperlegible Next. Die Lizenzen liegen in `android/app/src/main/assets/licenses/`.
