package com.example.mykku.preference.domain

import com.example.mykku.preference.domain.entity.MemberGoodsPreference
import com.example.mykku.preference.domain.vo.GoodsType
import com.example.mykku.preference.domain.vo.PreferenceId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@DisplayName("MemberGoodsPreference 도메인 엔티티 테스트")
class MemberGoodsPreferenceTest {

    @Nested
    @DisplayName("create 메서드")
    inner class Create {

        @Test
        fun `정상적으로 굿즈 선호도를 생성한다`() {
            val preference = MemberGoodsPreference.create(
                memberId = 1L,
                goodsType = GoodsType.PHOTOCARD_HOLDER
            )

            assertThat(preference.id).isEqualTo(PreferenceId(0))
            assertThat(preference.memberId).isEqualTo(1L)
            assertThat(preference.goodsType).isEqualTo(GoodsType.PHOTOCARD_HOLDER)
        }

        @Test
        fun `모든 굿즈 타입으로 생성할 수 있다`() {
            GoodsType.entries.forEach { goodsType ->
                val preference = MemberGoodsPreference.create(
                    memberId = 3L,
                    goodsType = goodsType
                )

                assertThat(preference.goodsType).isEqualTo(goodsType)
            }
        }
    }

    @Nested
    @DisplayName("reconstitute 메서드")
    inner class Reconstitute {

        @Test
        fun `저장된 데이터로 MemberGoodsPreference를 복원한다`() {

            val preference = MemberGoodsPreference.reconstitute(
                id = PreferenceId(1L),
                memberId = 1L,
                goodsType = GoodsType.ITABAG
            )

            assertThat(preference.id).isEqualTo(PreferenceId(1L))
            assertThat(preference.memberId).isEqualTo(1L)
            assertThat(preference.goodsType).isEqualTo(GoodsType.ITABAG)
        }

        @Test
        fun `복원된 엔티티의 id는 PreferenceId Value Object로 래핑된다`() {
            val preference = MemberGoodsPreference.reconstitute(
                id = PreferenceId(42L),
                memberId = 1L,
                goodsType = GoodsType.UCHIWA
            )

            assertThat(preference.id).isNotNull()
            assertThat(preference.id.value).isEqualTo(42L)
        }

        @Test
        fun `다양한 id 값으로 복원할 수 있다`() {

            val preference = MemberGoodsPreference.reconstitute(
                id = PreferenceId(999L),
                memberId = 999L,
                goodsType = GoodsType.DIARY_DECO
            )

            assertThat(preference.id.value).isEqualTo(999L)
        }

        @Test
        fun `복원시 모든 굿즈 타입을 사용할 수 있다`() {

            GoodsType.entries.forEachIndexed { index, goodsType ->
                val preference = MemberGoodsPreference.reconstitute(
                    id = PreferenceId(index.toLong()),
                    memberId = index.toLong(),
                    goodsType = goodsType
                )

                assertThat(preference.goodsType).isEqualTo(goodsType)
            }
        }
    }
}
