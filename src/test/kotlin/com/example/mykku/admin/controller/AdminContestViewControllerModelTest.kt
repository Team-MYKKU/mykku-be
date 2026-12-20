package com.example.mykku.admin.controller

import com.example.mykku.admin.service.AdminContestService
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.application.dto.ContestEditResult
import com.example.mykku.contest.application.dto.ContestListResult
import com.example.mykku.contest.application.dto.ContestParticipantsHeaderResult
import com.example.mykku.contest.application.dto.ContestParticipantsResult
import com.example.mykku.contest.application.dto.ContestWinnerAnnouncementResult
import com.example.mykku.contest.application.dto.GetContestDeletionSummariesQuery
import com.example.mykku.contest.application.dto.GetContestForEditQuery
import com.example.mykku.contest.application.dto.GetContestParticipantsQuery
import com.example.mykku.contest.application.dto.GetContestWinnerAnnouncementQuery
import com.example.mykku.contest.application.dto.PagedContestParticipantsResult
import com.example.mykku.contest.application.dto.PagedContestsResult
import com.example.mykku.contest.application.port.input.GetContestDeletionSummariesUseCase
import com.example.mykku.contest.application.port.input.GetContestForEditUseCase
import com.example.mykku.contest.application.port.input.GetContestParticipantsUseCase
import com.example.mykku.contest.application.port.input.GetContestWinnerAnnouncementUseCase
import com.example.mykku.contest.domain.vo.ContestListFilter
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.domain.vo.ContestWinnerStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.ui.ExtendedModelMap
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("어드민 콘테스트 화면 - 공개 상태 모델 단위 테스트")
class AdminContestViewControllerModelTest {

    private val adminContestService: AdminContestService = mock()
    private val getContestParticipantsUseCase: GetContestParticipantsUseCase = mock()
    private val getContestWinnerAnnouncementUseCase: GetContestWinnerAnnouncementUseCase = mock()
    private val getContestDeletionSummariesUseCase: GetContestDeletionSummariesUseCase = mock()
    private val getContestForEditUseCase: GetContestForEditUseCase = mock()
    private val controller = AdminContestViewController(
        adminContestService, getContestParticipantsUseCase, getContestWinnerAnnouncementUseCase,
        getContestDeletionSummariesUseCase, getContestForEditUseCase
    )

    @Test
    @DisplayName("목록은 쪽 결과의 공개 상태로 visibilityById를 만든다(추가 조회 없음)")
    fun `목록 공개 상태 모델`() {
        val contests = page(listItem(1L, ContentVisibility.TESTER_ONLY), listItem(2L, ContentVisibility.PUBLIC))
        whenever(adminContestService.findAll(0, 20, ContestListFilter.ALL)).thenReturn(contests)
        whenever(getContestDeletionSummariesUseCase.execute(GetContestDeletionSummariesQuery(listOf(1L, 2L))))
            .thenReturn(emptyMap())
        val model = ExtendedModelMap()

        assertThat(controller.listPage(0, 20, ContestListFilter.ALL, model)).isEqualTo("admin/contest/list")

        assertThat(model).containsEntry(
            "visibilityById", mapOf(1L to ContentVisibility.TESTER_ONLY, 2L to ContentVisibility.PUBLIC)
        )
    }

    @Test
    @DisplayName("작성 화면은 공개 상태 선택지를 비공개·테스터만·공개 순서로 넘긴다")
    fun `작성 화면 공개 상태 선택지`() {
        val model = ExtendedModelMap()

        assertThat(controller.createPage(model)).isEqualTo("admin/contest/create")

        assertThat(model["visibilityOptions"] as List<*>).containsExactly(
            ContentVisibility.PRIVATE, ContentVisibility.TESTER_ONLY, ContentVisibility.PUBLIC
        )
    }

    @Test
    @DisplayName("수정 화면은 수정 결과와 함께 contestVisibility를 넘긴다")
    fun `수정 화면 공개 상태 모델`() {
        val contest = editResult(ContentVisibility.PRIVATE)
        whenever(getContestForEditUseCase.execute(GetContestForEditQuery(7L))).thenReturn(contest)
        val model = ExtendedModelMap()

        assertThat(controller.editPage(7L, model)).isEqualTo("admin/contest/edit")

        assertThat(model).containsEntry("contest", contest)
            .containsEntry("contestVisibility", ContentVisibility.PRIVATE)
    }

    @Test
    @DisplayName("참여자 화면은 발표 공지를 어드민 보는 범위로 읽는다(숨긴 콘테스트도 404가 아니다)")
    fun `참여자 화면은 어드민 범위`() {
        val announcement = ContestWinnerAnnouncementResult(7L, "콘테스트", "공지", "내용", LocalDate.of(2026, 12, 1))
        whenever(getContestParticipantsUseCase.execute(GetContestParticipantsQuery(7L, 0, 20)))
            .thenReturn(participants())
        whenever(getContestWinnerAnnouncementUseCase.execute(GetContestWinnerAnnouncementQuery(7L, ViewerScope.ADMIN)))
            .thenReturn(announcement)
        val model = ExtendedModelMap()

        controller.participantsPage(7L, 0, 20, model)

        assertThat(model).containsEntry("announcement", announcement)
    }

    private fun listItem(id: Long, visibility: ContentVisibility) = ContestListResult(
        id = id, title = "콘테스트$id", subTitle = null, description = null, startedAt = AT, expiredAt = AT,
        status = ContestStatusType.ACTIVE, thumbnailUrl = "https://example.com/$id.jpg", tags = listOf("덕질"),
        winnerStatus = ContestWinnerStatus.PENDING, winnerRank = null, visibility = visibility
    )

    private fun page(vararg items: ContestListResult) = PagedContestsResult(
        content = items.toList(), page = 0, size = 20, totalElements = items.size.toLong(), totalPages = 1,
        isLast = true
    )

    private fun editResult(visibility: ContentVisibility) = ContestEditResult(
        id = 7L, title = "콘테스트", subTitle = null, description = null, startedAt = AT, expiredAt = AT,
        status = ContestStatusType.ACTIVE, thumbnailUrl = "https://example.com/7.jpg", imageUrls = emptyList(),
        tags = listOf("덕질"), visibility = visibility
    )

    private fun participants() = ContestParticipantsResult(
        contest = ContestParticipantsHeaderResult(7L, "콘테스트", AT, AT, ContestStatusType.ACTIVE, listOf("덕질"), false),
        currentWinners = emptyList(),
        participants = PagedContestParticipantsResult(emptyList(), 0, 20, 0, 0, true)
    )

    private companion object {
        val AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
