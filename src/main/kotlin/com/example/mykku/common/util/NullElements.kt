package com.example.mykku.common.util

import com.example.mykku.common.exception.CommonException

private const val NULL_ELEMENT = "배열에 null 원소가 있습니다"

fun <T> List<T>.requireNoNullElements(): List<T> {
    if (any { it == null }) throw CommonException.invalidInput(NULL_ELEMENT)
    return this
}
