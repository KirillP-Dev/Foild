package dev.foilcards

/**
 * Where the logos of Wizards and its events come from. They are not part of Foild: it loads them while it runs, and shows a card
 * without its logo when there is none at the address. This is the only place with links to them, so to stop using them, empty
 * [LOGOS].
 *
 * The pictures belong to the Mana font by Andrew Gioia, which points to this public copy for use in other projects.
 */
private const val SITE = "https://cdn.jsdelivr.net/npm/mana-font@1.18.0/svg"

/**
 * A logo behind the rules text, as an SVG picture made only of paths. The rest says where it lies on a card: the place of
 * its upper left corner, and how many pixels one unit of the picture takes up.
 */
class Logo(val url: String, val left: Float, val top: Float, val scaleX: Float, val scaleY: Float)

private val WIZARDS = Logo("$SITE/watermark-wotc.svg", 112.6f, 483.2f, 14.182f, 14.241f)

/** By the name of the picture that would be in assets/watermarks. */
private val LOGOS: Map<String, Logo> = mapOf(
    "arena_2003" to Logo("$SITE/watermark-arena.svg", 158.0f, 538.1f, 10.937f, 10.996f),
    "dci_2003" to Logo("$SITE/watermark-dci.svg", 75.0f, 462.2f, 16.281f, 15.428f),
    "fnm_2003" to Logo("$SITE/watermark-fnm.svg", 164.0f, 543.7f, 10.687f, 10.644f),
    "grandprix_2003" to Logo("$SITE/watermark-grandprix2.svg", 105.0f, 479.3f, 14.531f, 14.572f),
    "junior_2003" to Logo("$SITE/watermark-junior.svg", 116.0f, 495.3f, 13.500f, 13.574f),
    "junioreurope_2003" to Logo("$SITE/watermark-junioreurope.svg", 114.9f, 494.3f, 13.720f, 13.627f),
    "mtg_2003" to Logo("$SITE/watermark-mtg.svg", 78.0f, 447.5f, 15.969f, 16.565f),
    "protour_2003" to Logo("$SITE/watermark-protour.svg", 136.0f, 481.2f, 14.314f, 14.454f),
    "wotc_2003" to WIZARDS,
    "wotc_2015" to WIZARDS,
)

/** The logo to load for this card, or null when it has none or its symbol comes with the app. */
fun logoOf(card: Card): Logo? = card.watermark?.let(LOGOS::get)
