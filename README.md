<div align="center">
  <img src="docs/icon.png" alt="WeckPlan Icon" width="112" style="border-radius: 24px;" />
  <h1>WeckPlan</h1>
  <p>Ein Android-Wecker, der anhand von Bus, Bahn und WebUntis ausrechnet, wann du wirklich aufstehen musst.</p>

  <p>
    <img src="https://img.shields.io/badge/Platform-Android%2010%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 10+" />
    <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin Jetpack Compose" />
    <img src="https://img.shields.io/badge/ÖPNV-DACH%20Live%20(Transitous)-B5121B?style=flat-square" alt="DACH Live Transit" />
    <img src="https://img.shields.io/badge/Stundenplan-WebUntis-EF7C00?style=flat-square" alt="WebUntis" />
    <img src="https://img.shields.io/badge/License-MIT-blue?style=flat-square" alt="MIT License" />
  </p>
</div>

> **Hinweis:** Diese App wurde mithilfe von KI (AI) programmiert. Sie funktioniert im Alltag schon gut, wird aber ohne Garantie bereitgestellt — wenn du eine wichtige Prüfung hast, stell dir sicherheitshalber trotzdem noch einen Backup-Wecker.

## Was macht die App?

Statt jeden Abend selbst nachzuschauen, wann deine Bahn fährt, gibst du in **WeckPlan** einfach ein:
- **Wohin** du musst (z. B. deine Schule)
- **Wann** du dort sein willst + ein paar Minuten Puffer (z. B. 5–10 min früher)
- **Wie lange** du morgens vor dem Losgehen brauchst (z. B. 90 min)

WeckPlan sucht sich dann automatisch die passende Verbindung (inkl. Fußweg) raus und stellt den Wecker auf die passende Uhrzeit.

## Funktionen

- **ÖPNV in ganz DE / AT / CH:** Nutzt [Transitous (MOTIS)](https://transitous.org/) — funktioniert also u. a. mit BVG, DB, MVV, HVV, Wiener Linien, ÖBB und SBB, ohne eigenen API-Key. Deine Stadt wird automatisch nach Standort/Zuhause gewählt oder kann in den Einstellungen umgestellt werden.
- **WebUntis-Anbindung:** Wenn die 1. (oder 2.) Stunde entfällt, verschiebt WeckPlan deine Zielzeit automatisch auf die erste reguläre Stunde und lässt dich länger schlafen. Funktioniert per **Anmeldeschlüssel (App-Key)**, **`untis://`-Link** oder **Benutzername & Passwort**.
- **Automatischer Check vor dem Wecken:** Prüft 45 min und 15 min vor der Weckzeit live auf Verspätungen oder Ausfälle und zieht den Wecker bei Bedarf vor (bis zu deinem eingestellten Limit). Ohne Internet gilt einfach die letzte gespeicherte Zeit.
- **Losgeh-Wecker:** Optionaler zweiter Wecker nach dem Aufstehen (z. B. 10 min vor Abfahrt deiner ersten Bahn).
- **Live-Begleiter & Widget (optional):** Zeigt dir in einer Benachrichtigung und als Homescreen-Widget den nächsten Schritt an (welche Linie, welcher Steig) und kann eine neue Route vorschlagen, falls du den Bus verpasst. Lässt sich komplett abschalten und braucht kein Dauer-GPS.
- **Fahrplan-Details:** Fahrpläne lassen sich direkt auf der Wecker-Karte und in den Details aufklappen (inkl. Steig/Gleis und Zwischenhalten).
- **Tag- & Nacht-Design:** Beide Designs sind jederzeit umschaltbar.

## Installieren (Android 10+)

1. Unter **[Releases](../../releases)** die aktuelle `WeckPlan-v1.0.apk` herunterladen und auf dem Handy installieren.
2. In der App einmal **Einstellungen → Zuverlässigkeits-Check** öffnen und *Exakte Wecker*, *Benachrichtigung & Vollbild* und *Akku-Optimierung aus* erlauben, damit Android den Wecker im Schlaf nicht blockiert.

### WebUntis mit Schlüssel verbinden
Falls Benutzername & Passwort bei deiner Schule wegen Microsoft/SSO nicht gehen:
1. Im Browser in WebUntis einloggen → **Mein Profil → Freigaben → Anzeigen**.
2. Den **Anmeldeschlüssel** (oder `untis://…`-Link) kopieren.
3. In WeckPlan unter **Einstellungen → WebUntis → Schlüssel** einfügen und verbinden.
4. Im Wecker-Editor **„Mit WebUntis-Stundenplan koppeln“** einschalten.

## Selbst bauen

Voraussetzungen: JDK 17+ und Android SDK (API 36).

```bash
git clone https://github.com/DerRealeHier/WeckPlan.git
cd WeckPlan
./gradlew assembleDebug
```

## Datenschutz & Rechtliches

- **Alles bleibt lokal:** Keine eigenen Server, kein Tracking, keine Werbung. WebUntis-Passwörter bzw. Anmeldeschlüssel werden per Android Keystore (AES-256-GCM) verschlüsselt gespeichert (`allowBackup` und unverschlüsseltes HTTP sind aus).
- **Inoffizielles Projekt:** WeckPlan hat nichts mit Untis GmbH (WebUntis), Transitous, BVG, Wiener Linien, ÖBB, DB oder anderen Verkehrsbetrieben zu tun.
- **Haftung:** Nutzung auf eigene Verantwortung (MIT-Lizenz).

## Credits

- **[UntisPlus](https://github.com/ninocss/UntisPlus)** von [ninocss](https://github.com/ninocss): Die WebUntis-Anbindung (Schulsuche, Schlüssel-/TOTP-Login und Entfall-Erkennung) sowie der „alles bleibt lokal“-Ansatz orientieren sich stark an UntisPlus.
- **[Transitous / MOTIS](https://transitous.org/):** Offenes, kostenloses ÖPNV-Routing und Echtzeitdaten für DE, AT und CH.
- **[Manrope](https://github.com/sharanda/manrope):** Schriftart (SIL Open Font License 1.1).

## Lizenz

[MIT](LICENSE)
