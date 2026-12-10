import UIKit
import XCTest
@testable import AppetiseShopper

final class BridgeTests: XCTestCase {
    func testReadsReadinessWithoutSheetColour() {
        XCTAssertEqual(
            Bridge.read(["v": 1, "type": "readiness", "isReady": false, "notReadyReason": "no_stores"]),
            .readiness(isReady: false, reason: .noStores, sheetColour: nil)
        )
    }

    func testReadsReadinessSheetColour() {
        XCTAssertEqual(
            Bridge.read(["v": 1, "type": "readiness", "isReady": true, "sheetColour": "#2A2a2c"]),
            .readiness(isReady: true, reason: nil, sheetColour: UIColor(rgb: 0x2A2A2C))
        )
    }

    func testIgnoresMalformedSheetColourButKeepsReadiness() {
        let colours: [Any] = [
            "#1c1c1",
            "1c1c1e0",
            "#1c1c1g",
            "#+c1c1e",
            "#ff1c1c1e",
            "red",
            0x1C1C1E,
            ["background": "#1c1c1e"],
        ]
        for colour in colours {
            XCTAssertEqual(
                Bridge.read(["v": 1, "type": "readiness", "isReady": true, "sheetColour": colour]),
                .readiness(isReady: true, reason: nil, sheetColour: nil),
                "\(colour)"
            )
        }
    }
}
