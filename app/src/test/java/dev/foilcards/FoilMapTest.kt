package dev.foilcards

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FoilMapTest {
    private val black = 0xFF000000.toInt()
    private val art = 0xFFFF0000.toInt()
    private val frame = 0xFF00FF00.toInt()
    private val panel = 0xFF0000FF.toInt()
    private val card = Card("", "", "", "", "", Mask.M15, false, emptyList())

    /** Left half of the picture is [left], right half is [right]; returns red and green from the middle of each. */
    private fun map(left: Int, right: Int, region: Int, foil: Foil, old: Boolean = false, mask: String = Mask.M15, pattern: Int? = null): List<Pair<Int, Int>> {
        val w = 60
        val h = 60
        val image = IntArray(w * h) { if (it % w < w / 2) left else right }
        val card = Card("", "", "", "", "", mask, old, emptyList())
        val result = foilMap(image, IntArray(w * h) { region }, w, h, card, foil, pattern = pattern?.let { p -> IntArray(w * h) { p } })
        return listOf(15, 45).map { x -> result[30 * w + x].let { (it shr 16 and 255) to (it shr 8 and 255) } }
    }

    @Test fun `light artwork shows much more foil than dark artwork`() {
        val (dark, light) = map(0xFF202020.toInt(), 0xFFE0E0E0.toInt(), art, Foil.TRADITIONAL)
        assertTrue("$dark $light", light.first > 200 && dark.first in 0..60)
    }

    @Test fun `vivid colour shows more foil than grey of the same lightness`() {
        val (grey, orange) = map(0xFF8F8F8F.toInt(), 0xFFFF7010.toInt(), art, Foil.TRADITIONAL)
        assertTrue("$grey $orange", orange.first > grey.first + 80)
    }

    @Test fun `red artwork is calmer than equally vivid artwork in other colours`() {
        val (red, yellow) = map(0xFFD02020.toInt(), 0xFFB0A020.toInt(), art, Foil.TRADITIONAL)
        assertTrue("$red $yellow", red.first < yellow.first)
    }

    @Test fun `oil slick covers the line art but not the black ink`() {
        val (ink, line) = map(0xFF0A0A0A.toInt(), 0xFF808080.toInt(), art, Foil.OIL_SLICK)
        assertTrue("$ink $line", ink.first == 0 && line.first > 200)
    }

    @Test fun `the power and toughness plate replaces the border and text box under it`() {
        val regions = IntArray(672 * 936) { if (it / 672 < 860) panel else black }
        addPowerBox(regions, 672, 936, PowerBox(523, 832, 634, 887))
        fun at(x: Int, y: Int) = regions[y * 672 + x]
        assertEquals(frame, at(580, 834))
        assertEquals(0xFF009966.toInt(), at(580, 875))
        assertEquals(panel, at(500, 850))
        assertEquals(black, at(500, 875))
    }

    @Test fun `the frame and the text box shine less than the artwork`() {
        val paper = 0xFFE8E0D0.toInt()
        val amounts = listOf(art, frame, panel).map { map(0xFF404040.toInt(), paper, it, Foil.TRADITIONAL)[1].first }
        assertTrue("$amounts", amounts[0] > 2 * amounts[1] && amounts[1] > amounts[2] && amounts[2] > 0)
    }

    @Test fun `the stamp is foil even though the border around it is not`() {
        val regions = IntArray(672 * 936) { black }
        addStamp(regions, 672, 936, Stamp.OVAL)
        assertEquals(0xFFFFFFFF.toInt(), regions[870 * 672 + 336])
        assertEquals(black, regions[900 * 672 + 336])
        val silver = IntArray(672 * 936) { 0xFFB0B0B0.toInt() }
        val result = foilMap(silver, regions, 672, 936, card, Foil.TRADITIONAL)
        assertTrue(result[870 * 672 + 336].let { it shr 16 and 255 } > 200)
    }

    @Test fun `the frame bends around the stamp only when asked`() {
        fun above(bend: Boolean) = IntArray(672 * 936) { black }.also { addStamp(it, 672, 936, Stamp.OVAL, bend) }[848 * 672 + 336]
        assertEquals(frame, above(true))
        assertEquals(black, above(false))
    }

    @Test fun `metallic ink is only where the card's own picture has it`() {
        val paper = 0xFFE8E0D0.toInt()
        assertEquals(255, map(paper, paper, black, Foil.METALLIC_INK, pattern = 0xFFFFFFFF.toInt())[0].second)
        assertEquals(0, map(paper, paper, frame, Foil.METALLIC_INK, pattern = black)[0].second)
        assertEquals(0, map(paper, paper, frame, Foil.METALLIC_INK)[0].second)
    }

    @Test fun `metallic lines leave out the paper next to them`() {
        val paper = 0xFFE8E0D0.toInt()
        val gold = 0xFFFFFFFF.toInt()
        assertEquals(0, map(paper, paper, frame, Foil.METALLIC_LINES, pattern = gold)[0].second)
        assertTrue(map(0xFF80402A.toInt(), paper, frame, Foil.METALLIC_LINES, pattern = gold)[0].second > 200)
    }

    @Test fun `black ink lets no foil through`() {
        // Dazzle dots twinkle through black, metal cards have no ink, and textured foil has its ribs in the whole card.
        val others = setOf(Foil.GILDED, Foil.METALLIC_INK, Foil.METALLIC_LINES, Foil.DAZZLE, Foil.METAL_CARD, Foil.TEXTURED)
        for (foil in Foil.entries - others) for (region in listOf(art, frame, panel, black)) {
            assertEquals("$foil", 0 to 0, map(black, black, region, foil)[0])
        }
    }

    @Test fun `galaxy foil shines through the boxes but not at the edge`() {
        val paper = 0xFFE8E0D0.toInt()
        assertEquals(0, map(paper, paper, black, Foil.GALAXY)[0].first)
        for (region in listOf(frame, panel)) assertTrue(map(paper, paper, region, Foil.GALAXY)[0].first > 60)
        assertTrue(map(black, paper, art, Foil.GALAXY)[1].first > 200)
    }

    @Test fun `breaking news cards reflect mildly and only in the coloured part of the art`() {
        val paper = 0xFFD0D0D0.toInt()
        val yellow = 0xFFD8D070.toInt()
        val (grey, colour) = map(paper, yellow, art, Foil.TRADITIONAL, mask = Mask.BREAKING_NEWS)
        assertTrue("$grey $colour", grey.first == 0 && colour.first in 60..130)
        assertEquals(0, map(yellow, yellow, frame, Foil.TRADITIONAL, mask = Mask.BREAKING_NEWS)[0].first)
    }

    @Test fun `confetti also covers dark text boxes, but not black text`() {
        val (text, box) = map(black, 0xFF28304A.toInt(), panel, Foil.CONFETTI)
        assertTrue("$text $box", text.first == 0 && box.first > 60)
    }

    @Test fun `gilded cards are all gold where the mask says so and have no other foil`() {
        val dark = 0xFF1A1710.toInt()
        assertEquals(0 to 255, map(dark, dark, frame, Foil.GILDED)[0])
        assertEquals(0 to 0, map(0xFFE0E0E0.toInt(), 0xFFE0E0E0.toInt(), black, Foil.GILDED)[0])
    }

    @Test fun `gilding has a crown, a plate and a bend only on cards with them`() {
        val layers = IntArray(672 * 936) { i ->
            val y = i / 672
            // Ordinary frame, crown, and plate, each as one line across the card, and the line under the text box.
            0xFF000000.toInt() or (if (y == 100 || y == 866) 0xFF0000 else 0) or (if (y == 50 || y == 866) 0xFF00 else 0) or (if (y == 840) 0xFF else 0)
        }
        fun gold(card: Card, x: Int, y: Int) = gildedRegions(layers, 672, 936, card)[y * 672 + x] == frame
        val plain = Card("", "", "", "", "", "art_deco", false, emptyList())
        assertTrue(gold(plain, 300, 100) && !gold(plain, 300, 50) && !gold(plain, 580, 840) && gold(plain, 336, 866) && gold(plain, 580, 866))
        val legend = plain.copy(legendary = true, powerBox = powerBox("art_deco", "2015"), stamp = Stamp.OVAL)
        assertTrue(gold(legend, 300, 50) && !gold(legend, 300, 100) && gold(legend, 580, 840))
        // The line stops at the plate and goes around the stamp.
        assertTrue(!gold(legend, 580, 866) && gold(legend, 200, 866) && gold(legend, 336, 850) && !gold(legend, 336, 866))
    }

    @Test fun `the symbol behind the text shines and the text on it does not`() {
        val paper = 0xFFC8B090.toInt()
        val image = IntArray(3600) { if (it % 60 < 20) black else paper }
        val symbol = IntArray(3600) { if (it % 60 < 40) 0xFFFFFFFF.toInt() else black }
        val map = foilMap(image, IntArray(3600) { panel }, 60, 60, card, Foil.TRADITIONAL, watermark = symbol)
        val (text, mark, rest) = listOf(10, 30, 50).map { map[30 * 60 + it] shr 16 and 255 }
        assertTrue("$text $mark $rest", text == 0 && mark > 180 && rest in 1..60)
    }

    @Test fun `an embossed logo shines on dark boxes but not on black text`() {
        val logo = IntArray(300 * 60) { 0xFFFFFFFF.toInt() }
        // Pale paper with thin black letters on the left, a dark box on the right.
        val image = IntArray(300 * 60) { if (it % 300 >= 150 || it % 300 % 10 < 2) black else 0xFFE8E0D0.toInt() }
        val map = foilMap(image, IntArray(300 * 60) { panel }, 300, 60, card, Foil.EMBOSSED, watermark = logo)
        val (text, paper, box) = listOf(80, 85, 250).map { map[30 * 300 + it] shr 16 and 255 }
        assertTrue("$text $paper $box", text < 20 && paper > 130 && box > 180)
    }

    @Test fun `ribs of textured foil run along an edge in the art, through black too`() {
        val image = IntArray(3600) { if (it % 60 < 30) black else 0xFF909090.toInt() }
        val result = foilMap(image, IntArray(3600) { art }, 60, 60, card, Foil.TEXTURED)
        for (x in listOf(26, 34)) {
            val at = result[30 * 60 + x]
            // The edge is upright: twice its angle is 180 degrees, whose cosine is -1, here for ribs 0.7 deep.
            assertTrue("$x", (at shr 16 and 255) > 100 && (at shr 8 and 255) in 36..42 && (at and 255) in 120..136)
        }
    }

    @Test fun `gold cards reflect only where they are gold`() {
        val (gold, red) = map(0xFFD8B848.toInt(), 0xFFB02020.toInt(), 0xFFFF0000.toInt(), Foil.GOLD)
        assertTrue("$gold $red", gold.second > 200 && red.second == 0 && gold.first == 0 && red.first == 0)
    }

    @Test fun `a black border turns silver but not the art or the bottom strip`() {
        val red = 0xFFC02010.toInt()
        val image = IntArray(672 * 936) { i -> if (i % 672 in 26..645 && i / 672 in 26..860 || i / 672 in 300..310) red else black }
        paintBorderSilver(image, 672, 936, card)
        fun at(x: Int, y: Int) = image[y * 672 + x]
        assertEquals(listOf(0xFFD2D2D2.toInt(), 0xFFD2D2D2.toInt(), red, red, black), listOf(at(5, 500), at(300, 5), at(5, 305), at(300, 500), at(5, 900)))
    }

    @Test fun `the marks of double faced cards cover the panels under them`() {
        val regions = IntArray(672 * 936) { panel }
        addFaceMarks(regions, 672, 936, FaceMarks())
        assertEquals(0xFF009966.toInt(), regions[72 * 672 + 51])
        assertEquals(panel, regions[850 * 672 + 100])
        addFaceMarks(regions, 672, 936, FaceMarks(strip = true))
        assertEquals(0xFF009966.toInt(), regions[850 * 672 + 100])
    }

    @Test fun `a serial number is bare foil on black`() {
        val plate = SerialPlate(50, 450, 150, 44)
        val scan = IntArray(672 * 936) { if (it % 672 in 100..110) 0xFF604060.toInt() else black }
        val image = IntArray(672 * 936) { 0xFFE0E0E0.toInt() }
        paintSerialPlate(image, scan, 672, 936, plate)
        val map = foilMap(image, IntArray(672 * 936) { art }, 672, 936, card.copy(serialPlate = plate), Foil.TRADITIONAL)
        val (number, ink, rim) = listOf(105, 150, 51).map { map[472 * 672 + it] shr 16 and 255 }
        assertTrue("$number $ink $rim", number > 200 && ink == 0 && rim > 200)
    }

    @Test fun `old frames have foil on the frame and star only`() {
        val paper = IntArray(672 * 936) { 0xFFE0D8C8.toInt() }
        val regions = IntArray(672 * 936) { if (it / 672 < 300) art else if (it / 672 < 400) frame else panel }
        val star = card.copy(mask = Mask.CLASSIC_1997, foilStar = FoilStar.SMALL)
        paintFoilStar(paper, 672, 936, FoilStar.SMALL)
        val map = foilMap(paper, regions, 672, 936, star, Foil.TRADITIONAL)
        val open = listOf(100 * 672 + 300, 350 * 672 + 300, 600 * 672 + 300, 833 * 672 + 150).map { map[it] shr 16 and 255 }
        assertTrue("$open", open[0] == 0 && open[1] > 60 && open[2] == 0 && open[3] > 200)
    }

    @Test fun `mana symbols on future frames have no foil`() {
        val paper = IntArray(672 * 936) { 0xFFE0D8C8.toInt() }
        val future = card.copy(mask = Mask.FUTURE, manaSymbols = 2)
        val map = foilMap(paper, IntArray(672 * 936) { frame }, 672, 936, future, Foil.TRADITIONAL)
        val (second, third) = listOf(211 * 672 + 81, 279 * 672 + 74).map { map[it] shr 16 and 255 }
        assertTrue("$second $third", second == 0 && third > 60)
    }

    @Test fun `text and mana symbols of the Japan showcase have no foil`() {
        val paper = 0xFFE0E0E0.toInt()
        // Stripes as wide as those of letters with an outline.
        val image = IntArray(672 * 936) { if (it / 672 > 500 && it % 672 % 12 < 7) black else paper }
        val showcase = card.copy(mask = Mask.JAPAN_SHOWCASE, manaSymbols = 1)
        val map = foilMap(image, IntArray(672 * 936) { art }, 672, 936, showcase, Foil.FRACTURE)
        val (symbol, plain, letter) = listOf(70 * 672 + 606, 300 * 672 + 300, 700 * 672 + 309).map { map[it] shr 16 and 255 }
        assertTrue("$symbol $plain $letter", symbol == 0 && plain > 150 && letter < 40)
    }

    @Test fun `old foils have no foil behind the rules text`() {
        val paper = 0xFFE8E0D0.toInt()
        assertEquals(0, map(paper, paper, panel, Foil.TRADITIONAL, old = true)[0].first)
        assertTrue(map(paper, paper, panel, Foil.TRADITIONAL)[0].first > 30)
    }

    @Test fun `gilding covers gold lines but not parchment`() {
        val (gold, parchment) = map(0xFFF8CC3A.toInt(), 0xFFF7E3B0.toInt(), frame, Foil.RAISED)
        assertTrue("$gold", gold.second > 200)
        assertEquals(0, parchment.second)
    }
}
