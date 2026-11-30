package com.example.mykku.email.util

import java.text.Normalizer
import java.util.Locale

object EmailNormalizer {

    private val COMBINING_MARKS = Regex("\\p{M}+")

    fun normalize(email: String): String {
        val lowered = email.trim().lowercase(Locale.ROOT)
        return COMBINING_MARKS.replace(Normalizer.normalize(lowered, Normalizer.Form.NFKD), "")
    }
}
