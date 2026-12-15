package com.example.mykku.preference.domain.entity

import com.example.mykku.preference.domain.vo.MoodType
import com.example.mykku.preference.domain.vo.PreferenceId

class MemberMoodPreference private constructor(
    val id: PreferenceId,
    val memberId: Long,
    val moodType: MoodType
) {
    companion object {
        fun create(
            memberId: Long,
            moodType: MoodType
        ): MemberMoodPreference {
            return MemberMoodPreference(
                id = PreferenceId(0),
                memberId = memberId,
                moodType = moodType
            )
        }

        fun reconstitute(
            id: PreferenceId,
            memberId: Long,
            moodType: MoodType
        ): MemberMoodPreference {
            return MemberMoodPreference(
                id = id,
                memberId = memberId,
                moodType = moodType
            )
        }
    }
}
