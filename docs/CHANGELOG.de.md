## [0.5.0] Dein Jahresrückblick

Player und Wave zeigen die tatsächliche Streamqualität. Beim Zusammenstellen von Playlist-Covern vergleicht die App die Bilder, um Duplikate zu vermeiden. Ab iOS 17 lässt sich die Aktion SoundCloud Auto in Kurzbefehle einer Bluetooth-Automation hinzufügen.

[Русский](../CHANGELOG.md) · [English](CHANGELOG.en.md) · [Беларуская](CHANGELOG.be.md) · Deutsch · [Español](CHANGELOG.es.md) · [Français](CHANGELOG.fr.md) · [Türkçe](CHANGELOG.tr.md) · [한국어](CHANGELOG.ko.md) · [中文](CHANGELOG.zh.md)

Ab 20 Wiedergaben im Jahr erscheint dein Rückblick beim ersten Öffnen der App im Dezember. In der Statistik kannst du ihn über der Zeitraumwahl erneut öffnen.

### Bibliothek

- Dein Profilbild bleibt auch nach einem Neustart offline sichtbar. Sobald du wieder online bist, sucht die App nach einem neuen Bild.
- Neue Likes stehen oben. Frühere Likes konnten verschwinden, wenn du einen Track mit einem Like markiert oder heruntergeladen oder die App neu gestartet hast. Das ist behoben.

### SoundCloud Core

API-Anfragen verwenden jetzt die Rust-Crates von SoundCloud Core. Der automatische Wechsel zwischen Relay-Servern funktioniert wieder.

### Downloads und Leistung

- Hängt der Download eines Playlist-Tracks, geht es mit dem nächsten weiter. Der fehlende Track wird später erneut versucht. Der Track, den du abspielst, hat Vorrang.
- Beim Start durchsucht die App den Downloadordner nur einmal. Bei reduzierten oder ausgeschalteten Effekten bewegt sich die Genreleiste in der Suche nur beim Wischen.

Frühere Versionen · [Русский](../CHANGELOG.md) · [English](CHANGELOG.en.md)
