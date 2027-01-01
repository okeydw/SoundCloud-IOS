import SwiftUI
import AppIntents
import UIKit
import WidgetKit

struct GenreSlice: Codable, Identifiable {
    var id: String { label }
    let label: String
    let share: Double
    let color: Int64

    var swiftColor: Color {
        let argb = UInt32(truncatingIfNeeded: color)
        return Color(
            red: Double((argb >> 16) & 0xFF) / 255,
            green: Double((argb >> 8) & 0xFF) / 255,
            blue: Double(argb & 0xFF) / 255
        )
    }
}

struct NowPlayingEntry: TimelineEntry {
    var date: Date
    let title: String
    let artist: String
    let playing: Bool
    let art: UIImage?
    let accent: Color
    let idle: String
    let open: String

    var wave: [Double] = []
    var position: Double = 0
    var duration: Double = 0
    var rate: Double = 1
    var stamp: Double = 0

    var waveTitle: String = ""
    var waveActive: Bool = false
    var shazamTitle: String = ""
    var playlistUrn: String = ""
    var playlistTitle: String = ""
    var playlistCount: Int = 0
    var playlistArt: UIImage? = nil
    var soundprintTitle: String = ""
    var genres: [GenreSlice] = []
    var energy: Double = 0

    var progress: CGFloat {
        guard duration > 0 else { return 0 }
        let elapsed = playing ? max(0, date.timeIntervalSince1970 - stamp) * rate * 1000 : 0
        return CGFloat(min(1, max(0, (position + elapsed) / duration)))
    }

    var hasTrack: Bool { !title.isEmpty }

    static let placeholder = NowPlayingEntry(
        date: Date(), title: "SoundCloud", artist: " ", playing: false, art: nil,
        accent: Color(red: 1, green: 0.33, blue: 0), idle: "", open: ""
    )
}

enum SharedStore {
    static var group: String {
        let host = Bundle(url: Bundle.main.bundleURL.deletingLastPathComponent().deletingLastPathComponent())
        for bundle in [Bundle.main, host].compactMap({ $0 }) {
            if let alt = (bundle.object(forInfoDictionaryKey: "ALTAppGroups") as? [String])?.first { return alt }
        }
        for bundle in [Bundle.main, host].compactMap({ $0 }) {
            if let own = bundle.object(forInfoDictionaryKey: "SoundCloudAppGroup") as? String { return own }
        }
        return "group.com.scd.ios"
    }

    private static func loadImage(name: String?, side: CGFloat) -> UIImage? {
        guard let name, !name.isEmpty,
              let dir = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group) else { return nil }
        let path = dir.appendingPathComponent(name).path
        return UIImage(contentsOfFile: path)?.preparingThumbnail(of: CGSize(width: side, height: side))
    }

    static func load(artSide: CGFloat) -> NowPlayingEntry {
        let d = UserDefaults(suiteName: group)
        let title = d?.string(forKey: "title") ?? ""
        let image = loadImage(name: d?.string(forKey: "art"), side: artSide)
        let playlistArt = loadImage(name: d?.string(forKey: "playlist_art"), side: 200)
        let argb = UInt32(truncatingIfNeeded: d?.integer(forKey: "accent") ?? 0)
        let accent = argb == 0
            ? Color(red: 1, green: 0.33, blue: 0)
            : Color(red: Double((argb >> 16) & 0xFF) / 255, green: Double((argb >> 8) & 0xFF) / 255, blue: Double(argb & 0xFF) / 255)
        let savedRate = d?.double(forKey: "rate") ?? 0
        var parsedGenres: [GenreSlice] = []
        if let raw = d?.string(forKey: "soundprint_genres"), let data = raw.data(using: .utf8) {
            parsedGenres = (try? JSONDecoder().decode([GenreSlice].self, from: data)) ?? []
        }
        return NowPlayingEntry(
            date: Date(),
            title: title,
            artist: d?.string(forKey: "artist") ?? "",
            playing: d?.bool(forKey: "playing") ?? false,
            art: image,
            accent: accent,
            idle: d?.string(forKey: "idle") ?? NSLocalizedString("widget_idle", comment: ""),
            open: d?.string(forKey: "open") ?? NSLocalizedString("widget_open", comment: ""),
            wave: d?.string(forKey: "waveUrn") == d?.string(forKey: "urn") ? (d?.array(forKey: "wave") as? [Double] ?? []) : [],
            position: d?.double(forKey: "position") ?? 0,
            duration: d?.double(forKey: "duration") ?? 0,
            rate: savedRate > 0 ? savedRate : 1,
            stamp: d?.double(forKey: "stamp") ?? 0,
            waveTitle: d?.string(forKey: "wave_title") ?? NSLocalizedString("widget_wave_name", comment: ""),
            waveActive: d?.bool(forKey: "wave_active") ?? false,
            shazamTitle: d?.string(forKey: "shazam_title") ?? NSLocalizedString("widget_shazam_name", comment: ""),
            playlistUrn: d?.string(forKey: "playlist_urn") ?? "",
            playlistTitle: d?.string(forKey: "playlist_title") ?? "",
            playlistCount: d?.integer(forKey: "playlist_count") ?? 0,
            playlistArt: playlistArt,
            soundprintTitle: d?.string(forKey: "soundprint_title") ?? NSLocalizedString("widget_soundprint_name", comment: ""),
            genres: parsedGenres,
            energy: d?.double(forKey: "soundprint_energy") ?? 0
        )
    }
}

struct Provider: TimelineProvider {
    func placeholder(in context: Context) -> NowPlayingEntry { .placeholder }

    func getSnapshot(in context: Context, completion: @escaping (NowPlayingEntry) -> Void) {
        completion(SharedStore.load(artSide: side(context.family)))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<NowPlayingEntry>) -> Void) {
        let entry = SharedStore.load(artSide: side(context.family))
        var entries = [entry]
        if context.family == .systemLarge && entry.playing && entry.duration > 0 && entry.rate > 0 {
            let remaining = max(0, 1 - Double(entry.progress)) * entry.duration / (entry.rate * 1000)
            if remaining > 0 {
                for index in 1...12 {
                    var next = entry
                    next.date = entry.date.addingTimeInterval(remaining * Double(index) / 12)
                    entries.append(next)
                }
            }
        }
        completion(Timeline(entries: entries, policy: .never))
    }

    private func side(_ family: WidgetFamily) -> CGFloat {
        switch family {
        case .systemLarge: return 360
        case .systemMedium: return 320
        default: return 200
        }
    }
}

private let bgTop = Color(red: 0.125, green: 0.125, blue: 0.153)
private let bgBottom = Color(red: 0.071, green: 0.071, blue: 0.086)

private func dominantTint(from image: UIImage?, fallback: Color) -> Color {
    guard let cg = image?.cgImage else { return fallback }
    var pixel: [UInt8] = [0, 0, 0, 0]
    guard let ctx = CGContext(
        data: &pixel,
        width: 1,
        height: 1,
        bitsPerComponent: 8,
        bytesPerRow: 4,
        space: CGColorSpaceCreateDeviceRGB(),
        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
    ) else { return fallback }
    ctx.interpolationQuality = .low
    ctx.draw(cg, in: CGRect(x: 0, y: 0, width: 1, height: 1))
    let r = Double(pixel[0]) / 255.0 * 0.58 + 0.08
    let g = Double(pixel[1]) / 255.0 * 0.45 + 0.06
    let b = Double(pixel[2]) / 255.0 * 0.42 + 0.05
    return Color(red: min(1, r), green: min(1, g), blue: min(1, b))
}

private extension View {
    @ViewBuilder func widgetChrome() -> some View {
        if #available(iOS 17.0, *) {
            containerBackground(for: .widget) {
                LinearGradient(colors: [bgTop, bgBottom], startPoint: .top, endPoint: .bottom)
            }
        } else {
            padding(14).background(LinearGradient(colors: [bgTop, bgBottom], startPoint: .top, endPoint: .bottom))
        }
    }

    @ViewBuilder func tintedChrome(tint: Color) -> some View {
        let dark = Color(red: 0.09, green: 0.07, blue: 0.06)
        if #available(iOS 17.0, *) {
            containerBackground(for: .widget) {
                LinearGradient(colors: [tint.opacity(0.95), tint.opacity(0.55), dark], startPoint: .leading, endPoint: .bottomTrailing)
            }
        } else {
            padding(14).background(
                LinearGradient(colors: [tint.opacity(0.95), tint.opacity(0.55), dark], startPoint: .leading, endPoint: .bottomTrailing)
            )
        }
    }
}

private func onAccentColor(_ accent: Color) -> Color {
    var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
    UIColor(accent).getRed(&r, green: &g, blue: &b, alpha: &a)
    return (0.299 * r + 0.587 * g + 0.114 * b) > 0.62 ? .black : .white
}

struct ArtView: View {
    let image: UIImage?
    let corner: CGFloat

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: corner, style: .continuous).fill(Color.white.opacity(0.12))
            if let image {
                Image(uiImage: image).resizable().scaledToFill()
            } else {
                Image(systemName: "music.note").font(.system(size: 22, weight: .semibold)).foregroundColor(.white.opacity(0.7))
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: corner, style: .continuous))
    }
}

struct ControlButton: View {
    enum Kind { case toggle, next, previous }

    let kind: Kind
    let playing: Bool
    let size: CGFloat
    let accent: Color
    var bare: Bool = false

    private var symbol: String {
        switch kind {
        case .toggle: return playing ? "pause.fill" : "play.fill"
        case .next: return "forward.fill"
        case .previous: return "backward.fill"
        }
    }

    @ViewBuilder
    private var label: some View {
        let primary = kind == .toggle
        if bare {
            Image(systemName: symbol)
                .font(.system(size: size * (primary ? 0.72 : 0.62), weight: .bold))
                .foregroundColor(.white)
                .frame(width: size, height: size)
                .contentShape(Rectangle())
        } else {
            Image(systemName: symbol)
                .font(.system(size: size * (primary ? 0.42 : 0.36), weight: .bold))
                .foregroundColor(primary ? onAccentColor(accent) : .white)
                .frame(width: size, height: size)
                .background(Circle().fill(primary ? accent : Color.white.opacity(0.14)))
                .contentShape(Circle())
        }
    }

    var body: some View {
        if #available(iOS 17.0, *) {
            switch kind {
            case .toggle: Button(intent: SoundCloudToggleIntent()) { label }.buttonStyle(.plain)
            case .next: Button(intent: SoundCloudNextIntent()) { label }.buttonStyle(.plain)
            case .previous: Button(intent: SoundCloudPreviousIntent()) { label }.buttonStyle(.plain)
            }
        } else {
            let name: String = kind == .toggle ? "toggle" : (kind == .next ? "next" : "previous")
            Link(destination: URL(string: "scd://widget/\(name)")!) { label }
        }
    }
}

struct TitleBlock: View {
    let entry: NowPlayingEntry
    let titleSize: CGFloat
    let lines: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(entry.hasTrack ? entry.title : entry.idle)
                .font(.system(size: titleSize, weight: .bold))
                .foregroundColor(.white)
                .lineLimit(lines)
                .minimumScaleFactor(0.85)
            Text(entry.hasTrack ? entry.artist : entry.open)
                .font(.system(size: titleSize - 2.5))
                .foregroundColor(.white.opacity(0.7))
                .lineLimit(1)
                .minimumScaleFactor(0.85)
        }
    }
}

struct SmallView: View {
    let entry: NowPlayingEntry

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .top) {
                ArtView(image: entry.hasTrack ? entry.art : nil, corner: 12).frame(width: 56, height: 56)
                Spacer(minLength: 4)
                if entry.hasTrack {
                    ControlButton(kind: .toggle, playing: entry.playing, size: 40, accent: entry.accent)
                }
            }
            Spacer(minLength: 6)
            TitleBlock(entry: entry, titleSize: 14, lines: 2)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }
}

struct MediumView: View {
    let entry: NowPlayingEntry

    var body: some View {
        HStack(spacing: 14) {
            GeometryReader { geo in
                ArtView(image: entry.hasTrack ? entry.art : nil, corner: 16)
                    .frame(width: geo.size.height, height: geo.size.height)
            }
            .aspectRatio(1, contentMode: .fit)
            VStack(alignment: .leading, spacing: 0) {
                HStack(alignment: .top, spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(entry.hasTrack ? entry.title : entry.idle)
                            .font(.system(size: 17, weight: .bold))
                            .foregroundColor(.white)
                            .lineLimit(1)
                            .minimumScaleFactor(0.85)
                        Text(entry.hasTrack ? entry.artist : entry.open)
                            .font(.system(size: 13, weight: .regular))
                            .foregroundColor(.white.opacity(0.72))
                            .lineLimit(1)
                    }
                    Spacer(minLength: 2)
                    Image(systemName: "music.note.list")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundColor(.white.opacity(0.9))
                }
                Spacer(minLength: 6)
                if entry.hasTrack {
                    HStack {
                        ControlButton(kind: .previous, playing: entry.playing, size: 38, accent: entry.accent, bare: true)
                        Spacer()
                        ControlButton(kind: .toggle, playing: entry.playing, size: 42, accent: entry.accent, bare: true)
                        Spacer()
                        ControlButton(kind: .next, playing: entry.playing, size: 38, accent: entry.accent, bare: true)
                    }
                    .padding(.horizontal, 6)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

private struct TrackWave: View {
    let entry: NowPlayingEntry

    var body: some View {
        Canvas { context, size in
            let slot = size.width / CGFloat(max(1, entry.wave.count))
            let width = slot * 0.64
            let main = size.height * 0.72
            for (index, sample) in entry.wave.enumerated() {
                let height = max(width * 0.6, main * CGFloat(min(1, max(0, sample))))
                let x = CGFloat(index) * slot
                let color = x < entry.progress * size.width ? entry.accent : Color.white.opacity(0.48)
                let bar = CGRect(x: x, y: (main - height) / 2, width: width, height: height)
                let reflection = CGRect(x: x, y: main + 1, width: width, height: height * 0.32)
                context.fill(Path(roundedRect: bar, cornerRadius: width / 2), with: .color(color))
                context.fill(Path(roundedRect: reflection, cornerRadius: width / 2), with: .color(color.opacity(0.3)))
            }
        }
        .frame(height: 24)
        .accessibilityHidden(true)
    }
}

struct LargeView: View {
    let entry: NowPlayingEntry

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            GeometryReader { geo in
                let side = min(geo.size.width, geo.size.height)
                ArtView(image: entry.hasTrack ? entry.art : nil, corner: 20)
                    .frame(width: side, height: side)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            TitleBlock(entry: entry, titleSize: 18, lines: 2)
            if entry.hasTrack && !entry.wave.isEmpty { TrackWave(entry: entry) }
            if entry.hasTrack {
                HStack(spacing: 22) {
                    Spacer(minLength: 0)
                    ControlButton(kind: .previous, playing: entry.playing, size: 44, accent: entry.accent)
                    ControlButton(kind: .toggle, playing: entry.playing, size: 56, accent: entry.accent)
                    ControlButton(kind: .next, playing: entry.playing, size: 44, accent: entry.accent)
                    Spacer(minLength: 0)
                }
            }
        }
    }
}

struct SoundCloudWidgetView: View {
    @Environment(\.widgetFamily) private var family
    let entry: NowPlayingEntry

    var body: some View {
        Group {
            switch family {
            case .systemMedium:
                MediumView(entry: entry)
                    .tintedChrome(tint: dominantTint(from: entry.hasTrack ? entry.art : nil, fallback: bgTop))
            case .systemLarge:
                LargeView(entry: entry).widgetChrome()
            default:
                SmallView(entry: entry).widgetChrome()
            }
        }
        .widgetURL(URL(string: "scd://widget/open"))
    }
}

struct WaveWidgetView: View {
    let entry: NowPlayingEntry

    var body: some View {
        let live = entry.waveActive && entry.hasTrack
        let content = VStack(alignment: .leading, spacing: 8) {
            HStack {
                if live, let image = entry.art {
                    ArtView(image: image, corner: 10).frame(width: 40, height: 40)
                } else {
                    ZStack {
                        Circle().fill(entry.accent.opacity(0.24)).frame(width: 40, height: 40)
                        Image(systemName: "waveform")
                            .font(.system(size: 19, weight: .bold))
                            .foregroundColor(entry.accent)
                    }
                }
                Spacer()
                if live {
                    ControlButton(kind: .toggle, playing: entry.playing, size: 30, accent: entry.accent, bare: true)
                } else {
                    Image(systemName: "play.fill")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(.white.opacity(0.85))
                }
            }
            Spacer(minLength: 2)
            Text(live ? entry.title : (entry.waveTitle.isEmpty ? NSLocalizedString("widget_wave_name", comment: "") : entry.waveTitle))
                .font(.system(size: 15.5, weight: .bold))
                .foregroundColor(.white)
                .lineLimit(1)
            Text(live ? entry.artist : NSLocalizedString("widget_wave_sub", comment: ""))
                .font(.system(size: 11.5))
                .foregroundColor(.white.opacity(0.68))
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)

        Group {
            if live {
                Link(destination: URL(string: "scd://widget/open")!) { content }
            } else if #available(iOS 17.0, *) {
                Button(intent: SoundCloudWaveIntent()) { content }.buttonStyle(.plain)
            } else {
                Link(destination: URL(string: "scd://widget/wave")!) { content }
            }
        }
        .tintedChrome(tint: entry.accent.opacity(0.45))
    }
}

struct ShazamWidgetView: View {
    let entry: NowPlayingEntry

    var body: some View {
        VStack(spacing: 10) {
            ZStack {
                Circle().fill(entry.accent.opacity(0.22)).frame(width: 62, height: 62)
                Circle().stroke(entry.accent.opacity(0.45), lineWidth: 1.5).frame(width: 74, height: 74)
                Image(systemName: "mic.fill")
                    .font(.system(size: 26, weight: .bold))
                    .foregroundColor(.white)
            }
            Text(entry.shazamTitle.isEmpty ? NSLocalizedString("widget_shazam_name", comment: "") : entry.shazamTitle)
                .font(.system(size: 14, weight: .bold))
                .foregroundColor(.white)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .widgetChrome()
        .widgetURL(URL(string: "scd://widget/recognize"))
    }
}

struct PlaylistWidgetView: View {
    @Environment(\.widgetFamily) private var family
    let entry: NowPlayingEntry

    var body: some View {
        let title = entry.playlistTitle.isEmpty ? NSLocalizedString("widget_playlist_empty", comment: "") : entry.playlistTitle
        let subtitle = entry.playlistCount > 0 ? String(format: NSLocalizedString("widget_tracks_fmt", comment: ""), entry.playlistCount) : NSLocalizedString("widget_playlist_name", comment: "")

        Group {
            if family == .systemMedium {
                HStack(spacing: 12) {
                    ArtView(image: entry.playlistArt, corner: 14)
                        .frame(width: 64, height: 64)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(title)
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(.white)
                            .lineLimit(1)
                        Text(subtitle)
                            .font(.system(size: 12))
                            .foregroundColor(.white.opacity(0.68))
                            .lineLimit(1)
                    }
                    Spacer(minLength: 4)
                    playButton
                }
            } else {
                VStack(alignment: .leading, spacing: 6) {
                    HStack(alignment: .top) {
                        ArtView(image: entry.playlistArt, corner: 12)
                            .frame(width: 52, height: 52)
                        Spacer()
                        playButton
                    }
                    Spacer(minLength: 4)
                    Text(title)
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(.white)
                        .lineLimit(1)
                    Text(subtitle)
                        .font(.system(size: 11))
                        .foregroundColor(.white.opacity(0.68))
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            }
        }
        .widgetChrome()
        .widgetURL(URL(string: "scd://widget/open_playlist"))
    }

    @ViewBuilder
    private var playButton: some View {
        let icon = Image(systemName: "play.fill")
            .font(.system(size: 16, weight: .bold))
            .foregroundColor(onAccentColor(entry.accent))
            .frame(width: 38, height: 38)
            .background(Circle().fill(entry.accent))
        if #available(iOS 17.0, *) {
            Button(intent: SoundCloudPlaylistIntent()) { icon }.buttonStyle(.plain)
        } else {
            Link(destination: URL(string: "scd://widget/playlist")!) { icon }
        }
    }
}

struct SoundprintWidgetView: View {
    let entry: NowPlayingEntry

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(entry.soundprintTitle.isEmpty ? NSLocalizedString("widget_soundprint_name", comment: "") : entry.soundprintTitle)
                    .font(.system(size: 15, weight: .bold))
                    .foregroundColor(.white)
                    .lineLimit(1)
                Spacer()
                if !entry.genres.isEmpty {
                    Text("\(NSLocalizedString("widget_soundprint_energy", comment: "")) \(Int((entry.energy * 100).rounded()))%")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(entry.accent)
                }
            }
            if entry.genres.isEmpty {
                Text(NSLocalizedString("widget_soundprint_empty", comment: ""))
                    .font(.system(size: 12))
                    .foregroundColor(.white.opacity(0.65))
                    .lineLimit(2)
            } else {
                GeometryReader { geo in
                    let total = max(0.01, entry.genres.reduce(0) { $0 + $1.share })
                    HStack(spacing: 3) {
                        ForEach(entry.genres) { g in
                            RoundedRectangle(cornerRadius: 4, style: .continuous)
                                .fill(g.swiftColor)
                                .frame(width: max(6, (geo.size.width - CGFloat(max(0, entry.genres.count - 1)) * 3) * CGFloat(g.share / total)))
                        }
                    }
                }
                .frame(height: 12)
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(entry.genres.prefix(3)) { g in
                        HStack(spacing: 6) {
                            Circle().fill(g.swiftColor).frame(width: 7, height: 7)
                            Text(g.label)
                                .font(.system(size: 12, weight: .medium))
                                .foregroundColor(.white.opacity(0.9))
                                .lineLimit(1)
                            Spacer()
                            Text("\(Int((g.share * 100).rounded()))%")
                                .font(.system(size: 11))
                                .foregroundColor(.white.opacity(0.6))
                        }
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .widgetChrome()
        .widgetURL(URL(string: "scd://widget/open"))
    }
}

struct SoundCloudPlayerWidget: Widget {
    let kind = "SoundCloudPlayer"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: Provider()) { entry in
            SoundCloudWidgetView(entry: entry)
        }
        .configurationDisplayName("widget_name")
        .description("widget_desc")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
    }
}

struct SoundCloudWaveWidget: Widget {
    let kind = "SoundCloudWave"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: Provider()) { entry in
            WaveWidgetView(entry: entry)
        }
        .configurationDisplayName("widget_wave_name")
        .description("widget_wave_desc")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

struct SoundCloudShazamWidget: Widget {
    let kind = "SoundCloudShazam"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: Provider()) { entry in
            ShazamWidgetView(entry: entry)
        }
        .configurationDisplayName("widget_shazam_name")
        .description("widget_shazam_desc")
        .supportedFamilies([.systemSmall])
    }
}

struct SoundCloudPlaylistWidget: Widget {
    let kind = "SoundCloudPlaylist"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: Provider()) { entry in
            PlaylistWidgetView(entry: entry)
        }
        .configurationDisplayName("widget_playlist_name")
        .description("widget_playlist_desc")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

struct SoundCloudSoundprintWidget: Widget {
    let kind = "SoundCloudSoundprint"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: Provider()) { entry in
            SoundprintWidgetView(entry: entry)
        }
        .configurationDisplayName("widget_soundprint_name")
        .description("widget_soundprint_desc")
        .supportedFamilies([.systemMedium, .systemLarge])
    }
}

@main
struct SoundCloudWidgetBundle: WidgetBundle {
    var body: some Widget {
        SoundCloudPlayerWidget()
        SoundCloudWaveWidget()
        SoundCloudShazamWidget()
        SoundCloudPlaylistWidget()
        SoundCloudSoundprintWidget()
    }
}
