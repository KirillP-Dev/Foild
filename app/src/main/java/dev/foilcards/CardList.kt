package dev.foilcards

import android.os.Parcelable

/** The cards of one mode of the app, and where its user is in them. */
class CardList(
    cards: List<Card> = emptyList(),
    /** Where Scryfall has more cards of the same search. */
    var next: String? = null,
    val labels: (Card) -> Pair<String, String> = { it.name to lookOf(it) },
) {
    var cards = cards
        private set
    /** The card that was looked at last, or -1. */
    var picked = -1
    var scroll: Parcelable? = null

    fun replace(position: Int, card: Card) {
        cards = cards.toMutableList().also { it[position] = card }
    }

    fun add(page: Page) {
        cards = cards + page.cards
        next = page.next
    }
}
