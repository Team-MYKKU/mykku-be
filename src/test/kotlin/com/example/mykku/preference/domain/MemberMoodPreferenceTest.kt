package com.example.mykku.preference.domain

import com.example.mykku.preference.domain.entity.MemberMoodPreference
import com.example.mykku.preference.domain.vo.MoodType
import com.example.mykku.preference.domain.vo.PreferenceId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@DisplayName("MemberMoodPreference 도메인 엔티티 테스트")
class MemberMoodPreferenceTest {

    @Nested
    @DisplayName("create 메서드")
    inner class Create {

        @Test
        fun `정상적으로 분위기 선호도를 생성한다`() {
            val preference = MemberMoodPreference.create(
                memberId = 1L,
                moodType = MoodType.COZY
            )

            assertThat(preference.id).isEqualTo(PreferenceId(0))
            assertThat(preference.memberId).isEqualTo(1L)
            assertThat(preference.moodType).isEqualTo(MoodType.COZY)
        }

        @Test
        fun `모든 분위기 타입으로 생성할 수 있다`() {
            MoodType.entries.forEach { moodType ->
                val preference = MemberMoodPreference.create(
                    memberId = 3L,
                    moodType = moodType
                )

                assertThat(preference.moodType).isEqualTo(moodType)
            }
        }
    }

    @Nested
    @DisplayName("reconstitute 메서드")
    inner class Reconstitute {

        @Test
        fun `저장된 데이터로 MemberMoodPreference를 복원한다`() {

            val preference = MemberMoodPreference.reconstitute(
                id = PreferenceId(1L),
                memberId = 1L,
                moodType = MoodType.DECADENT
            )

            assertThat(preference.id).isEqualTo(PreferenceId(1L))
            assertThat(preference.memberId).isEqualTo(1L)
            assertThat(preference.moodType).isEqualTo(MoodType.DECADENT)
        }

        @Test
        fun `복원된 엔티티의 id는 PreferenceId Value Object로 래핑된다`() {
            val preference = MemberMoodPreference.reconstitute(
                id = PreferenceId(42L),
                memberId = 1L,
                moodType = MoodType.SILLY
            )

            assertThat(preference.id).isNotNull()
            assertThat(preference.id.value).isEqualTo(42L)
        }

        @Test
        fun `다양한 id 값으로 복원할 수 있다`() {

            val preference = MemberMoodPreference.reconstitute(
                id = PreferenceId(999L),
                memberId = 999L,
                moodType = MoodType.Y2K
            )

            assertThat(preference.id.value).isEqualTo(999L)
        }

        @Test
        fun `복원시 모든 분위기 타입을 사용할 수 있다`() {

            MoodType.entries.forEachIndexed { index, moodType ->
                val preference = MemberMoodPreference.reconstitute(
                    id = PreferenceId(index.toLong()),
                    memberId = index.toLong(),
                    moodType = moodType
                )

                assertThat(preference.moodType).isEqualTo(moodType)
            }
        }
    }
}
