import XCTest
@testable import KinovnaKit

final class PlaybackTests: XCTestCase {
    private let decoder = JSONDecoder()

    func testWebVTTCuesAndLookup() {
        let vtt = WebVTT("""
        WEBVTT

        1
        00:00:01.000 --> 00:00:03.500 align:center
        <i>Ahoj</i> &amp; vítej

        00:04.000 --> 00:06.000
        První řádek
        Druhý řádek

        01:00:00,000 --> 01:00:02,000
        SRT čas
        """)
        XCTAssertEqual(vtt.cues.count, 3)
        XCTAssertEqual(vtt.text(at: 500), nil)
        XCTAssertEqual(vtt.text(at: 1000), "Ahoj & vítej")
        XCTAssertEqual(vtt.text(at: 3500), nil)
        XCTAssertEqual(vtt.text(at: 5000), "První řádek\nDruhý řádek")
        XCTAssertEqual(vtt.cues[2].startMs, 3_600_000)
        XCTAssertEqual(vtt.text(at: 3_601_000), "SRT čas")
    }

    func testOverlappingCues() {
        let vtt = WebVTT("""
        WEBVTT

        00:00:01.000 --> 00:00:10.000
        Dlouhý

        00:00:02.000 --> 00:00:03.000
        Krátký
        """)
        XCTAssertEqual(vtt.text(at: 2500), "Dlouhý\nKrátký")
        XCTAssertEqual(vtt.text(at: 5000), "Dlouhý")
    }

    func testPlanWithTracks() throws {
        let plan = try decoder.decode(Plan.self, from: Data("""
        {"method":"direct","url":"/api/v1/stream/f?sig=x","media_file_id":"f","stream_offset_ms":0,
         "resume_ms":0,"reasons":[],"next_item_id":"n",
         "audio":{"source_stream":1,"mode":"copy","output_codec":"eac3","language":"cze"},
         "audio_options":[{"stream":1,"codec":"eac3","channels":6,"language":"cze","is_commentary":false,"playable":"direct"},
                          {"stream":2,"codec":"dts","channels":6,"language":"eng","is_commentary":true,"playable":"transcode"}],
         "subtitles":[{"id":"ext_1","codec":"subrip","format":"webvtt","delivery":"external","is_forced":true,
                       "is_sdh":false,"available":true,"selected":true,"language":"cze","url":"/api/v1/subtitles/ext_1.vtt?sig=y"}]}
        """.utf8))
        XCTAssertTrue(plan.isDirect)
        XCTAssertEqual(plan.audio?.sourceStream, 1)
        XCTAssertEqual(plan.audioOptions.count, 2)
        XCTAssertEqual(plan.subtitles.first?.selected, true)
        XCTAssertEqual(plan.nextItemId, "n")

        let english = Locale(identifier: "en")
        XCTAssertEqual(Format.language("cze", locale: english), "Czech")
        XCTAssertEqual(Format.language("cs", locale: english), "Czech")
        XCTAssertNil(Format.language("und"))
        XCTAssertTrue(Format.audio(plan.audioOptions[1]).hasSuffix("Commentary"))
        XCTAssertTrue(Format.audio(plan.audioOptions[0]).contains("EAC3 5.1"))
    }

    func testPlanRequestEncoding() throws {
        let request = PlanRequest(mediaItemId: "i", audioStream: 2, subtitle: "off", startMs: 1000)
        let json = try JSONSerialization.jsonObject(with: JSONEncoder().encode(request)) as? [String: Any]
        XCTAssertEqual(json?["media_item_id"] as? String, "i")
        XCTAssertEqual(json?["audio_stream"] as? Int, 2)
        XCTAssertEqual(json?["subtitle"] as? String, "off")
        XCTAssertEqual(json?["start_ms"] as? Int, 1000)
        XCTAssertNil(json?["media_file_id"])
    }

    func testNullBodiesAreSent() throws {
        let language = String(decoding: try JSONEncoder().encode(SetLanguageRequest(language: nil)), as: UTF8.self)
        XCTAssertEqual(language, #"{"language":null}"#)
        let version = String(decoding: try JSONEncoder().encode(PreferredVersionRequest(mediaFileId: nil)), as: UTF8.self)
        XCTAssertEqual(version, #"{"media_file_id":null}"#)
    }

    func testTrackPreferences() throws {
        let prefs = try JSONDecoder().decode(TrackPreferences.self, from: Data("""
        {"audio_languages":["cze","eng"],"subtitle_languages":["cze"],"subtitle_mode":"foreign"}
        """.utf8))
        XCTAssertEqual(prefs.audioLanguages, ["cze", "eng"])
        XCTAssertEqual(prefs.subtitleMode, .foreign)
        // missing fields and unknown mode: default values
        let empty = try JSONDecoder().decode(TrackPreferences.self, from: Data(#"{"subtitle_mode":"later"}"#.utf8))
        XCTAssertEqual(empty, TrackPreferences())
        let json = try JSONSerialization.jsonObject(with: JSONEncoder().encode(prefs)) as? [String: Any]
        XCTAssertEqual(json?["audio_languages"] as? [String], ["cze", "eng"])
        XCTAssertEqual(json?["subtitle_languages"] as? [String], ["cze"])
        XCTAssertEqual(json?["subtitle_mode"] as? String, "foreign")
    }

    func testSubtitleStyle() throws {
        let style = try JSONDecoder().decode(SubtitleStyle.self, from: Data("""
        {"scale":1.3,"color":"#FFF27A","edge":"none","position":60,"bold":true}
        """.utf8))
        XCTAssertEqual(style, SubtitleStyle(scale: 1.3, color: "#fff27a", edge: .plain, position: 60, bold: true))
        XCTAssertEqual(style.raise, 40 * 0.0084, accuracy: 0.0001)
        // missing fields and unknown values: default, out of range: clamped to the boundary
        XCTAssertEqual(try JSONDecoder().decode(SubtitleStyle.self, from: Data("{}".utf8)), SubtitleStyle())
        let odd = try JSONDecoder().decode(SubtitleStyle.self, from: Data(#"{"scale":9,"color":"red","edge":"glow","position":10}"#.utf8))
        XCTAssertEqual(odd, SubtitleStyle(scale: 3, position: 50))
        let json = try JSONSerialization.jsonObject(with: JSONEncoder().encode(style)) as? [String: Any]
        XCTAssertEqual(json?["edge"] as? String, "none")
        XCTAssertEqual(json?["position"] as? Int, 60)
        XCTAssertEqual(json?["bold"] as? Bool, true)
        XCTAssertNotNil(SubtitleStyle.rgb("#7ee2ff"))
        XCTAssertNil(SubtitleStyle.rgb("#12345"))
    }

    func testLanguageKey() {
        XCTAssertEqual(Format.languageKey("cze"), "ces")
        XCTAssertEqual(Format.languageKey("ces"), "ces")
        XCTAssertEqual(Format.languageKey("cs"), "ces")
        XCTAssertEqual(Format.languageKey("ENG"), "eng")
        XCTAssertNil(Format.languageKey("und"))
    }

    func testImageWidthSnapsToAllowed() {
        let allowed = [200, 400, 800, 1280, 1920]
        XCTAssertEqual(snapImageWidth(28, to: allowed), 200)
        XCTAssertEqual(snapImageWidth(400, to: allowed), 400)
        XCTAssertEqual(snapImageWidth(440, to: allowed), 800)
        XCTAssertEqual(snapImageWidth(4000, to: allowed), 1920)
        XCTAssertEqual(snapImageWidth(500, to: []), 500)
    }

    func testClock() {
        XCTAssertEqual(Format.clock(65_000), "1:05")
        XCTAssertEqual(Format.clock(3_725_000), "1:02:05")
    }
}

final class LibraryTests: XCTestCase {
    private let decoder = JSONDecoder()

    func testItemDetail() throws {
        let item = try decoder.decode(ItemDetail.self, from: Data("""
        {"id":"m","kind":"movie","title":"Duna","year":2021,"genres":["Sci-Fi"],"external_ids":[],
         "metadata_locked":false,"images":{"poster":"/p","backdrop":"/b"},"translations":[],
         "runtime_minutes":155,"rating":8.1,"preferred_version_id":null,
         "versions":[{"id":"v1","status":"ok","remote":false,"hdr_formats":["dv"],"audio_languages":["cze","eng"],
           "subtitle_languages":[],"badges":["4K","DV"],"streams":[],"external_tracks":[],"added_at":"2026-01-01T00:00:00Z",
           "size":4000000000}],
         "cast":[{"person_id":"p1","name":"Timothée Chalamet","character":"Paul"}],
         "crew":[{"person_id":"p2","name":"Denis Villeneuve","job":"Director"}],
         "user_data":{"position_ms":0,"watched":false,"watch_count":0,"favorite":true,"watchlist":false,"lists":["l1"]}}
        """.utf8))
        XCTAssertEqual(item.versions.first?.displayName, "4K · DV")
        XCTAssertEqual(item.directors, ["Denis Villeneuve"])
        XCTAssertEqual(item.userData?.favorite, true)
        XCTAssertEqual(item.userData?.lists, ["l1"])
        XCTAssertEqual(item.cast.first?.character, "Paul")
    }

    func testListsAndPerson() throws {
        let lists = try decoder.decode([MediaList].self, from: Data("""
        [{"id":"f","kind":"favorites","name":"","description":"","visibility":"private","own":true,"can_edit":true,
          "share_count":0,"owner":"michal","item_count":3,"updated_at":"2026-01-01T00:00:00Z"}]
        """.utf8))
        XCTAssertEqual(lists.first?.kind, "favorites")
        XCTAssertEqual(lists.first?.itemCount, 3)

        let person = try decoder.decode(Person.self, from: Data("""
        {"id":"p","name":"Ivana Chýlková","credits":[{"item":{"id":"s","kind":"series","title":"Ulice",
          "images":{},"badges":[],"versions":0,"available":true},"roles":[{"kind":"cast","character":"Jana"}]}]}
        """.utf8))
        XCTAssertEqual(person.credits.first?.item.title, "Ulice")
        XCTAssertEqual(person.credits.first?.roles.first?.character, "Jana")
    }

    func testQueryItems() {
        let query = ItemQuery(kind: "movie", text: "a+b", sort: "added", section: "s1")
        let items = query.queryItems(limit: 60, cursor: "c1")
        XCTAssertTrue(items.contains(URLQueryItem(name: "kind", value: "movie")))
        XCTAssertTrue(items.contains(URLQueryItem(name: "q", value: "a+b")))
        XCTAssertTrue(items.contains(URLQueryItem(name: "cursor", value: "c1")))
        XCTAssertFalse(items.contains { $0.name == "genre" })
        XCTAssertTrue(items.contains(URLQueryItem(name: "section", value: "s1")))

        let filtered = ItemQuery(year: 1999, resolution: "2160p", hdr: "dv", audioLang: "cze", subtitleLang: "eng")
            .queryItems(limit: 60, cursor: nil)
        XCTAssertTrue(filtered.contains(URLQueryItem(name: "year", value: "1999")))
        XCTAssertTrue(filtered.contains(URLQueryItem(name: "resolution", value: "2160p")))
        XCTAssertTrue(filtered.contains(URLQueryItem(name: "hdr", value: "dv")))
        XCTAssertTrue(filtered.contains(URLQueryItem(name: "audio_lang", value: "cze")))
        XCTAssertTrue(filtered.contains(URLQueryItem(name: "subtitle_lang", value: "eng")))
    }
}
