package com.example.mykku.preference.domain.vo

class PreferenceCategory<T : Enum<T>> private constructor(val name: String) {

    override fun toString(): String = name

    companion object {
        val GENRE = PreferenceCategory<GenreType>("GENRE")
        val GOODS = PreferenceCategory<GoodsType>("GOODS")
        val MOOD = PreferenceCategory<MoodType>("MOOD")
    }
}
