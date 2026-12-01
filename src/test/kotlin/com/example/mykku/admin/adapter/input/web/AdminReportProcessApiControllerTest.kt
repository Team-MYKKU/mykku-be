package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.report.adapter.input.web.ProcessReportRequest
import com.example.mykku.report.adapter.output.persistence.entity.ReportJpaEntity
import com.example.mykku.report.adapter.output.persistence.repository.ReportJpaRepository
import com.example.mykku.report.application.port.input.ProcessReportUseCase
import com.example.mykku.report.application.port.output.ReportRepository
import com.example.mykku.report.domain.entity.Report
import com.example.mykku.report.domain.vo.ReportReason
import com.example.mykku.report.domain.vo.ReportStatus
import com.example.mykku.report.domain.vo.ReportTargetType
import com.example.mykku.report.exception.ReportErrorCode
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.util.AopTestUtils
import org.springframework.test.util.ReflectionTestUtils
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.CopyOnWriteArrayList

@DisplayName("어드민 신고 처리 PATCH - 지금 200 본문 바이트·report SQL 횟수·RP001/RP302 응답 고정 (BUG-53 현재 동작)")
class AdminReportProcessApiControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var reportJpaRepository: ReportJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var processReportUseCase: ProcessReportUseCase

    private lateinit var reporter: MemberJpaEntity
    private lateinit var author: MemberJpaEntity
    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        createAndSaveMember(memberId = "decoymember", email = "decoy@example.com", socialId = "decoy")
        reporter = createAndSaveMember(memberId = REPORTER, email = "reporter@example.com", socialId = REPORTER)
        author = createAndSaveMember(memberId = AUTHOR, email = "author@example.com", socialId = AUTHOR)
        adminSessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("200 본문은 지금 필드 순서로 저장된 createdAt(소수부 그대로)과 저장 직전 메모리의 processedAt을 나노초까지 담는다(DB는 마이크로초)")
    fun `processReport - 200 본문 바이트는 저장된 createdAt과 이번 처리 시각을 지금 필드 순서로 담는다`() {
        val reportId = saveReports(ReportStatus.PENDING, processedAt = null)
        val before = LocalDateTime.now()

        val (response, processed) = withUpdateProcessedAt(PROCESSED_AT) { patchReport(reportId, ReportStatus.RESOLVED) }

        assertThat(processed.single()).isBetween(before, LocalDateTime.now())
        assertThat(response.statusCode()).isEqualTo(200)
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(bodyOf(response)).isEqualTo(expectedProcessedBody(reportId, PROCESSED_AT_JSON))
        assertThat(storedProcessedAt(reportId)).isNotEqualTo(PROCESSED_AT)
        assertThat(Duration.between(storedProcessedAt(reportId), PROCESSED_AT).abs())
            .isLessThan(Duration.ofNanos(NANOS_PER_MICRO))
    }

    @Test
    @DisplayName("처리 한 번에 report 테이블 SQL은 SELECT 1번과 커밋 때 UPDATE 1번이다(두 번째 조회는 1차 캐시에서 끝난다)")
    fun `processReport - report 테이블 SQL은 SELECT 1번 UPDATE 1번이다`() {
        val reportId = saveReports(ReportStatus.PENDING, processedAt = null)

        val (response, statements) = captureSql { patchReport(reportId, ReportStatus.REJECTED) }

        assertThat(response.statusCode()).isEqualTo(200)
        assertThat(reportStatementCounts(statements)).isEqualTo(mapOf("select" to 1, "update" to 1))
    }

    @Test
    @DisplayName("없는 신고 id와 0은 404 RP001 본문이고 신고 행이 그대로다")
    fun `processReport - 없는 신고와 0은 404 RP001이고 행이 그대로다`() {
        val reportId = saveReports(ReportStatus.PENDING, processedAt = null)
        val before = rowOf(reportId)

        listOf(reportId + MISSING_OFFSET, 0L).forEach { missingId ->
            assertErrorBody(patchReport(missingId, ReportStatus.RESOLVED), ReportErrorCode.REPORT_NOT_FOUND)
        }

        assertThat(rowOf(reportId)).isEqualTo(before)
    }

    @Test
    @DisplayName("이미 처리된 신고는 409 RP302 본문이고 상태·처리 시각·수정 시각이 그대로다")
    fun `processReport - 이미 처리된 신고는 409 RP302이고 행이 그대로다`() {
        val reportId = saveReports(ReportStatus.RESOLVED, processedAt = STORED_PROCESSED_AT)
        val before = rowOf(reportId)

        val response = patchReport(reportId, ReportStatus.REJECTED)

        assertErrorBody(response, ReportErrorCode.REPORT_ALREADY_PROCESSED)
        assertThat(rowOf(reportId)).isEqualTo(before)
        assertThat(before).containsEntry("status", ReportStatus.RESOLVED.name)
    }

    private fun saveReports(status: ReportStatus, processedAt: LocalDateTime?): Long {
        saveReport(DECOY_TARGET_ID, ReportStatus.PENDING, null)
        val reportId = saveReport(TARGET_ID, status, processedAt)
        jdbcTemplate.update(UPDATE_STORED_TIMES, STORED_CREATED_AT, STORED_UPDATED_AT, reportId)
        return reportId
    }

    private fun saveReport(targetId: Long, status: ReportStatus, processedAt: LocalDateTime?): Long =
        reportJpaRepository.save(
            ReportJpaEntity(
                reporterId = reporter.id, targetType = ReportTargetType.FEED, targetId = targetId,
                targetMemberId = author.id, reason = ReportReason.SPAM, detail = DETAIL,
                status = status, processedAt = processedAt
            )
        ).id!!

    private fun patchReport(reportId: Long, status: ReportStatus): ExtractableResponse<Response> =
        RestAssured.given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(ProcessReportRequest(status = status))
            .`when`()
            .patch("/admin/api/v1/reports/{reportId}", reportId)
            .then()
            .extract()

    private fun expectedProcessedBody(reportId: Long, processedAt: String): String = listOf(
        "\"id\":$reportId",
        "\"reporterMemberId\":\"$REPORTER\"",
        "\"targetType\":\"${ReportTargetType.FEED.name}\"",
        "\"targetTypeDescription\":\"${ReportTargetType.FEED.description}\"",
        "\"targetId\":$TARGET_ID",
        "\"targetMemberId\":\"$AUTHOR\"",
        "\"reason\":\"${ReportReason.SPAM.name}\"",
        "\"reasonDescription\":\"${ReportReason.SPAM.description}\"",
        "\"detail\":\"$DETAIL\"",
        "\"status\":\"${ReportStatus.RESOLVED.name}\"",
        "\"statusDescription\":\"${ReportStatus.RESOLVED.description}\"",
        "\"processedAt\":\"$processedAt\"",
        "\"createdAt\":\"$STORED_CREATED_AT_JSON\""
    ).joinToString(",", prefix = "{\"message\":\"$PROCESSED_MESSAGE\",\"data\":{", postfix = "}}")

    private fun assertErrorBody(response: ExtractableResponse<Response>, errorCode: ReportErrorCode) {
        assertThat(response.statusCode()).isEqualTo(errorCode.status.value())
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(bodyOf(response)).isEqualTo("""{"code":"${errorCode.code}","message":"${errorCode.message}"}""")
    }

    private fun bodyOf(response: ExtractableResponse<Response>): String = String(response.asByteArray(), Charsets.UTF_8)

    private fun <T> captureSql(action: () -> T): Pair<T, List<String>> {
        val logger = LoggerFactory.getLogger(SQL_LOGGER) as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val (level, additive) = logger.level to logger.isAdditive
        logger.addAppender(appender)
        logger.isAdditive = false
        logger.level = Level.DEBUG
        try {
            return action() to synchronized(appender) { appender.list.map { it.formattedMessage } }
        } finally {
            logger.level = level
            logger.isAdditive = additive
            logger.detachAppender(appender)
        }
    }

    private fun reportStatementCounts(statements: List<String>): Map<String, Int> = statements
        .map { it.trim().lowercase() }
        .filter { REPORT_TABLE.containsMatchIn(it) }
        .groupingBy { it.substringBefore(' ') }
        .eachCount()

    private fun <T> withUpdateProcessedAt(processedAt: LocalDateTime, call: () -> T): Pair<T, List<LocalDateTime?>> {
        val service = AopTestUtils.getTargetObject<ProcessReportUseCase>(processReportUseCase)
        val original = ReflectionTestUtils.getField(service, REPOSITORY_FIELD) as ReportRepository
        val observed = CopyOnWriteArrayList<LocalDateTime?>()
        ReflectionTestUtils.setField(service, REPOSITORY_FIELD, UpdateProcessedAt(original, processedAt, observed))
        try {
            return call() to observed.toList()
        } finally {
            ReflectionTestUtils.setField(service, REPOSITORY_FIELD, original)
        }
    }

    private fun storedProcessedAt(reportId: Long): LocalDateTime =
        jdbcTemplate.queryForObject(SELECT_PROCESSED_AT, LocalDateTime::class.java, reportId)!!

    private fun rowOf(reportId: Long): Map<String, Any?> = jdbcTemplate.queryForMap(SELECT_ROW, reportId)

    private class UpdateProcessedAt(
        private val delegate: ReportRepository,
        private val processedAt: LocalDateTime,
        private val observed: MutableList<LocalDateTime?>
    ) : ReportRepository by delegate {
        override fun update(report: Report): Report {
            observed.add(report.processedAt)
            return delegate.update(withProcessedAt(report, processedAt))
        }
    }

    private companion object {
        const val REPORTER = "reporter"
        const val AUTHOR = "author"
        const val DETAIL = "광고 도배입니다"
        const val PROCESSED_MESSAGE = "신고 처리 완료"
        const val TARGET_ID = 77L
        const val DECOY_TARGET_ID = 76L
        const val MISSING_OFFSET = 1000L
        const val NANOS_PER_MICRO = 1000L
        const val SQL_LOGGER = "org.hibernate.SQL"
        const val STORED_CREATED_AT_JSON = "2001-02-01T10:00:00.1203"
        val STORED_CREATED_AT: LocalDateTime = LocalDateTime.of(2001, 2, 1, 10, 0, 0, 120_300_000)
        val STORED_UPDATED_AT: LocalDateTime = LocalDateTime.of(2001, 3, 1, 11, 0, 0, 450_000_000)
        val STORED_PROCESSED_AT: LocalDateTime = LocalDateTime.of(2001, 2, 2, 9, 30, 0, 567_800_000)
        val PROCESSED_AT: LocalDateTime = LocalDateTime.of(2001, 2, 3, 4, 5, 6, 123_456_789)
        const val PROCESSED_AT_JSON = "2001-02-03T04:05:06.123456789"
        const val REPOSITORY_FIELD = "reportRepository"
        val REPORT_TABLE = Regex("\\b(from|update|into) report\\b")
        const val UPDATE_STORED_TIMES = "UPDATE report SET created_at = ?, updated_at = ? WHERE id = ?"
        const val SELECT_PROCESSED_AT = "SELECT processed_at FROM report WHERE id = ?"
        const val SELECT_ROW = "SELECT status, processed_at, created_at, updated_at FROM report WHERE id = ?"

        fun withProcessedAt(report: Report, processedAt: LocalDateTime): Report = Report.reconstitute(
            id = checkNotNull(report.id),
            reporterId = report.reporterId,
            targetType = report.targetType,
            targetId = report.targetId,
            targetMemberId = report.targetMemberId,
            reason = report.reason,
            detail = report.detail,
            status = report.status,
            processedAt = processedAt,
            createdAt = report.createdAt,
            updatedAt = report.updatedAt
        )
    }
}
