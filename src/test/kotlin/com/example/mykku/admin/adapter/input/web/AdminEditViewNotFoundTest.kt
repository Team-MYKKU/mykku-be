package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.fannote.exception.FanNoteErrorCode
import com.example.mykku.notice.adapter.output.persistence.entity.NoticeJpaEntity
import com.example.mykku.util.NoticeSeedTime.SEED_TIME
import com.example.mykku.notice.adapter.output.persistence.repository.NoticeJpaRepository
import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.notice.exception.NoticeErrorCode
import io.restassured.RestAssured
import io.restassured.http.ContentType
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("어드민 수정·당첨자 화면 없는 id 통합 테스트")
class AdminEditViewNotFoundTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var noticeJpaRepository: NoticeJpaRepository

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("다른 게시판이 있어도 없는 id의 게시판 수정 화면은 404 JSON BO001이다")
    fun `board editForm - 없는 id면 404 BO001`() {
        createAndSaveBoard(title = "다른 게시판")

        assertNotFoundJson("/admin/board/$MISSING_ID/edit", BoardErrorCode.BOARD_NOT_FOUND)
    }

    @Test
    @DisplayName("다른 콘테스트가 있어도 없는 id의 콘테스트 수정 화면은 404 JSON CN001이다")
    fun `contest editPage - 없는 id면 404 CN001`() {
        contestJpaRepository.save(
            ContestJpaEntity(
                title = "다른 콘테스트",
                startedAt = STARTED_AT,
                expiredAt = EXPIRED_AT,
                thumbnailUrl = THUMBNAIL
            )
        )

        assertNotFoundJson("/admin/contest/$MISSING_ID/edit", ContestErrorCode.CONTEST_NOT_FOUND)
    }

    @Test
    @DisplayName("다른 이벤트가 있어도 없는 id의 이벤트 수정 화면은 404 JSON EV001이다")
    fun `event editPage - 없는 id면 404 EV001`() {
        saveOtherEvent()

        assertNotFoundJson("/admin/event/$MISSING_ID/edit", EventErrorCode.EVENT_NOT_FOUND)
    }

    @Test
    @DisplayName("다른 이벤트가 있어도 없는 id의 이벤트 당첨자 화면은 404 JSON EV001이다")
    fun `event winnersPage - 없는 id면 404 EV001`() {
        saveOtherEvent()

        assertNotFoundJson("/admin/event/$MISSING_ID/winners", EventErrorCode.EVENT_NOT_FOUND)
    }

    @Test
    @DisplayName("다른 덕질노트가 있어도 없는 id의 덕질노트 수정 화면은 404 JSON FN001이다")
    fun `fannote editForm - 없는 id면 404 FN001`() {
        fanNoteJpaRepository.save(FanNoteJpaEntity(title = "다른 노트", productionDate = LocalDate.of(2025, 12, 1)))

        assertNotFoundJson("/admin/fannote/$MISSING_ID/edit", FanNoteErrorCode.FAN_NOTE_NOT_FOUND)
    }

    @Test
    @DisplayName("다른 데일리 메시지가 있어도 없는 id의 데일리 메시지 수정 화면은 404 JSON DM001이다")
    fun `dailymessage editPage - 없는 id면 404 DM001`() {
        dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "다른 메시지", content = "내용", date = LocalDate.of(2026, 1, 5))
        )

        assertNotFoundJson("/admin/dailymessage/$MISSING_ID/edit", DailyMessageErrorCode.DAILY_MESSAGE_NOT_FOUND)
    }

    @Test
    @DisplayName("다른 공지사항이 있어도 없는 id의 공지사항 수정 화면은 404 JSON NT001이다")
    fun `notice editPage - 없는 id면 404 NT001`() {
        noticeJpaRepository.save(
            NoticeJpaEntity(
                title = "다른 공지", content = "내용", status = NoticeStatus.DRAFT, isPinned = false, publishedAt = null,
                createdAt = SEED_TIME, updatedAt = SEED_TIME
            )
        )

        assertNotFoundJson("/admin/notice/$MISSING_ID/edit", NoticeErrorCode.NOTICE_NOT_FOUND)
    }

    private fun saveOtherEvent() {
        eventJpaRepository.save(
            EventJpaEntity(
                title = "다른 이벤트",
                startedAt = STARTED_AT,
                expiredAt = EXPIRED_AT,
                thumbnailUrl = THUMBNAIL
            )
        )
    }

    private fun assertNotFoundJson(path: String, errorCode: DomainErrorCode) {
        RestAssured.given()
            .sessionId(adminSessionId)
            .redirects().follow(false)
            .`when`()
            .get(path)
            .then()
            .statusCode(404)
            .contentType(ContentType.JSON)
            .body("code", equalTo(errorCode.code))
    }

    companion object {
        private const val MISSING_ID = 999999L
        private const val THUMBNAIL = "https://test-bucket.s3.amazonaws.com/thumb.jpg"
        private val STARTED_AT = LocalDateTime.of(2026, 1, 1, 0, 0)
        private val EXPIRED_AT = LocalDateTime.of(2026, 1, 31, 0, 0)
    }
}
