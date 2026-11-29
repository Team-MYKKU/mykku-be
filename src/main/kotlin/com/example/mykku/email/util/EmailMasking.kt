package com.example.mykku.email.util

object EmailMasking {

    private const val MASK = "***"

    fun mask(email: String): String {
        val at = email.lastIndexOf('@')
        if (at < 0) {
            return MASK
        }
        val local = email.substring(0, at)
        val first = if (local.isEmpty()) "" else String(Character.toChars(local.codePointAt(0)))
        return first + MASK + email.substring(at)
    }
}
