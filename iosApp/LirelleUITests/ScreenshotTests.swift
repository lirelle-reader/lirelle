import XCTest

/// Drives automated App Store screenshot capture against the demo library on iOS Simulator.
///
/// Demo server credentials are never hardcoded in the repository; they are injected at runtime by
/// `private/scripts/ios-screenshots.py` via `TEST_RUNNER_LIRELLE_*` environment variables.
final class ScreenshotTests: XCTestCase {

    private struct Copy {
        let serverAddress: String
        let continueAction: String
        let username: String
        let password: String
        let signIn: String
        let home: String
        let search: String
        let more: String
        let profiles: String
        let profilesPrefix: String
        let addProfile: String
        let continueRow: String
        let listenToPrefix: String
        let readPrefix: String
        let listenPrefix: String
        let searchHint: String
        let clearSearch: String
        let viewSessions: String
        let progress: String
        let close: String
        let readingSettings: String
        let contentsPanel: String
        let sepia: String
        let dark: String
        let light: String
        let serif: String
        let done: String
        let readWithNarration: String
        let nowPlaying: String
        let back15: String
        let pause: String
        let minimisePlayer: String
        let back: String
        let page1: String
        let page3: String
        let panelsOff: String
        let panelsOn: String
        let gotIt: String
        let nextSentence: String
        let tryAgain: String
        let narrationError: String

        static let en = Copy(
            serverAddress: "Server address",
            continueAction: "Continue",
            username: "Username",
            password: "Password",
            signIn: "Sign in",
            home: "Home",
            search: "Search",
            more: "More",
            profiles: "Profiles",
            profilesPrefix: "Profiles:",
            addProfile: "Add a profile",
            continueRow: "Continue",
            listenToPrefix: "Listen to ",
            readPrefix: "Read",
            listenPrefix: "Listen",
            searchHint: "Title, author or series",
            clearSearch: "Clear the search",
            viewSessions: "View sessions",
            progress: "Progress",
            close: "Close",
            readingSettings: "Reading settings",
            contentsPanel: "Contents, bookmarks and notes",
            sepia: "Sepia",
            dark: "Dark",
            light: "Light",
            serif: "Serif",
            done: "Done",
            readWithNarration: "Read with narration",
            nowPlaying: "Now playing",
            back15: "Back 15 seconds",
            pause: "Pause",
            minimisePlayer: "Minimise the player",
            back: "Back",
            page1: "Page 1",
            page3: "Page 3",
            panelsOff: "Panel by panel, off",
            panelsOn: "Panel by panel, on",
            gotIt: "Got it",
            nextSentence: "Next sentence",
            tryAgain: "Try again",
            narrationError: "Playback stopped on an error"
        )

        static let fr = Copy(
            serverAddress: "Adresse du serveur",
            continueAction: "Continuer",
            username: "Identifiant",
            password: "Mot de passe",
            signIn: "Se connecter",
            home: "Accueil",
            search: "Recherche",
            more: "Plus",
            profiles: "Profils",
            profilesPrefix: "Profils :",
            addProfile: "Ajouter un profil",
            continueRow: "Reprendre",
            listenToPrefix: "Écouter ",
            readPrefix: "Lire",
            listenPrefix: "Écouter",
            searchHint: "Titre, auteur ou série",
            clearSearch: "Effacer la recherche",
            viewSessions: "Voir les séances",
            progress: "Progression",
            close: "Fermer",
            readingSettings: "Réglages de lecture",
            contentsPanel: "Sommaire, marque-pages et notes",
            sepia: "Sépia",
            dark: "Sombre",
            light: "Clair",
            serif: "Avec empattements",
            done: "OK",
            readWithNarration: "Lire avec la narration",
            nowPlaying: "En écoute",
            back15: "Reculer de 15 secondes",
            pause: "Pause",
            minimisePlayer: "Réduire le lecteur",
            back: "Retour",
            page1: "Page 1",
            page3: "Page 3",
            panelsOff: "Case par case, désactivé",
            panelsOn: "Case par case, activé",
            gotIt: "Compris",
            nextSentence: "Phrase suivante",
            tryAgain: "Réessayer",
            narrationError: "La lecture s’est arrêtée sur une erreur"
        )
    }

    private var app: XCUIApplication!
    private var env: [String: String] { ProcessInfo.processInfo.environment }

    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    @MainActor
    func testCaptureStoreScreenshots() throws {
        let host = env["LIRELLE_DEMO_HOST"] ?? ""
        let demoPass = env["LIRELLE_DEMO_PASS"] ?? ""
        let readerPass = env["LIRELLE_READER_DEMO_PASS"] ?? ""
        let outDir = env["LIRELLE_SCREENSHOT_OUT"] ?? ""
        let form = env["LIRELLE_SCREENSHOT_FORM"] ?? "iphone"
        let locale = env["LIRELLE_SCREENSHOT_LOCALE"] ?? "en-US"

        try XCTSkipIf(host.isEmpty || outDir.isEmpty, "Skipped outside ios-screenshots.py harness")

        let isFrench = locale.lowercased().hasPrefix("fr")
        let copy = isFrench ? Copy.fr : Copy.en
        let isTablet = (form == "ipad")

        if isTablet {
            XCUIDevice.shared.orientation = .landscapeLeft
        } else {
            XCUIDevice.shared.orientation = .portrait
        }

        app = XCUIApplication()
        app.launchArguments = [
            "-AppleLanguages", isFrench ? "(fr)" : "(en)",
            "-AppleLocale", isFrench ? "fr_FR" : "en_US",
        ]
        app.launch()
        sleep(4)

        try ensureProfilesSignedIn(host: host, demoPass: demoPass, readerPass: readerPass, copy: copy)

        if isTablet {
            try walkTablet(copy: copy, outDir: outDir, prefix: "iPad_13")
        } else {
            try walkPhone(copy: copy, outDir: outDir, prefix: "iPhone_69")
        }
    }

    @MainActor
    func testCaptureAppPreview() throws {
        let host = env["LIRELLE_DEMO_HOST"] ?? ""
        let demoPass = env["LIRELLE_DEMO_PASS"] ?? ""
        let readerPass = env["LIRELLE_READER_DEMO_PASS"] ?? ""
        let outDir = env["LIRELLE_PREVIEW_OUT"] ?? ""
        let form = env["LIRELLE_SCREENSHOT_FORM"] ?? "iphone"
        let locale = env["LIRELLE_SCREENSHOT_LOCALE"] ?? "en-US"

        try XCTSkipIf(host.isEmpty || outDir.isEmpty, "Skipped outside ios-app-preview.py harness")

        let isFrench = locale.lowercased().hasPrefix("fr")
        let copy = isFrench ? Copy.fr : Copy.en
        let isTablet = (form == "ipad")

        if isTablet {
            XCUIDevice.shared.orientation = .landscapeLeft
        } else {
            XCUIDevice.shared.orientation = .portrait
        }

        app = XCUIApplication()
        app.launchArguments = [
            "-AppleLanguages", isFrench ? "(fr)" : "(en)",
            "-AppleLocale", isFrench ? "fr_FR" : "en_US",
        ]
        app.launch()
        sleep(4)

        try ensureProfilesSignedIn(host: host, demoPass: demoPass, readerPass: readerPass, copy: copy)

        let outURL = URL(fileURLWithPath: outDir)
        try FileManager.default.createDirectory(at: outURL, withIntermediateDirectories: true)

        func recordClip(_ name: String, body: () throws -> Void) throws {
            let startReq = outURL.appendingPathComponent("req_start_\(name)")
            let startAck = outURL.appendingPathComponent("ack_start_\(name)")
            let stopReq = outURL.appendingPathComponent("req_stop_\(name)")
            let stopAck = outURL.appendingPathComponent("ack_stop_\(name)")
            for f in [startReq, startAck, stopReq, stopAck] {
                try? FileManager.default.removeItem(at: f)
            }
            try Data().write(to: startReq)
            let ackDeadline = Date().addingTimeInterval(15)
            while !FileManager.default.fileExists(atPath: startAck.path) && Date() < ackDeadline {
                usleep(100_000)
            }
            try body()
            try Data().write(to: stopReq)
            let stopDeadline = Date().addingTimeInterval(15)
            while !FileManager.default.fileExists(atPath: stopAck.path) && Date() < stopDeadline {
                usleep(100_000)
            }
        }

        // Clip 1: Home (5s — smooth scroll down and back)
        try tapFirst(matching: copy.home, timeout: 10, settle: 2)
        try recordClip("01_home") {
            sleep(1)
            let s1 = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.70))
            let e1 = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.35))
            s1.press(forDuration: 0.05, thenDragTo: e1)
            sleep(1)
            let s2 = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.35))
            let e2 = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.75))
            s2.press(forDuration: 0.05, thenDragTo: e2)
            sleep(2)
        }

        // Clip 2: Alice EPUB reader (5.5s — chapter VII opening page -> live page turn onto Tenniel illustration)
        try openBook(query: "Alice", resultPrefix: "Alice", copy: copy)
        try tapReadButton(copy: copy, isTablet: isTablet)
        setReaderControls(shown: true, copy: copy)
        try tapFirst(matching: copy.contentsPanel, timeout: 10, settle: 2)
        try tapFirst(contains: "A Mad Tea-Party", timeout: 10, settle: 3)
        setReaderControls(shown: false, copy: copy)
        try applyReaderSettings(theme: isTablet ? copy.light : copy.sepia, font: copy.serif, copy: copy)
        setReaderControls(shown: false, copy: copy)
        try backToTabs(copy: copy)
        try openBook(query: "Alice", resultPrefix: "Alice", copy: copy)
        try tapReadButton(copy: copy, isTablet: isTablet)
        setReaderControls(shown: false, copy: copy)
        try recordClip("02_reader") {
            sleep(2)
            tapNormalized(x: 0.92, y: 0.5, settle: 3)
        }
        try backToTabs(copy: copy)

        // Clip 3: Pepper&Carrot Ep 02 "Rainbow Potions" page 3 — Whole page -> Panel 1 -> Panel 2 -> Panel 3!
        try openBook(query: "Rainbow Potions", resultPrefix: "Rainbow Potions", copy: copy)
        try tapReadButton(copy: copy, isTablet: isTablet)
        sleep(3)
        // Temporarily disable panel-by-panel so we can navigate cleanly to page 3 from page 1.
        tapNormalized(x: 0.5, y: 0.5, settle: 2)
        if let onBtn = findFirst(matching: copy.panelsOn, timeout: 2), onBtn.isHittable {
            onBtn.tap()
            sleep(1)
        }
        // Hide bars, step back to page 1 (up to 4 taps left), then forward twice to page 3.
        if findFirst(matching: copy.readingSettings, timeout: 1) != nil {
            tapNormalized(x: 0.5, y: 0.5, settle: 1)
        }
        for _ in 0..<4 {
            tapNormalized(x: 0.08, y: 0.5, settle: 1)
        }
        tapNormalized(x: 0.92, y: 0.5, settle: 1)
        tapNormalized(x: 0.92, y: 0.5, settle: 2)
        // Enable panel-by-panel mode on page 3.
        tapNormalized(x: 0.5, y: 0.5, settle: 2)
        if let offBtn = findFirst(matching: copy.panelsOff, timeout: 3), offBtn.isHittable {
            offBtn.tap()
            sleep(2)
            if let okBtn = findFirst(matching: copy.gotIt, timeout: 3), okBtn.isHittable {
                okBtn.tap()
                sleep(2)
            }
        }
        if findFirst(matching: copy.panelsOn, timeout: 1) != nil || findFirst(matching: copy.readingSettings, timeout: 1) != nil {
            tapNormalized(x: 0.5, y: 0.5, settle: 2)
        }
        try recordClip("03_comics") {
            sleep(1) // Whole page (2 top panels + 1 rainbow panel)
            tapNormalized(x: 0.92, y: 0.5, settle: 2) // Panel 1
            tapNormalized(x: 0.92, y: 0.5, settle: 2) // Panel 2
            tapNormalized(x: 0.92, y: 0.5, settle: 2) // Panel 3 (rainbow)
        }
        try backToTabs(copy: copy)

        // Clip 4: Dr. Jekyll dark Read-Along — play naturally past the LibriVox intro so real sentences highlight & advance!
        try openBook(query: "Jekyll", resultPrefix: "The Strange Case", copy: copy)
        try tapReadButton(copy: copy, isTablet: isTablet)
        try applyReaderSettings(theme: copy.dark, font: copy.serif, copy: copy)
        setReaderControls(shown: true, copy: copy)
        try tapFirst(matching: copy.readWithNarration, timeout: 10, settle: 6)
        setReaderControls(shown: true, copy: copy)
        var readAlongAudioSec: Double?
        let waitDeadline = Date().addingTimeInterval(65)
        while Date() < waitDeadline {
            if let retryBtn = findFirst(matching: copy.tryAgain, timeout: 0.5), retryBtn.isHittable {
                retryBtn.tap()
                sleep(2)
            }
            if let sec = parseNarrationElapsedSec(), sec >= 38 {
                readAlongAudioSec = Double(sec)
                break
            }
            sleep(1)
        }
        try assertNarrationHealthy(copy: copy, stage: "before recording 04_read_along")
        if let sec = parseNarrationElapsedSec(), sec > 0 {
            readAlongAudioSec = Double(sec)
        }
        guard let confirmedAudioSec = readAlongAudioSec, confirmedAudioSec >= 38 else {
            XCTFail(
                "Read-Along did not advance past the intro (>= 38s) before recording 04_read_along (elapsed=\(String(describing: readAlongAudioSec))).\n\(app.debugDescription)"
            )
            return
        }
        try recordClip("04_read_along") {
            sleep(7)
        }
        try assertNarrationHealthy(copy: copy, stage: "after recording 04_read_along")
        if let pauseBtn = findFirst(matching: copy.pause, timeout: 2), pauseBtn.isHittable {
            pauseBtn.tap()
            sleep(1)
        }
        setReaderControls(shown: true, copy: copy)
        try tapFirst(matching: copy.back, timeout: 10, settle: 3)
        try tapListenButton(copy: copy, isTablet: isTablet)
        try openFullPlayerIfMinimised(copy: copy)
        try recordClip("05_player") {
            sleep(5)
        }
        if let pauseBtn = findFirst(matching: copy.pause, timeout: 2) {
            pauseBtn.tap()
            sleep(1)
        }
        if let minBtn = findFirst(matching: copy.minimisePlayer, timeout: 2) {
            minBtn.tap()
        }

        let payload: [String: Any] = [
            "read_along_audio_sec": confirmedAudioSec,
            "clips": ["01_home", "02_reader", "03_comics", "04_read_along", "05_player"],
        ]
        let jsonData = try JSONSerialization.data(withJSONObject: payload, options: .prettyPrinted)
        try jsonData.write(to: outURL.appendingPathComponent("clips.json"))
    }

    @MainActor
    private func assertNarrationHealthy(copy: Copy, stage: String) throws {
        let problemBanner = app.descendants(matching: .any)["reader-narration-problem"]
        XCTAssertFalse(
            problemBanner.exists,
            "Narration problem banner ('reader-narration-problem') displayed \(stage).\n\(app.debugDescription)"
        )
        XCTAssertNil(
            findFirst(containing: copy.narrationError, timeout: 0.5),
            "Narration error '\(copy.narrationError)' displayed \(stage).\n\(app.debugDescription)"
        )
        XCTAssertNotNil(
            findFirst(matching: copy.pause, timeout: 2),
            "Narration is not actively playing (Pause button missing) \(stage).\n\(app.debugDescription)"
        )
    }

    @MainActor
    private func parseNarrationElapsedSec() -> Int? {
        // NarrationBar merges its FlowRow parts ("0:38 ·", "−13:36 ·", "1×") into a clickable Button label.
        let pred = NSPredicate(format: "label CONTAINS '·' AND (label CONTAINS '−' OR label CONTAINS '-')")
        let el = app.descendants(matching: .any).matching(pred).firstMatch
        guard el.exists else { return nil }
        let label = el.label
        guard let regex = try? NSRegularExpression(pattern: #"(?<![−-])(\d+:\d{2}(?::\d{2})?)\s*·"#),
              let match = regex.firstMatch(in: label, range: NSRange(label.startIndex..., in: label)),
              let range = Range(match.range(at: 1), in: label)
        else { return nil }
        let nums = label[range].split(separator: ":").compactMap { Int($0) }
        if nums.count == 2 { return nums[0] * 60 + nums[1] }
        if nums.count == 3 { return nums[0] * 3600 + nums[1] * 60 + nums[2] }
        return nil
    }

    // MARK: - Sign-in & Profiles

    @MainActor
    private func ensureProfilesSignedIn(
        host: String,
        demoPass: String,
        readerPass: String,
        copy: Copy
    ) throws {
        if let serverField = findFirst(containing: copy.serverAddress, timeout: 4) {
            serverField.tap()
            serverField.typeText(host)
            try tapFirst(matching: copy.continueAction, timeout: 10, settle: 4)
            try signIn(user: "demo", password: demoPass, copy: copy)
        }

        // Wait for signed-in chrome.
        XCTAssertTrue(
            waitFor(matching: copy.home, timeout: 25),
            "Home tab never appeared.\n\(app.debugDescription)"
        )

        // Add second profile if not yet present so the multi-profile pill appears.
        if findFirst(beginsWith: copy.profilesPrefix, timeout: 2) == nil && !readerPass.isEmpty {
            try tapFirst(matching: copy.more, timeout: 10, settle: 2)
            try tapFirst(matching: copy.profiles, timeout: 10, settle: 2)
            try tapFirst(matching: copy.addProfile, timeout: 10, settle: 2)
            if let serverField = findFirst(containing: copy.serverAddress, timeout: 3) {
                let currentVal = (serverField.value as? String) ?? ""
                if currentVal.isEmpty || currentVal == copy.serverAddress {
                    serverField.tap()
                    serverField.typeText(host)
                }
            }
            try tapFirst(matching: copy.continueAction, timeout: 10, settle: 4)
            sleep(12) // Demo server allows 5 sign-ins per minute.
            try signIn(user: "reader-demo", password: readerPass, copy: copy)
            XCTAssertTrue(waitFor(matching: copy.home, timeout: 25))
        }

        // Switch back to demo profile if currently on reader-demo.
        if let switcher = findFirst(beginsWith: "\(copy.profilesPrefix) reader-demo", timeout: 2) {
            switcher.tap()
            sleep(2)
            try tapFirst(beginsWith: "demo", timeout: 10, settle: 5)
        }
    }

    @MainActor
    private func signIn(user: String, password: String, copy: Copy) throws {
        // Compose Multiplatform exposes OutlinedTextField as TextView / SecureTextField / TextField.
        guard let userField = findFirst(containing: copy.username, timeout: 20) else {
            XCTFail("Username field not found.\n\(app.debugDescription)")
            return
        }
        userField.tap()
        userField.typeText(user)
        sleep(1)

        guard let passField = findFirst(containing: copy.password, timeout: 10) else {
            XCTFail("Password field not found.\n\(app.debugDescription)")
            return
        }
        passField.tap()
        passField.typeText(password + "\n")
        sleep(6)

        // If keyboard return did not submit, tap the Sign in button directly.
        if let btn = findFirst(matching: copy.signIn, timeout: 2), btn.isHittable {
            btn.tap()
            sleep(6)
        }
    }

    // MARK: - Phone Walk (8 screenshots)

    @MainActor
    private func walkPhone(copy: Copy, outDir: String, prefix: String) throws {
        try tapFirst(matching: copy.home, timeout: 10, settle: 3)
        scrollContinueRowToAudiobook(copy: copy)
        try saveScreenshot(outDir: outDir, name: "\(prefix)_01_home.png")

        // Alice: book page (2), sessions modal (8), EPUB Sepia with Tenniel illustration (3), settings (7).
        try openBook(query: "Alice", resultPrefix: "Alice", copy: copy)
        try saveScreenshot(outDir: outDir, name: "\(prefix)_02_book.png")
        try captureSessions(copy: copy, outDir: outDir, name: "\(prefix)_08_sessions.png", isTablet: false)
        scrollToTop(isTablet: false)

        try tapReadButton(copy: copy)
        setReaderControls(shown: true, copy: copy)
        try tapFirst(matching: copy.contentsPanel, timeout: 10, settle: 2)
        try tapFirst(contains: "A Mad Tea-Party", timeout: 10, settle: 4)
        setReaderControls(shown: false, copy: copy)
        try applyReaderSettings(theme: copy.sepia, font: copy.serif, copy: copy)
        setReaderControls(shown: false, copy: copy)
        // Turn 1 page into VII: A Mad Tea-Party so Tenniel's illustration is centered on screen.
        tapNormalized(x: 0.92, y: 0.5, settle: 2)
        // Reopen to clear the "Go back" jump chip cleanly.
        try backToTabs(copy: copy)
        try openBook(query: "Alice", resultPrefix: "Alice", copy: copy)
        try tapReadButton(copy: copy)
        setReaderControls(shown: false, copy: copy)
        try saveScreenshot(outDir: outDir, name: "\(prefix)_03_reader_sepia.png")

        setReaderControls(shown: true, copy: copy)
        try tapFirst(matching: copy.readingSettings, timeout: 10, settle: 2)
        try saveScreenshot(outDir: outDir, name: "\(prefix)_07_reader_settings.png")
        try tapFirst(matching: copy.light, timeout: 10, settle: 1)
        try tapFirst(matching: copy.done, timeout: 10, settle: 2)
        try backToTabs(copy: copy)

        // Pepper&Carrot comic reader (6).
        try openBook(query: "Pepper", resultPrefix: "Pepper's Birthday Party", copy: copy)
        try tapReadButton(copy: copy)
        sleep(4)
        try saveScreenshot(outDir: outDir, name: "\(prefix)_06_comics.png")
        try backToTabs(copy: copy)

        // Jekyll: dark Read-Along (4), then full-screen Audio Player (5).
        try openBook(query: "Jekyll", resultPrefix: "The Strange Case", copy: copy)
        try tapReadButton(copy: copy)
        try applyReaderSettings(theme: copy.dark, font: copy.serif, copy: copy)
        setReaderControls(shown: true, copy: copy)
        try tapFirst(matching: copy.readWithNarration, timeout: 10, settle: 10)
        setReaderControls(shown: true, copy: copy)
        try saveScreenshot(outDir: outDir, name: "\(prefix)_04_read_along.png")
        // Leaving the reader returns directly to Jekyll's book page, where Listen is ready.
        if let pauseBtn = findFirst(matching: copy.pause, timeout: 2), pauseBtn.isHittable {
            pauseBtn.tap()
            sleep(1)
        }
        setReaderControls(shown: true, copy: copy)
        try tapFirst(matching: copy.back, timeout: 10, settle: 3)

        try tapListenButton(copy: copy)
        try openFullPlayerIfMinimised(copy: copy)
        try saveScreenshot(outDir: outDir, name: "\(prefix)_05_player.png")
        if let pauseBtn = findFirst(matching: copy.pause, timeout: 3) {
            pauseBtn.tap()
            sleep(1)
        }
        if let minBtn = findFirst(matching: copy.minimisePlayer, timeout: 3) {
            minBtn.tap()
            sleep(1)
        }
    }

    // MARK: - Tablet Walk (5 screenshots, landscape)

    @MainActor
    private func walkTablet(copy: Copy, outDir: String, prefix: String) throws {
        try tapFirst(matching: copy.home, timeout: 10, settle: 3)
        scrollContinueRowToAudiobook(copy: copy)
        try saveScreenshot(outDir: outDir, name: "\(prefix)_01_home.png")

        // Pepper&Carrot: pages 2 & 3 side by side (2).
        try openBook(query: "Pepper", resultPrefix: "Pepper's Birthday Party", copy: copy)
        try tapReadButton(copy: copy, isTablet: true)
        sleep(4)
        tapNormalized(x: 0.92, y: 0.5, settle: 3) // Turn from cover (page 1) to spread (pages 2–3).
        try saveScreenshot(outDir: outDir, name: "\(prefix)_02_comics_spread.png")
        try backToTabs(copy: copy)

        // Alice: sessions modal (5), then 2-column EPUB Light with Tenniel illustration (3).
        try openBook(query: "Alice", resultPrefix: "Alice", copy: copy)
        try captureSessions(copy: copy, outDir: outDir, name: "\(prefix)_05_sessions.png", isTablet: true)
        try tapReadButton(copy: copy, isTablet: true)
        setReaderControls(shown: true, copy: copy)
        try tapFirst(matching: copy.contentsPanel, timeout: 10, settle: 2)
        try tapFirst(contains: "A Mad Tea-Party", timeout: 10, settle: 4)
        setReaderControls(shown: false, copy: copy)
        try applyReaderSettings(theme: copy.light, font: copy.serif, copy: copy)
        setReaderControls(shown: false, copy: copy)
        // On 2-column landscape, Tenniel's illustration is right on the opening spread of Chapter VII.
        // Reopen to clear the "Go back" jump chip cleanly.
        try backToTabs(copy: copy)
        try openBook(query: "Alice", resultPrefix: "Alice", copy: copy)
        try tapReadButton(copy: copy, isTablet: true)
        setReaderControls(shown: false, copy: copy)
        try saveScreenshot(outDir: outDir, name: "\(prefix)_03_reader_columns.png")
        try backToTabs(copy: copy)

        // Jekyll: Audio Player (4).
        try openBook(query: "Jekyll", resultPrefix: "The Strange Case", copy: copy)
        try tapListenButton(copy: copy, isTablet: true)
        try openFullPlayerIfMinimised(copy: copy)
        try saveScreenshot(outDir: outDir, name: "\(prefix)_04_player.png")
        if let pauseBtn = findFirst(matching: copy.pause, timeout: 3) {
            pauseBtn.tap()
            sleep(1)
        }
        if let minBtn = findFirst(matching: copy.minimisePlayer, timeout: 3) {
            minBtn.tap()
            sleep(1)
        }
    }

    // MARK: - Navigation & Reader Helpers

    @MainActor
    private func scrollContinueRowToAudiobook(copy: Copy) {
        for _ in 0..<5 {
            if findFirst(beginsWith: copy.listenToPrefix, timeout: 1) != nil {
                return
            }
            let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.80, dy: 0.28))
            let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.20, dy: 0.28))
            start.press(forDuration: 0.05, thenDragTo: end)
            sleep(1)
        }
    }

    @MainActor
    private func openBook(query: String, resultPrefix: String, copy: Copy) throws {
        try tapFirst(matching: copy.search, timeout: 10, settle: 2)
        if let clear = findFirst(matching: copy.clearSearch, timeout: 1), clear.isHittable {
            clear.tap()
            sleep(1)
        }
        guard let field = findFirst(containing: copy.searchHint, timeout: 10) else {
            XCTFail("Search field not found.\n\(app.debugDescription)")
            return
        }
        field.tap()
        field.typeText(query + "\n")
        sleep(3)
        let pred = NSPredicate(format: "label BEGINSWITH %@ AND identifier != 'mini-player'", resultPrefix)
        let hit = app.descendants(matching: .any).matching(pred).firstMatch
        XCTAssertTrue(hit.waitForExistence(timeout: 15), "Search result '\(resultPrefix)' not found.\n\(app.debugDescription)")
        hit.tap()
        sleep(4)
    }

    @MainActor
    private func captureSessions(copy: Copy, outDir: String, name: String, isTablet: Bool) throws {
        let scrollX: CGFloat = isTablet ? 0.75 : 0.50
        for _ in 0..<5 {
            if findFirst(matching: copy.viewSessions, timeout: 1) != nil {
                break
            }
            let start = app.coordinate(withNormalizedOffset: CGVector(dx: scrollX, dy: 0.75))
            let end = app.coordinate(withNormalizedOffset: CGVector(dx: scrollX, dy: 0.25))
            start.press(forDuration: 0.05, thenDragTo: end)
            sleep(1)
        }
        try tapFirst(matching: copy.viewSessions, timeout: 10, settle: 4)
        _ = waitFor(matching: copy.progress, timeout: 15)
        try saveScreenshot(outDir: outDir, name: name)
        try tapFirst(matching: copy.close, timeout: 10, settle: 2)
    }

    @MainActor
    private func scrollToTop(isTablet: Bool) {
        let scrollX: CGFloat = isTablet ? 0.25 : 0.50
        for _ in 0..<3 {
            let start = app.coordinate(withNormalizedOffset: CGVector(dx: scrollX, dy: 0.25))
            let end = app.coordinate(withNormalizedOffset: CGVector(dx: scrollX, dy: 0.80))
            start.press(forDuration: 0.05, thenDragTo: end)
            sleep(1)
        }
    }

    @MainActor
    private func tapReadButton(copy: Copy, isTablet: Bool = false) throws {
        if isTablet {
            for _ in 0..<4 {
                if findFirst(beginsWith: copy.readPrefix, timeout: 1) != nil { break }
                let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.25, dy: 0.75))
                let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.25, dy: 0.25))
                start.press(forDuration: 0.05, thenDragTo: end)
                sleep(1)
            }
        }
        try tapFirst(beginsWith: copy.readPrefix, timeout: 10, settle: 7)
    }

    @MainActor
    private func tapListenButton(copy: Copy, isTablet: Bool = false) throws {
        if isTablet {
            for _ in 0..<4 {
                if findFirst(beginsWith: copy.listenPrefix, timeout: 1) != nil { break }
                let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.25, dy: 0.75))
                let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.25, dy: 0.25))
                start.press(forDuration: 0.05, thenDragTo: end)
                sleep(1)
            }
        }
        try tapFirst(beginsWith: copy.listenPrefix, timeout: 10, settle: 4)
    }

    @MainActor
    private func openFullPlayerIfMinimised(copy: Copy) throws {
        if waitFor(matching: copy.nowPlaying, timeout: 4) { return }
        // If BookScreen was still refreshing when Listen was first tapped, tap Listen once more.
        let listenBtn = app.buttons["book-listen-action"]
        if listenBtn.exists && listenBtn.isHittable {
            listenBtn.tap()
            sleep(4)
            if waitFor(matching: copy.nowPlaying, timeout: 4) { return }
        }
        let mini = app.descendants(matching: .any)["mini-player"]
        if mini.waitForExistence(timeout: 5) {
            let frame = mini.frame
            let target = app.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0))
                .withOffset(CGVector(dx: frame.minX + frame.width * 0.30, dy: frame.midY))
            target.tap()
            sleep(3)
        }
        XCTAssertTrue(
            waitFor(matching: copy.nowPlaying, timeout: 12) || findFirst(matching: copy.minimisePlayer, timeout: 2) != nil,
            "Full player did not open.\n\(app.debugDescription)"
        )
    }

    @MainActor
    private func setReaderControls(shown: Bool, copy: Copy) {
        let isShown = findFirst(matching: copy.readingSettings, timeout: 1) != nil
        if isShown != shown {
            tapNormalized(x: 0.5, y: 0.5, settle: 2)
        }
    }

    @MainActor
    private func applyReaderSettings(theme: String, font: String, copy: Copy) throws {
        setReaderControls(shown: true, copy: copy)
        try tapFirst(matching: copy.readingSettings, timeout: 10, settle: 2)
        try tapFirst(matching: theme, timeout: 10, settle: 1)
        try tapFirst(matching: font, timeout: 10, settle: 1)
        try tapFirst(matching: copy.done, timeout: 10, settle: 2)
    }

    @MainActor
    @discardableResult
    private func seekAliceIllustration(maxTurns: Int, backward: Bool) -> Bool {
        let pred = NSPredicate(format: "label CONTAINS[c] %@", "An outside table is set for tea")
        for _ in 0..<maxTurns {
            let match = app.webViews.descendants(matching: .any).matching(pred).firstMatch
            if match.exists && !match.frame.isEmpty && app.frame.contains(CGPoint(x: match.frame.midX, y: match.frame.midY)) {
                return true
            }
            tapNormalized(x: backward ? 0.08 : 0.92, y: 0.5, settle: 2)
        }
        return false
    }

    @MainActor
    private func backToTabs(copy: Copy) throws {
        for _ in 0..<6 {
            if let homeTab = findFirst(matching: copy.home, timeout: 1), homeTab.isHittable {
                return
            }
            if let backBtn = findFirst(matching: copy.back, timeout: 1), backBtn.isHittable {
                backBtn.tap()
                sleep(2)
            } else {
                // Tap centre to reveal reader/comic bars, then try Back.
                tapNormalized(x: 0.5, y: 0.5, settle: 2)
                if let backBtn = findFirst(matching: copy.back, timeout: 2), backBtn.isHittable {
                    backBtn.tap()
                    sleep(2)
                } else {
                    // Fallback: left-edge swipe back.
                    let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.02, dy: 0.5))
                    let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.65, dy: 0.5))
                    start.press(forDuration: 0.05, thenDragTo: end)
                    sleep(2)
                }
            }
        }
        XCTFail("Could not return to main tabs.\n\(app.debugDescription)")
    }

    // MARK: - Element Lookup & Capture

    @MainActor
    private func tapNormalized(x: CGFloat, y: CGFloat, settle: UInt32) {
        app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y)).tap()
        sleep(settle)
    }

    @MainActor
    private func waitFor(matching label: String, timeout: TimeInterval) -> Bool {
        findFirst(matching: label, timeout: timeout) != nil
    }

    @MainActor
    private func findFirst(matching label: String, timeout: TimeInterval) -> XCUIElement? {
        let pred = NSPredicate(format: "label == %@", label)
        let el = app.descendants(matching: .any).matching(pred).firstMatch
        return el.waitForExistence(timeout: timeout) ? el : nil
    }

    @MainActor
    private func findFirst(beginsWith prefix: String, timeout: TimeInterval) -> XCUIElement? {
        let pred = NSPredicate(format: "label BEGINSWITH %@", prefix)
        let el = app.descendants(matching: .any).matching(pred).firstMatch
        return el.waitForExistence(timeout: timeout) ? el : nil
    }

    @MainActor
    private func findFirst(containing substring: String, timeout: TimeInterval) -> XCUIElement? {
        let pred = NSPredicate(format: "label CONTAINS[c] %@", substring)
        let el = app.descendants(matching: .any).matching(pred).firstMatch
        return el.waitForExistence(timeout: timeout) ? el : nil
    }

    @MainActor
    private func tapFirst(matching label: String, timeout: TimeInterval, settle: UInt32) throws {
        guard let el = findFirst(matching: label, timeout: timeout) else {
            XCTFail("Element matching '\(label)' not found.\n\(app.debugDescription)")
            return
        }
        el.tap()
        sleep(settle)
    }

    @MainActor
    private func tapFirst(beginsWith prefix: String, timeout: TimeInterval, settle: UInt32) throws {
        guard let el = findFirst(beginsWith: prefix, timeout: timeout) else {
            XCTFail("Element beginning with '\(prefix)' not found.\n\(app.debugDescription)")
            return
        }
        el.tap()
        sleep(settle)
    }

    @MainActor
    private func tapFirst(contains substring: String, timeout: TimeInterval, settle: UInt32) throws {
        guard let el = findFirst(containing: substring, timeout: timeout) else {
            XCTFail("Element containing '\(substring)' not found.\n\(app.debugDescription)")
            return
        }
        el.tap()
        sleep(settle)
    }

    @MainActor
    private func saveScreenshot(outDir: String, name: String) throws {
        let url = URL(fileURLWithPath: outDir).appendingPathComponent(name)
        try FileManager.default.createDirectory(
            at: url.deletingLastPathComponent(),
            withIntermediateDirectories: true
        )
        let data = XCUIScreen.main.screenshot().pngRepresentation
        try data.write(to: url)
    }
}
