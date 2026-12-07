package com.example.mykku.common.util

fun String?.blankToNull(): String? = if (isNullOrBlank()) null else this
