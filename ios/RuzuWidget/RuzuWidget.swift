import SwiftUI
import WidgetKit

private enum RuzuWidgetPalette {
    static let bg = Color(red: 0.063, green: 0.102, blue: 0.071)        // #101A12
    static let card = Color(red: 0.094, green: 0.141, blue: 0.106)      // #18241B
    static let paper = Color(red: 0.961, green: 0.949, blue: 0.914)     // #F5F2E9
    static let seal = Color(red: 0.722, green: 0.227, blue: 0.141)      // #B83A24
    static let sage = Color(red: 0.616, green: 0.702, blue: 0.608)      // #9DB39B
    static let line = Color(red: 0.961, green: 0.949, blue: 0.914).opacity(0.14)
}

struct RuzuWidgetEntry: TimelineEntry, Sendable {
    let date: Date
    let snapshot: RuzuWidgetSnapshot
}

struct RuzuWidgetProvider: TimelineProvider, Sendable {
    func placeholder(in context: Context) -> RuzuWidgetEntry {
        RuzuWidgetEntry(date: Date(), snapshot: .placeholder)
    }

    func getSnapshot(in context: Context, completion: @escaping (RuzuWidgetEntry) -> Void) {
        let snapshot = context.isPreview ? .placeholder : SharedInboxStore.shared.loadWidgetSnapshot()
        completion(RuzuWidgetEntry(date: Date(), snapshot: snapshot))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<RuzuWidgetEntry>) -> Void) {
        let now = Date()
        let snapshot = SharedInboxStore.shared.loadWidgetSnapshot()
        let entry = RuzuWidgetEntry(date: now, snapshot: snapshot)
        let nextRefresh = Calendar.current.date(byAdding: .minute, value: 15, to: now)
            ?? now.addingTimeInterval(900)
        completion(Timeline(entries: [entry], policy: .after(nextRefresh)))
    }
}

struct RuzuWidgetEntryView: View {
    @Environment(\.widgetFamily) private var family
    let entry: RuzuWidgetEntry

    var body: some View {
        switch family {
        case .systemMedium:
            mediumView
                .containerBackground(for: .widget) {
                    RuzuWidgetPalette.bg
                }
        case .accessoryCircular:
            circularView
                .containerBackground(for: .widget) {
                    Color.clear
                }
        default:
            smallView
                .containerBackground(for: .widget) {
                    RuzuWidgetPalette.bg
                }
        }
    }

    private var smallView: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                ruzuSealBadge(size: 24)
                VStack(alignment: .leading, spacing: 1) {
                    Text("Ruzu")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(RuzuWidgetPalette.paper)
                    HStack(spacing: 4) {
                        Circle()
                            .fill(entry.snapshot.connected ? RuzuWidgetPalette.sage : RuzuWidgetPalette.seal)
                            .frame(width: 6, height: 6)
                        Text(entry.snapshot.connected ? tr("En ligne", "Online") : tr("Hors ligne", "Offline"))
                            .font(.caption2)
                            .foregroundStyle(RuzuWidgetPalette.sage)
                    }
                }
                Spacer(minLength: 0)
            }

            Spacer(minLength: 2)

            HStack(alignment: .firstTextBaseline, spacing: 4) {
                Text("\(entry.snapshot.activeWatchersCount)")
                    .font(.title2.weight(.bold).monospacedDigit())
                    .foregroundStyle(RuzuWidgetPalette.paper)
                Text(entry.snapshot.activeWatchersCount > 1 ? tr("veilles", "watchers") : tr("veille", "watcher"))
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(RuzuWidgetPalette.sage)
            }

            Text(entry.snapshot.lastSummary)
                .font(.caption2)
                .foregroundStyle(RuzuWidgetPalette.paper.opacity(0.82))
                .lineLimit(2)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .widgetURL(URL(string: "ruzu://thread/main"))
    }

    private var mediumView: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 8) {
                    ruzuSealBadge(size: 26)
                    VStack(alignment: .leading, spacing: 1) {
                        Text("Ruzu")
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(RuzuWidgetPalette.paper)
                        HStack(spacing: 4) {
                            Circle()
                                .fill(entry.snapshot.connected ? RuzuWidgetPalette.sage : RuzuWidgetPalette.seal)
                                .frame(width: 6, height: 6)
                            Text(entry.snapshot.connected ? tr("En ligne", "Online") : tr("Hors ligne", "Offline"))
                                .font(.caption2)
                                .foregroundStyle(RuzuWidgetPalette.sage)
                        }
                    }
                }

                Spacer(minLength: 2)

                HStack(spacing: 6) {
                    Label(
                        tr(
                            "\(entry.snapshot.activeWatchersCount) veille\(entry.snapshot.activeWatchersCount > 1 ? "s" : "")",
                            "\(entry.snapshot.activeWatchersCount) watcher\(entry.snapshot.activeWatchersCount == 1 ? "" : "s")"
                        ),
                        systemImage: "bell.badge.fill"
                    )
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(RuzuWidgetPalette.sage)

                    if entry.snapshot.activeSentinelCount > 0 {
                        Label("\(entry.snapshot.activeSentinelCount)", systemImage: "lock.shield.fill")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(RuzuWidgetPalette.seal)
                    }
                }

                Text(entry.snapshot.lastSummary)
                    .font(.caption)
                    .foregroundStyle(RuzuWidgetPalette.paper.opacity(0.88))
                    .lineLimit(2)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)

            VStack(spacing: 6) {
                quickLinkButton(
                    title: tr("Parler", "Speak"),
                    icon: "mic.fill",
                    urlString: "ruzu://voice",
                    primary: true
                )
                quickLinkButton(
                    title: tr("Veilles", "Watchers"),
                    icon: "clock.fill",
                    urlString: "ruzu://routines",
                    primary: false
                )
                quickLinkButton(
                    title: tr("Fil", "Chat"),
                    icon: "bubble.left.fill",
                    urlString: "ruzu://thread/main",
                    primary: false
                )
            }
            .frame(width: 96)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var circularView: some View {
        ZStack {
            AccessoryWidgetBackground()
            VStack(spacing: 1) {
                Image(systemName: "house.fill")
                    .font(.caption2.weight(.bold))
                Text("\(entry.snapshot.activeWatchersCount)")
                    .font(.caption.weight(.bold).monospacedDigit())
            }
        }
        .widgetURL(URL(string: "ruzu://voice"))
    }

    private func ruzuSealBadge(size: CGFloat) -> some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.24, style: .continuous)
                .fill(RuzuWidgetPalette.seal)
            Image(systemName: "house.fill")
                .font(.system(size: size * 0.48, weight: .semibold))
                .foregroundStyle(RuzuWidgetPalette.paper)
        }
        .frame(width: size, height: size)
    }

    @ViewBuilder
    private func quickLinkButton(
        title: String,
        icon: String,
        urlString: String,
        primary: Bool
    ) -> some View {
        if let url = URL(string: urlString) {
            Link(destination: url) {
                HStack(spacing: 5) {
                    Image(systemName: icon)
                        .font(.caption2.weight(.semibold))
                    Text(title)
                        .font(.caption2.weight(.semibold))
                        .lineLimit(1)
                }
                .foregroundStyle(primary ? RuzuWidgetPalette.paper : RuzuWidgetPalette.sage)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .padding(.horizontal, 8)
                .background(primary ? RuzuWidgetPalette.seal : RuzuWidgetPalette.card)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .stroke(primary ? Color.clear : RuzuWidgetPalette.line, lineWidth: 1)
                )
            }
        }
    }
}

struct RuzuStatusWidget: Widget {
    let kind = "RuzuStatusWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: RuzuWidgetProvider()) { entry in
            RuzuWidgetEntryView(entry: entry)
        }
        .configurationDisplayName("Ruzu")
        .description(tr("Suis tes veilles proactives et accède en 1 tap à la dictée vocale ou au fil Ruzu.", "Track your proactive watchers and jump into voice or chat with Ruzu in 1 tap."))
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryCircular])
    }
}

@main
struct RuzuWidgetBundle: WidgetBundle {
    var body: some Widget {
        RuzuStatusWidget()
    }
}
