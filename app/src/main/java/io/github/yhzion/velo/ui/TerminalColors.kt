package io.github.yhzion.velo.ui

/** "#RRGGBB" or "RRGGBB", any case, spaces around it allowed; null otherwise. */
fun parseHex(text: String): Int? {
    val digits = text.trim().removePrefix("#")
    if (digits.length != 6 || !digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    return digits.toInt(16)
}

/** "#RRGGBB" in capitals. */
fun hexOf(rgb: Int): String = "#" + (rgb and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')
