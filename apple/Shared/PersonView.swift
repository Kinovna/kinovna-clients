import KinovnaKit
import SwiftUI

/// Person: photo, details, biography and their titles in the library.
struct PersonView: View {
    @Environment(Session.self) private var session
    let personId: String

    var body: some View {
        Loader(key: personId, load: { try await session.person(personId) }) { person in
            ScrollView {
                VStack(alignment: .leading, spacing: Metrics.spacing * 1.5) {
                    PersonHeader(person: person)
                        .padding(.horizontal, Metrics.padding)
                    if !person.credits.isEmpty {
                        Text("In the library")
                            .font(.title3.bold())
                            .padding(.horizontal, Metrics.padding)
                        ItemGrid(items: uniqueItems(person))
                    }
                }
                .padding(.vertical, Metrics.spacing)
            }
            .navigationTitle(person.name)
        }
        #if os(iOS)
        .navigationBarTitleDisplayMode(.inline)
        #endif
    }

    private func uniqueItems(_ person: Person) -> [ItemSummary] {
        var seen = Set<String>()
        return person.credits.map(\.item).filter { seen.insert($0.id).inserted }
    }
}

private struct PersonHeader: View {
    let person: Person
    @State private var expanded = false

    var body: some View {
        HStack(alignment: .top, spacing: Metrics.spacing * 1.5) {
            RemoteImage(path: person.image, width: 500, placeholder: "person.fill")
                .frame(width: Metrics.posterWidth * 1.2, height: Metrics.posterWidth * 1.6)
                .clipShape(RoundedRectangle(cornerRadius: 12))
            VStack(alignment: .leading, spacing: 8) {
                Text(person.name).font(.title.bold())
                if let knownFor = person.knownFor {
                    Text(knownForText(knownFor)).foregroundStyle(.secondary)
                }
                if let born = lifespan {
                    Text(born).font(.subheadline).foregroundStyle(.secondary)
                }
                if let place = person.placeOfBirth {
                    Text(place).font(.subheadline).foregroundStyle(.secondary)
                }
                if let bio = person.biography, !bio.isEmpty {
                    Text(bio)
                        .font(.callout)
                        .lineLimit(expanded ? nil : 6)
                        .padding(.top, 8)
                    Button(expanded ? LocalizedStringKey("Show less") : LocalizedStringKey("Show more")) { expanded.toggle() }
                        .font(.callout)
                }
            }
        }
    }

    private var lifespan: String? {
        guard let birthday = person.birthday.flatMap(date) else { return nil }
        let born = birthday.formatted(date: .long, time: .omitted)
        if let death = person.deathday.flatMap(date) {
            return "\(born) – \(death.formatted(date: .long, time: .omitted))"
        }
        let age = Calendar.current.dateComponents([.year], from: birthday, to: .now).year ?? 0
        return String(localized: "Born \(born) (age \(age))")
    }

    private func date(_ text: String) -> Date? {
        try? Date(text, strategy: .iso8601.year().month().day())
    }

    private func knownForText(_ value: String) -> String {
        switch value {
        case "Acting": String(localized: "Acting")
        case "Directing": String(localized: "Directing")
        case "Writing": String(localized: "Writing")
        case "Production": String(localized: "Production")
        default: value
        }
    }
}
