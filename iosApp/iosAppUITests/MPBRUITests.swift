import XCTest

/// End-to-end smoke test of the shared Compose UI on iOS, driven through the
/// accessibility tree Compose Multiplatform exposes. Every step attaches a screenshot
/// to the result bundle (kept on success) for visual review:
///   xcrun xcresulttool export attachments --path <result>.xcresult --output-path <dir>
/// Photos add-access is pre-granted by the runner (simctl privacy grant photos-add),
/// so the Save step doesn't stop at the permission alert.
final class MPBRUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
        app.launch()
    }

    private func element(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }

    private func shot(_ name: String) {
        // Whole screen, not app.screenshot(): the share sheet is drawn by another process.
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name
        a.lifetime = .keepAlways
        add(a)
    }

    /// True when [e] is in the tree and fully on screen. (XCUITest's isHittable is
    /// unreliable for Compose-backed elements, so check the frame instead.)
    private func onScreen(_ e: XCUIElement) -> Bool {
        e.exists && app.frame.contains(e.frame) && !e.frame.isEmpty
    }

    /// Scrolls up (content moves up) until [e] is on screen.
    private func scrollTo(_ e: XCUIElement, maxSwipes: Int = 15) {
        var n = 0
        while !onScreen(e) && n < maxSwipes { app.swipeUp(); n += 1 }
        XCTAssertTrue(onScreen(e), "could not scroll to \(e)")
    }

    /// Taps the centre of [e] by coordinate (works even when isHittable is false).
    /// Waits for any swipe's fling to settle first — a tap on a still-moving list
    /// only stops the scroll instead of pressing the button.
    private func tapCenter(_ e: XCUIElement) {
        sleep(2)
        e.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
    }

    /// Scrolls back to the top: swipes until the title-row Save icon is fully on
    /// screen, letting each fling settle (content now clips below the status bar, so
    /// a list that's still coasting leaves the icon hidden).
    private func scrollToTop() {
        let save = element("Save session")
        var n = 0
        while !onScreen(save) && n < 15 { app.swipeDown(); sleep(1); n += 1 }
        XCTAssertTrue(onScreen(save), "could not scroll back to the top")
    }

    func testMainFlow() throws {
        // Compose exposes only on-screen nodes to accessibility, so wait on the title.
        XCTAssertTrue(element("Maximum Point Blank Range").waitForExistence(timeout: 20))
        shot("01_launch")
        let tree = XCTAttachment(string: app.debugDescription)
        tree.name = "01_accessibility_tree"
        tree.lifetime = .keepAlways
        add(tree)

        // Pick an SFP reticle (reveals the magnification field).
        // Compose text fields surface as TextViews: label = field label, value = content.
        let reticleField = app.textViews["Reticle"]
        XCTAssertEqual(reticleField.value as? String, "None")
        reticleField.tap()
        let hc1 = element("EOTech VUDU HC1 (MOA, SFP)")
        XCTAssertTrue(hc1.waitForExistence(timeout: 5))
        shot("02_reticle_menu")
        hc1.tap()
        XCTAssertTrue(app.textViews["Current Magnification (9× calibrated)"].waitForExistence(timeout: 5))
        XCTAssertEqual(reticleField.value as? String, "EOTech VUDU HC1 (MOA, SFP)")
        shot("03_reticle_picked")

        let calculate = element("Calculate")
        scrollTo(calculate)
        tapCenter(calculate)
        // Results render below the fold, and off-screen Compose nodes aren't in the tree.
        sleep(2)
        scrollTo(element("Results"))
        shot("04_results")
        app.swipeUp(); shot("05_reticle_card")
        app.swipeUp(); shot("06_table")

        let save = element("Save DOPE Chart")
        scrollTo(save)
        shot("07_export_buttons")
        tapCenter(save)
        XCTAssertTrue(element("Saved to Photos").waitForExistence(timeout: 10), "no save confirmation")
        shot("08_saved_snackbar")

        tapCenter(element("Share DOPE Chart"))
        let sheet = app.otherElements["ShareSheet.RemoteContainerView"]
        XCTAssertTrue(sheet.waitForExistence(timeout: 10), "share sheet did not open")
        // The shared item is a named file, as on Android.
        XCTAssertTrue(app.descendants(matching: .any)
            .matching(NSPredicate(format: "label BEGINSWITH %@", "DOPE_M80")).firstMatch.waitForExistence(timeout: 5))
        shot("09_share_sheet")
        app.otherElements["PopoverDismissRegion"].tap()
        XCTAssertTrue(sheet.waitForNonExistence(timeout: 10), "share sheet did not close")

        // Save a session, then reopen it from the Load dialog.
        scrollToTop()
        tapCenter(element("Save session"))
        XCTAssertTrue(element("Save Session").waitForExistence(timeout: 5))
        shot("10_save_session_dialog")
        tapCenter(element("Save"))
        tapCenter(element("Load session"))
        XCTAssertTrue(element("Load Session").waitForExistence(timeout: 5))
        shot("11_load_session_dialog")
        XCTAssertTrue(app.descendants(matching: .any)
            .matching(NSPredicate(format: "label BEGINSWITH %@", "M80 (7.62×51 NATO) — ")).firstMatch.exists,
            "saved session not listed")
        tapCenter(element("Close"))
    }
}
