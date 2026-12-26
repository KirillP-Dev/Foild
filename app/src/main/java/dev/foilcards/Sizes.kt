package dev.foilcards

import android.content.Context

/** Pixels for a size in dp. */
fun Context.dp(size: Float): Float = size * resources.displayMetrics.density
