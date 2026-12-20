package com.example.mykku.preference.domain

import com.example.mykku.preference.domain.entity.MemberPreference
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
    fun `create`(category: Category) = category.accept(object : TypesCheck {
        override fun <T : Enum<T>> run(types: List<T>) = types.forEach { type ->
            assertThat(fields(MemberPreference.create(3L, type))).isEqualTo(Triple(PreferenceId(0), 3L, type))
        }
    })

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(Category::class)
    @DisplayName("reconstitute는 모든 값에 대해 저장된 id·회원 id·값을 그대로 복원한다")
    fun `reconstitute`(category: Category) = category.accept(object : TypesCheck {
        override fun <T : Enum<T>> run(types: List<T>) = types.forEach { type ->
            val id = PreferenceId(type.ordinal + 42L)
            val memberId = type.ordinal + 1L
            assertThat(fields(MemberPreference.reconstitute(id, memberId, type))).isEqualTo(Triple(id, memberId, type))
        }
    })

    private fun <T : Enum<T>> fields(preference: MemberPreference<T>) =
        Triple(preference.id, preference.memberPk, preference.type)

    interface TypesCheck {
        fun <T : Enum<T>> run(types: List<T>)
    }

    enum class Category {
        GENRE {
            override fun accept(check: TypesCheck) = check.run(GenreType.entries)
        },
        GOODS {
            override fun accept(check: TypesCheck) = check.run(GoodsType.entries)
        },
        MOOD {
            override fun accept(check: TypesCheck) = check.run(MoodType.entries)
        };

        abstract fun accept(check: TypesCheck)
    }
}
