package com.example.mykku.preference.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.preference.application.port.output.GenrePreferenceRepository
import com.example.mykku.preference.application.port.output.GoodsPreferenceRepository
import com.example.mykku.preference.application.port.output.MoodPreferenceRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("취향 3종 RepositoryAdapter 통합 테스트")
class PreferenceRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var genre: GenrePreferenceRepository

    @Autowired
    private lateinit var goods: GoodsPreferenceRepository

    @Autowired
    private lateinit var mood: MoodPreferenceRepository

    private val store by lazy { PreferenceStore(genre, goods, mood) }

    @Nested
    @DisplayName("saveAll 메서드")
    inner class SaveAll {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(PreferenceCategoryCase::class)
        @DisplayName("취향 목록을 저장하면 id가 매겨지고 값이 그대로 돌아온다")
        fun `목록 저장`(case: PreferenceCategoryCase) {
            val member = createAndSaveMember().id

            val saved = store.saveAll(case, listOf(member to case.types[0], member to case.types[1]))

            assertThat(saved).allSatisfy { assertThat(it.id).isNotEqualTo(0L) }
            assertThat(saved.map { it.type }).containsExactlyInAnyOrder(case.types[0], case.types[1])
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(PreferenceCategoryCase::class)
        @DisplayName("빈 목록을 저장하면 빈 목록을 반환한다")
        fun `빈 목록 저장`(case: PreferenceCategoryCase) {
            assertThat(store.saveAll(case, emptyList())).isEmpty()
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(PreferenceCategoryCase::class)
        @DisplayName("카테고리의 모든 값을 저장할 수 있다")
        fun `모든 값 저장`(case: PreferenceCategoryCase) {
            val member = createAndSaveMember().id

            val saved = store.saveAll(case, case.types.map { member to it })

            assertThat(saved.map { it.type }).containsExactlyInAnyOrderElementsOf(case.types)
        }
    }

    @Nested
    @DisplayName("findByMemberId 메서드")
    inner class FindByMemberId {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(PreferenceCategoryCase::class)
        @DisplayName("회원의 취향 목록을 조회하고, 다른 회원의 취향은 섞이지 않는다")
        fun `회원별 조회와 격리`(case: PreferenceCategoryCase) {
            val (first, second) = twoMembers()
            store.saveAll(case, listOf(first to case.types[0], first to case.types[1]))
            store.saveAll(case, listOf(second to case.types[2]))

            val found = store.findByMemberId(case, first)

            assertThat(found.map { it.memberId }).containsOnly(first)
            assertThat(found.map { it.type }).containsExactlyInAnyOrder(case.types[0], case.types[1])
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(PreferenceCategoryCase::class)
        @DisplayName("취향이 없는 회원은 빈 목록이다")
        fun `취향 없는 회원`(case: PreferenceCategoryCase) {
            assertThat(store.findByMemberId(case, createAndSaveMember().id)).isEmpty()
        }
    }

    @Nested
    @DisplayName("deleteByMemberId 메서드")
    inner class DeleteByMemberId {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(PreferenceCategoryCase::class)
        @DisplayName("회원의 취향을 모두 지우고, 다른 회원의 취향은 남긴다")
        fun `회원별 삭제와 격리`(case: PreferenceCategoryCase) {
            val (first, second) = twoMembers()
            store.saveAll(case, listOf(first to case.types[0], first to case.types[1]))
            store.saveAll(case, listOf(second to case.types[1]))

            store.deleteByMemberId(case, first)

            assertThat(store.findByMemberId(case, first)).isEmpty()
            assertThat(store.findByMemberId(case, second).map { it.type }).containsExactly(case.types[1])
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(PreferenceCategoryCase::class)
        @DisplayName("취향이 없는 회원을 지워도 예외가 나지 않는다")
        fun `취향 없는 회원 삭제`(case: PreferenceCategoryCase) {
            val member = createAndSaveMember().id

            store.deleteByMemberId(case, member)

            assertThat(store.findByMemberId(case, member)).isEmpty()
        }
    }

    private fun twoMembers(): Pair<Long, Long> {
        val first = createAndSaveMember(memberId = "pref_m1", email = "member1@test.com", socialId = "member1_s")
        val second = createAndSaveMember(memberId = "pref_m2", email = "member2@test.com", socialId = "member2_s")
        return first.id to second.id
    }
}
