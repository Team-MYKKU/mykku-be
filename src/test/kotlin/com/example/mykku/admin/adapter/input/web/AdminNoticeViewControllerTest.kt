package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.controller.AdminNoticeViewController
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.notice.adapter.output.persistence.entity.NoticeJpaEntity
import com.example.mykku.util.NoticeSeedTime.SEED_TIME
import com.example.mykku.notice.adapter.output.persistence.repository.NoticeJpaRepository
import com.example.mykku.notice.application.dto.AdminNoticePageResult
import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.notice.exception.NoticeErrorCode
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.endsWith
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.ui.ExtendedModelMap
import java.time.LocalDateTime

@DisplayName("AdminNoticeViewController 통합 테스트(템플릿을 그리기 전 단계: 모델·인증·검증·없는 공지)")
class AdminNoticeViewControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var controller: AdminNoticeViewController

    @Autowired
    private lateinit var noticeJpaRepository: NoticeJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("목록 모델은 실제 DB에서 id 내림차순 쪽을 담고, 보이는 고정 수는 비공개·미래 게시·고정 아닌 공지를 세지 않는다")
    fun `목록 모델 - 실제 DB`() {
        val ids = listOf(
            save(NoticeStatus.PUBLISHED, PAST, pinned = true),
            save(NoticeStatus.DRAFT, null, pinned = true),
            save(NoticeStatus.PUBLISHED, PAST, pinned = false),
            save(NoticeStatus.PUBLISHED, PAST, pinned = true)
        )
        insertFuturePinned()
        val model = ExtendedModelMap()

        assertThat(controller.listPage(0, 20, model)).isEqualTo("admin/notice/list")

        val notices = model["notices"] as AdminNoticePageResult
        assertThat(notices.content.map { it.id }.drop(1)).containsExactlyElementsOf(ids.reversed())
        assertThat(model).containsEntry("visiblePinnedCount", 2L)
    }

    @Test
    @DisplayName("수정 화면 모델은 실제 DB의 공지(상태·게시 시각 포함)다")
    fun `수정 화면 모델 - 실제 DB`() {
        val id = save(NoticeStatus.PUBLISHED, PAST, pinned = true)
        val model = ExtendedModelMap()

        assertThat(controller.editPage(id, model)).isEqualTo("admin/notice/edit")

        val notice = model["notice"] as AdminNoticeResult
        assertThat(listOf(notice.id, notice.status, notice.publishedAt, notice.isPinned))
            .containsExactly(id, NoticeStatus.PUBLISHED, PAST, true)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["/admin/notice", "/admin/notice/create", "/admin/notice/1/edit"])
    @DisplayName("세션 없이 열면 로그인 화면으로 302 리다이렉트된다")
    fun `세션 없음은 302`(path: String) {
        RestAssured.given().redirects().follow(false)
            .`when`().get(path)
            .then().statusCode(302).header("Location", endsWith("/admin/login"))
    }

    @ParameterizedTest(name = "{displayName} [page={0}, size={1}]")
    @CsvSource("-1, 20, C103", "0, 0, C104", "0, 1001, C104", "2147484, 1000, C103", "2147483647, 2, C103")
    @DisplayName(
        "목록의 page·size는 PageableValidator 규칙으로 검사해 400 JSON C103·C104이고, " +
            "offset(page×size)이 int 범위를 넘는 page도 500이 아니라 C103이다"
    )
    fun `목록 page size 검증`(page: String, size: String, code: String) {
        val response = RestAssured.given().sessionId(adminSessionId).queryParam("page", page).queryParam("size", size)
            .`when`().get("/admin/notice")

        val errorCode = CommonErrorCode.entries.single { it.code == code }
        ErrorResponseBytes.assertExact(response, errorCode)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["999999", "0", "-1"])
    @DisplayName("다른 공지가 있어도 없는 id의 수정 화면은 404 JSON NT001이다")
    fun `없는 공지 수정 화면은 404`(noticeId: String) {
        save(NoticeStatus.DRAFT, null, pinned = false)

        ErrorResponseBytes.assertExact(edit(noticeId), NoticeErrorCode.NOTICE_NOT_FOUND)
    }

    @Test
    @DisplayName("숫자가 아닌 id의 수정 화면은 400 JSON C106이다")
    fun `숫자가 아닌 id는 C106`() {
        ErrorResponseBytes.assertExact(edit("abc"), CommonErrorCode.INVALID_PARAMETER_TYPE)
    }

    private fun edit(noticeId: String) = RestAssured.given().sessionId(adminSessionId).redirects().follow(false)
        .`when`().get("/admin/notice/$noticeId/edit")

    private fun save(status: NoticeStatus, publishedAt: LocalDateTime?, pinned: Boolean): Long {
        val entity = NoticeJpaEntity(
            title = "공지", content = "본문", status = status, isPinned = pinned, publishedAt = publishedAt,
            createdAt = SEED_TIME, updatedAt = SEED_TIME
        )
        return noticeJpaRepository.save(entity).id!!
    }

    private fun insertFuturePinned() {
        jdbcTemplate.update(
            "INSERT INTO notice (title, content, status, is_pinned, published_at, created_at, updated_at) " +
                "VALUES ('미래 고정', '본문', 'PUBLISHED', TRUE, DATE_ADD(NOW(6), INTERVAL 1 DAY), NOW(6), NOW(6))"
        )
    }

    private companion object {
        val PAST: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0, 0, 123_000)
    }
}
