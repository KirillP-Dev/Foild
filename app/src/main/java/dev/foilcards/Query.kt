package dev.foilcards

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.time.Year

/** One line of the search help. Picking it changes the query to [text], with the cursor at its end or at [cursor]. */
data class Suggestion(
    val label: String,
    val note: String,
    val text: String,
    val cursor: Int = text.length,
    val search: Boolean = false,
)

/** The words of Scryfall's lists. The first ones change with every new set, and the tags come with the app. */
class Words(
    types: List<String>, artists: List<String>, keywords: List<String>, watermarks: List<String>, sets: List<Pair<String, String>>,
    names: List<String>, artTags: List<Pair<String, String>>, cardTags: List<Pair<String, String>>,
) {
    val types = types.map { Value(it.lowercase()) }
    val artists = artists.map { Value(it) }
    val keywords = keywords.map { Value(it.lowercase()) }
    val watermarks = watermarks.map { Value(it) }
    val sets = sets.map { (code, name) -> Value(code, name) }
    val names = Names(names)
    /** What Scryfall's users have marked in the artworks and in the rules of the cards. Most used ones first. */
    val artTags = artTags.mapIndexed { place, (tag, also) -> Value(tag, also, weight = place) }
    val cardTags = cardTags.mapIndexed { place, (tag, also) -> Value(tag, also, weight = place) }

    companion object {
        /** [lists] are the lists the app keeps up to date, and [tags] those that only change with the app. */
        fun parse(lists: JSONObject, tags: JSONObject): Words {
            fun JSONObject.list(name: String) = getJSONArray(name).strings()
            fun JSONObject.pairs(name: String) = getJSONArray(name).map { getJSONArray(it) }.map { it.getString(0) to it.optString(1) }
            return Words(
                lists.list("types"), lists.list("artists"), lists.list("keywords"), lists.list("watermarks"),
                lists.pairs("sets"), lists.list("names"), tags.pairs("art"), tags.pairs("card"),
            )
        }

        /** What [parse] reads as lists, from Scryfall's own answers. */
        fun json(types: List<String>, artists: List<String>, keywords: List<String>, watermarks: List<String>, sets: List<JSONObject>, names: List<String>) =
            JSONObject()
                .put("types", JSONArray(types)).put("artists", JSONArray(artists))
                .put("keywords", JSONArray(keywords)).put("watermarks", JSONArray(watermarks))
                .put("sets", JSONArray(sets.filter { !it.optBoolean("digital") }.map {
                    JSONArray(listOf(it.getString("code"), "${it.getString("name")} (${it.optString("released_at").take(4)})"))
                }))
                // "A-" are the changed cards of the digital game.
                .put("names", JSONArray(names.filter { !it.startsWith("A-") }))
    }
}

/** The names of all cards. Capitals, accents and punctuation don't matter when looking for one. */
class Names(private val names: List<String>) {
    /** Starts with a space, so that a space in front of a word finds only the beginnings of words. */
    private val plain = names.map(::plain)

    /** Names that start with [typed], then names with all its words in any place. */
    fun find(typed: String, most: Int): List<String> {
        val start = plain(typed)
        if (start.length < 3) return emptyList()
        val words = start.trim().split(' ').map { " $it" }
        return plain.indices.filter { place -> words.all { it in plain[place] } }
            .sortedWith(compareBy({ if (plain[it].startsWith(start)) 0 else if (start in plain[it]) 1 else 2 }, { plain[it].length }))
            .take(most).map { names[it] }
    }

    private fun plain(text: String): String {
        val letters = if (text.all { it.code < 128 }) text else Normalizer.normalize(text, Normalizer.Form.NFD).replace("Æ", "Ae")
        val result = StringBuilder(" ")
        for (letter in letters) {
            if (letter.isLetterOrDigit()) result.append(letter.lowercaseChar())
            // "Jace's" is one word, and "Lim-Dul" two.
            else if ((letter == ' ' || letter == '-' || letter == '/') && result.last() != ' ') result.append(' ')
        }
        return result.trimEnd().toString().ifEmpty { " " }
    }
}

/** Something that can follow "c:" and the like. [note] explains it, and is searched too. */
class Value(
    val text: String,
    val note: String = "",
    /** Among values that fit equally well, the lightest comes first. */
    val weight: Int = text.length + note.length,
) {
    /** A space marks the beginning of each word. */
    private val plain = " $text $note".replace('-', ' ').lowercase()

    /** How well it fits what was [typed]: lower is better, and 5 is not at all. */
    fun rank(typed: String): Int {
        val wanted = typed.replace('-', ' ').lowercase()
        val place = plain.indexOf(wanted)
        return when {
            place < 0 -> 5
            text.equals(typed, true) -> 0
            place == 1 -> 1
            note.startsWith(typed, true) -> 2
            " $wanted" in plain -> 3
            else -> 4
        }
    }
}

class Field(
    val key: String,
    val name: String,
    /** Other words that should lead to it, and Scryfall's other names for it. */
    val also: List<String> = emptyList(),
    val number: Boolean = false,
    /** Its values are also offered when somebody types one without the key. */
    val open: Boolean = false,
    val values: (Words) -> List<Value> = { emptyList() },
)

/** Values that are always the same, whatever the word lists say. */
private fun values(vararg pairs: Pair<String, String>): (Words) -> List<Value> = pairs.map { (text, note) -> Value(text, note) }.let { list -> { list } }
private fun values(words: String) = values(*words.split(' ').map { it to "" }.toTypedArray())

private val COLORS = values(
    "white" to "", "blue" to "", "black" to "", "red" to "", "green" to "", "colorless" to "", "multicolor" to "",
    "azorius" to "White and blue", "dimir" to "Blue and black", "rakdos" to "Black and red", "gruul" to "Red and green",
    "selesnya" to "Green and white", "orzhov" to "White and black", "izzet" to "Blue and red", "golgari" to "Black and green",
    "boros" to "Red and white", "simic" to "Green and blue",
    "esper" to "White, blue and black", "grixis" to "Blue, black and red", "jund" to "Black, red and green",
    "naya" to "Red, green and white", "bant" to "Green, white and blue", "abzan" to "White, black and green",
    "jeskai" to "Blue, red and white", "sultai" to "Black, green and blue", "mardu" to "Red, white and black",
    "temur" to "Green, blue and red", "wubrg" to "All five colors",
)

private val FORMATS = values("standard pioneer modern legacy vintage commander pauper oathbreaker premodern oldschool brawl")

val FIELDS = listOf(
    Field("c", "Color", listOf("color", "colour"), open = true, values = COLORS),
    Field("id", "Color identity", listOf("identity", "color-identity", "colour-identity", "commander"), values = COLORS),
    Field("is", "Foil or kind of card", listOf("foil", "treatment", "special", "has", "finish"), open = true) { FOIL_VALUES },
    Field("t", "Type", listOf("type", "creature", "subtype"), open = true) { it.types },
    Field("s", "Set", listOf("set", "edition", "expansion", "e"), open = true) { it.sets },
    Field("r", "Rarity", listOf("rarity"), open = true, values = values("common uncommon rare mythic special")),
    Field("a", "Artist", listOf("artist", "illustrator")) { it.artists },
    Field("border", "Border", listOf("frame"), open = true, values = values("black white silver borderless")),
    Field("frame", "Frame", listOf("border", "showcase"), values = values(
        "1997" to "Old frame", "2003" to "Modern frame", "2015" to "Current frame", "future" to "Future Sight",
        "showcase" to "", "extendedart" to "Extended art", "etched" to "", "inverted" to "", "legendary" to "Legendary crown",
        "enchantment" to "Starry enchantment frame", "snow" to "", "devoid" to "", "miracle" to "", "colorshifted" to "", "companion" to "", "tombstone" to "", "lesson" to "",
    )),
    Field("mv", "Mana value", listOf("mana", "cmc", "manavalue", "cost", "value"), number = true, values = values("0 1 2 3 4 5 6 7 8")),
    Field("m", "Mana cost", listOf("mana", "cost"), values = values(
        "{W}" to "White", "{U}" to "Blue", "{B}" to "Black", "{R}" to "Red", "{G}" to "Green", "{C}" to "Colorless", "{X}" to "",
    )),
    Field("o", "Rules text", listOf("oracle", "text", "rules")),
    Field("kw", "Ability", listOf("keyword", "ability")) { it.keywords },
    Field("pow", "Power", listOf("power"), number = true, values = values("0 1 2 3 4 5 6 7 8 9 10")),
    Field("tou", "Toughness", listOf("toughness"), number = true, values = values("0 1 2 3 4 5 6 7 8 9 10")),
    Field("loy", "Loyalty", listOf("loyalty", "planeswalker"), number = true, values = values("2 3 4 5 6 7")),
    Field("produces", "Mana it makes", listOf("mana"), values = values("w" to "White", "u" to "Blue", "b" to "Black", "r" to "Red", "g" to "Green", "c" to "Colorless", "wubrg" to "All five colors")),
    Field("f", "Legal in a format", listOf("format", "legal"), values = FORMATS),
    Field("wm", "Watermark", listOf("watermark", "guild", "clan")) { it.watermarks },
    Field("art", "Shown in the artwork", listOf("arttag", "tag", "picture", "illustration"), open = true) { it.artTags },
    Field("otag", "What the card does", listOf("oracletag", "function", "tag"), open = true) { it.cardTags },
    Field("ft", "Flavor text", listOf("flavor", "flavour", "quote")),
    Field("year", "Year", listOf("date", "released"), number = true, values = { (Year.now().value downTo 1998).map { Value("$it") } }),
    Field("usd", "Price in dollars", listOf("price", "cost", "dollar"), number = true, values = values("1 5 10 20 50 100 500")),
    Field("eur", "Price in euros", listOf("price", "cost", "euro"), number = true, values = values("1 5 10 20 50")),
    Field("st", "Kind of set", listOf("settype"), values = values(
        "core" to "", "expansion" to "", "masters" to "", "commander" to "", "masterpiece" to "", "from_the_vault" to "", "promo" to "", "box" to "Secret Lair and others", "funny" to "",
    )),
    Field("stamp", "Hologram stamp", listOf("security"), values = values("oval" to "Rare cards", "triangle" to "Universes Beyond", "acorn" to "")),
    Field("lang", "Language", listOf("language"), values = values("any" to "", "en" to "English", "ja" to "Japanese", "de" to "German", "fr" to "French", "it" to "Italian", "es" to "Spanish", "pt" to "Portuguese", "ru" to "Russian", "ko" to "Korean", "ph" to "Phyrexian")),
    Field("cn", "Collector number", listOf("number"), number = true),
    Field("order", "Sort by", listOf("sort"), values = values(
        "released" to "Newest first", "usd" to "Price", "name" to "", "rarity" to "", "color" to "", "set" to "", "cmc" to "Mana value", "power" to "", "artist" to "", "edhrec" to "Popularity",
    )),
    Field("direction", "Sort up or down", listOf("sort"), values = values("asc" to "Lowest first", "desc" to "Highest first")),
    Field("unique", "Show every printing", listOf("prints", "versions", "all"), values = values("prints" to "Every printing", "art" to "Every artwork", "cards" to "Each card once")),
)

private val FOIL_VALUES = FOIL_PATTERNS.map { (key, treatment) -> Value(key, treatment.label) } + listOf(
    "etched" to "Etched foil", "borderless" to "", "showcase" to "", "extendedart" to "Extended art", "fullart" to "Full art", "textless" to "",
    "serialized" to "Numbered cards", "old" to "Frames before 2003", "promo" to "", "prerelease" to "Prerelease promo", "fnm" to "Friday Night Magic", "judgegift" to "Judge promo",
    "masterpiece" to "", "reserved" to "Reserved list", "universesbeyond" to "Universes Beyond", "commander" to "Can be a commander", "gamechanger" to "Game changer",
    "dfc" to "Double-faced", "mdfc" to "Modal double-faced", "transform" to "", "meld" to "", "split" to "", "flip" to "", "token" to "", "historic" to "", "vanilla" to "No rules text",
    "fetchland" to "", "shockland" to "", "checkland" to "", "fastland" to "", "painland" to "", "scryland" to "", "creatureland" to "", "surveilland" to "", "funny" to "",
).map { (text, note) -> Value(text, note) }

private val CONDITION = Regex("([a-zA-Z-]+)(>=|<=|!=|[:=<>])(.*)")
private const val MOST_LINES = 10
private const val MOST_LOOSE_VALUES = 6

/** The word at the cursor, without brackets or a minus in front of it. Text in quotes counts as one word. */
private fun wordStart(text: String, cursor: Int): Int {
    var start = 0
    var quoted = false
    for (i in 0 until cursor) {
        if (text[i] == '"') quoted = !quoted
        if (text[i] == ' ' && !quoted) start = i + 1
    }
    while (start < cursor && text[start] in "(-") start++
    return start
}

/** What could come next in the query [text]: kinds of condition, or after the colon the values that fit, and card names. */
fun suggest(text: String, cursor: Int, words: Words): List<Suggestion> {
    val start = wordStart(text, cursor)
    val word = text.substring(start, cursor)
    // The rest of the word is replaced too. Text in quotes ends with them.
    val after = text.substring(cursor).let { rest ->
        val end = if (word.count { it == '"' } % 2 == 1 && '"' in rest) rest.indexOf('"') + 1 else rest.indexOfFirst { it in " )" }
        if (end < 0) "" else rest.substring(end)
    }
    fun with(replacement: String, label: String, note: String, done: Boolean): Suggestion {
        // A finished condition is followed by a space, ready for the next one.
        val before = text.substring(0, start) + replacement + if (done && !after.startsWith(" ")) " " else ""
        return Suggestion(label, note, before + after, before.length + if (done && after.startsWith(" ")) 1 else 0)
    }
    fun condition(field: Field, start: String, value: Value) = "$start${quoted(value.text)}".let { with(it, it, value.note.ifEmpty { field.name }, done = true) }

    CONDITION.matchEntire(word)?.let { match ->
        val (key, operator, typed) = match.destructured
        val field = FIELDS.find { key.lowercase() == it.key } ?: FIELDS.find { key.lowercase() in it.also } ?: return emptyList()
        val compare = if (field.number && typed.isEmpty() && operator in ":=") {
            listOf(">=" to "or more", "<=" to "or less").map { (other, note) -> with(key + other, key + other, "${field.name}, $note", done = false) }
        } else emptyList()
        return (compare + matching(field.values(words), typed.trim('"')).take(MOST_LINES).map { condition(field, key + operator, it) }).take(MOST_LINES)
    }

    val fields = FIELDS.filter { word.isEmpty() || it.startsWith(word) }
        // "c" means the colour before it means the collector number.
        .sortedBy { if (it.key == word.lowercase()) 0 else if (word.isNotEmpty() && it.name.startsWith(word, true)) 1 else 2 }
        .map { field ->
            val operator = if (field.number) "=" else ":"
            with(field.key + operator, field.key + operator, field.name, done = false)
        }
    val loose = if (word.length < 3) emptyList() else FIELDS.filter { it.open }
        .flatMap { field -> matching(field.values(words), word, worst = 2).take(2).map { field to it } }
        .sortedBy { (_, value) -> value.rank(word) }
        .map { (field, value) -> condition(field, field.key + ":", value) }
    val conditions = fields + loose.take(MOST_LOOSE_VALUES)
    val name = nameAt(text, cursor)
    val names = name?.let { words.names.find(it, MOST_LINES) }.orEmpty().map { Suggestion(it, "Card", exactly(it), search = true) }
    // Several plain words in a row are the name of a card.
    return (if (name != null && ' ' in name) names + conditions else conditions + names).take(MOST_LINES)
}

private fun Field.startsWith(word: String) =
    key.startsWith(word, true) || name.split(' ').any { it.startsWith(word, true) } || also.any { it.startsWith(word, true) }

/** The values that fit, best first. Among equals the shortest or most used comes first: "Kaldheim" before "Kaldheim Tokens". */
private fun matching(values: List<Value>, typed: String, worst: Int = 4) =
    if (typed.isEmpty()) values else values.map { it to it.rank(typed) }.filter { it.second <= worst }
        .sortedWith(compareBy({ it.second }, { it.first.weight })).map { it.first }

private fun quoted(value: String) = if (value.all { it.isLetterOrDigit() || it in "_{}-" }) value else "\"$value\""

/** The start of a card's name at the cursor: the last words that are not conditions. Null if it is too short to look up. */
fun nameAt(text: String, cursor: Int): String? {
    val name = text.substring(0, cursor).split(' ').takeLastWhile { CONDITION.matchEntire(it) == null && it.none { c -> c in "()\"" } && !it.startsWith("-") }
        .joinToString(" ").trim()
    return name.removePrefix("!").ifEmpty { null }?.takeIf { it.length >= 2 }
}

fun exactly(name: String) = "!\"$name\""

fun isName(text: String) = text.split(' ').none { CONDITION.matchEntire(it.trimStart('(', '-')) != null } && text.none { it in "()\"" }

/** Conditions that set the order and the kind of list. Scryfall doesn't take them inside brackets. */
private val DISPLAY = Regex("(unique|order|sort|direction|dir|prefer|display|include):\\S*", RegexOption.IGNORE_CASE)

private val WORD = Regex("(?:[^\\s\"]|\"[^\"]*\"?)+")
/** Scryfall only knows the short form. */
private val LONG_IDENTITY = Regex("^([(-]*)colou?r-?identity(?=[:=<>])", RegexOption.IGNORE_CASE)

/** What to ask Scryfall for [text]: only printings on paper that come in foil. */
fun foilQuery(text: String): String {
    val words = WORD.findAll(text).map { it.value.replace(LONG_IDENTITY, "$1identity") }.toList()
    val (display, conditions) = words.partition { DISPLAY.matches(it) }
    val brackets = if (conditions.isEmpty()) emptyList() else listOf("(${conditions.joinToString(" ")})")
    return (brackets + "(is:foil or is:etched) game:paper" + display).joinToString(" ")
}
