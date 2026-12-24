package dev.foilcards

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class QueryTest {
    private val words = Words.parse(JSONObject(File("src/main/assets/words.json").readText()), JSONObject(File("src/main/assets/tags.json").readText()))
    private fun labels(text: String, cursor: Int = text.length) = suggest(text, cursor, words).map { it.label }
    private fun pick(text: String, label: String, cursor: Int = text.length) = suggest(text, cursor, words).first { it.label == label }

    @Test
    fun `typing color offers the conditions about color first`() {
        assertEquals(listOf("c:", "id:"), labels("color").take(2))
        assertEquals("c:", labels("c").first())
        assertEquals("c:", labels("t:elf col").first())
        assertTrue("id:" in labels("color-id"))
        assertEquals(10, labels("").size)
    }

    @Test
    fun `after the colon come values that fit`() {
        assertEquals("c:white", labels("c:").first())
        assertEquals("c:red", labels("c:r").first())
        assertTrue("id:dimir" in labels("id:blue"))
        assertEquals("color-identity:red", labels("color-identity:re").first())
        assertTrue("t:dragon" in labels("t:dra"))
        assertEquals("s:khm", labels("s:kaldheim").first())
        assertEquals("a:\"Rebecca Guay\"", labels("a:\"rebecca g").first())
        assertTrue("is:surgefoil" in labels("is:surge"))
        assertEquals(listOf("mv>=", "mv<=", "mv=0"), labels("mv=").take(3))
        assertFalse("mv>=" in labels("mv=3"))
        assertEquals(emptyList<String>(), labels("nonsense:x"))
    }

    @Test
    fun `art, card and border tags`() {
        assertEquals("art:dragon", labels("art:dra").first())
        assertEquals("otag:ramp", labels("otag:ram").first())
        assertTrue("otag:sweeper" in labels("otag:boardwipe"))
        assertEquals(listOf("border:black", "border:white", "border:silver", "border:borderless"), labels("border:"))
        assertEquals(listOf("art:", "a:"), labels("art").take(2))
        assertEquals(listOf("border:", "frame:"), labels("border").take(2))
        assertTrue("border:borderless" in labels("borderl"))
    }

    @Test
    fun `at most ten lines, and card names after the conditions`() {
        for (text in listOf("", "c", "c:", "t:", "art:", "dragon", "s:a", "jace", "mv=")) assertTrue(text, labels(text).size in 1..10)
        assertEquals("Lightning Bolt", labels("lightning bo").first())
        assertTrue("Mondrak, Glory Dominus" in labels("mondr"))
        assertTrue("Lim-Dûl's Vault" in labels("lim dul vau"))
        assertEquals("Jace, the Mind Sculptor", labels("jace mind scul").first())
        assertEquals("!\"Lightning Bolt\"", pick("c:red lightning bo", "Lightning Bolt").text)
        assertTrue(labels("dragon").first().startsWith("t:"))
    }

    @Test
    fun `values are found without their condition`() {
        assertTrue("is:surgefoil" in labels("surge"))
        assertTrue("c:red" in labels("red"))
        assertTrue("s:khm" in labels("kaldh"))
    }

    @Test
    fun `picking a line replaces only the word at the cursor`() {
        assertEquals("t:elf c:", pick("t:elf col", "c:").text)
        assertEquals("c:red ", pick("c:r", "c:red").text)
        val middle = pick("-(c:gr t:elf)", "c:green", cursor = 6)
        assertEquals("-(c:green t:elf)", middle.text)
        assertEquals("-(c:green ".length, middle.cursor)
        assertEquals("a:\"Rebecca Guay\" t:elf", pick("a:\"reb\" t:elf", "a:\"Rebecca Guay\"", cursor = 5).text)
        assertEquals("(c:red )", pick("(c:re)", "c:red", cursor = 5).text)
    }

    @Test
    fun `card names are the last plain words`() {
        assertEquals("lightning bo", nameAt("c:red lightning bo", 18))
        assertNull(nameAt("c:red", 5))
        assertNull(nameAt("c:red l", 7))
        assertTrue(isName("lightning bolt"))
        assertFalse(isName("bolt c:red"))
    }

    @Test
    fun `only foils are asked for, and sorting stays outside the brackets`() {
        assertEquals("(c:red or c:blue) (is:foil or is:etched) game:paper", foilQuery("c:red  or c:blue"))
        assertEquals("(t:dragon) (is:foil or is:etched) game:paper order:usd unique:prints", foilQuery("t:dragon order:usd unique:prints"))
        assertEquals("(o:\"draw order:x\" -identity:wu) (is:foil or is:etched) game:paper", foilQuery("o:\"draw order:x\" -color-identity:wu"))
        assertEquals("(is:foil or is:etched) game:paper order:usd", foilQuery("order:usd"))
    }

    /** Set FOILD_QUERIES to a file name to get every fixed suggestion as a query, for checking with Scryfall. */
    @Test
    fun `every condition can be written out`() {
        val none = Words(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        val all = FIELDS.flatMap { field -> field.values(none).map { foilQuery("${field.key}:${it.text}") } }
        assertTrue(all.size > 150)
        System.getenv("FOILD_QUERIES")?.let { File(it).writeText(all.joinToString("\n")) }
    }
}
