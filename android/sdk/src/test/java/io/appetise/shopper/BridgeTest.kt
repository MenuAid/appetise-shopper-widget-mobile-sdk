package io.appetise.shopper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class BridgeTest {
    @Test
    fun readsEveryPageMessage() {
        assertEquals(
            Bridge.PageMessage.Readiness(false, AppetiseNotReadyReason.NO_STORES),
            Bridge.read("""{"v":1,"type":"readiness","isReady":false,"notReadyReason":"no_stores"}"""),
        )
        assertEquals(Bridge.PageMessage.Closable(true), Bridge.read("""{"v":1,"type":"closable","closable":true}"""))
        assertEquals(Bridge.PageMessage.Closed, Bridge.read("""{"v":1,"type":"closed"}"""))
        assertEquals(
            Bridge.PageMessage.LinkHint("https://woolworths.co.nz/cart", "nz.woolworths.shop://cart"),
            Bridge.read("""{"v":1,"type":"link_hint","url":"https://woolworths.co.nz/cart","appUrl":"nz.woolworths.shop://cart"}"""),
        )
        assertEquals(
            Bridge.PageMessage.Event("embed_opened", mapOf("itemCount" to 3)),
            Bridge.read("""{"v":1,"type":"event","event":"embed_opened","payload":{"itemCount":3}}"""),
        )
    }

    @Test
    fun readsReadinessSheetColour() {
        assertEquals(
            Bridge.PageMessage.Readiness(true, null, 0xFF2A2A2C.toInt()),
            Bridge.read("""{"v":1,"type":"readiness","isReady":true,"sheetColour":"#2A2a2c"}"""),
        )
        assertEquals(
            Bridge.PageMessage.Readiness(true, null, null),
            Bridge.read("""{"v":1,"type":"readiness","isReady":true}"""),
        )
    }

    @Test
    fun ignoresMalformedSheetColourButKeepsReadiness() {
        listOf(
            """"#1c1c1"""",
            """"1c1c1e0"""",
            """"#1c1c1g"""",
            """"#ff1c1c1e"""",
            """"red"""",
            """1842206""",
            """{"background":"#1c1c1e"}""",
        ).forEach { colour ->
            assertEquals(
                colour,
                Bridge.PageMessage.Readiness(true, null, null),
                Bridge.read("""{"v":1,"type":"readiness","isReady":true,"sheetColour":$colour}"""),
            )
        }
    }

    @Test
    fun dropsOffProtocolMessages() {
        assertNull(Bridge.read("""{"v":2,"type":"closed"}"""))
        assertNull(Bridge.read("""{"v":1,"type":"eval","code":"x"}"""))
        assertNull(Bridge.read("""{"v":1,"type":"closable"}"""))
        assertNull(Bridge.read("""{"v":1,"type":"link_hint","url":"javascript:alert(1)","appUrl":"x://cart"}"""))
        assertNull(Bridge.read("not json"))
    }

    @Test
    fun encodesNativeMessages() {
        assertEquals("""{"v":1,"type":"close_requested","via":"back"}""", Bridge.closeRequested("back").toString())
        assertEquals("post-9", Bridge.open(emptyList(), "post-9").getString("externalRef"))
        assertFalse(Bridge.open(emptyList(), null).has("externalRef"))
        val recipe = Bridge.openRecipe(AppetiseRecipe.Text("2 eggs", externalRef = "r1"))
        assertEquals("r1", recipe.getJSONObject("recipe").getString("externalRef"))
    }

    @Test
    fun readsNestedEventPayloadsAsPlainValues() {
        assertEquals(
            Bridge.PageMessage.Event(
                "embed_basket_viewed",
                mapOf("store" to mapOf("id" to "s1"), "items" to listOf(mapOf("qty" to 2), "x"), "promo" to null),
            ),
            Bridge.read(
                """{"v":1,"type":"event","event":"embed_basket_viewed",""" +
                    """"payload":{"store":{"id":"s1"},"items":[{"qty":2},"x"],"promo":null}}""",
            ),
        )
    }

    @Test
    fun dropsQuantitiesJsonCannotHold() {
        for (quantity in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            val line = Bridge.open(listOf(AppetiseIngredient.Named("eggs", quantity, "each")), null)
                .getJSONArray("items").getJSONObject(0)
            assertFalse(line.has("quantity"))
            assertEquals("each", line.getString("unit"))
        }
        val line = Bridge.open(listOf(AppetiseIngredient.Named("eggs", 2.0)), null).getJSONArray("items").getJSONObject(0)
        assertEquals(2.0, line.getDouble("quantity"), 0.0)
    }
}
