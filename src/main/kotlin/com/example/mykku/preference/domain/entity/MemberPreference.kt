package com.example.mykku.preference.domain.entity

import com.example.mykku.preference.domain.vo.PreferenceId

class MemberPreference<T : Enum<T>> private constructor(
    val id: PreferenceId,
    val memberId: Long,
    val type: T
) {
    companion object {
        fun <T : Enum<T>> create(memberId: Long, type: T): MemberPreference<T> =
            MemberPreference(PreferenceId(0), memberId, type)

        fun <T : Enum<T>> reconstitute(id: PreferenceId, memberId: Long, type: T): MemberPreference<T> =
            MemberPreference(id, memberId, type)
    }
}
