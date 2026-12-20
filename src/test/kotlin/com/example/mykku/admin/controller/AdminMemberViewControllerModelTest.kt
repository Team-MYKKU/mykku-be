package com.example.mykku.admin.controller

import com.example.mykku.member.application.dto.ListTestersQuery
import com.example.mykku.member.application.dto.MemberSearchItemResult
import com.example.mykku.member.application.dto.PagedMemberSearchResult
import com.example.mykku.member.application.dto.SearchMembersQuery
import com.example.mykku.member.application.dto.TesterResult
import com.example.mykku.member.application.port.input.ListTestersUseCase
import com.example.mykku.member.application.port.input.SearchMembersUseCase
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.policy.MemberLimits
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.expression.spel.standard.SpelExpressionParser
import org.springframework.expression.spel.support.StandardEvaluationContext
import org.springframework.ui.ExtendedModelMap
import java.time.LocalDateTime

@DisplayName("어드민 회원 목록 화면 - 테스터 모델 단위 테스트")
class AdminMemberViewControllerModelTest {

    private val searchMembersUseCase: SearchMembersUseCase = mock()
    private val listTestersUseCase: ListTestersUseCase = mock()
    private val controller = AdminMemberViewController(searchMembersUseCase, listTestersUseCase)

    @Test
    @DisplayName("목록은 검색 결과·검색어와 함께 그 쪽 회원 중 테스터의 PK 집합과 상한(100)까지의 테스터 패널을 넘긴다")
    fun `목록 모델`() {
        val members = page(item(1L, isTester = false), item(2L, isTester = true), item(5L, isTester = true))
        val testers = listOf(TesterResult(2L, "m2", "닉2", true), TesterResult(9L, "m9", "닉9", true))
        whenever(searchMembersUseCase.search(SearchMembersQuery(" 키워드 ", 0, 20))).thenReturn(members)
        whenever(listTestersUseCase.execute(ListTestersQuery(MemberLimits.TESTER_PANEL_LIMIT))).thenReturn(testers)
        val model = ExtendedModelMap()

        val view = controller.listPage(" 키워드 ", 0, 20, model)

        assertThat(view).isEqualTo("admin/member/list")
        assertThat(model).containsEntry("members", members).containsEntry("keyword", "키워드")
            .containsEntry("testerMemberPks", setOf(2L, 5L)).containsEntry("testers", testers)
        assertThat(MemberLimits.TESTER_PANEL_LIMIT).isEqualTo(100)
    }

    @Test
    @DisplayName("그 쪽에 테스터가 없으면 testerMemberPks는 빈 집합이다")
    fun `테스터 없는 쪽`() {
        val members = page(item(1L, isTester = false))
        whenever(searchMembersUseCase.search(SearchMembersQuery(null, 0, 20))).thenReturn(members)
        whenever(listTestersUseCase.execute(ListTestersQuery(MemberLimits.TESTER_PANEL_LIMIT))).thenReturn(emptyList())
        val model = ExtendedModelMap()

        controller.listPage(null, 0, 20, model)

        assertThat(model).containsEntry("testerMemberPks", emptySet<Long>()).containsEntry("testers", emptyList<Any>())
    }

    @ParameterizedTest(name = "테스터 {0}명")
    @ValueSource(longs = [0, 1, 2])
    @DisplayName("testerMemberPks는 테스터 수와 상관없이 화면 SpEL의 contains(회원 PK)로 읽힌다(Kotlin 빈 집합은 SpEL이 부르지 못한다)")
    fun `화면 SpEL contains`(testerCount: Long) {
        val members = page(*(1L..3L).map { item(it, isTester = it <= testerCount) }.toTypedArray())
        whenever(searchMembersUseCase.search(SearchMembersQuery(null, 0, 20))).thenReturn(members)
        whenever(listTestersUseCase.execute(ListTestersQuery(MemberLimits.TESTER_PANEL_LIMIT))).thenReturn(emptyList())
        val model = ExtendedModelMap()
        controller.listPage(null, 0, 20, model)

        val context = StandardEvaluationContext().apply { setVariable("pks", model["testerMemberPks"]) }
        val found = (1L..3L).map { SpelExpressionParser().parseExpression("#pks.contains(${it}L)").getValue(context) }

        assertThat(found).containsExactlyElementsOf((1L..3L).map { it <= testerCount })
    }

    private fun item(id: Long, isTester: Boolean) = MemberSearchItemResult(
        id = id, memberId = "m$id", nickname = "닉$id", email = "m$id@example.com", provider = SocialProvider.GOOGLE,
        profileComplete = true, createdAt = LocalDateTime.of(2026, 12, 1, 9, 0), isTester = isTester
    )

    private fun page(vararg items: MemberSearchItemResult) = PagedMemberSearchResult(
        content = items.toList(), page = 0, size = 20, totalElements = items.size.toLong(), totalPages = 1,
        isLast = true
    )
}
