package dev.foilcards

/** A JSON object, as the app and the extension each read it with what their platform has. Missing and null values are empty. */
interface Json {
    fun has(name: String): Boolean
    fun text(name: String): String
    fun flag(name: String): Boolean
    fun child(name: String): Json?
    fun children(name: String): List<Json>
    fun words(name: String): List<String>
}
