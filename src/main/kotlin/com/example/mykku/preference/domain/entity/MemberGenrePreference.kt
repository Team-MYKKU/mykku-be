package com.example.mykku.preference.domain.entity

import com.example.mykku.preference.domain.vo.GenreType
import com.example.mykku.preference.domain.vo.PreferenceId

class MemberGenrePreference private constructor(
    val id: PreferenceId,
    val memberId: Long,
    val genreType: GenreType
) {
    companion object {
        fun create(
            memberId: Long,
            genreType: GenreType
        ): MemberGenrePreference {
            return MemberGenrePreference(
                id = PreferenceId(0),
                memberId = memberId,
                genreType = genreType
            )
        }

        fun reconstitute(
            id: PreferenceId,
            memberId: Long,
            genreType: GenreType
        ): MemberGenrePreference {
            return MemberGenrePreference(
                id = id,
                memberId = memberId,
                genreType = genreType
            )
        }
    }
}
