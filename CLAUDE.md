# Hinweise für Claude

- Die Spec in `specs/001-android-phone-functions/spec.md` ist freigegeben und gilt. Weicht eine Änderung davon ab, zuerst die Spec anpassen. Reihenfolge der Arbeit: Abschnitt 13.
- Das Repo ist öffentlich. Keine privaten Angaben in Code, Doku, Commits oder Pull Requests: keine Konten, Termine, Adressen, Netzwerkdaten oder Secrets.
- Code, Bezeichner und Commits auf Englisch, Doku und App-Texte auf Deutsch. Die Spec bleibt auf Englisch.
- Farben, Schriften, Maße und Kurven stehen in Abschnitt 12 der Spec und im Code in `ui/Design.kt`. Kein Material-Design, keine Karten, keine Icons.
- Berechtigungen erst zusammen mit der Funktion eintragen, die sie braucht.
- AGP 9 übersetzt Kotlin selbst. Das Plugin `kotlin-android` deshalb nicht einbinden.
- Compose ab BOM 2026.12 braucht compileSdk 37.1.
- Die Vermittlung in `relay/` reicht nur durch. Logik und Daten gehören in die App. Ein Merge auf `main` kann sie sofort ausrollen, Änderungen daran deshalb vorher besonders prüfen.
- Vor jedem Push: `cd android && ./gradlew testDebugUnitTest lintDebug assembleDebug`, bei Änderungen an `relay/` auch `cd relay && npm test`.
