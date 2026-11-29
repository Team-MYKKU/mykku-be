package com.example.mykku.preference.adapter.input.web

import com.example.mykku.preference.domain.vo.GenreType
import com.example.mykku.preference.domain.vo.GoodsType
import com.example.mykku.preference.domain.vo.MoodType

enum class PreferenceKind(
    val path: String,
    val bodyField: String,
    val first: String,
    val second: String,
    val saveMessage: String,
    private val table: String,
    private val column: String
) {
    GENRE(
        "/api/v1/preferences/genre", "genreTypes", GenreType.KPOP.name, GenreType.BAND_ROCK.name,
        "장르 취향이 성공적으로 저장되었습니다.", "member_genre_preference", "genre_type"
    ),
    GOODS(
        "/api/v1/preferences/goods", "goodsTypes", GoodsType.ITABAG.name, GoodsType.UCHIWA.name,
        "굿즈 취향이 성공적으로 저장되었습니다.", "member_goods_preference", "goods_type"
    ),
    MOOD(
        "/api/v1/preferences/mood", "moodTypes", MoodType.COZY.name, MoodType.KITSCH.name,
        "분위기 취향이 성공적으로 저장되었습니다.", "member_mood_preference", "mood_type"
    );

    val storedValuesSql: String
        get() = "SELECT $column FROM $table WHERE member_id = ?"

    val responsePath: String
        get() = "data.$bodyField"

    fun body(vararg values: String?): Map<String, List<String?>> = mapOf(bodyField to values.toList())
}
