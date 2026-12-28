package dev.foilcards

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CardTest {
    private val frames = SpecialFrames(JSONObject(File("../../foild-core/assets/masks/frames.json").readText()))
    private val noFrames = SpecialFrames(JSONObject())

    private fun card(extra: String, images: String = """"image_uris":{"large":"https://x/a.jpg"},""") = parseCard(
        JSONObject("""{"name":"Test","set_name":"Set",$images$extra}""").apply {
            if (!has("collector_number")) put("collector_number", "1")
            if (!has("released_at")) put("released_at", "2024-01-01")
        },
        frames,
    )

    private fun mask(extra: String) = card(extra)!!.mask

    @Test fun `each ordinary frame has its own mask`() {
        val rest = """"border_color":"black","layout":"normal","type_line":"Instant""""
        assertEquals(Mask.CLASSIC_1993, mask(""""frame":"1993",$rest"""))
        assertEquals(Mask.CLASSIC_1997, mask(""""frame":"1997",$rest"""))
        assertEquals(Mask.MODERN_2003, mask(""""frame":"2003",$rest"""))
        assertEquals(Mask.FUTURE, mask(""""frame":"future",$rest"""))
        assertEquals(Mask.FUTURE_TEXTLESS, mask(""""frame":"future","full_art":true,"textless":true,$rest"""))
        assertEquals(Mask.M15, mask(""""frame":"2015",$rest"""))
        assertEquals("extended", mask(""""frame_effects":["legendary","extendedart"],"frame":"2015",$rest"""))
    }

    @Test fun `the shader knows every foil by the same number`() {
        val shader = File("../../foild-core/assets/shaders/foil.frag").readText().substringAfter("// The Foil enum in Card.kt.").substringBefore("\n\n")
        val numbers = Regex("\\b([A-Z_]+) = (\\d+)[,;]").findAll(shader).associate { it.groupValues[1] to it.groupValues[2].toInt() }
        assertEquals(Foil.entries.associate { it.name to it.shaderId }, numbers)
    }

    @Test fun `special layouts`() {
        val m15 = """"frame":"2015","border_color":"black""""
        assertEquals("sagas", mask("""$m15,"layout":"saga","type_line":"Enchantment — Saga""""))
        assertEquals("planeswalkers", mask("""$m15,"layout":"normal","type_line":"Legendary Planeswalker — Jace""""))
        assertEquals("split_2015", mask("""$m15,"layout":"split","type_line":"Instant // Instant""""))
        assertEquals("full_art_land", mask("""$m15,"layout":"normal","type_line":"Basic Land","full_art":true"""))
        assertEquals(Mask.FULL_ART, mask("""$m15,"layout":"normal","textless":true"""))
        assertEquals("battle", mask("""$m15,"layout":"transform","type_line":"Battle — Siege""""))
        assertEquals("room", mask("""$m15,"layout":"split","type_line":"Enchantment — Room""""))
        assertEquals("aftermath", mask("""$m15,"layout":"split","type_line":"Sorcery","keywords":["Aftermath"]"""))
        assertEquals("class", mask("""$m15,"layout":"class","type_line":"Enchantment — Class""""))
        assertEquals("flip_2003", mask(""""frame":"2003","border_color":"black","layout":"flip","type_line":"Creature""""))
        assertEquals("token", mask("""$m15,"layout":"token","type_line":"Token Creature — Elf""""))
        assertEquals("emblem", mask("""$m15,"layout":"emblem","type_line":"Emblem — Elspeth""""))
    }

    @Test fun `serialized cards have a number plate over their foil`() {
        val rest = """"frame":"2015","border_color":"black","full_art":true,"textless":true,"layout":"prepare","power":"2","security_stamp":"oval","finishes":["foil"]"""
        val headliner = card(""""set":"fra","collector_number":"402","promo_types":["serialized","doublerainbow"],$rest""")!!
        assertEquals(Mask.TEXTLESS_ARCHED, headliner.mask)
        assertEquals(SerialPlate(48, 786, 155, 47), headliner.serialPlate)
        assertEquals(Foil.DOUBLE_RAINBOW, headliner.treatments.single().foil)
        assertTrue(headliner.powerBox != null && headliner.stamp == null)
        assertNull(card(""""set":"fra","collector_number":"402",$rest""")!!.serialPlate)
    }

    @Test fun `old frames have the shooting star only in foil`() {
        fun old(set: String, released: String, finishes: String) =
            card(""""set":"$set","collector_number":"1","released_at":"$released","frame":"1997","border_color":"black","layout":"normal","finishes":[$finishes]""")!!
        val both = old("uds", "1999-06-07", """"nonfoil","foil"""")
        assertEquals(FoilStar.LARGE, both.missingStar(Foil.TRADITIONAL, clean = false))
        assertNull(both.missingStar(Foil.NONE, clean = false))
        val foilOnly = old("brr", "2022-11-18", """"foil"""")
        assertEquals(FoilStar.SMALL, foilOnly.foilStar)
        // Its own scan shows the star already.
        assertNull(foilOnly.missingStar(Foil.TRADITIONAL, clean = false))
        assertNull(old("ice", "1995-06-03", """"nonfoil"""").foilStar)
    }

    @Test fun `showcase cards use the frame of their set`() {
        fun showcase(set: String, border: String) = mask(
            """"collector_number":"300","set":"$set","frame":"2015","border_color":"$border","layout":"normal",""" +
                """"frame_effects":["showcase"]""",
        )
        assertEquals("viking", showcase("khm", "black"))
        assertEquals("breaking_news", showcase("otp", "borderless"))
        assertEquals(Mask.JAPAN_SHOWCASE, mask(""""set":"fra","frame":"2015","border_color":"white","full_art":true,"promo_types":["japanshowcase","fracturefoil"],"layout":"normal","frame_effects":["showcase"]"""))
        // Unknown showcase cards, and known ones with the usual layout, count as ordinary frames.
        assertEquals(Mask.M15, showcase("xyz", "black"))
        assertEquals("borderless_text", showcase("mul", "borderless"))
    }

    @Test fun `every mask that can be picked exists`() {
        val shared = File("../../foild-core/assets/masks")
        val names = Regex("\"([a-z_]+)\"(?=[,}])").findAll(File(shared, "frames.json").readText()).map { it.groupValues[1] }
        val archive = listOf("xs", "s", "m", "l").map { Mask.ARCHIVE_JA + it }
        val picked = names.toSet() - "plain" + Mask.ORDINARY + archive + FAMILIES.values.flatMap { it.masks + listOfNotNull(it.otherwise) }
        for (name in picked - FAMILIES.keys) {
            assertTrue(name, File(shared, "$name.webp").exists())
        }
    }

    @Test fun `the picture shows which mask of a family fits`() {
        fun fit(family: String, top: Int?) = fitMask(
            family, IntArray(672 * 936) { if (top != null && it / 672 in top until top + 54) 0xFFC8C8C8.toInt() else 0xFF3C3C3C.toInt() }, 672, 936,
        )
        assertEquals("token_textless", fit("token", 763))
        assertEquals("token_short", fit("token", 631))
        assertEquals(Mask.FULL_ART, fit("token", null))
        assertEquals("planeswalker_tall", fit("planeswalkers", 463))
        assertEquals(Mask.M15, fit(Mask.M15, null))
    }

    @Test fun `the date and set tell which foil a card has`() {
        fun foil(extra: String) = card(""""finishes":["foil"],"frame":"2003","layout":"normal",$extra""")!!
        fun released(date: String, promo: String = "") = foil(""""released_at":"$date","promo_types":[$promo]""")
        assertEquals(Foil.SURGE, released("2008-02-01", "\"release\"").treatments[0].foil)
        assertEquals(Foil.TRADITIONAL, released("2009-02-06", "\"release\"").treatments[0].foil)
        assertEquals(Foil.SILVER, foil(""""set":"sld","collector_number":"365"""").treatments[0].foil)
        assertTrue(released("2007-05-04").darkFoil && !released("2008-10-03").darkFoil)
        assertFalse(released("2003-01-01").oldFoil)
        assertTrue(card(""""released_at":"2001-04-11","frame":"1997","layout":"normal"""")!!.oldFoil)
    }

    @Test fun `the menu names the frame when the foil is an ordinary one`() {
        fun look(mask: String, foil: Foil) =
            lookOf(Card("", "Test", "", "", "", mask, false, listOf(Treatment(foil.name, foil))))
        assertEquals("TRADITIONAL, viking border", look("viking", Foil.TRADITIONAL))
        assertEquals("TRADITIONAL", look(Mask.M15, Foil.TRADITIONAL))
        assertEquals("SURGE", look("viking", Foil.SURGE))
    }

    @Test fun `borderless cards`() {
        val base = """"frame":"2015","border_color":"borderless","layout":"normal","type_line":"Instant""""
        assertEquals("borderless_text", mask(base))
        assertEquals("planeswalkers_borderless", mask(base.replace("Instant", "Legendary Planeswalker — Jace")))
        assertEquals("full_bleed_text", mask("""$base,"full_art":true"""))
    }

    @Test fun `only treatments the printing comes in are offered`() {
        fun foils(extra: String) = card(extra)!!.treatments.map { it.foil }
        assertEquals(listOf(Foil.TRADITIONAL, Foil.NONE), foils(""""finishes":["nonfoil","foil"]"""))
        assertEquals(listOf(Foil.TRADITIONAL), foils(""""finishes":["foil"],"promo_types":["prerelease"]"""))
        assertEquals(listOf(Foil.SURGE), foils(""""finishes":["foil"],"promo_types":["universesbeyond","surgefoil"]"""))
        assertEquals(listOf(Foil.GALAXY), foils(""""finishes":["foil"],"promo_types":["galaxyfoil"]"""))
        assertEquals(listOf(Foil.ETCHED), foils(""""finishes":["etched"]"""))
    }

    @Test fun `embossed and invisible ink cards know their varnish`() {
        fun parsed(set: String, number: String, promo: String) = parseCard(JSONObject("""{"name":"T","set_name":"S","set":"$set","collector_number":"$number",
            "illustration_id":"a","finishes":["foil"],"promo_types":["$promo"],"border_color":"black","frame":"2015","image_uris":{"large":"x"}}"""), noFrames)!!
        assertEquals("ink/mkm_378", parsed("mkm", "378", "invisibleink").varnish)
        val promo = parsed("pafr", "197a", "embossed")
        assertEquals("embossed_pafr" to "afr", promo.varnish to promo.plainTwin!!.set)
        assertEquals(listOf(Foil.AMPERSAND, Foil.EMBOSSED), listOf(promo, parsed("rex", "43", "embossed")).map { it.treatments.single().foil })
        assertNull(parsed("spg", "102", "firstplacefoil").plainTwin)
    }

    @Test fun `looks match when only showcase cards differ in inverted`() {
        fun look(vararg effects: String) = Look("a", "black", "2015", effects.toSet())
        assertTrue(look("showcase", "legendary").matches(look("legendary")))
        assertTrue(look("showcase", "legendary").matches(look("showcase", "legendary", "inverted")))
        assertTrue(!look("inverted").matches(look()) && !look("extendedart").matches(look()))
    }

    @Test fun `both sides of a textured card use the pictures of the normal printing`() {
        fun printing(id: String, promo: String, finish: String) = JSONObject("""{"id":"$id","name":"T","set_name":"S","set":"s","collector_number":"1",
            "security_stamp":"oval","border_color":"borderless","frame":"2015","finishes":["$finish"],"promo_types":["$promo"],"card_faces":[
            {"illustration_id":"a","image_uris":{"large":"$id-front"}},{"illustration_id":"b","image_uris":{"large":"$id-back"}}]}""")
        val textured = printing("textured", "textured", "foil")
        val front = parseCard(textured, noFrames)!!
        val found = listOf(textured, printing("plain", "", "nonfoil")).map(::AndroidJson)
        assertEquals("plain-front" to "plain-back", plainPicture(found, front.plainTwin!!) to plainPicture(found, front.back!!.plainTwin!!))
        assertEquals(Stamp.OVAL to null, front.stamp to front.back!!.stamp)
    }

    @Test fun `symbols behind the text are known on ordinary frames only`() {
        fun symbol(frame: String, extra: String) = parseCard(JSONObject("""{"name":"T","set_name":"S","set":"s","collector_number":"1",
            "layout":"normal","type_line":"Instant","watermark":"boros","border_color":"black","frame":"$frame","image_uris":{"large":"x"}$extra}"""), noFrames)!!.watermark
        assertEquals("boros_2015", symbol("2015", ""))
        assertEquals("boros_2003", symbol("2003", ""))
        assertNull(symbol("2015", ""","full_art":true"""))
    }

    @Test fun `rare foils keep their own name`() {
        // Every foil known today can be drawn, so an unknown one is shown as an ordinary foil.
        assertEquals(Treatment("Cosmic foil", Foil.COSMIC), card(""""finishes":["foil"],"promo_types":["cosmicfoil"]""")!!.treatments.single())
    }

    @Test fun `gold, vault and metal cards are recognised`() {
        fun card(set: String, number: String, finish: String, promo: String) = parseCard(JSONObject("""{"name":"T","set_name":"S","set":"$set",
            "collector_number":"$number","illustration_id":"a","border_color":"black","frame":"2015","finishes":["$finish"],
            "promo_types":["$promo"],"image_uris":{"large":"$number.jpg"}}"""), noFrames)!!
        assertEquals(Foil.GOLD, card("sld", "366", "etched", "").treatments.single().foil)
        assertEquals(Foil.ETCHED, card("sld", "329", "etched", "").treatments.single().foil)
        assertEquals(Foil.VAULT, card("v14", "1", "foil", "").treatments.single().foil)
        assertEquals(Foil.TRADITIONAL, card("v21", "1", "foil", "").treatments.single().foil)
        assertEquals("facet/fra_457", card("fra", "457", "foil", "facetfoil").varnish)
        assertEquals("gold_hob_249", card("hob", "249", "foil", "gleaminggold").varnish)
        // Metal cards are shown with the picture of the ordinary card, in the menu too.
        val metal = card("purl", "324", "foil", "metal")
        assertEquals("https://api.scryfall.com/cards/mh3/324?format=image&version=large", metal.imageUrl)
        assertTrue(metal.previewUrl.startsWith("https://api.scryfall.com/cards/mh3/324?"))
    }

    @Test fun `foils with symbols use the picture of a printing without them`() {
        fun json(number: String, art: String, border: String, finish: String) =
            """{"name":"Etali","set_name":"Foundations","set":"fdn","collector_number":"$number","illustration_id":"$art",
                "border_color":"$border","frame":"2015","finishes":["$finish"],"image_uris":{"large":"$number.jpg"}"""
        val foil = parseCard(JSONObject(json("391", "a", "borderless", "foil") + ""","promo_types":["manafoil"]}"""), noFrames)!!
        fun list(text: String) = AndroidJson(JSONObject("""{"data":$text}""")).children("data")
        val others = list("[" + listOf(json("1", "b", "borderless", "nonfoil"), json("2", "a", "black", "nonfoil"),
            json("329", "a", "borderless", "nonfoil")).joinToString { "$it}" } + "]")
        assertEquals("329.jpg", plainPicture(others, foil.plainTwin!!))
        val patterned = list("[" + json("391", "a", "borderless", "foil") + ""","promo_types":["manafoil"]}]""")
        assertNull(plainPicture(patterned, foil.plainTwin!!))
        val step = parseCard(JSONObject(json("424", "a", "borderless", "foil") + ""","promo_types":["stepandcompleat"],"frame_effects":["showcase"]}"""), noFrames)!!
        assertEquals("329.jpg", plainPicture(others, step.plainTwin!!))
        val surge = parseCard(JSONObject(json("6", "a", "borderless", "foil") + ""","promo_types":["surgefoil"]}"""), noFrames)!!
        assertEquals("329.jpg", plainPicture(others, surge.plainTwin!!))
        // White borders on new cards are foil, and black on the clean printing.
        val fracture = parseCard(JSONObject(json("439", "a", "white", "foil") + ""","promo_types":["fracturefoil"]}"""), noFrames)!!
        assertEquals("2.jpg", plainPicture(others, fracture.plainTwin!!))
        assertTrue(fracture.plainTwin!!.silverBorder && !surge.plainTwin!!.silverBorder)
        val both = parseCard(JSONObject(json("7", "a", "black", "foil") + ""","promo_types":["ripplefoil"]}""").put("finishes", JSONArray(listOf("nonfoil", "foil"))), noFrames)!!
        assertNull(both.plainTwin)
        val usual = parseCard(JSONObject(json("5", "a", "borderless", "foil") + "}"), noFrames)!!
        assertEquals(null, usual.plainTwin)
    }

    @Test fun `stickers have a card under them and double-faced cards a back`() {
        val cards = Scryfall.cards(File("src/main/assets/examples.json").readText(), EXAMPLES, frames)
        val sticker = cards.single { it.under != null }
        assertEquals("Plains", sticker.name)
        assertEquals("gold_sld_670" to "gold_sld_669", sticker.varnish to sticker.under!!.varnish)
        assertTrue("sld/669" in sticker.under!!.imageUrl && sticker.id != sticker.under!!.id)
        val valki = cards.single { it.back != null }
        assertEquals(Mask.VIKING to Mask.VIKING_PLANESWALKER, valki.mask to valki.back!!.mask)
        assertTrue(valki.back!!.back == null && valki.back!!.imageUrl != valki.imageUrl)
    }

    @Test fun `the list that comes with the app has every test card`() {
        val cards = Scryfall.cards(File("src/main/assets/examples.json").readText(), EXAMPLES, frames)
        assertEquals(EXAMPLES.size, cards.size)
        assertTrue(cards.all { it.treatments.isNotEmpty() && it.imageUrl.startsWith("https://") && it.previewUrl.startsWith("https://") })
    }

    @Test fun `Mystical Archive`() {
        val all = """"finishes":["nonfoil","foil","etched"],"border_color":"borderless""""
        val english = card(""""set":"sta","lang":"en",$all""")!!
        assertEquals(Mask.ARCHIVE_EN, english.mask)
        assertEquals(listOf(Foil.METALLIC_INK, Foil.TRADITIONAL, Foil.NONE), english.treatments.map { it.foil })
        // Cards 1 to 63 have the English frame even in Japanese. The rest have a title box that fits the name.
        fun japanese(number: Int, name: String) =
            card(""""collector_number":"$number","set":"sta","lang":"ja","printed_name":"$name",$all""")!!.mask
        assertEquals(Mask.ARCHIVE_EN, japanese(42, "稲妻"))
        assertEquals("archive_ja_xs", japanese(105, "稲妻"))
        assertEquals("archive_ja_s", japanese(70, "神の怒り"))
        assertEquals("archive_ja_l", japanese(70, "ウルザの激怒と怒"))
        val art = card(""""collector_number":"105","set":"sta","lang":"ja","printed_name":"稲妻",$all""")!!
        assertEquals(Foil.METALLIC_LINES, art.treatments.first().foil)
        // Every card of the set has a picture of its own metallic ink.
        assertEquals("archive/sta_105", art.varnish)
        for (n in 1..126) assertTrue(File("../../foild-core/assets/patterns/archive/sta_$n.webp").exists())
        val scroll = card(""""set":"soa","lang":"ja","finishes":["foil"],"promo_types":["silverscroll"]""")!!
        assertEquals(listOf(Foil.SILVER), scroll.treatments.map { it.foil })
    }

    @Test fun `creatures have a plate for power and toughness`() {
        val base = """"power":"2","toughness":"2","border_color":"black","type_line":"Creature""""
        val modern = card(""""frame":"2015","layout":"normal",$base""")!!.powerBox!!
        val older = card(""""frame":"2003","layout":"normal",$base""")!!.powerBox!!
        assertTrue(older.right < modern.left + 100)
        assertNull(card(""""frame":"1997","layout":"normal",$base""")!!.powerBox)
        assertNull(card(""""frame":"2015","layout":"flip",$base""")!!.powerBox)
        assertNull(card(""""frame":"2015","layout":"normal","border_color":"black","type_line":"Instant"""")!!.powerBox)
    }

    @Test fun `rare cards have a stamp whose shape depends on the printing`() {
        val base = """"layout":"normal","type_line":"Instant","border_color":"black""""
        assertEquals(Stamp.OVAL, card(""""frame":"2015","security_stamp":"oval",$base""")!!.stamp)
        assertEquals(Stamp.TRIANGLE, card(""""frame":"2015","security_stamp":"triangle",$base""")!!.stamp)
        assertNull(card(""""frame":"2015",$base""")!!.stamp)
    }

    @Test fun `scans say which card they belong to`() {
        val id = "0123abcd-0123-0123-0123-0123456789ab"
        assertEquals(ScanName(id, false), parseScanName("${id}_intensity.png"))
        assertEquals(ScanName(id, true), parseScanName("$id-back_intensity (1).png"))
        assertNull(parseScanName("../holiday.png"))
    }

    @Test fun `double faced cards have an icon, and a strip when both sides can be cast`() {
        fun marks(layout: String, frame: String = "2015") = card(""""layout":"$layout","frame":"$frame"""")!!.faceMarks
        assertEquals(FaceMarks(strip = true), marks("modal_dfc"))
        assertEquals(FaceMarks(arrow = true), marks("transform"))
        assertEquals(null, marks("normal"))
        assertEquals(null, marks("transform", "2003"))
    }

    @Test fun `Kaldheim planeswalkers have a taller text box`() {
        val card = card(
            """"collector_number":"308","set":"khm","frame":"2015","border_color":"black","layout":"modal_dfc",""" +
                """"frame_effects":["showcase"],"type_line":"Legendary Planeswalker — Tibalt"""",
        )!!
        assertEquals(Mask.VIKING_PLANESWALKER, card.mask)
        assertTrue(File("../../foild-core/assets/masks/${card.mask}.webp").exists())
    }

    @Test fun `woodland cards have rainbow spots`() {
        val base = """"finishes":["foil"],"frame":"2015","layout":"normal","frame_effects":["showcase"],"border_color":"borderless""""
        val card = card(""""set":"blb",$base""")!!
        assertEquals(Foil.SPOTS, card.treatments.single().foil)
        assertEquals("Foil, woodland border", lookOf(card))
        assertEquals(Foil.TRADITIONAL, card(""""set":"otp",$base""")!!.treatments.single().foil)
    }

    @Test fun `double faced card uses its front`() {
        val faces = """"card_faces":[{"type_line":"Creature","image_uris":{"large":"https://x/f.jpg"}},{}],"""
        val card = card(""""layout":"transform","frame":"2015","border_color":"black"""", faces)!!
        assertEquals("https://x/f.jpg", card.imageUrl)
        assertEquals(Mask.M15, card.mask)
        assertNull(card(""""frame":"2015"""", images = ""))
    }
}
