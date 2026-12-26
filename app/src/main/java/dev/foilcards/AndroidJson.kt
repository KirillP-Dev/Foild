package dev.foilcards

import org.json.JSONArray
import org.json.JSONObject

/** Lets the shared code read Android's JSON. */
class AndroidJson(private val json: JSONObject) : Json {
    override fun has(name: String) = !json.isNull(name)
    override fun text(name: String): String = if (has(name)) json.optString(name) else ""
    override fun flag(name: String) = json.optBoolean(name)
    override fun child(name: String): Json? = json.optJSONObject(name)?.let(::AndroidJson)
    override fun children(name: String): List<Json> =
        json.optJSONArray(name)?.map { optJSONObject(it) }.orEmpty().filterNotNull().map(::AndroidJson)
    override fun words(name: String): List<String> = json.optJSONArray(name)?.map { optString(it) }.orEmpty()
}

fun parseCard(json: JSONObject, frames: SpecialFrames, back: Boolean = false): Card? = parseCard(AndroidJson(json), frames, back)

fun SpecialFrames(json: JSONObject) = SpecialFrames(AndroidJson(json))

/** What [read] finds at each place of the list. */
inline fun <T> JSONArray.map(read: JSONArray.(Int) -> T): List<T> = List(length()) { read(it) }

fun JSONArray.strings(): List<String> = map { getString(it) }
fun JSONArray.objects(): List<JSONObject> = map { getJSONObject(it) }
