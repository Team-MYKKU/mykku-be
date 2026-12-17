package com.example.mykku.preference.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.preference.application.port.output.PreferenceRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("취향 saveAll은 한 회원의 취향만 받는다 (MAINT-51)")
class PreferenceSaveAllOwnerTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var repositories: List<PreferenceRepository<*>>

    private val store by lazy { PreferenceStore(repositories) }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceCategoryCase::class)
    @DisplayName("두 회원의 취향을 한 목록으로 넘기면 IllegalArgumentException이고 아무것도 저장하지 않는다")
    fun `혼합 목록은 거부하고 저장하지 않는다`(case: PreferenceCategoryCase) {
        val first = createAndSaveMember(memberId = "owner_m1", email = "owner1@test.com", socialId = "owner1_s").id
        val second = createAndSaveMember(memberId = "owner_m2", email = "owner2@test.com", socialId = "owner2_s").id

        assertThatThrownBy { store.saveAll(case, listOf(first to case.types[0], second to case.types[1])) }
            .isInstanceOf(IllegalArgumentException::class.java)
        flushAndClear()

        assertThat(store.findByMemberId(case, first)).isEmpty()
        assertThat(store.findByMemberId(case, second)).isEmpty()
    }
}
