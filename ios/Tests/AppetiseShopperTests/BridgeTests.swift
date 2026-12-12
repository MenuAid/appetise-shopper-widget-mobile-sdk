import UIKit
import XCTest
@testable import AppetiseShopper

final class BridgeTests: XCTestCase {
    func testDropsQuantitiesJSONCannotHold() throws {
        for quantity in [Double.nan, .infinity, -.infinity] {
            let line = AppetiseIngredient.named("eggs", quantity: quantity, unit: "each").json
            XCTAssertNil(line["quantity"])
            XCTAssertEqual(line["unit"] as? String, "each")
            XCTAssertNotNil(Bridge.script(for: Bridge.open([.named("eggs", quantity: quantity)], externalRef: nil)))
        }
        XCTAssertEqual(AppetiseIngredient.named("eggs", quantity: 2).json["quantity"] as? Double, 2)
    }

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
