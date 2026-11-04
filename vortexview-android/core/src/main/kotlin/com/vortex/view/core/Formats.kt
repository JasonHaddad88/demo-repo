package com.vortex.view.core

/** A format a photo can be converted to on the phone. */
data class Format(val label: String, val extension: String)

object Formats {
    /** What Android can write: JPEG, PNG and WebP. */
    val targets = listOf(Format("JPEG", "jpg"), Format("PNG", "png"), Format("WebP", "webp"))

    // Extensions that are the same format under another name.
    private val same = listOf(setOf("jpg", "jpeg", "jpe", "jfif"))

    fun sameFormat(a: String, b: String): Boolean {
        val x = a.lowercase()
        val y = b.lowercase()
        return x == y || same.any { x in it && y in it }
    }

    /** "JPEG" for jfif, "PNG" for png…: the format an extension stands for. */
    fun labelOf(extension: String): String =
        targets.firstOrNull { sameFormat(it.extension, extension) }?.label ?: extension.uppercase()
}
