package dev.foilcards

enum class Foil(val shaderId: Int) {
    NONE(0), TRADITIONAL(1), SURGE(2), GALAXY(3), ETCHED(4), METALLIC_INK(5), SILVER(6), OIL_SLICK(7),
    STEP_AND_COMPLEAT(8), HALO(9), CONFETTI(10), RIPPLE(11), FRACTURE(12), DOUBLE_RAINBOW(13), RAINBOW(14),
    TEXTURED(15), GILDED(16), NEON_INK(17), MANA(18), FIRST_PLACE(19), DRAGONSCALE(20),
    RAISED(21),
    /** Traditional foil broken up into very large, slightly inclined spots instead of a straight band. */
    SPOTS(22),
    /** Metallic ink in thin lines all over the card, where the light moves more slowly. */
    METALLIC_LINES(23),
    /** Traditional foil with a large logo in clear, raised varnish on top. */
    EMBOSSED(24),
    /** Traditional foil with notes that only show where they catch the light. */
    INVISIBLE_INK(25),
    COSMIC(26), SINGULARITY(27),
    /** Mirror shards that each lean their own way, over traditional foil. */
    FACET(28),
    /** Glittering gold wherever the card is printed in gold, and plain print elsewhere. */
    GOLD(29),
    /** A fine grid of dots that twinkle one by one, over black ink too. */
    DAZZLE(30),
    VAULT(31),
    /** Not a foil: the whole card is a sheet of dark metal. */
    METAL_CARD(32),
}

/** One way a printing is sold. */
data class Treatment(
    val label: String,
    val foil: Foil,
    /** Drawn with a map measured by the scanner app instead of the estimate. */
    val scanned: Boolean = false,
)

/** One printing of a card that comes in foil, with everything needed to draw it. */
data class Card(
    /** Scryfall's id of the printing, with "-back" added for the back face. Scanned maps are saved under it. */
    val id: String,
    val name: String,
    val printing: String,
    val imageUrl: String,
    val previewUrl: String,
    /** A region mask in assets/masks, or a name in [FAMILIES] when only the picture can tell. [fitted] settles that. */
    val mask: String,
    /** Foils older than Eighth Edition have no foil under the text box. Cards with its frame have, even if they came out earlier. */
    val oldFoil: Boolean,
    /** The treatments this printing really comes in, most special first. */
    val treatments: List<Treatment>,
    val powerBox: PowerBox? = null,
    val stamp: Stamp? = null,
    val faceMarks: FaceMarks? = null,
    /** Set when scans show the foil itself, so the picture should come from another printing. */
    val plainTwin: PlainTwin? = null,
    val legendary: Boolean = false,
    /** Legendary cards since 2018 have a crown on top of the frame. */
    val crown: Boolean = false,
    /** The symbol printed behind the rules text, such as a guild's: a picture in assets/watermarks. */
    val watermark: String? = null,
    /** The varnish, metallic ink or ribs that is only on this card or its set: a picture in assets/patterns. */
    val varnish: String? = null,
    /** The card under this one, when this one is a sticker that can be peeled off. */
    val under: Card? = null,
    val back: Card? = null,
    /** From Future Sight to Shadowmoor foils were printed very dark. */
    val darkFoil: Boolean = false,
    /** Etched cards in the old frame have no etching in the picture. */
    val plainArt: Boolean = false,
    /** Scryfall's id of the card itself, the same for all its printings. Null when it isn't known. */
    val oracleId: String? = null,
    private val print: Print = Print(),
) {
    /** The same card with this mask, and the parts that lie elsewhere on each of them. */
    fun on(mask: String) = copy(
        mask = mask,
        powerBox = if (print.hasPower) powerBox(mask, print.frame) else null,
        faceMarks = faceMarks(mask, print),
        watermark = if (print.watermark.isNotEmpty() && mask in WITH_WATERMARK) "${print.watermark}_${print.frame}" else null,
    )

    fun fitted(image: IntArray, width: Int, height: Int): Card = if (mask in FAMILIES) on(fitMask(mask, image, width, height)) else this
}

data class Print(
    val layout: String = "",
    val frame: String = "",
    val hasPower: Boolean = false,
    val watermark: String = "",
    val back: Boolean = false,
    val iconOnRight: Boolean = false,
)

/** What to look for to find the printing with the same art and frame but without the foil pattern. */
data class PlainTwin(
    val set: String,
    val look: Look,
    /** Fracture and halo foil can have a silver border where the other printing has a black one. */
    val silverBorder: Boolean = false,
    val back: Boolean = false,
)

data class Look(val art: String, val border: String, val frame: String, val effects: Set<String>) {
    /** Scryfall doesn't always set "showcase" on both printings, nor "inverted" on both showcase cards. */
    fun matches(other: Look): Boolean {
        val showcase = "showcase" in effects && "showcase" in other.effects
        fun Look.rest() = effects - "showcase" - if (showcase) "inverted" else ""
        return art == other.art && border == other.border && frame == other.frame && rest() == other.rest()
    }
}

fun look(json: Json): Look? {
    val art = textOf(json, json.children("card_faces").firstOrNull(), "illustration_id").ifEmpty { return null }
    return Look(art, json.text("border_color"), json.text("frame"), json.words("frame_effects").toSet())
}

private fun plainTwin(json: Json, treatments: List<Treatment>, back: Boolean): PlainTwin? {
    // A printing that also comes without foil has a clean scan.
    if (treatments.none { it.foil in SHOWS_IN_SCANS } || treatments.any { it.foil == Foil.NONE }) return null
    val look = look(json) ?: return null
    val silver = look.border == "white" && look.frame == "2015"
    // The embossed store promos of Adventures in the Forgotten Realms are the cards of the set itself.
    val set = json.text("set").let { if (it == "pafr") "afr" else it }
    return PlainTwin(set, if (silver) look.copy(border = "black") else look, silver, back)
}

/** Scans of these foils have their pattern and some of the rainbow in them, or gold that looks black. */
private val SHOWS_IN_SCANS = setOf(
    Foil.MANA, Foil.STEP_AND_COMPLEAT, Foil.GILDED, Foil.SURGE, Foil.CONFETTI, Foil.FRACTURE, Foil.RIPPLE, Foil.HALO, Foil.GALAXY,
    Foil.DOUBLE_RAINBOW, Foil.RAINBOW, Foil.TEXTURED, Foil.DRAGONSCALE, Foil.EMBOSSED, Foil.INVISIBLE_INK,
    // Without facet foil, whose shards lie over the text, and first-place foil, whose cards have colours of their own everywhere.
)

/** Names of the region masks in assets/masks that this file refers to. */
object Mask {
    const val CLASSIC_1993 = "classic_1993"
    const val CLASSIC_1997 = "classic_1997"
    const val MODERN_2003 = "modern_2003"
    const val M15 = "m15"
    const val M15_EXTENDED = "m15_extended"
    const val BORDERLESS = "borderless"
    const val FUTURE = "future"
    const val ARCHIVE_EN = "archive_en"
    /** Followed by a size, because the Japanese title box grows with the name. */
    const val ARCHIVE_JA = "archive_ja_"
    /** Everything inside the outer border counts as artwork. */
    const val FULL_ART = "full_art"
    /** Artwork to the very edge, for unusual borderless cards. */
    const val FULL_BLEED = "full_bleed"

    const val BREAKING_NEWS = "breaking_news"
    const val VIKING = "viking"
    const val VIKING_PLANESWALKER = "viking_planeswalker"
    const val WOODLAND = "woodland"

    val ORDINARY = setOf(
        CLASSIC_1993, CLASSIC_1997, MODERN_2003, M15, "extended", "planeswalkers", "planeswalker_2003", "sagas", "class", "room", "battle",
        "aftermath", "split_1997", "split_2003", "split_2015", "flip_2003", "map",
    )
}

class SpecialFrames(private val sets: Json) {
    /** The mask's name, "plain" for a showcase card laid out like a normal one, or null when unknown. */
    fun find(set: String, number: String, borderless: Boolean): String? {
        val frames = sets.child(set) ?: return null
        return frames.child("numbers")?.text(number)?.ifEmpty { null }
            ?: frames.text(if (borderless) "borderless" else "bordered").ifEmpty { null }
    }
}

/** Turns a Scryfall card object into a [Card], or null when it has no image. */
fun parseCard(json: Json, frames: SpecialFrames, back: Boolean = false): Card? {
    val face = json.children("card_faces").getOrNull(if (back) 1 else 0)
    val images = json.child("image_uris") ?: face?.child("image_uris") ?: return null
    val set = json.text("set")
    val released = json.text("released_at")
    val mask = chooseMask(json, face, frames)
    val hasPower = json.has("power") || face?.has("power") == true
    // Split and flip cards have their numbers in other places.
    val usualPlace = json.text("layout") !in setOf("split", "flip") && !json.flag("textless")
    val treatments = treatments(json, mask)
    // Scryfall only has dim photos of the metal cards. Those of this set were made from the Modern Horizons 3 cards with the same numbers.
    val metal = set == "purl" && treatments.any { it.foil == Foil.METAL_CARD }
    val number = json.text("collector_number")
    val frame = json.text("frame")
    val card = Card(
        id = json.text("id") + if (back) "-back" else "",
        name = json.text("name"),
        printing = "${json.text("set_name")} #$number (${released.take(4)})",
        imageUrl = if (metal) pictureOf("mh3", number, "large", back) else images.text("large"),
        previewUrl = if (metal) pictureOf("mh3", number, "normal", back) else images.text("normal"),
        mask = mask,
        oldFoil = released < "2003-07-28" && (frame == "1993" || frame == "1997"),
        treatments = treatments,
        stamp = if (back) null else stamp(json.text("security_stamp"), frame),
        plainTwin = plainTwin(json, treatments, back),
        legendary = "Legendary" in textOf(json, face, "type_line"),
        crown = "legendary" in json.words("frame_effects") && "Legendary" in textOf(json, face, "type_line"),
        // Ribs are traced on fronts only.
        varnish = varnish(json, treatments)?.takeUnless { back && it.startsWith("ribs/") },
        back = if (back || json.children("card_faces").getOrNull(1)?.has("image_uris") != true) null else parseCard(json, frames, back = true),
        darkFoil = released >= "2007-05-04" && released < "2008-07-25",
        plainArt = frame == "1997",
        oracleId = json.text("oracle_id").ifEmpty { face?.text("oracle_id") }?.ifEmpty { null },
        print = Print(
            json.text("layout"), frame, hasPower && usualPlace, textOf(json, face, "watermark"), back,
            // Backs with a plain triangle have it on the right. Moons, fans and the like, which have an effect of their own, are on the left.
            iconOnRight = back && json.words("frame_effects").none { it.endsWith("dfc") && it != "convertdfc" },
        ),
    ).on(mask)
    // The Plains from the MSCHF Secret Lair is a sticker on a Battlefield Forge, which Scryfall lists by itself.
    if (set != "sld" || number != "670") return card
    return card.copy(under = card.copy(id = card.id + "-under", imageUrl = pictureOf("sld", "669", "large"), varnish = "gold_sld_669"))
}

/** What the face says, or the whole card where the face says nothing. */
private fun textOf(json: Json, face: Json?, name: String) = face?.text(name)?.ifEmpty { null } ?: json.text(name)

private fun varnish(json: Json, treatments: List<Treatment>): String? {
    val set = json.text("set")
    val card = "${set}_${json.text("collector_number")}"
    fun has(foil: Foil) = treatments.any { it.foil == foil }
    return when {
        set == "sta" -> "archive/$card"
        has(Foil.EMBOSSED) -> "embossed_$set"
        has(Foil.INVISIBLE_INK) -> "ink/$card"
        has(Foil.TEXTURED) -> "ribs/$card"
        has(Foil.FACET) -> "facet/$card"
        // Pictures with gold colours in the artwork need the printed gold marked.
        json.words("promo_types").any { it == "gleaminggold" || it == "glossy" } -> "gold_$card"
        else -> null
    }
}

private fun pictureOf(set: String, number: String, size: String, back: Boolean = false) =
    "https://api.scryfall.com/cards/$set/$number?format=image&version=$size" + if (back) "&face=back" else ""

/** Only these have the symbol where the pictures in assets/watermarks have it. */
private val WITH_WATERMARK = setOf(Mask.M15, Mask.M15_EXTENDED, Mask.MODERN_2003)

/** Scryfall promo types that name a foil. The first match counts. */
val FOIL_PATTERNS = mapOf(
    "oilslick" to Treatment("Oil slick foil", Foil.OIL_SLICK),
    "stepandcompleat" to Treatment("Step-and-compleat foil", Foil.STEP_AND_COMPLEAT),
    "surgefoil" to Treatment("Surge foil", Foil.SURGE),
    "galaxyfoil" to Treatment("Galaxy foil", Foil.GALAXY),
    "silverscroll" to Treatment("Silver scroll foil", Foil.SILVER),
    "silverfoil" to Treatment("Silver foil", Foil.SILVER),
    "doublerainbow" to Treatment("Double rainbow foil", Foil.DOUBLE_RAINBOW),
    "rainbowfoil" to Treatment("Rainbow foil", Foil.RAINBOW),
    "halofoil" to Treatment("Halo foil", Foil.HALO),
    "confettifoil" to Treatment("Confetti foil", Foil.CONFETTI),
    "ripplefoil" to Treatment("Ripple foil", Foil.RIPPLE),
    "fracturefoil" to Treatment("Fracture foil", Foil.FRACTURE),
    "manafoil" to Treatment("Mana foil", Foil.MANA),
    "firstplacefoil" to Treatment("First-place foil", Foil.FIRST_PLACE),
    "dragonscalefoil" to Treatment("Dragonscale foil", Foil.DRAGONSCALE),
    "textured" to Treatment("Textured foil", Foil.TEXTURED),
    "gilded" to Treatment("Gilded foil", Foil.GILDED),
    "raisedfoil" to Treatment("Raised foil", Foil.RAISED),
    "neonink" to Treatment("Neon ink foil", Foil.NEON_INK),
    "cosmicfoil" to Treatment("Cosmic foil", Foil.COSMIC),
    "singularityfoil" to Treatment("Singularity foil", Foil.SINGULARITY),
    // Every one of these has its tracks in the scan, and there is no picture without them.
    "chocobotrackfoil" to Treatment("Chocobo track foil", Foil.TRADITIONAL),
    "invisibleink" to Treatment("Invisible ink foil", Foil.INVISIBLE_INK),
    "embossed" to Treatment("Embossed foil", Foil.EMBOSSED),
    "facetfoil" to Treatment("Facet foil", Foil.FACET),
    "gleaminggold" to Treatment("Gleaming gold foil", Foil.GOLD),
    "dazzlefoil" to Treatment("Dazzle foil", Foil.DAZZLE),
    "glossy" to Treatment("Glossy foil", Foil.GOLD),
    "metal" to Treatment("Metal card", Foil.METAL_CARD),
)

fun plainPicture(found: List<Json>, twin: PlainTwin): String? =
    found.filter { look(it)?.matches(twin.look) == true && !hasPattern(it) }
        // Nonfoil cards scan best.
        .maxByOrNull { (if (look(it)?.effects == twin.look.effects) 2 else 0) + if ("nonfoil" in it.words("finishes")) 1 else 0 }
        ?.let { it.child("image_uris") ?: it.children("card_faces").getOrNull(if (twin.back) 1 else 0)?.child("image_uris") }
        ?.text("large")?.ifEmpty { null }

fun hasPattern(json: Json): Boolean = json.words("promo_types").any { it in FOIL_PATTERNS }

fun treatments(json: Json, mask: String): List<Treatment> {
    val set = json.text("set")
    val number = json.text("collector_number")
    val released = json.text("released_at")
    val finishes = json.words("finishes")
    val promos = json.words("promo_types")
    return buildList {
        if ("etched" in finishes) {
            // The first Mystical Archive's "etched" cards have metallic ink on the frame, not etching.
            if (set == "sta") {
                // With Japanese art only thin lines and the seal are metallic.
                val ink = if (mask.startsWith(Mask.ARCHIVE_JA)) Foil.METALLIC_LINES else Foil.METALLIC_INK
                add(Treatment("Metallic ink (etched)", ink))
            } else if (set == "sld" && number in GOLD_ETCHED) {
                add(Treatment("Gold etched foil", Foil.GOLD))
            } else {
                add(Treatment("Etched foil", Foil.ETCHED))
            }
        }
        if ("foil" in finishes) {
            val usual = when {
                // Innistrad: Double Feature is black and white on silver.
                set == "dbl" -> Treatment("Silverscreen foil", Foil.SILVER)
                // Release promos had this foil from 2005 until Shards of Alara, long before it was called surge foil.
                "release" in promos && released >= "2005-01-01" && released < "2008-10-03" ->
                    Treatment("Surge foil", Foil.SURGE)
                // MSCHF's Grim Tutor has a silver layer under the print.
                set == "sld" && number == "365" -> Treatment("Silver foil", Foil.SILVER)
                set.matches(FROM_THE_VAULT) -> Treatment("From the Vault foil", Foil.VAULT)
                mask == Mask.WOODLAND -> Treatment("Foil", Foil.SPOTS)
                else -> Treatment("Foil", Foil.TRADITIONAL)
            }
            add(FOIL_PATTERNS.entries.firstOrNull { it.key in promos }?.value ?: usual)
        }
        if ("nonfoil" in finishes) add(Treatment("Nonfoil", Foil.NONE))
    }
}

/** The cards of the MSCHF Secret Lair, which are etched in gold. */
private val GOLD_ETCHED = setOf("364", "366", "367")

/** Dragons in 2008, then one set a year from 2009 to 2017. */
private val FROM_THE_VAULT = Regex("drb|v09|v1[0-7]")

private val ORDINARY_LAYOUTS = setOf(
    "normal", "transform", "modal_dfc", "adventure", "meld", "leveler", "mutate", "prototype", "token",
    "host", "augment", "prepare", "reversible_card",
)

private fun chooseMask(json: Json, face: Json?, frames: SpecialFrames): String {
    val set = json.text("set")
    val frame = json.text("frame")
    val effects = json.words("frame_effects")
    val type = textOf(json, face, "type_line")
    val borderless = json.text("border_color") == "borderless"
    val extended = "extendedart" in effects
    val wholeCard = if (borderless) Mask.FULL_BLEED else Mask.FULL_ART
    val layout = json.text("layout")

    if (set == "sta" || set == "soa") return archiveMask(json, set)
    if ("showcase" in effects) {
        val special = frames.find(set, json.text("collector_number"), borderless)
        if (special == Mask.VIKING && "Planeswalker" in type) return Mask.VIKING_PLANESWALKER
        if (special != null && special != "plain") return special
    }
    return when {
        frame == "2015" && layout == "flip" -> if ("Token" in type) "token_roles" else wholeCard
        // Rules, helper cards and minigames count as tokens on Scryfall.
        frame == "2015" && layout in TOKEN_LAYOUTS -> when {
            borderless -> "token_borderless"
            "Emblem" in type -> "emblem"
            json.text("released_at") < "2019-10-04" -> "token_arched"
            else -> "token"
        }
        // Lands without text have a bar at the bottom, or nothing at all.
        json.flag("full_art") || json.flag("textless") ->
            if ("Land" in type) "${wholeCard}_land" else if (json.flag("textless")) wholeCard else "${wholeCard}_text"
        set == "exp" || set == "zne" -> "expedition"
        layout == "split" && !borderless -> when {
            "Room" in type -> "room"
            "Aftermath" in json.words("keywords") -> "aftermath"
            frame in setOf("1997", "2003", "2015") -> "split_$frame"
            else -> wholeCard
        }
        layout == "flip" && frame == "2003" && !borderless -> "flip_2003"
        layout == "saga" || layout == "transform" && "Saga" in type ->
            if (extended) wholeCard else if (borderless) "sagas_borderless" else "sagas"
        (layout == "class" || layout == "case") && !borderless && !extended -> "class"
        // The fronts of battles are printed sideways.
        "Battle" in type -> if (borderless) wholeCard else "battle"
        layout !in ORDINARY_LAYOUTS -> wholeCard
        "Planeswalker" in type && frame == "2003" -> "planeswalker_2003"
        "Planeswalker" in type && frame == "2015" -> if (borderless || extended) "planeswalkers_borderless" else "planeswalkers"
        "compasslanddfc" in effects && "Land" in type -> "map"
        borderless -> if (frame == "2015") "borderless_text" else wholeCard
        frame == "1993" -> Mask.CLASSIC_1993
        frame == "1997" -> Mask.CLASSIC_1997
        frame == "2003" -> Mask.MODERN_2003
        frame == "future" -> Mask.FUTURE
        frame == "2015" -> if (extended) "extended" else Mask.M15
        else -> wholeCard
    }
}

private val TOKEN_LAYOUTS = setOf("token", "emblem", "double_faced_token")

/** Mystical Archive. Its Japanese artworks have a frame of their own, whichever language they are printed in. */
private fun archiveMask(json: Json, set: String): String {
    val number = json.text("collector_number").takeWhile { it.isDigit() }.toIntOrNull() ?: 0
    val japaneseFrame = if (set == "sta") number >= 64 else json.text("lang") == "ja"
    if (!japaneseFrame) return Mask.ARCHIVE_EN
    val size = when (json.text("printed_name").length) {
        in 0..3 -> "xs"
        4 -> "s"
        5, 6 -> "m"
        else -> "l"
    }
    return Mask.ARCHIVE_JA + size
}

fun lookOf(card: Card): String {
    val treatment = card.treatments.first()
    if (card.mask.startsWith(Mask.ARCHIVE_JA)) return "${treatment.label}, Japanese art"
    val frame = when (card.mask) {
        in Mask.ORDINARY -> null
        "full_art_text", "full_art_land", Mask.FULL_ART -> "full art"
        "token", "token_arched" -> "token"
        "token_borderless" -> "borderless token"
        "borderless_text", "planeswalkers_borderless", "sagas_borderless", "full_bleed_text", "full_bleed_land", Mask.FULL_BLEED -> "borderless"
        Mask.ARCHIVE_EN -> "Mystical Archive"
        else -> card.mask.replace('_', ' ') + " border"
    }
    return if (treatment.foil !in setOf(Foil.TRADITIONAL, Foil.SPOTS) || frame == null) treatment.label else "${treatment.label}, $frame"
}
