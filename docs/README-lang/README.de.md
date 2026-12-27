<p align="center">
<a href="../../README.md"><img src="https://img.shields.io/badge/RU-777777?style=flat-square" alt="Русский"/></a>
<a href="README.en.md"><img src="https://img.shields.io/badge/EN-777777?style=flat-square" alt="English"/></a>
<a href="README.be.md"><img src="https://img.shields.io/badge/BE-777777?style=flat-square" alt="Беларуская"/></a>
<a href="README.zh.md"><img src="https://img.shields.io/badge/ZH-777777?style=flat-square" alt="中文"/></a>
<a href="README.de.md"><img src="https://img.shields.io/badge/DE-FF5500?style=flat-square" alt="Deutsch"/></a>
<a href="README.fr.md"><img src="https://img.shields.io/badge/FR-777777?style=flat-square" alt="Français"/></a>
<a href="README.es.md"><img src="https://img.shields.io/badge/ES-777777?style=flat-square" alt="Español"/></a>
<a href="README.tr.md"><img src="https://img.shields.io/badge/TR-777777?style=flat-square" alt="Türkçe"/></a>
<a href="README.ko.md"><img src="https://img.shields.io/badge/KO-777777?style=flat-square" alt="한국어"/></a>
</p>

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest">
<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-IOS/main/docs/icon.png" width="160px" alt="SoundCloud iOS" />
</a>
</p>

<h1 align="center">SoundCloud iOS</h1>

<p align="center">
<b>Inoffizieller SoundCloud-Client für iPhone und iPad</b><br>
Wave · Playlists · Offline-Musik
</p>

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest"><img src="https://img.shields.io/github/v/release/okeydw/SoundCloud-IOS?style=for-the-badge&logo=github&color=FF5500&label=VERSION" alt="Version"/></a>
<a href="https://github.com/okeydw/SoundCloud-IOS/releases"><img src="https://img.shields.io/github/downloads/okeydw/SoundCloud-IOS/total?style=for-the-badge&logo=github&color=FF5500&label=Downloads" alt="Downloads"/></a>
<a href="../../LICENSE"><img src="https://img.shields.io/badge/License-MIT-FF5500?style=for-the-badge" alt="License"/></a>
</p>

<p align="center">
<a href="https://github.com/zxcloli666/SoundCloud-Desktop"><img src="https://img.shields.io/badge/Desktop-777777?style=for-the-badge&logo=github&logoColor=white" alt="Desktop"/></a>
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest"><img src="https://img.shields.io/badge/IPA_laden-FF5500?style=for-the-badge&logo=apple&logoColor=white" alt="IPA laden"/></a>
<a href="https://github.com/okeydw/SoundCloud-Android"><img src="https://img.shields.io/badge/Android-777777?style=for-the-badge&logo=android&logoColor=white" alt="Android"/></a>
</p>

<p align="center">
<a href="https://t.me/soundcloud_desktop"><b>Telegram</b></a> |
<a href="https://discord.gg/Au3ebtfYu3"><b>Discord</b></a> |
<a href="https://getsoundcloud.app/"><b>Website</b></a> |
<a href="https://docs.getsoundcloud.app/install/ios"><b>iOS-Setup</b></a>
</p>

---

## Was ist das?

SoundCloud iOS ist ein nativer SoundCloud-Client für iPhone und iPad mit Kotlin, Compose Multiplatform und AVFoundation. Login und Bibliothek entsprechen [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop): Likes, Playlists und Verlauf werden synchronisiert.

---

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest"><img src="https://raw.githubusercontent.com/okeydw/SoundCloud-IOS/fd5cfc86cae9d40f0ef3b605e5ca57ee36c1aaf9/readme/poster-de.webp" width="100%" alt="SoundCloud iOS Übersicht: Wave, Shazam, Top-Charts, Clips, Profilstil, Jahresrückblick, EQ und 8D" /></a>
</p>

---

> [!WARNING]
> **Was kostenlos ist und was Star braucht**
>
> Die App lässt sich kostenlos ohne Werbung und Captcha nutzen. **Star** ist optional für Extras und hilft bei den Serverkosten.
>
> - **Kostenlos:** HQ-Audio, Wave, Shazam, Top-Charts, Lyrics, Clips, Playlists und Likes, Offline & Cache, 10-Band-EQ, Tempo und Pitch, Import, Themes & RGB-Palette, Jahresrückblick, bis zu 10 Superlikes, SoundCloud Auto.
> - **Star:** UQ-Audio, Soundszenen (8D, Hall, Bass-Boost, Tempo-Szenen), eigener Server ohne Warteschlange, Profil-Design (Aura, Schriften, Verläufe, Leuchten), Recap-Themes, unbegrenzte Superlikes.
> - **Profil-Tags:** werden separat im Tag-Shop verkauft; Star ist dafür nicht nötig.

---

## Live ansehen

### Live-Lyrics

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-IOS/fd5cfc86cae9d40f0ef3b605e5ca57ee36c1aaf9/readme/live-lyrics-de.webp" width="100%" alt="Live-Lyrics" />

Die Markierung läuft buchstaben-, wort- oder zeilenweise. Fehlende Texte lassen sich über LRCLIB suchen, zeitlich anpassen und lokal speichern.

### Clips direkt im Player

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-IOS/fd5cfc86cae9d40f0ef3b605e5ca57ee36c1aaf9/readme/live-clips-de.webp" width="100%" alt="Clips direkt im Player" />

Hat ein Track ein Video, kannst du es statt des Covers oder als Vollbild-Hintergrund anzeigen.

---

<details>
<summary><b>Vergleich mit dem offiziellen SoundCloud</b></summary>

| Funktion | Offizielles SoundCloud | SoundCloud iOS |
| --- | :---: | :---: |
| Ohne Werbung und Captcha | nein | ja |
| Mehrsprachig (inkl. Deutsch) | nein | ja |
| Wave & Klangprofil | nein | ja |
| Shazam & Top-Charts | nein | ja |
| Lyrics & Clips im Player | teilweise | ja |
| 10-Band-EQ, Tempo & Pitch | nein | ja |
| Soundszenen (8D, Hall, Bass-Boost) | nein | ja (Star) |
| Offline-Bibliothek & Cache | Abo | ja |
| Jahresrückblick | teilweise | ja (Extra-Themes - Star) |
| Import von Spotify, Yandex, YouTube & VK | nein | ja |
| Themes & RGB-Palette | nein | ja |
| Profilstil (Name, Aura) | nein | ja (Star) |
| SoundCloud Auto (iOS 17+ Kurzbefehle) | nein | ja |

</details>

---

## Download

Öffne die [Releases-Seite](https://github.com/okeydw/SoundCloud-IOS/releases/latest) und lade die passende Datei:

| Datei | Installation |
| --- | --- |
| `SoundCloud-iOS-vX.Y.Z.tipa` | TrollStore |
| `SoundCloud-iOS-vX.Y.Z.ipa` | AltStore, SideStore, Sideloadly |

iOS 15.0 oder neuer. Die Builds sind nicht von Apple signiert. [Installationsanleitung](https://docs.getsoundcloud.app/install/ios).

*(Einige Screenshots stammen aus der gleichen Glas-UI unter Android.)*

---

## Anmelden

1. **QR vom Desktop (empfohlen).** In [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop) Einstellungen -> Konto -> Sitzung übertragen öffnen und Code scannen.
2. **QR vom Telefon.** Auf dem Login-Bildschirm „Login-QR anzeigen“ tippen und mit einem angemeldeten Gerät scannen.
3. **Browser-Login.** Regulärer SoundCloud-Login; die Sitzung kann bei Anmeldung an anderer Stelle zurückgesetzt werden.

---

## Was drinsteckt

- **Wave und Klangprofil** - Empfehlungen nach Likes und Verlauf. Die Profilkarte ist einklappbar, Wave läuft im Vollbild mit Swipes.
- **Shazam und Top-Charts** - Titelerkennung per Mikrofon sowie 24 h-, 7 d- und 30 d-Charts direkt in der Suche.
- **Jahresrückblick** - Story-Slides, Klanggalaxie, Top 50, Ären und Poster.
- **Profil-Design und Tag-Shop** - Aura, Schriften, Verläufe (Star) sowie Tag-Pakete mit Vorschau (separat).
- **Audio** - 10-Band-EQ, Presets, Tempo, Pitch und Preamp. 8D, Hall und Bass-Boost über Star.
- **Player und Bibliothek** - Live-Lyrics, Drag-Queue, Artist-Auswahl wie bei Spotify, lokale und Cloud-Playlists.
- **Offline und Akku** - Offline-Cache, gespeicherte Avatare, HLS-Prüfung, manueller Energiesparmodus und iOS Low Power Mode, Log-Export.
- **Import und Automationen** - YouTube / YouTube Music, Spotify, Yandex Music, VK Music, TXT / CSV / M3U, SoundCloud Auto in iOS 17+ Kurzbefehlen.

---

## Feedback

Fragen und Austausch: [Discord](https://discord.gg/Au3ebtfYu3) | [Telegram](https://t.me/soundcloud_desktop) | [Serverstatus](https://status.soundcloud-desktop.fun/)

Logs unter Einstellungen -> Logs -> Exportieren sichern und an ein [GitHub Issue](https://github.com/okeydw/SoundCloud-IOS/issues/new/choose) anhängen.

---

## Stack und Entwicklung

| Schicht | Technologie |
| --- | --- |
| Sprache | Kotlin |
| UI | Compose Multiplatform, Haze (Glas) |
| Audio | AVFoundation, `MTAudioProcessingTap` |
| Netzwerk | NSURLSession, kotlinx.serialization, SoundCloud Core (Rust) |
| Speicher | NSUserDefaults, JSON-Indizes für Downloads und Playlists |

Zum Bauen brauchst du macOS, Xcode, JDK 17 und [XcodeGen](https://github.com/yonaskolb/XcodeGen):

```bash
./gradlew :core:compileKotlinIosArm64 :ui:compileKotlinIosArm64
cd iosApp && xcodegen generate
open SoundCloud.xcodeproj
```

Tags wie `vX.Y.Z` bauen unsignierte `.ipa`- und `.tipa`-Dateien. Tags mit Bindestrich (`vx.y.z-beta.n`) sind Pre-Releases ohne In-App-Updatehinweis. Wenn du neue Funktionen testen willst, nur zu, beachte aber, dass sie non-stable sind.

Netzwerk- und Cache-Logik laufen auf dem gemeinsamen Rust-Kern [SoundCloud Core](https://github.com/zxcloli666/SoundCloud-Core) für Desktop, Android und iOS.

Änderungen nach Version findest du in [CHANGELOG.md](../CHANGELOG.de.md).

---

## Statistik

<p align="center">
<img src="https://zxcloli666.github.io/download-history/okeydw_SoundCloud-iOS.svg" alt="Download-Verlauf" />
</p>

---

## Lizenz

MIT. Details in [LICENSE](../../LICENSE).

_SoundCloud ist eine Marke von SoundCloud Ltd. Diese App steht nicht mit SoundCloud in Verbindung._

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest">
<img src="https://img.shields.io/badge/SoundCloud_iOS_laden-FF5500?style=for-the-badge&logo=apple&logoColor=white" alt="SoundCloud iOS laden"/>
</a>
</p>

<p align="center">
<code>soundcloud ios</code> · <code>soundcloud iphone</code> · <code>soundcloud ipa</code> · <code>soundcloud ipad</code> · <code>soundcloud trollstore</code> · <code>soundcloud для айфона</code> · <code>soundcloud без рекламы</code> · <code>soundcloud россия</code> · <code>soundcloud не работает</code> · <code>soundcloud заблокирован</code> · <code>soundcloud без капчи</code> · <code>soundcloud alternative client</code> · <code>soundcloud no ads</code>
</p>
