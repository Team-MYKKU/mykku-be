package com.example.mykku.preference.domain

import com.example.mykku.preference.domain.entity.MemberGenrePreference
import com.example.mykku.preference.domain.vo.GenreType
import com.example.mykku.preference.domain.vo.PreferenceId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@DisplayName("MemberGenrePreference 도메인 엔티티 테스트")
class MemberGenrePreferenceTest {

    @Nested
    @DisplayName("create 메서드")
    inner class Create {

        @Test
        fun `정상적으로 장르 선호도를 생성한다`() {
            val preference = MemberGenrePreference.create(
                memberId = 1L,
                genreType = GenreType.KPOP
            )

            assertThat(preference.id).isEqualTo(PreferenceId(0))
            assertThat(preference.memberId).isEqualTo(1L)
            assertThat(preference.genreType).isEqualTo(GenreType.KPOP)
        }

        @Test
        fun `모든 장르 타입으로 생성할 수 있다`() {
            GenreType.entries.forEach { genreType ->
                val preference = MemberGenrePreference.create(
                    memberId = 3L,
                    genreType = genreType
                )

                assertThat(preference.genreType).isEqualTo(genreType)
            }
        }
    }

    @Nested
    @DisplayName("reconstitute 메서드")
    inner class Reconstitute {

        @Test
        fun `저장된 데이터로 MemberGenrePreference를 복원한다`() {

            val preference = MemberGenrePreference.reconstitute(
                id = PreferenceId(1L),
                memberId = 1L,
                genreType = GenreType.GAME_ESPORTS
            )

            assertThat(preference.id).isEqualTo(PreferenceId(1L))
            assertThat(preference.memberId).isEqualTo(1L)
            assertThat(preference.genreType).isEqualTo(GenreType.GAME_ESPORTS)
        }

        @Test
        fun `복원된 엔티티의 id는 PreferenceId Value Object로 래핑된다`() {
            val preference = MemberGenrePreference.reconstitute(
                id = PreferenceId(42L),
                memberId = 1L,
                genreType = GenreType.DRAMA_MOVIE
            )

            assertThat(preference.id).isNotNull()
            assertThat(preference.id.value).isEqualTo(42L)
        }

        @Test
        fun `다양한 id 값으로 복원할 수 있다`() {

            val preference = MemberGenrePreference.reconstitute(
                id = PreferenceId(999L),
                memberId = 999L,
                genreType = GenreType.THEATER_MUSICAL
            )

            assertThat(preference.id.value).isEqualTo(999L)
        }

        @Test
        fun `복원시 모든 장르 타입을 사용할 수 있다`() {

            GenreType.entries.forEachIndexed { index, genreType ->
                val preference = MemberGenrePreference.reconstitute(
                    id = PreferenceId(index.toLong()),
                    memberId = index.toLong(),
                    genreType = genreType
                )

                assertThat(preference.genreType).isEqualTo(genreType)
            }
        }
    }
}
