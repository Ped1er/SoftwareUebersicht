# Software-Übersicht

Android-App, die festhält, welche Software auf welchen Geräten läuft und was sie kostet. Alle Daten bleiben auf dem Gerät: Die App hat keine Internetberechtigung.

> [!NOTE]
> **Ein privates Projekt, vollständig mit KI entwickelt**
>
> Ich bin kein Entwickler. Diese App ist für meinen eigenen Alltag entstanden, und ihr Code wurde vollständig von einer KI (Claude) geschrieben. Ich teile sie gern, falls sie auch anderen nützt.
>
> Die Nutzung erfolgt auf eigene Verantwortung: Es gibt keine Garantie für Funktion, Richtigkeit oder Sicherheit und keinen Anspruch auf Support oder Updates. Sichere wichtige Daten bitte regelmäßig.

<img src="docs/uebersicht.png" width="240" alt="Übersicht mit Geräten und Ausgaben">
<img src="docs/software.png" width="240" alt="Liste der Software">
<img src="docs/statistik.png" width="240" alt="Statistik mit anstehenden Zahlungen">

Die Bilder zeigen erfundene Beispieldaten.

## Funktionen

- **Geräte und Software:** Installationen zuordnen, auch verschachtelt (etwa Betriebssystem, virtuelle Maschine, Extension)
- **Ausgaben:** Abos, Einmalkäufe und Spenden erfassen, mit anstehenden Zahlungen und Kostenverlauf
- **Bewertung:** Software nach Bewertung und Wichtigkeit einordnen, Spendenideen anzeigen
- **Ordnung:** suchen, filtern, sortieren und doppelte Einträge zusammenführen
- **Erinnerungen:** Hinweis 14 Tage und 1 Tag vor jährlichen Abbuchungen
- **Sicherung:** CSV und JSON importieren und exportieren, auf Wunsch automatisch in einen eigenen Ordner sichern
- **Teilen:** Webadressen aus anderen Apps direkt als Software anlegen

CSV- und JSON-Dateien sind mit der HTML-Version der Software-Übersicht austauschbar.

## Technik

Kotlin, Jetpack Compose und Material 3. Benötigt Android 15 oder neuer und keine Google-Play-Dienste. Zielgerät ist ein Pixel 9 mit GrapheneOS.

## Installation

1. APK unter [Releases](https://github.com/Ped1er/SoftwareUebersicht/releases/latest) herunterladen.
2. APK auf dem Handy antippen und die Installation aus dieser Quelle erlauben.

Updates einfach über die vorhandene App installieren, die Daten bleiben erhalten. Was sich geändert hat, steht in [CHANGELOG.md](CHANGELOG.md).

## Bauen

Voraussetzungen: JDK 21 und Android SDK 37.

```bash
./gradlew assembleDebug        # Debug-APK, liegt danach unter app/build/outputs/apk/
./gradlew testDebugUnitTest    # Unit-Tests
./gradlew assembleRelease      # Release-APK
```

Signiert wird das Release-APK nur, wenn `release.jks` und `keystore.properties` im Projektordner liegen. Beide sind geheim und deshalb nicht im Repo. Updates lassen sich nur mit demselben Schlüssel installieren.

## Mitwirkende

- [@Ped1er](https://github.com/Ped1er): Idee, Vorgaben und Abnahme
- [Claude](https://github.com/claude) von Anthropic: Entwicklung mit [Claude Code](https://claude.com/claude-code)

## Lizenz

[PolyForm Noncommercial 1.0.0](LICENSE.md): Jeder darf den Code privat und für andere nicht kommerzielle Zwecke nutzen, ändern und weitergeben. Kommerzielle Nutzung ist nicht erlaubt. Verbindlich ist der Lizenztext.

Die Symbole stammen aus [Material Symbols](https://github.com/google/material-design-icons) (Apache 2.0). Für eingebundene Bibliotheken gelten deren eigene Lizenzen.
