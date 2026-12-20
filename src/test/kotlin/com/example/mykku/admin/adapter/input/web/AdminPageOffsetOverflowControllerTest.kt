package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDateTime

@DisplayName("어드민 목록 - page×size가 Int 최대값을 넘으면 같은 검증기의 400 C103 JSON이고 바로 아래 page는 그대로다 (BUG-11)")
class AdminPageOffsetOverflowControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    private lateinit var adminSessionId: String
    private lateinit var ids: Map<Target, Long>

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        ids = mapOf(
            Target.NONE to 0L,
            Target.BOARD to createAndSaveBoard().id!!,
            Target.CONTEST to saveContest().id!!,
            Target.MISSING to MISSING_ID
        )
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(AdminList::class)
    fun `page×size가 Int 최대값을 넘으면 400 C103 JSON이다`(list: AdminList) {
        ErrorResponseBytes.assertExact(request(list, FIRST_OVERFLOW_PAGE), CommonErrorCode.INVALID_PAGE_NUMBER)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(AdminList::class)
    fun `바로 아래 page는 지금 응답 그대로다`(list: AdminList) {
        assertThat(request(list, LARGEST_SAFE_PAGE).statusCode).isEqualTo(list.safePageStatus)
    }

    @Test
    fun `참여작 목록은 콘테스트 존재 검사가 검증기보다 먼저라 없는 콘테스트면 넘쳐도 404 CN001이다`() {
        val response = page("/admin/contest/$MISSING_ID/participants", FIRST_OVERFLOW_PAGE)

        ErrorResponseBytes.assertExact(response, ContestErrorCode.CONTEST_NOT_FOUND)
    }

    private fun request(list: AdminList, page: Int): Response =
        page(list.path.replace("{id}", ids.getValue(list.target).toString()), page)

    private fun page(path: String, page: Int): Response =
        RestAssured.given()
            .sessionId(adminSessionId)
            .queryParam("page", page)
            .queryParam("size", OVERFLOW_SIZE)
            .`when`()
            .get(path)

    private fun saveContest(): ContestJpaEntity = contestJpaRepository.save(
        ContestJpaEntity(
            title = "넘침 콘테스트",
            startedAt = LocalDateTime.of(2001, 1, 1, 0, 0),
            expiredAt = LocalDateTime.of(2099, 12, 31, 23, 59),
            status = ContestStatusType.ACTIVE,
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
    )

    enum class Target { NONE, BOARD, CONTEST, MISSING }

    enum class AdminList(val path: String, val target: Target, val safePageStatus: Int) {
        BOARD_FEEDS("/admin/board/{id}/feeds", Target.BOARD, 200),
        MISSING_BOARD_FEEDS("/admin/board/{id}/feeds", Target.MISSING, 404),
        MISSING_EVENT_ENTRANTS("/admin/event/{id}/entrants", Target.MISSING, 404),
        REPORT_API("/admin/api/v1/reports", Target.NONE, 200),
        REPORT_PAGE("/admin/report", Target.NONE, 200),
        CONTEST_PAGE("/admin/contest", Target.NONE, 200),
        CONTEST_PARTICIPANTS("/admin/contest/{id}/participants", Target.CONTEST, 200),
        EVENT_PAGE("/admin/event", Target.NONE, 200),
        MEMBER_PAGE("/admin/member", Target.NONE, 200)
    }

    private companion object {
        const val FIRST_OVERFLOW_PAGE = 2_147_484
        const val LARGEST_SAFE_PAGE = 2_147_483
        const val OVERFLOW_SIZE = 1000
        const val MISSING_ID = 999_999L
    }
}
