import XCTest
@testable import KinovnaKit

final class ModelsTests: XCTestCase {
    private let decoder = JSONDecoder()

    func testHomeRowsAndUnknownBlocks() throws {
        let json = """
        {"version":1,
         "blocks":[
           {"id":"core.continue","type":"row","title":"Pokračovat","style":"landscape",
            "items":[{"item_id":"a1","progress":0.4}]},
           {"id":"x","type":"countdown","title":"Premiéra"},
           {"id":"core.latest_movies","type":"grid","title":"Nové filmy","items":[{"item_id":"a1"}],
            "link":"/library?kind=movie&sort=added"}
         ],
         "items":{"a1":{"id":"a1","kind":"movie","title":"Duna","year":2021,
           "images":{"poster":"/api/v1/images/p?sig=x"},"badges":[],"versions":1,"available":true}}}
        """
        let home = try decoder.decode(Home.self, from: Data(json.utf8))
        XCTAssertEqual(home.blocks.count, 3)
        guard case let .row(id, title, items, link) = home.blocks[0] else { return XCTFail("row") }
        XCTAssertEqual(id, "core.continue")
        XCTAssertEqual(title, "Pokračovat")
        XCTAssertEqual(items.first?.progress, 0.4)
        XCTAssertNil(link)
        guard case .other = home.blocks[1] else { return XCTFail("unknown block") }
        guard case let .row(_, _, _, latestLink) = home.blocks[2] else { return XCTFail("grid as row") }
        XCTAssertEqual(latestLink, "/library?kind=movie&sort=added")
        XCTAssertEqual(home.items["a1"]?.title, "Duna")
        XCTAssertTrue(home.items["a1"]?.isPlayable == true)
    }

    func testPairPoll() throws {
        let pending = try decoder.decode(PairPoll.self, from: Data(#"{"status":"pending"}"#.utf8))
        guard case .pending = pending else { return XCTFail("pending") }
        let approved = try decoder.decode(PairPoll.self, from: Data("""
        {"status":"approved","access_token":"a","refresh_token":"r","token_type":"Bearer",
         "expires_in":900,"device_id":"d","user":{"id":"u","username":"michal","role":"admin",
         "disabled":false,"created_at":"2026-01-01T00:00:00Z"}}
        """.utf8))
        guard case let .approved(tokens) = approved else { return XCTFail("approved") }
        XCTAssertEqual(tokens.refreshToken, "r")
        XCTAssertEqual(tokens.user.username, "michal")
    }

    func testPlanAndProblem() throws {
        let plan = try decoder.decode(Plan.self, from: Data("""
        {"method":"remux","url":"/hls/s1/master.m3u8?sig=x","media_file_id":"f","session_id":"s1",
         "stream_offset_ms":60000,"resume_ms":60000,"duration_ms":7200000,"audio_options":[],
         "subtitles":[],"reasons":[]}
        """.utf8))
        XCTAssertEqual(plan.streamOffsetMs, 60000)
        XCTAssertEqual(plan.sessionId, "s1")
        let problem = try decoder.decode(Problem.self, from: Data("""
        {"type":"about:blank","title":"Unauthorized","status":401,"code":"invalid_credentials",
         "detail":"Wrong username or password"}
        """.utf8))
        XCTAssertEqual(problem.code, "invalid_credentials")
        XCTAssertEqual(problem.errorDescription, "Wrong username or password")
    }

    func testProfilesAndLock() throws {
        let profiles = try decoder.decode(AccountProfiles.self, from: Data("""
        {"account_id":"a","current_id":"5f0c8a6e-3b1d-4c2a-9e7f-1a2b3c4d5e6f","can_manage":false,"has_pin":true,
         "profiles":[
           {"id":"a","name":"michal","avatar_color":"#0090FF","owner":true,"restricted":false,
            "restriction":{"allow_unrated":true,"block_adult":false,"blocked_genres":[]}},
           {"id":"5f0c8a6e-3b1d-4c2a-9e7f-1a2b3c4d5e6f","name":"ema","avatar_color":null,"owner":false,
            "restricted":true,"restriction":{"max_age":12,"allow_unrated":false,"block_adult":true,
            "blocked_genres":["Horor"]}}
         ]}
        """.utf8))
        XCTAssertTrue(profiles.hasPin)
        XCTAssertEqual(profiles.profiles.count, 2)
        XCTAssertEqual(profiles.current?.name, "ema")
        XCTAssertEqual(profiles.profiles[0].color, "#0090ff")
        // same hash as the web (profileColor)
        XCTAssertEqual(profiles.profiles[1].color, "#d6409f")
        XCTAssertEqual(profiles.profiles[1].initial, "E")
        XCTAssertEqual(profiles.profiles[1].restriction.maxAge, 12)
        XCTAssertEqual(profiles.profiles[1].restriction.blockedGenres, ["Horor"])
        XCTAssertNil(profiles.profiles[0].restriction.maxAge)

        let locked = try decoder.decode(ItemSummary.self, from: Data(#"{"id":"m","kind":"movie","title":"Vetřelec","locked":true}"#.utf8))
        XCTAssertTrue(locked.locked)
        let older = try decoder.decode(ItemSummary.self, from: Data(#"{"id":"m","kind":"movie","title":"Vetřelec"}"#.utf8))
        XCTAssertFalse(older.locked)

        let problem = try decoder.decode(Problem.self, from: Data("""
        {"type":"about:blank","title":"Forbidden","status":403,"code":"pin_required"}
        """.utf8))
        XCTAssertTrue(isPinRequired(problem))
        XCTAssertEqual(UnlockResult.from(status: 422), .wrongPin)
        XCTAssertEqual(UnlockResult.from(status: 409), .noPin)
        XCTAssertEqual(UnlockResult.from(status: 503), .tooManyAttempts)
        XCTAssertNil(UnlockResult.from(status: 500))
        XCTAssertTrue(ParentalPin.isValid("1234"))
        XCTAssertFalse(ParentalPin.isValid("123"))
        XCTAssertFalse(ParentalPin.isValid("12a4"))
        XCTAssertFalse(ParentalPin.isValid("123456789"))
    }
}
