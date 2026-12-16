package com.example.mykku.preference.domain

import com.example.mykku.preference.domain.entity.MemberGenrePreference
import com.example.mykku.preference.domain.entity.MemberGoodsPreference
import com.example.mykku.preference.domain.entity.MemberMoodPreference
import com.example.mykku.preference.domain.vo.GenreType
import com.example.mykku.preference.domain.vo.GoodsType
import com.example.mykku.preference.domain.vo.MoodType
import com.example.mykku.preference.domain.vo.PreferenceId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

@DisplayName("취향 3종 도메인 엔티티 테스트")
class MemberPreferenceTest {

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(Category::class)
    @DisplayName("create는 모든 값에 대해 id 0과 회원 id, 값을 가진 취향을 만든다")
    fun `create`(category: Category) {
        category.types.forEach { type ->
            assertThat(category.create(3L, type)).isEqualTo(Triple(PreferenceId(0), 3L, type))
        }
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(Category::class)
    @DisplayName("reconstitute는 모든 값에 대해 저장된 id·회원 id·값을 그대로 복원한다")
    fun `reconstitute`(category: Category) {
        category.types.forEachIndexed { index, type ->
            val id = PreferenceId(index + 42L)
            assertThat(category.reconstitute(id, index + 1L, type)).isEqualTo(Triple(id, index + 1L, type))
        }
    }

    enum class Category(val types: List<Enum<*>>) {
        GENRE(GenreType.entries) {
            override fun create(memberId: Long, type: Enum<*>) =
                MemberGenrePreference.create(memberId, type as GenreType)
                    .let { Triple(it.id, it.memberId, it.genreType) }

            override fun reconstitute(id: PreferenceId, memberId: Long, type: Enum<*>) =
                MemberGenrePreference.reconstitute(id, memberId, type as GenreType)
                    .let { Triple(it.id, it.memberId, it.genreType) }
        },
        GOODS(GoodsType.entries) {
            override fun create(memberId: Long, type: Enum<*>) =
                MemberGoodsPreference.create(memberId, type as GoodsType)
                    .let { Triple(it.id, it.memberId, it.goodsType) }

            override fun reconstitute(id: PreferenceId, memberId: Long, type: Enum<*>) =
                MemberGoodsPreference.reconstitute(id, memberId, type as GoodsType)
                    .let { Triple(it.id, it.memberId, it.goodsType) }
        },
        MOOD(MoodType.entries) {
            override fun create(memberId: Long, type: Enum<*>) =
                MemberMoodPreference.create(memberId, type as MoodType)
                    .let { Triple(it.id, it.memberId, it.moodType) }

            override fun reconstitute(id: PreferenceId, memberId: Long, type: Enum<*>) =
                MemberMoodPreference.reconstitute(id, memberId, type as MoodType)
                    .let { Triple(it.id, it.memberId, it.moodType) }
        };

        abstract fun create(memberId: Long, type: Enum<*>): Triple<PreferenceId, Long, Enum<*>>
        abstract fun reconstitute(id: PreferenceId, memberId: Long, type: Enum<*>): Triple<PreferenceId, Long, Enum<*>>
    }
}
