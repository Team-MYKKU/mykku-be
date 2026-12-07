package com.example.mykku.util

import org.junit.jupiter.params.provider.Arguments

object ArgumentGrid {

    fun of(vararg axes: List<Any>): List<Arguments> =
        axes.fold(listOf(emptyList<Any>())) { rows, axis -> rows.flatMap { row -> axis.map { row + it } } }
            .map { Arguments.of(*it.toTypedArray()) }
}
