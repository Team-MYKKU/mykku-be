package com.example.mykku.preference.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.preference.application.port.output.GenrePreferenceRepository
import com.example.mykku.preference.application.port.output.GoodsPreferenceRepository
import com.example.mykku.preference.application.port.output.MoodPreferenceRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("취향 saveAll의 소유자 혼합 목록 현재 동작 (P35-① MAINT-51 기준)")
class PreferenceSaveAllOwnerCurrentBehaviorTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var genre: GenrePreferenceRepository

    @Autowired
    private lateinit var goods: GoodsPreferenceRepository

    @Autowired
    private lateinit var mood: MoodPreferenceRepository

    private val store by lazy { PreferenceStore(genre, goods, mood) }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceCategoryCase::class)
    @DisplayName("현재 동작 - 두 회원의 취향을 한 목록으로 넘기면 모두 첫 원소의 회원 행으로 저장된다")
    fun `현재 동작 - 혼합 목록은 첫 원소의 회원으로 저장된다`(case: PreferenceCategoryCase) {
        val first = createAndSaveMember(memberId = "owner_m1", email = "owner1@test.com", socialId = "owner1_s").id
        val second = createAndSaveMember(memberId = "owner_m2", email = "owner2@test.com", socialId = "owner2_s").id

        store.saveAll(case, listOf(first to case.types[0], second to case.types[1]))
        flushAndClear()

        assertThat(store.findByMemberId(case, first).map { it.type })
            .containsExactlyInAnyOrder(case.types[0], case.types[1])
        assertThat(store.findByMemberId(case, second)).isEmpty()
    }
}
