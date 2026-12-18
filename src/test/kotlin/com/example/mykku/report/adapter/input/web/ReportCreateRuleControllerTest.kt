package com.example.mykku.report.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.report.adapter.output.persistence.entity.ReportJpaEntity
import com.example.mykku.report.adapter.output.persistence.repository.ReportJpaRepository
import com.example.mykku.report.domain.vo.ReportReason
import com.example.mykku.report.domain.vo.ReportStatus
import com.example.mykku.report.domain.vo.ReportTargetType
import com.example.mykku.report.exception.ReportErrorCode
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDateTime

@DisplayName("신고 접수의 대상별 분기와 검사 순서 통합 테스트")
class ReportCreateRuleControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var reportJpaRepository: ReportJpaRepository

    private lateinit var reporter: MemberJpaEntity
    private lateinit var feedAuthor: MemberJpaEntity
    private lateinit var commenter: MemberJpaEntity
    private lateinit var feed: FeedJpaEntity

    @BeforeEach
    fun setUp() {
        repeat(SPACER_MEMBER_COUNT) { saveMember("spacer$it") }
        reporter = saveMember("reporter")
        feedAuthor = saveMember("feedauthor")
        commenter = saveMember("commenter")
        feed = feedJpaRepository.save(
            FeedJpaEntity(title = "신고 대상 피드", content = "신고 대상 본문", board = createAndSaveBoard(), member = feedAuthor)
        )
    }

    @Test
    @DisplayName("댓글 신고 - 피드 작성자가 따로 있어도 댓글 작성자 본인이 신고하면 400 RP101이고 신고는 남지 않는다")
    fun `자기 피드 댓글 신고는 RP101이다`() {
        val comment = saveComment(commenter)

        postReport(commenter, request(ReportTargetType.FEED_COMMENT, comment.id!!))
            .statusCode(400)
            .body("code", equalTo(ReportErrorCode.CANNOT_REPORT_OWN_CONTENT.code))
        assertThat(reportJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName("댓글 신고 - 같은 ID의 피드가 있어도 그 ID의 댓글이 없으면 404 RP002이고 신고는 남지 않는다")
    fun `없는 피드 댓글 신고는 RP002다`() {
        postReport(reporter, request(ReportTargetType.FEED_COMMENT, feed.id!!))
            .statusCode(404)
            .body("code", equalTo(ReportErrorCode.REPORT_TARGET_NOT_FOUND.code))
        assertThat(reportJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName("댓글 신고 - 피드 작성자와 댓글 작성자가 다르면 targetMemberId는 댓글 작성자이고 DB에도 댓글 작성자로 남는다")
    fun `피드 댓글 신고의 피신고자는 댓글 작성자다`() {
        val comment = saveComment(commenter)

        postReport(reporter, request(ReportTargetType.FEED_COMMENT, comment.id!!))
            .statusCode(201)
            .body("data.reporterMemberId", equalTo(reporter.memberId))
            .body("data.targetMemberId", equalTo(commenter.memberId))
        assertThat(reportJpaRepository.findAll().single().targetMemberPk).isEqualTo(commenter.id)
    }

    @Test
    @DisplayName("게시글 신고 - 작성자가 탈퇴해 작성자가 비어 있는 피드도 201로 접수되고 targetMemberId는 null이다")
    fun `탈퇴한 작성자의 피드를 신고하면 targetMemberId가 null이다`() {
        withdraw(feedAuthor)

        postReport(reporter, request(ReportTargetType.FEED, feed.id!!))
            .statusCode(201)
            .body("data.reporterMemberId", equalTo(reporter.memberId))
            .body("data.targetMemberId", nullValue())
        assertThat(reportJpaRepository.findAll().single().targetMemberPk).isNull()
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(value = ReportStatus::class, names = ["RESOLVED", "REJECTED"])
    @DisplayName("게시글 신고 - 대상은 그대로 두고 신고만 처리된 뒤 같은 대상을 다시 신고하면 409 RP301이고 처리된 신고 하나만 남는다")
    fun `처리된 신고의 대상을 다시 신고하면 RP301이다`(status: ReportStatus) {
        val request = request(ReportTargetType.FEED, feed.id!!)
        postReport(reporter, request).statusCode(201)
        processAllReports(status)

        postReport(reporter, request)
            .statusCode(409)
            .body("code", equalTo(ReportErrorCode.ALREADY_REPORTED.code))
        assertThat(reportJpaRepository.findAll().map { it.status }).containsExactly(status)
    }

    @Test
    @DisplayName("게시글 신고 - 다른 회원이 이미 신고한 피드도 201로 접수되고 신고는 두 회원의 것 두 행이다")
    fun `다른 회원이 신고한 피드도 신고할 수 있다`() {
        val request = request(ReportTargetType.FEED, feed.id!!)
        postReport(commenter, request).statusCode(201)

        postReport(reporter, request)
            .statusCode(201)
            .body("data.reporterMemberId", equalTo(reporter.memberId))
        assertThat(reportJpaRepository.findAll().map { it.reporterPk })
            .containsExactlyInAnyOrder(commenter.id, reporter.id)
    }

    @Test
    @DisplayName("댓글 신고 - 같은 ID의 피드를 이미 신고했어도 그 ID의 댓글 신고는 201이고 신고는 FEED·FEED_COMMENT 두 행이다")
    fun `같은 ID의 피드를 신고했어도 그 ID의 댓글을 신고할 수 있다`() {
        val comment = saveComment(commenter)
        assertThat(comment.id).isEqualTo(feed.id)
        postReport(reporter, request(ReportTargetType.FEED, feed.id!!)).statusCode(201)

        postReport(reporter, request(ReportTargetType.FEED_COMMENT, comment.id!!))
            .statusCode(201)
            .body("data.targetMemberId", equalTo(commenter.memberId))
        assertThat(reportJpaRepository.findAll().map { it.targetType })
            .containsExactlyInAnyOrder(ReportTargetType.FEED, ReportTargetType.FEED_COMMENT)
    }

    @Test
    @DisplayName("댓글 신고 - 같은 댓글을 다시 신고하면 409 RP301이고 신고는 한 행 그대로다")
    fun `같은 댓글을 다시 신고하면 RP301이다`() {
        val request = request(ReportTargetType.FEED_COMMENT, saveComment(commenter).id!!)
        postReport(reporter, request).statusCode(201)

        assertError(postReport(reporter, request), ReportErrorCode.ALREADY_REPORTED)
        assertThat(reportJpaRepository.count()).isEqualTo(1)
    }

    @Test
    @DisplayName("게시글 신고 - detail이 501자면 400 C101이고 신고는 남지 않는다")
    fun `501자 상세 내용은 C101이다`() {
        val detail = "a".repeat(DETAIL_OVER_LIMIT)

        postReport(reporter, request(ReportTargetType.FEED, feed.id!!, detail = detail))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
        assertThat(reportJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName("게시글 신고 - detail이 501자면 400 C101 본문의 message가 '상세 내용은 500자 이하여야 합니다'와 바이트까지 같다")
    fun `501자 상세 내용의 C101 본문`() {
        val detail = "a".repeat(DETAIL_OVER_LIMIT)

        val body = postReport(reporter, request(ReportTargetType.FEED, feed.id!!, detail = detail))
            .statusCode(400)
            .extract().asByteArray()

        assertThat(String(body, Charsets.UTF_8)).isEqualTo(DETAIL_TOO_LONG_BODY)
        assertThat(reportJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName("게시글 신고 - detail 501자와 targetId 0을 함께 보내면 C101 message를 ', '로 나눈 집합이 두 검증 message다")
    fun `501자 상세 내용과 targetId 0의 C101 message`() {
        val detail = "a".repeat(DETAIL_OVER_LIMIT)

        val message = postReport(reporter, request(ReportTargetType.FEED, 0L, detail = detail))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .extract().jsonPath().getString("message")

        assertThat(message.split(", ")).containsExactlyInAnyOrder(DETAIL_TOO_LONG_MESSAGE, "신고 대상 ID는 양수여야 합니다")
    }

    @Test
    @DisplayName("게시글 신고 - 앞뒤 공백을 빼면 499자여도 원문이 501자면 400 C101이고 신고는 남지 않는다")
    fun `앞뒤 공백 포함 501자 상세 내용은 C101이다`() {
        val detail = " " + "a".repeat(DETAIL_OVER_LIMIT - 2) + " "

        postReport(reporter, request(ReportTargetType.FEED, feed.id!!, detail = detail))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
        assertThat(reportJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName("게시글 신고 - targetId가 0이면 400 C101이고 신고는 남지 않는다")
    fun `targetId 0은 C101이다`() {
        postReport(reporter, request(ReportTargetType.FEED, 0L))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
        assertThat(reportJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName("게시글 신고 - 타인이 쓴 아직 신고하지 않은 피드에 ETC와 공백만 있는 detail을 보내면 400 RP102이고 신고는 남지 않는다")
    fun `공백 상세 내용의 ETC 신고는 RP102다`() {
        postReport(reporter, request(ReportTargetType.FEED, feed.id!!, ReportReason.ETC, BLANK_DETAIL))
            .statusCode(400)
            .body("code", equalTo(ReportErrorCode.REPORT_DETAIL_REQUIRED.code))
        assertThat(reportJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName("검사 순서 - C101은 RP002보다, RP002·RP101·RP301은 공백 detail ETC의 RP102보다 먼저다")
    fun `신고 검사 순서는 C101 RP002 RP101 RP301 RP102다`() {
        postReport(reporter, request(ReportTargetType.FEED, feed.id!!)).statusCode(201)
        val tooLong = request(ReportTargetType.FEED, MISSING_ID, detail = "a".repeat(DETAIL_OVER_LIMIT))

        assertError(postReport(reporter, tooLong), CommonErrorCode.INVALID_INPUT)
        assertError(postReport(reporter, blankEtc(MISSING_ID)), ReportErrorCode.REPORT_TARGET_NOT_FOUND)
        assertError(postReport(feedAuthor, blankEtc(feed.id!!)), ReportErrorCode.CANNOT_REPORT_OWN_CONTENT)
        assertError(postReport(reporter, blankEtc(feed.id!!)), ReportErrorCode.ALREADY_REPORTED)
        assertThat(reportJpaRepository.count()).isEqualTo(1)
    }

    @Test
    @DisplayName("검사 순서 - 신고한 피드가 지워진 뒤 같은 신고를 다시 보내면 RP301이 아니라 404 RP002이고 신고는 한 행 그대로다")
    fun `신고한 뒤 지워진 피드의 재신고는 RP301보다 RP002가 먼저다`() {
        val request = request(ReportTargetType.FEED, feed.id!!)
        postReport(reporter, request).statusCode(201)
        feedJpaRepository.deleteById(feed.id!!)

        assertError(postReport(reporter, request), ReportErrorCode.REPORT_TARGET_NOT_FOUND)
        assertThat(reportJpaRepository.count()).isEqualTo(1)
    }

    @Test
    @DisplayName(
        "현재 동작(지금 API 쓰기 경로로는 생기지 않는 상태) - 검사 순서 - " +
            "자기 피드를 신고한 행이 있어도 본인 여부를 중복보다 먼저 봐 400 RP101이고 신고는 한 행 그대로다"
    )
    fun `현재 동작 - 지금 API 쓰기 경로로는 생기지 않는 상태 - 자기 피드를 신고한 행이 있어도 RP301보다 RP101이 먼저다`() {
        reportJpaRepository.save(ownFeedReport())

        assertError(
            postReport(feedAuthor, request(ReportTargetType.FEED, feed.id!!)),
            ReportErrorCode.CANNOT_REPORT_OWN_CONTENT
        )
        assertThat(reportJpaRepository.count()).isEqualTo(1)
    }

    private fun ownFeedReport(): ReportJpaEntity =
        ReportJpaEntity(
            reporterPk = feedAuthor.id,
            targetType = ReportTargetType.FEED,
            targetId = feed.id!!,
            targetMemberPk = feedAuthor.id,
            reason = ReportReason.SPAM,
            status = ReportStatus.PENDING
        )

    private fun assertError(response: ValidatableResponse, errorCode: DomainErrorCode) {
        response.statusCode(errorCode.status.value()).body("code", equalTo(errorCode.code))
    }

    private fun blankEtc(targetId: Long): CreateReportRequest =
        request(ReportTargetType.FEED, targetId, ReportReason.ETC, BLANK_DETAIL)

    private fun request(
        targetType: ReportTargetType,
        targetId: Long,
        reason: ReportReason = ReportReason.SPAM,
        detail: String? = null
    ): CreateReportRequest =
        CreateReportRequest(targetType = targetType, targetId = targetId, reason = reason, detail = detail)

    private fun postReport(member: MemberJpaEntity, request: CreateReportRequest): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/reports")
            .then()

    private fun processAllReports(status: ReportStatus) {
        val reports = reportJpaRepository.findAll()
        reports.forEach {
            it.status = status
            it.processedAt = LocalDateTime.now()
        }
        reportJpaRepository.saveAll(reports)
    }

    private fun saveComment(author: MemberJpaEntity): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "신고 대상 댓글", feed = feed, member = author))

    private fun saveMember(name: String): MemberJpaEntity =
        createAndSaveMember(memberId = name, email = "$name@example.com", socialId = "social-$name")

    private companion object {
        const val SPACER_MEMBER_COUNT = 5
        const val DETAIL_OVER_LIMIT = 501
        const val DETAIL_TOO_LONG_MESSAGE = "상세 내용은 500자 이하여야 합니다"
        const val DETAIL_TOO_LONG_BODY = """{"code":"C101","message":"$DETAIL_TOO_LONG_MESSAGE"}"""
        const val BLANK_DETAIL = "   "
        const val MISSING_ID = 999_999L
    }
}
