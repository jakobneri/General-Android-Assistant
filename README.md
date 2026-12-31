# General Android Assistant

Android-App, die Handyfunktionen per MCP an Claude und andere KI-Modelle gibt.

Stand: Testversion 0.1.4. Sie prüft das Aktivierungswort und den Headunit-Server von Android Auto, bevor die übrigen Funktionen entstehen.

- Spec (freigegeben): [specs/001-android-phone-functions/spec.md](specs/001-android-phone-functions/spec.md)
- App: `android/`, Kotlin und Jetpack Compose, ein Modul `app`
- Regeln für die Arbeit mit Claude: [CLAUDE.md](CLAUDE.md)

## Testversion

- **Hey Claude** (`wake/`): Ein Vordergrunddienst hört über das Mikrofon mit. Das Sprachmodell läuft nur, wenn es lauter ist als der Hintergrund. Nach der Erkennung gibt die App das Mikrofon frei und ruft den Standard-Assistenten so auf wie Android beim langen Druck auf Ein/Aus (`SearchManager.launchAssist`, nicht im öffentlichen SDK). Ersatzwege sind `Activity.showAssist` und das Antippen des Sprachmodus in der Claude-App. Die App hat keine Internet-Berechtigung.
- **Auto** (`car/`): Verbindet sich das gewählte Bluetooth-Gerät, startet die Bedienungshilfe den Headunit-Server über das Entwicklermenü von Android Auto. 60 Sekunden nach dem Trennen stoppt sie ihn. Ein Server, der ohne Auto läuft, stoppt nach 5 Minuten (einstellbar). Beides braucht ein entsperrtes Handy.
- **Akku** (`battery/`): Lauschen und Pause wechseln sich alle 30 Minuten ab. Der Unterschied im Verbrauch ergibt den Anteil am Tag.
- **Protokoll**: bleibt auf dem Handy, bis man es teilt.

Die Erkennung nutzt [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) und das Modell `sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01` (beide Apache 2.0). Das Modell liegt in `assets/wake/`. Die Schreibweisen in `keywords.txt` sind mit dem `bpe.model` des Modells zerlegt.

## Installieren

Play Protect kann die APK blockieren, wenn man sie aus Browser, Messenger oder Dateimanager öffnet („App wurde zum Schutz deines Geräts blockiert“). Auslöser ist die Bedienungshilfe. Google sperrt so installierte Apps mit SMS-, Benachrichtigungs- oder Bedienungshilfe-Zugriff [pauschal](https://developers.google.com/android/play-protect/warning-dev-guidance), das ist kein Fund in der App.

Die Installation vom PC gehört nicht zu den Quellen, die Google dafür nennt. Am Handy „USB-Debugging“ einschalten, per USB verbinden und mit den Android Platform Tools ausführen:

```bash
adb install -r assistant-0.1.4-debug.apk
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
