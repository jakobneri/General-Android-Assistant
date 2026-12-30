# General Android Assistant

Android-App, die Handyfunktionen per MCP an Claude und andere KI-Modelle gibt.

Stand: Vorbereitung. Es gibt noch keine Funktionen.

- Spec (Entwurf, nicht freigegeben): [specs/001-android-phone-functions/spec.md](specs/001-android-phone-functions/spec.md)
- App: `android/`, Kotlin und Jetpack Compose, ein Modul `app`
- Regeln für die Arbeit mit Claude: [CLAUDE.md](CLAUDE.md)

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
