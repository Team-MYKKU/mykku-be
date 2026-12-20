package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.fannote.exception.FanNoteErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.Jackson2Mappers
import com.example.mykku.util.MultipartParts.image
import com.example.mykku.util.MultipartParts.text
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName(
    "어드민 TEXT 칸 길이 - 끝 공백 문자를 뺀 UTF-8이 65535바이트를 넘으면 409 C302 대신 400 C101 길이 메시지이고, " +
        "다른 검사의 우선순위와 지금 저장되는 값은 그대로다 (READ-01)"
)
class AdminTextColumnLimitControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Target::class)
    fun `끝 공백이 아닌 문자로 65535바이트를 넘으면 400 C101 길이 메시지이고 저장된 값이 그대로다`(target: Target) {
        val id = prepare(target)

        NON_BLANK_EXCESS.forEach { (label, text) ->
            val response = send(target, id, text)

            assertThat(response.statusCode).`as`(label).isEqualTo(400)
            ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT, target.message)
            assertUnchanged(target, id, label)
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Target::class)
    fun `UTF-8로 딱 65535바이트면 지금처럼 200이고 그대로 저장된다`(target: Target) {
        val id = prepare(target)

        assertThat(send(target, id, LIMIT_TEXT).statusCode).isEqualTo(200)
        assertStored(target, id, LIMIT_TEXT)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Target::class)
    fun `65535바이트를 넘는 부분이 끝 공백 문자뿐이면 지금처럼 200이고 65535바이트로 잘려 저장된다`(target: Target) {
        val id = prepare(target)

        assertThat(send(target, id, LIMIT_TEXT + TRAILING_BLANKS).statusCode).isEqualTo(200)
        assertStored(target, id, LIMIT_TEXT)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Target::class, names = ["CONTEST_UPDATE", "EVENT_UPDATE", "FAN_NOTE_UPDATE"])
    fun `수정에서 공백(Kotlin isBlank, 유니코드 공백 포함)만으로 된 긴 값은 지금처럼 비운 값(null)으로 200이다`(target: Target) {
        mapOf("ASCII 공백 여섯 글자" to BLANK_EXCESS, "U+3000" to IDEOGRAPHIC_SPACE_EXCESS).forEach { (label, text) ->
            val id = prepare(target)

            assertThat(send(target, id, text).statusCode).`as`(label).isEqualTo(200)
            assertStored(target, id, null, label)
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(
        value = Target::class,
        names = [
            "CONTEST_ANNOUNCEMENT", "CONTEST_ANNOUNCEMENT_UPDATE", "EVENT_ANNOUNCEMENT", "EVENT_ANNOUNCEMENT_UPDATE"
        ]
    )
    fun `당첨 공지 본문이 U+0020 이하 글자만이면 본문 필수, U+3000만이면 길이 메시지로 지금처럼 400 C101이다`(target: Target) {
        val id = prepare(target)

        ANNOUNCEMENT_BLANK_CASES.forEach { (label, case) ->
            val (text, message) = case
            val response = send(target, id, text)

            assertThat(response.statusCode).`as`(label).isEqualTo(400)
            ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT, message)
            assertUnchanged(target, id, label)
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Target::class, names = ["CONTEST_CREATE", "EVENT_CREATE", "FAN_NOTE_CREATE"])
    fun `생성에서 공백 문자만으로 된 긴 값은 지금처럼 200이고 65535바이트로 잘려 저장된다`(target: Target) {
        assertThat(send(target, null, " \n".repeat(MAX_BYTES)).statusCode).isEqualTo(200)
        assertStored(target, null, " \n".repeat(MAX_BYTES).take(MAX_BYTES))
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Target::class, names = ["CONTEST_CREATE", "CONTEST_UPDATE", "EVENT_CREATE", "EVENT_UPDATE"])
    fun `기간이 틀리면 길이를 넘어도 지금처럼 기간 에러가 먼저다`(target: Target) {
        val id = prepare(target)
        val period = mapOf("startedAt" to "2099-02-01T00:00:00", "expiredAt" to "2099-01-01T00:00:00")

        val response = sendMultipart(target, id, OVER_LIMIT_TEXT, period)

        val expected = if (target.table == "contest") ContestErrorCode.INVALID_CONTEST_PERIOD
        else EventErrorCode.INVALID_EVENT_PERIOD
        ErrorResponseBytes.assertExact(response, expected)
        assertUnchanged(target, id)
    }

    @Test
    fun `수상자를 고른 콘테스트·이벤트의 기간을 바꾸면 길이를 넘어도 지금처럼 도메인의 잠금 에러가 먼저다`() {
        val contest = saveContest(ContestStatusType.WINNER_SELECTED, FUTURE).id
        val event = saveEvent(EventStatusType.WINNER_SELECTED).id

        val contestResponse = send(Target.CONTEST_UPDATE, contest, OVER_LIMIT_TEXT)
        val eventResponse = send(Target.EVENT_UPDATE, event, OVER_LIMIT_TEXT)

        ErrorResponseBytes.assertExact(contestResponse, ContestErrorCode.PERIOD_OR_TAGS_LOCKED_AFTER_WINNER_SELECTED)
        ErrorResponseBytes.assertExact(eventResponse, EventErrorCode.PERIOD_LOCKED_AFTER_WINNER_SELECTED)
        assertUnchanged(Target.CONTEST_UPDATE, contest)
        assertUnchanged(Target.EVENT_UPDATE, event)
    }

    @Test
    fun `구글폼 이벤트를 링크 없이 고치면 길이를 넘어도 지금처럼 도메인의 유형 설정 에러(EV109)가 먼저다`() {
        val event = saveEvent(EventStatusType.ACTIVE, EventType.GOOGLE_FORM).id

        val response = send(Target.EVENT_UPDATE, event, OVER_LIMIT_TEXT)

        ErrorResponseBytes.assertExact(response, EventErrorCode.INVALID_EVENT_TYPE_SETTING)
        assertUnchanged(Target.EVENT_UPDATE, event)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Target::class, names = ["CONTEST_CREATE", "EVENT_CREATE", "FAN_NOTE_CREATE"])
    fun `제목이 비었으면 길이를 넘어도 지금처럼 제목 메시지 하나만 낸다`(target: Target) {
        val response = sendMultipart(target, null, OVER_LIMIT_TEXT, mapOf("title" to ""))

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT, "제목은 필수입니다")
        assertUnchanged(target, null)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(
        value = Target::class,
        names = ["CONTEST_CREATE", "EVENT_CREATE", "FAN_NOTE_CREATE"],
        mode = EnumSource.Mode.EXCLUDE
    )
    fun `없는 대상을 고치면 길이를 넘어도 지금처럼 404가 먼저이고 다른 대상은 그대로다`(target: Target) {
        val other = prepare(target)

        ErrorResponseBytes.assertExact(send(target, MISSING_ID, OVER_LIMIT_TEXT), target.notFound!!)
        assertUnchanged(target, other)
    }

    @Test
    fun `생성 실패 때 올린 이미지는 지금처럼 한 번에 모두 보상 삭제한다`() {
        val response = send(Target.CONTEST_CREATE, null, OVER_LIMIT_TEXT)

        assertThat(response.statusCode).isEqualTo(400)
        assertUnchanged(Target.CONTEST_CREATE, null)
        assertThat(testImageUploadService.uploadedUrls).isNotEmpty()
        assertThat(testImageUploadService.deleteAllCalls.map { it.urls })
            .containsExactly(testImageUploadService.uploadedUrls)
    }

    @Test
    fun `수정 실패 때 새로 올린 썸네일은 지금처럼 지우고 저장된 값은 그대로다`() {
        val id = saveContest(ContestStatusType.ACTIVE, FUTURE).id

        val response = sendMultipart(Target.CONTEST_UPDATE, id, OVER_LIMIT_TEXT, emptyMap(), listOf("thumbnailImage"))

        assertThat(response.statusCode).isEqualTo(400)
        assertThat(testImageUploadService.uploadedUrls).hasSize(1)
        assertThat(testImageUploadService.deletedUrls).containsExactlyElementsOf(testImageUploadService.uploadedUrls)
        assertUnchanged(Target.CONTEST_UPDATE, id)
        assertThat(jdbcTemplate.queryForObject(THUMBNAIL_OF, String::class.java, id)).isEqualTo(THUMBNAIL_URL)
    }

    private fun prepare(target: Target): Long? = when (target) {
        Target.CONTEST_UPDATE -> saveContest(ContestStatusType.ACTIVE, FUTURE).id
        Target.EVENT_UPDATE, Target.EVENT_ANNOUNCEMENT -> saveEvent().id
        Target.FAN_NOTE_UPDATE -> fanNoteJpaRepository.save(
            FanNoteJpaEntity(title = "노트", content = ORIGINAL, productionDate = DATE)
        ).id
        Target.CONTEST_ANNOUNCEMENT -> saveContest(ContestStatusType.WINNER_SELECTED, PAST).id
        Target.CONTEST_ANNOUNCEMENT_UPDATE -> announced(Target.CONTEST_ANNOUNCEMENT)
        Target.EVENT_ANNOUNCEMENT_UPDATE -> announced(Target.EVENT_ANNOUNCEMENT)
        else -> null
    }

    private fun announced(target: Target): Long {
        val id = prepare(target)!!
        assertThat(send(target, id, ORIGINAL).statusCode).isEqualTo(200)
        return id
    }

    private fun send(target: Target, id: Long?, text: String): Response =
        if (target.json) sendJson(target, id!!, text) else sendMultipart(target, id, text, emptyMap())

    private fun sendJson(target: Target, id: Long, text: String): Response {
        val body = Jackson2Mappers.PLAIN.writeValueAsString(
            mapOf("title" to "당첨 공지", "content" to text, "announcedAt" to "2026-02-01")
        )
        return RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON).body(body)
            .request(target.method, target.pathFor(id))
    }

    private fun sendMultipart(
        target: Target,
        id: Long?,
        text: String,
        overrides: Map<String, String>,
        files: List<String> = target.files
    ): Response {
        val texts = target.texts + overrides + (target.field to text)
        var spec = RestAssured.given().sessionId(adminSessionId).contentType("multipart/form-data")
        texts.forEach { (name, value) -> spec = spec.multiPart(text(name, value)) }
        files.forEach { spec = spec.multiPart(image(it)) }
        return spec.request(target.method, target.pathFor(id))
    }

    private fun storedRows(target: Target, id: Long?): List<String?> {
        val column = "SELECT ${target.field} FROM ${target.table}"
        return if (id == null || target.json) jdbcTemplate.queryForList(column, String::class.java)
        else jdbcTemplate.queryForList("$column WHERE id = ?", String::class.java, id)
    }

    private fun assertStored(target: Target, id: Long?, expected: String?, label: String = target.name) {
        val rows = storedRows(target, id)
        assertThat(rows).`as`(label).hasSize(1)
        assertThat(rows.single()).`as`(label).isEqualTo(expected)
    }

    private fun assertUnchanged(target: Target, id: Long?, label: String = target.name) {
        if (target.createsRow) {
            assertThat(storedRows(target, id)).`as`(label).isEmpty()
            return
        }
        assertStored(target, id, ORIGINAL, label)
    }

    private fun saveContest(status: ContestStatusType, expiredAt: LocalDateTime): ContestJpaEntity =
        contestJpaRepository.save(
            ContestJpaEntity(
                title = "길이 콘테스트", description = ORIGINAL, startedAt = expiredAt.minusDays(30),
                expiredAt = expiredAt, status = status, thumbnailUrl = THUMBNAIL_URL
            )
        )

    private fun saveEvent(
        status: EventStatusType = EventStatusType.ACTIVE,
        type: EventType = EventType.GENERAL
    ): EventJpaEntity = eventJpaRepository.save(
        EventJpaEntity(
            title = "길이 이벤트", description = ORIGINAL, startedAt = PAST.minusDays(30), expiredAt = PAST,
            status = status, thumbnailUrl = THUMBNAIL_URL, type = type,
            googleFormUrl = GOOGLE_FORM_URL.takeIf { type == EventType.GOOGLE_FORM }
        )
    )

    enum class Target(
        val method: String,
        val path: String,
        val table: String,
        val field: String,
        val message: String,
        val texts: Map<String, String> = emptyMap(),
        val files: List<String> = emptyList(),
        val notFound: DomainErrorCode? = null
    ) {
        CONTEST_CREATE(
            "POST", CONTESTS, "contest", "description", DESCRIPTION_MESSAGE, PERIOD + TAGS, listOf("thumbnailImage")
        ),
        CONTEST_UPDATE(
            "PUT", "$CONTESTS/{id}", "contest", "description", DESCRIPTION_MESSAGE, PERIOD + TAGS + KEEP_IMAGES,
            notFound = ContestErrorCode.CONTEST_NOT_FOUND
        ),
        EVENT_CREATE("POST", EVENTS, "event", "description", DESCRIPTION_MESSAGE, PERIOD, listOf("thumbnailImage")),
        EVENT_UPDATE(
            "PUT", "$EVENTS/{id}", "event", "description", DESCRIPTION_MESSAGE, PERIOD + KEEP_IMAGES,
            notFound = EventErrorCode.EVENT_NOT_FOUND
        ),
        FAN_NOTE_CREATE("POST", FAN_NOTES, "fan_note", "content", CONTENT_MESSAGE, FAN_NOTE),
        FAN_NOTE_UPDATE(
            "PUT", "$FAN_NOTES/{id}", "fan_note", "content", CONTENT_MESSAGE, FAN_NOTE + KEEP_PAGES,
            notFound = FanNoteErrorCode.FAN_NOTE_NOT_FOUND
        ),
        CONTEST_ANNOUNCEMENT(
            "PUT", CONTEST_ANNOUNCEMENT_PATH, "contest_winner_announcement", "content", BODY_MESSAGE,
            notFound = ContestErrorCode.CONTEST_NOT_FOUND
        ),
        CONTEST_ANNOUNCEMENT_UPDATE(
            "PUT", CONTEST_ANNOUNCEMENT_PATH, "contest_winner_announcement", "content", BODY_MESSAGE,
            notFound = ContestErrorCode.CONTEST_NOT_FOUND
        ),
        EVENT_ANNOUNCEMENT(
            "PUT", EVENT_ANNOUNCEMENT_PATH, "event_winner_announcement", "content", BODY_MESSAGE,
            notFound = EventErrorCode.EVENT_NOT_FOUND
        ),
        EVENT_ANNOUNCEMENT_UPDATE(
            "PUT", EVENT_ANNOUNCEMENT_PATH, "event_winner_announcement", "content", BODY_MESSAGE,
            notFound = EventErrorCode.EVENT_NOT_FOUND
        );

        val json: Boolean get() = table.endsWith("announcement")

        val createsRow: Boolean
            get() = when (this) {
                CONTEST_CREATE, EVENT_CREATE, FAN_NOTE_CREATE, CONTEST_ANNOUNCEMENT, EVENT_ANNOUNCEMENT -> true
                else -> false
            }

        fun pathFor(id: Long?): String = path.replace("{id}", id.toString())
    }

    companion object {
        private const val CONTESTS = "/admin/api/v1/contests"
        private const val EVENTS = "/admin/api/v1/events"
        private const val FAN_NOTES = "/admin/api/v1/fannotes"
        private const val CONTEST_ANNOUNCEMENT_PATH = "$CONTESTS/{id}/winner-announcement"
        private const val EVENT_ANNOUNCEMENT_PATH = "$EVENTS/{id}/winner-announcement"
        private const val MAX_BYTES = 65_535
        private const val MISSING_ID = 999_999L
        private const val ORIGINAL = "원래 값"
        private const val THUMBNAIL_URL = "https://test-bucket.s3.amazonaws.com/images/thumbnail.jpg"
        private const val GOOGLE_FORM_URL = "https://forms.gle/pb5TextLimit"
        private const val DESCRIPTION_MESSAGE = "설명은 UTF-8 65535바이트 이하여야 합니다"
        private const val CONTENT_MESSAGE = "내용은 UTF-8 65535바이트 이하여야 합니다"
        private const val BODY_MESSAGE = "본문은 UTF-8 65535바이트 이하여야 합니다"
        private const val TRAILING_BLANKS = " \t\n\r\u000B\u000C "
        private const val THUMBNAIL_OF = "SELECT thumbnail_url FROM contest WHERE id = ?"
        private val BLANK_EXCESS = " \t\n\r\u000B\u000C".repeat(MAX_BYTES / 6 + 1)
        private val IDEOGRAPHIC_SPACE_EXCESS = "\u3000".repeat(MAX_BYTES / 3 + 1)
        private val ANNOUNCEMENT_BLANK_CASES = mapOf(
            "ASCII 공백 여섯 글자" to (BLANK_EXCESS to "본문은 필수입니다"),
            "NUL" to ("\u0000".repeat(MAX_BYTES + 1) to "본문은 필수입니다"),
            "U+3000" to (IDEOGRAPHIC_SPACE_EXCESS to BODY_MESSAGE)
        )
        private val LIMIT_TEXT = "가".repeat(MAX_BYTES / 3)
        private val OVER_LIMIT_TEXT = LIMIT_TEXT + "나"
        private val NON_BLANK_EXCESS = mapOf(
            "ASCII 1바이트 초과" to "a".repeat(MAX_BYTES) + "b",
            "NBSP" to LIMIT_TEXT + "\u00A0",
            "U+3000" to LIMIT_TEXT + "\u3000",
            "NUL" to LIMIT_TEXT + "\u0000",
            "넘는 부분의 공백 뒤 문자" to "a".repeat(MAX_BYTES - 1) + " b"
        )
        private val DATE: LocalDate = LocalDate.of(2026, 1, 1)
        private val PAST: LocalDateTime = LocalDateTime.of(2026, 1, 31, 23, 59, 59)
        private val FUTURE: LocalDateTime = LocalDateTime.of(2099, 1, 31, 23, 59, 59)
        private val PERIOD = mapOf(
            "title" to "길이 제목",
            "startedAt" to "2099-01-01T00:00:00",
            "expiredAt" to "2099-01-31T00:00:00"
        )
        private val TAGS = mapOf("tags" to "덕질")
        private val KEEP_IMAGES = mapOf("_keepImageUrls" to "on")
        private val KEEP_PAGES = mapOf("_keepPageImageUrls" to "on")
        private val FAN_NOTE = mapOf("title" to "노트", "productionDate" to "2026-01-01")
    }
}
