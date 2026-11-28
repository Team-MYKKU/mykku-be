package com.example.mykku.event.adapter.input.web

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.common.exception.BaseExceptionHandler
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.util.KstTime
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItem
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.NullAndEmptySource
import org.junit.jupiter.params.provider.ValueSource
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Clock
import java.time.LocalDateTime

@DisplayName("EventGoogleFormController 통합 테스트")
class EventGoogleFormControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var clock: Clock

    @BeforeEach
    fun separateMemberIdsFromEventIds() {
        createAndSaveMember(memberId = "idspacer", email = "idspacer@example.com", socialId = "idspacer-social")
    }

    @Test
    @DisplayName("진행 중인 구글폼 이벤트는 200이고 이벤트 ID와 저장된 링크를 미리 채우기 쿼리까지 그대로 준다")
    fun `구글폼 링크`() {
        val event = saveEvent(EventType.GOOGLE_FORM, PREFILLED_URL)

        val response = googleForm(event.id!!, former())

        response.statusCode(200).body("message", equalTo("구글폼 링크를 성공적으로 조회했습니다."))
        assertThat(response.extract().jsonPath().getMap<String, Any?>("data"))
            .isEqualTo(mapOf("eventId" to event.id!!.toInt(), "googleFormUrl" to PREFILLED_URL))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(value = EventType::class, names = ["GOOGLE_FORM"], mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("구글폼이 아닌 이벤트(JPA로 저장한 응모 유형 포함)는 400 EV108이다")
    fun `유형 불일치`(type: EventType) {
        val event = saveEvent(type, null)

        googleForm(event.id!!, former())
            .statusCode(400)
            .body("code", equalTo(EventErrorCode.EVENT_TYPE_MISMATCH.code))
    }

    @Test
    @DisplayName("구글폼이 아닌 이벤트에 링크가 남아 있어도(데이터 불일치) 링크를 주지 않고 400 EV108이다")
    fun `링크가 남은 다른 유형`() {
        val event = saveEvent(EventType.GENERAL, FORM_URL)

        googleForm(event.id!!, former())
            .statusCode(400)
            .body("code", equalTo(EventErrorCode.EVENT_TYPE_MISMATCH.code))
    }

    @ParameterizedTest(name = "{displayName} [시작 {0}일, 종료 {1}일]")
    @CsvSource("1, 8", "-8, -1")
    @DisplayName("시작 전이거나 종료된 구글폼 이벤트는 400 EV102이다")
    fun `기간 밖`(startOffsetDays: Long, endOffsetDays: Long) {
        val now = KstTime.now(clock)
        val event =
            saveEvent(EventType.GOOGLE_FORM, FORM_URL, now.plusDays(startOffsetDays), now.plusDays(endOffsetDays))

        googleForm(event.id!!, former())
            .statusCode(400)
            .body("code", equalTo(EventErrorCode.EVENT_NOT_ACTIVE.code))
    }

    @Test
    @DisplayName("아이디가 없는 소셜 회원과 프로필을 설정하지 않은 이메일 회원은 403 MB201이다")
    fun `프로필 미완성`() {
        val event = saveEvent(EventType.GOOGLE_FORM, FORM_URL)
        val socialWithoutId = createAndSaveMember(memberId = null, email = "noid@example.com", socialId = "noid-social")
        val emailMember = createAndSaveEmailMember(email = "email@example.com", password = "encoded-password")

        listOf(socialWithoutId, emailMember).forEach {
            googleForm(event.id!!, it)
                .statusCode(403)
                .body("code", equalTo(MemberErrorCode.PROFILE_NOT_COMPLETED.code))
        }
    }

    @Test
    @DisplayName("토큰이 없으면 401 AU201, 없는 이벤트는 404 EV001, 숫자가 아닌 이벤트 ID는 400 C106이다")
    fun `인증과 경로 오류`() {
        val event = saveEvent(EventType.GOOGLE_FORM, FORM_URL)
        val member = former()

        googleForm(event.id!!, null).statusCode(401).body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
        googleForm(999999L, member).statusCode(404).body("code", equalTo(EventErrorCode.EVENT_NOT_FOUND.code))
        googleForm("abc", member).statusCode(400).body("code", equalTo(CommonErrorCode.INVALID_PARAMETER_TYPE.code))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @NullAndEmptySource
    @ValueSource(strings = ["   "])
    @DisplayName("유형은 GOOGLE_FORM인데 저장된 링크가 없으면 E3만 500 C402와 ERROR 로그이고, 같은 이벤트의 목록·상세·내 상태는 200이다")
    fun `링크 없는 구글폼 이벤트`(storedUrl: String?) {
        val eventId = insertGoogleFormEvent(storedUrl)
        val member = former()

        val errors = captureErrorLogs {
            googleForm(eventId, member)
                .statusCode(500)
                .body("code", equalTo(CommonErrorCode.INTERNAL_SERVER_ERROR.code))
        }

        assertThat(errors).anySatisfy {
            assertThat(it.throwableProxy?.className).isEqualTo(IllegalStateException::class.java.name)
            assertThat(it.formattedMessage).contains("eventId=$eventId")
        }
        assertExistingApisStillWork(eventId, member)
    }

    private fun assertExistingApisStillWork(eventId: Long, member: MemberJpaEntity) {
        listOf("ALL", "ACTIVE").forEach { status ->
            authorized(member).param("status", status).`when`().get("/api/v1/events")
                .then().statusCode(200).body("data.content.id", hasItem(eventId.toInt()))
        }
        authorized(member).`when`().get("/api/v1/events/{eventId}", eventId)
            .then().statusCode(200).body("data.id", equalTo(eventId.toInt()))
        authorized(member).`when`().get("/api/v1/events/{eventId}/my-status", eventId)
            .then().statusCode(200).body("data.type", equalTo("GOOGLE_FORM"))
    }

    private fun googleForm(eventId: Any, member: MemberJpaEntity?): ValidatableResponse {
        assertThat(eventId).describedAs("이벤트 id와 회원 PK가 같으면 뒤바뀐 인자를 잡지 못한다").isNotEqualTo(member?.id)
        val request = RestAssured.given()
        member?.let { request.headers(createAuthHeaders(it.id)) }
        return request.`when`().get("/api/v1/events/{eventId}/google-form", eventId).then()
    }

    private fun authorized(member: MemberJpaEntity) = RestAssured.given().headers(createAuthHeaders(member.id))

    private fun former(): MemberJpaEntity {
        return createAndSaveMember(memberId = "former", email = "former@example.com", socialId = "former-social")
    }

    private fun saveEvent(
        type: EventType,
        googleFormUrl: String?,
        startedAt: LocalDateTime = KstTime.now(clock).minusDays(1),
        expiredAt: LocalDateTime = KstTime.now(clock).plusDays(7)
    ): EventJpaEntity {
        return eventJpaRepository.save(
            EventJpaEntity(
                title = "${type.name} 이벤트",
                startedAt = startedAt,
                expiredAt = expiredAt,
                thumbnailUrl = "https://example.com/thumbnail.jpg",
                type = type,
                googleFormUrl = googleFormUrl
            )
        )
    }

    private fun insertGoogleFormEvent(storedUrl: String?): Long {
        val now = KstTime.now(clock)
        jdbcTemplate.update(
            "INSERT INTO event (title, started_at, expired_at, status, thumbnail_url, created_at, updated_at, " +
                "type, google_form_url) VALUES (?, ?, ?, 'ACTIVE', ?, NOW(6), NOW(6), 'GOOGLE_FORM', ?)",
            INCONSISTENT_TITLE,
            now.minusDays(1),
            now.plusDays(7),
            "https://example.com/thumbnail.jpg",
            storedUrl
        )
        val sql = "SELECT id FROM event WHERE title = ?"
        return jdbcTemplate.queryForObject(sql, Long::class.java, INCONSISTENT_TITLE)!!
    }

    private fun captureErrorLogs(action: () -> Unit): List<ILoggingEvent> {
        val logger = LoggerFactory.getLogger(BaseExceptionHandler::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        logger.addAppender(appender)
        try {
            action()
        } finally {
            logger.detachAppender(appender)
        }
        return appender.list.filter { it.level == Level.ERROR }
    }

    companion object {
        private const val FORM_URL = "https://docs.google.com/forms/d/e/1FAIpQLSc_example/viewform"
        private const val PREFILLED_URL = "$FORM_URL?usp=pp_url&entry.1234567=mykku"
        private const val INCONSISTENT_TITLE = "링크 없는 구글폼 이벤트"
    }
}
