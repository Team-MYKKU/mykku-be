package com.example.mykku.common.util

import com.example.mykku.common.exception.CommonException

fun <T> List<T>.requireNoNullElements(): List<T> {
    if (any { it == null }) throw CommonException.invalidInput()
    return this
}
