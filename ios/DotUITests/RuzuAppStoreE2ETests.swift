import XCTest

final class RuzuAppStoreE2ETests: XCTestCase {
    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    @MainActor
    func testAppReviewEndToEndDemoJourney() throws {
        let app = XCUIApplication()
        app.launchArguments = ["--uitesting-reset"]
        app.launch()

        // Wait cleanly for the ~1.35s Cartoon Kawaii Launch Reveal overlay to complete naturally
        let launchOverlay = app.otherElements["ruzu.launch.overlay"].firstMatch
        if launchOverlay.exists {
            let launchDone = XCTNSPredicateExpectation(
                predicate: NSPredicate(format: "exists == false"),
                object: launchOverlay
            )
            XCTAssertEqual(
                XCTWaiter.wait(for: [launchDone], timeout: 5),
                .completed,
                "Cartoon kawaii launch reveal should auto-dismiss cleanly without sticking"
            )
        }

        // (a) Verify clean Onboarding screen with QR + manual + Demo entry points
        let demoButton = waitForElement(in: app, identifier: "ruzu.onboarding.demoButton", timeout: 12)
        XCTAssertTrue(
            demoButton.exists,
            "Onboarding 'Try the demo' button should appear on clean launch"
        )
        XCTAssertTrue(
            app.descendants(matching: .any)["ruzu.onboarding.scanQrButton"].firstMatch.exists,
            "Onboarding 'Scan QR code' CTA should be visible"
        )
        XCTAssertTrue(
            app.descendants(matching: .any)["ruzu.onboarding.title"].firstMatch.exists,
            "Onboarding title should be visible"
        )
        attachScreenshot(app: app, name: "01_onboarding")

        // (b) Tap 'Try the demo' -> verify demo thread loads immediately with zero Stop button
        let demoHittable = XCTNSPredicateExpectation(
            predicate: NSPredicate(format: "isHittable == true"),
            object: demoButton
        )
        _ = XCTWaiter.wait(for: [demoHittable], timeout: 5)
        demoButton.tap()

        let composerInput = waitForTextInput(in: app, identifier: "ruzu.composer.input", timeout: 10)
        XCTAssertTrue(
            composerInput.exists,
            "Demo thread composer should load immediately after entering demo mode"
        )
        let sendButton = app.buttons["ruzu.composer.send"].firstMatch
        XCTAssertTrue(sendButton.waitForExistence(timeout: 5), "Composer send button should exist")
        XCTAssertFalse(
            app.buttons["ruzu.composer.stop"].exists,
            "Composer must NEVER display an agent Stop button (continuous messaging)"
        )
        XCTAssertFalse(
            app.buttons["Stop"].exists,
            "No Stop button should be present in the composer at rest"
        )
        XCTAssertTrue(
            app.descendants(matching: .any)["ruzu.thread.demoBanner"].firstMatch.waitForExistence(timeout: 5),
            "Demo mode banner should appear in thread header"
        )
        attachScreenshot(app: app, name: "02_demo_thread")

        // (c) Type & send "Connect me to ElevenLabs" -> verify continuous send & Vault choice sheet
        composerInput.tap()
        dismissKeyboardOnboardingIfNeeded(in: app, refocus: composerInput)
        composerInput.typeText("Connect me to ElevenLabs")
        XCTAssertTrue(sendButton.isEnabled, "Send button should enable once text is entered")
        sendButton.tap()

        let gpmChoice = waitForElement(in: app, identifier: "ruzu.vault.choice.gpm", timeout: 10)
        XCTAssertTrue(
            gpmChoice.exists,
            "ElevenLabs Vault/Sentinel choice sheet should appear in demo mode"
        )
        attachScreenshot(app: app, name: "03_vault_elevenlabs_choice")

        // Select recommended GPM choice -> verify sheet dismisses cleanly and demo reply renders
        gpmChoice.tap()
        let dismissedPredicate = NSPredicate(format: "exists == false")
        let dismissExpectation = XCTNSPredicateExpectation(predicate: dismissedPredicate, object: gpmChoice)
        XCTAssertEqual(
            XCTWaiter.wait(for: [dismissExpectation], timeout: 8),
            .completed,
            "Vault choice sheet should dismiss cleanly after selection"
        )
        let replyMatch = app.staticTexts.containing(NSPredicate(format: "label CONTAINS[c] %@", "elevenlabs.io")).firstMatch
        XCTAssertTrue(
            replyMatch.waitForExistence(timeout: 8),
            "Demo confirmation reply referencing elevenlabs.io should appear in thread"
        )
        attachScreenshot(app: app, name: "04_demo_elevenlabs_reply")

        // (d) Open Settings -> navigate to Accounts, Connectors & Vault sheet without crashes
        let accountsVaultButton = openSettingsSheet(in: app)
        XCTAssertTrue(
            accountsVaultButton.exists,
            "Settings sheet should open with 'Accounts, Connectors & Vault' entry"
        )
        attachScreenshot(app: app, name: "05_settings_sheet")

        accountsVaultButton.tap()

        let extensionsClose = waitForElement(in: app, identifier: "ruzu.extensions.closeButton", timeout: 8)
        XCTAssertTrue(
            extensionsClose.exists,
            "Accounts & Vault sheet (ExtensionsSheet) should open cleanly"
        )
        let gpmLabel = app.staticTexts.containing(NSPredicate(format: "label CONTAINS[c] %@", "Google Password Manager")).firstMatch
        if !gpmLabel.exists {
            scrollContainer(in: app).swipeUp()
        }
        attachScreenshot(app: app, name: "06_accounts_vault_sheet")
        extensionsClose.tap()

        let extensionsDismissed = XCTNSPredicateExpectation(
            predicate: NSPredicate(format: "exists == false"),
            object: extensionsClose
        )
        _ = XCTWaiter.wait(for: [extensionsDismissed], timeout: 5)

        // (e) Return to Settings -> tap 'Switch server' -> verify clean return to Onboarding
        XCTAssertTrue(
            openSettingsSheet(in: app).exists,
            "Settings sheet should reopen cleanly after closing Accounts & Vault"
        )

        let switchServerButton = app.buttons["ruzu.settings.switchServerButton"].firstMatch
        let container = scrollContainer(in: app)
        for _ in 0..<10 where !(switchServerButton.exists && switchServerButton.isHittable) {
            container.swipeUp()
        }
        XCTAssertTrue(
            switchServerButton.waitForExistence(timeout: 5),
            "'Switch server' button should be reachable in Settings"
        )
        switchServerButton.tap()

        let qrButtonAgain = waitForElement(in: app, identifier: "ruzu.onboarding.scanQrButton", timeout: 10)
        XCTAssertTrue(
            qrButtonAgain.exists,
            "Tapping 'Switch server' should return cleanly to Onboarding"
        )

        // Verify manual HTTPS URL entry form expands cleanly
        let manualButton = waitForElement(in: app, identifier: "ruzu.onboarding.manualButton", timeout: 5)
        XCTAssertTrue(manualButton.exists, "Manual server URL button should exist on Onboarding")
        manualButton.tap()

        let urlField = waitForTextInput(in: app, identifier: "ruzu.onboarding.urlField", timeout: 6)
        XCTAssertTrue(
            urlField.exists,
            "Manual HTTPS server URL field should expand when tapped"
        )
        attachScreenshot(app: app, name: "07_returned_to_onboarding")
    }

    // MARK: - Helpers

    /// Resilient Settings opener hardened against post-sheet dismissal transitions & QuickPath keyboard overlays.
    @MainActor
    private func openSettingsSheet(in app: XCUIApplication) -> XCUIElement {
        dismissKeyboardOnboardingIfNeeded(in: app, refocus: nil)
        let settingsButton = app.buttons["ruzu.thread.settingsButton"].firstMatch
        XCTAssertTrue(settingsButton.waitForExistence(timeout: 8), "Settings gear button should be visible")

        let hittablePred = NSPredicate(format: "isHittable == true")
        _ = XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: hittablePred, object: settingsButton)], timeout: 4)
        settingsButton.tap()

        let accountsVault = waitForElement(in: app, identifier: "ruzu.settings.accountsVaultButton", timeout: 3.5)
        if accountsVault.exists {
            return accountsVault
        }

        // Retry once if a prior sheet dismissal or QuickPath popover absorbed the first tap
        dismissKeyboardOnboardingIfNeeded(in: app, refocus: nil)
        if settingsButton.exists && settingsButton.isHittable {
            settingsButton.tap()
        }
        return waitForElement(in: app, identifier: "ruzu.settings.accountsVaultButton", timeout: 8)
    }

    @MainActor
    private func waitForElement(in app: XCUIApplication, identifier: String, timeout: TimeInterval) -> XCUIElement {
        let anyMatch = app.descendants(matching: .any)[identifier].firstMatch
        _ = anyMatch.waitForExistence(timeout: timeout)
        let button = app.buttons[identifier].firstMatch
        if button.exists { return button }
        return anyMatch
    }

    @MainActor
    private func waitForTextInput(in app: XCUIApplication, identifier: String, timeout: TimeInterval) -> XCUIElement {
        let anyMatch = app.descendants(matching: .any)[identifier].firstMatch
        _ = anyMatch.waitForExistence(timeout: timeout)
        let textView = app.textViews[identifier].firstMatch
        if textView.exists { return textView }
        let textField = app.textFields[identifier].firstMatch
        if textField.exists { return textField }
        return anyMatch
    }

    @MainActor
    private func scrollContainer(in app: XCUIApplication) -> XCUIElement {
        if app.collectionViews.firstMatch.exists {
            return app.collectionViews.firstMatch
        }
        if app.tables.firstMatch.exists {
            return app.tables.firstMatch
        }
        if app.scrollViews.firstMatch.exists {
            return app.scrollViews.firstMatch
        }
        return app
    }

    @MainActor
    private func dismissKeyboardOnboardingIfNeeded(in app: XCUIApplication, refocus input: XCUIElement?) {
        let tutorialButtons = ["Continue", "Continuer", "Not Now", "Plus tard"]
        var dismissed = false
        for label in tutorialButtons {
            let btn = app.buttons[label].firstMatch
            if btn.waitForExistence(timeout: 0.45) && btn.isHittable {
                btn.tap()
                dismissed = true
            }
        }
        if dismissed, let input, input.exists {
            input.tap()
        }
    }

    @MainActor
    private func attachScreenshot(app: XCUIApplication, name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
