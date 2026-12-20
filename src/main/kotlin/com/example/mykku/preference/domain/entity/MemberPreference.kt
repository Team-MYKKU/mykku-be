package com.example.mykku.preference.domain.entity

import com.example.mykku.preference.domain.vo.PreferenceId

class MemberPreference<T : Enum<T>> private constructor(
    val id: PreferenceId,
    val memberPk: Long,
    val type: T
) {
    companion object {
        fun <T : Enum<T>> create(memberPk: Long, type: T): MemberPreference<T> =
            MemberPreference(PreferenceId(0), memberPk, type)

        fun <T : Enum<T>> reconstitute(id: PreferenceId, memberPk: Long, type: T): MemberPreference<T> =
            MemberPreference(id, memberPk, type)
    }
}
