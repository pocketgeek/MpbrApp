import XCTest

/// Generates App Store screenshots (not a correctness test). Run per device with
/// `-only-testing:iosAppUITests/AppStoreScreenshots` after
/// `xcrun simctl status_bar booted override --time 9:41 ...`, then export the
/// attachments from the .xcresult (see MPBRUITests for the command).
/// Scene: M80, EOTech VUDU MR5 dot-tree reticle, 10 mph full-value crosswind so the
/// holdover dots show drift.
final class AppStoreScreenshots: XCTestCase {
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
        sleep(1)
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name
        a.lifetime = .keepAlways
        add(a)
    }

    private func onScreen(_ e: XCUIElement) -> Bool { e.exists && app.frame.contains(e.frame) && !e.frame.isEmpty }

    private func scrollTo(_ e: XCUIElement) {
        var n = 0
        while !onScreen(e) && n < 15 { app.swipeUp(velocity: .slow); n += 1 }
        if !onScreen(e) {
            shot("FAILED_scroll")
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "FAILED_scroll_tree"
            tree.lifetime = .keepAlways
            add(tree)
        }
        XCTAssertTrue(onScreen(e), "could not scroll to \(e)")
    }

    private func tapCenter(_ e: XCUIElement) {
        sleep(2)   // let any fling settle, or the tap only stops the scroll
        e.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
    }

    /// Tapping a blank area dismisses the keyboard. Section headings are blank areas, but the
    /// one to tap has to be wholly on screen between the status bar and the keyboard: which one
    /// is depends on the device and on how many fields sit above (a heading that is half
    /// scrolled under the status bar still reports a frame, and a tap there does nothing).
    private func dismissKeyboard() {
        let kb = app.keyboards.firstMatch
        let bottom = kb.exists ? kb.frame.minY : app.frame.maxY
        for label in ["Trajectory Table", "Atmosphere", "Bullet & Sight", "Reticle", "Drag Model"] {
            let e = element(label)
            if e.exists && e.frame.height > 15 && e.frame.minY > 70 && e.frame.maxY < bottom - 8 {
                tapCenter(e)
                return
            }
        }
        XCTFail("no section heading on screen to tap")
    }

    func testScreenshots() throws {
        XCTAssertTrue(element("Maximum Point Blank Range").waitForExistence(timeout: 20))
        shot("01_inputs")

        // Caliber list for the selected type.
        tapCenter(app.textViews["Caliber"])
        sleep(1)
        shot("02_caliber_menu")
        // Tap outside the menu (near the top edge) to close it; while it is open the
        // rest of the screen is not in the accessibility tree.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.07)).tap()
        sleep(1)

        // Vendor → Reticle → Version
        for (field, option) in [("Vendor", "EOTech"), ("Reticle", "MR5"), ("Version", "MRAD, FFP")] {
            let f = app.textViews[field]
            XCTAssertTrue(f.waitForExistence(timeout: 5), "no \(field) field")
            tapCenter(f)
            let item = element(option)
            XCTAssertTrue(item.waitForExistence(timeout: 5), "no \(option) in the \(field) menu")
            tapCenter(item)
        }

        let wind = app.textViews["Crosswind (mph, + L→R / − R→L)"]
        scrollTo(wind)
        // Where a tap leaves the cursor varies, so select the existing "0" with a
        // double-tap and type over it.
        tapCenter(wind)
        sleep(1)
        wind.doubleTap()
        sleep(1)
        app.typeText("10")
        XCTAssertEqual(wind.value as? String, "10")
        dismissKeyboard()
        XCTAssertTrue(app.keyboards.firstMatch.waitForNonExistence(timeout: 5), "keyboard did not dismiss")

        let calculate = element("Calculate")
        scrollTo(calculate)
        tapCenter(calculate)
        sleep(2)
        scrollTo(element("Results"))
        for i in 0..<7 {
            shot(String(format: "03_results_%02d", i))
            app.swipeUp(velocity: .slow)
            sleep(2)
        }
    }
}
