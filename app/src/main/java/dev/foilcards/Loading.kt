package dev.foilcards

import android.content.res.AssetManager
import android.util.Log
import org.json.JSONException
import java.io.IOException

/** Runs [work], which fails when something can't be reached, saved or read. [problem] goes to the log then. */
inline fun <T> attempt(problem: String, work: () -> T): Result<T> = try {
    Result.success(work())
} catch (e: IOException) {
    failure(problem, e)
} catch (e: JSONException) {
    failure(problem, e)
}

fun <T> failure(problem: String, e: Exception): Result<T> {
    Log.w("Foild", problem, e)
    return Result.failure(e)
}

fun AssetManager.readText(path: String) = open(path).bufferedReader().use { it.readText() }
