package com.example.darkstore.common

object PhoneNormalizer {
    private val NON_DIGITS_OR_PLUS = Regex("[^\\d+]")

    // "8 (912) 345-67-89" -> "+79123456789"
    fun normalize(raw: String): String {
        val digits = raw.replace(NON_DIGITS_OR_PLUS, "")
        return when {
            digits.startsWith("8") && digits.length == 11 -> "+7" + digits.substring(1)
            !digits.startsWith("+") -> "+$digits"
            else -> digits
        }
    }
}
