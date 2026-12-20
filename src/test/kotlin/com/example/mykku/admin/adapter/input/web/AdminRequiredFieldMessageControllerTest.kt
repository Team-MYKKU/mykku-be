package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.util.MultipartParts.image
import com.example.mykku.util.MultipartParts.text
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.MultiPartSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName(
    "어드민 입력 검증 - multipart 필수 값을 빼거나 비우고 JSON 날짜를 빼거나 null로 보내면 400 C101 필드 메시지이고, " +
        "JSON 날짜 형식 오류(빈 배열·빈 문자열 포함)는 기본 문구다 (READ-01)"
)
class AdminRequiredFieldMessageControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("missingPartCases")
    fun `multipart 생성·수정에서 필수 값 파트를 빼거나 날짜를 빈 값으로 보내면 400 C101 필드 메시지이고 행이 그대로다`(
        case: MissingPartCase
    ) {
        val path = case.form.pathFor(saveTarget(case.form))
        val before = rows(case.form.table)

        val response = multipart(case.form.method, path, case.parts())

        assertBody(response, 400, invalidInput(case.message))
        assertThat(rows(case.form.table)).isEqualTo(before)
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    fun `multipart 필수 값을 여러 개 빼면 그 필드 메시지들을 쉼표로 이어 붙인다(순서는 정해지지 않는다)`() {
        val parts = MultipartForm.CONTEST_CREATE.parts.filterKeys { it !in setOf("title", "startedAt") }.values

        val response = multipart("POST", CONTESTS, parts)

        assertThat(response.statusCode).isEqualTo(400)
        assertThat(response.jsonPath().getString("code")).isEqualTo(CommonErrorCode.INVALID_INPUT.code)
        assertThat(response.jsonPath().getString("message").split(", "))
            .containsExactlyInAnyOrder("제목은 필수입니다", "시작일은 필수입니다")
    }

    @Test
    fun `multipart 날짜 형식이 틀리면 지금처럼 형변환 실패 메시지이고 다른 필수 값이 빠져도 그 메시지 하나다`() {
        val badDate = text("startedAt", "2026/01/01")
        val parts = MultipartForm.CONTEST_CREATE.parts + ("startedAt" to badDate)

        listOf(parts, parts - "title", parts - "expiredAt").forEach {
            assertBody(multipart("POST", CONTESTS, it.values), 400, invalidInput(conversionFailure("LocalDateTime")))
        }
        val fanNote = MultipartForm.FAN_NOTE_CREATE.parts + ("productionDate" to text("productionDate", "2026/01/01"))
        assertBody(multipart("POST", FAN_NOTES, fanNote.values), 400, invalidInput(conversionFailure("LocalDate")))
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("missingJsonDateCases")
    fun `JSON 요청의 날짜를 빼거나 null로 보내면 400 C101 필드 메시지이고 저장하지 않는다`(case: JsonDateCase) {
        val id = saveJsonTarget(case.form)
        val before = rows(case.form.table)

        val response = json(case.form.method, case.form.path.replace("{id}", id.toString()), case.body)

        assertBody(response, 400, invalidInput(case.form.message))
        assertThat(rows(case.form.table)).isEqualTo(before)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedJsonDateCases")
    fun `JSON 날짜 형식이 틀리면 빈 배열·빈 문자열이어도 지금처럼 400 C101 기본 문구이고 저장하지 않는다`(case: JsonDateCase) {
        val id = saveJsonTarget(case.form)
        val before = rows(case.form.table)

        val response = json(case.form.method, case.form.path.replace("{id}", id.toString()), case.body)

        assertBody(response, 400, invalidInput(CommonErrorCode.INVALID_INPUT.message))
        assertThat(rows(case.form.table)).isEqualTo(before)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(JsonForm::class)
    fun `JSON 날짜 키가 두 번 오고 앞 값이 빈 배열이면 뒤 값이 날짜여도 400 C101 기본 문구이고 저장하지 않는다`(form: JsonForm) {
        val id = saveJsonTarget(form)
        val before = rows(form.table)
        val body = form.body("[],\"${form.dateField}\":\"2026-02-01\"")

        val response = json(form.method, form.path.replace("{id}", id.toString()), body)

        assertBody(response, 400, invalidInput(CommonErrorCode.INVALID_INPUT.message))
        assertThat(rows(form.table)).isEqualTo(before)
    }

    private fun multipart(method: String, path: String, parts: Collection<MultiPartSpecification>): Response {
        var spec = RestAssured.given().sessionId(adminSessionId).contentType("multipart/form-data")
        parts.forEach { spec = spec.multiPart(it) }
        return spec.request(method, path)
    }

    private fun json(method: String, path: String, body: String): Response =
        RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON).body(body).request(method, path)

    private fun assertBody(response: Response, status: Int, body: String) {
        assertThat(response.statusCode).isEqualTo(status)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(body)
    }

    private fun invalidInput(message: String): String =
        """{"code":"${CommonErrorCode.INVALID_INPUT.code}","message":"$message"}"""

    private fun conversionFailure(type: String): String =
        "Failed to convert value of type 'java.lang.String' to required type 'java.time.$type'; " +
            "Failed to convert from type [java.lang.String] to type [@org.springframework.format.annotation." +
            "DateTimeFormat @jakarta.validation.constraints.NotNull java.time.$type] for value [2026/01/01]"

    private fun rows(table: String): List<Map<String, Any?>> =
        jdbcTemplate.queryForList("SELECT * FROM $table ORDER BY id")

    private fun saveTarget(form: MultipartForm): Long? = if (!form.update) null else when (form.table) {
        "contest" -> saveContest(ContestStatusType.ACTIVE, FUTURE).id
        "event" -> saveEvent().id
        "fan_note" -> fanNoteJpaRepository.save(FanNoteJpaEntity(title = "노트", productionDate = DATE)).id
        else -> createAndSaveBoard().id
    }

    private fun saveJsonTarget(form: JsonForm): Long = when (form) {
        JsonForm.CONTEST_ANNOUNCEMENT -> saveContest(ContestStatusType.WINNER_SELECTED, PAST).id!!
        JsonForm.EVENT_ANNOUNCEMENT -> saveEvent().id!!
        else -> dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = "덕담", content = "내용", date = DATE)).id!!
    }

    private fun saveContest(status: ContestStatusType, expiredAt: LocalDateTime): ContestJpaEntity =
        contestJpaRepository.save(
            ContestJpaEntity(
                title = "검증 콘테스트", startedAt = expiredAt.minusDays(30), expiredAt = expiredAt,
                status = status, thumbnailUrl = THUMBNAIL_URL
            )
        )

    private fun saveEvent(): EventJpaEntity = eventJpaRepository.save(
        EventJpaEntity(title = "검증 이벤트", startedAt = PAST.minusDays(30), expiredAt = PAST, thumbnailUrl = THUMBNAIL_URL)
    )

    data class MissingPartCase(
        val name: String,
        val form: MultipartForm,
        val field: String,
        val message: String,
        val blank: Boolean
    ) {
        fun parts(): Collection<MultiPartSpecification> {
            val others = form.parts.filterKeys { it != field }.values
            return if (blank) others + text(field, "") else others
        }

        override fun toString(): String = name
    }

    enum class MultipartForm(
        val method: String,
        val path: String,
        val table: String,
        val update: Boolean,
        val parts: Map<String, MultiPartSpecification>
    ) {
        CONTEST_CREATE("POST", CONTESTS, "contest", false, periodParts() + tag() + thumbnail()),
        CONTEST_UPDATE("PUT", "$CONTESTS/{id}", "contest", true, periodParts() + tag() + keep("_keepImageUrls")),
        EVENT_CREATE("POST", EVENTS, "event", false, periodParts() + thumbnail()),
        EVENT_UPDATE("PUT", "$EVENTS/{id}", "event", true, periodParts() + keep("_keepImageUrls")),
        FAN_NOTE_CREATE("POST", FAN_NOTES, "fan_note", false, fanNoteParts()),
        FAN_NOTE_UPDATE("PUT", "$FAN_NOTES/{id}", "fan_note", true, fanNoteParts() + keep("_keepPageImageUrls")),
        BOARD_CREATE("POST", BOARDS, "board", false, boardParts()),
        BOARD_UPDATE("PUT", "$BOARDS/{id}", "board", true, boardParts());

        fun pathFor(id: Long?): String = path.replace("{id}", id.toString())
    }

    data class JsonDateCase(val name: String, val form: JsonForm, val body: String) {
        override fun toString(): String = name
    }

    enum class JsonForm(
        val method: String,
        val path: String,
        val table: String,
        val dateField: String,
        val otherFields: String,
        val message: String
    ) {
        CONTEST_ANNOUNCEMENT(
            "PUT", "$CONTESTS/{id}/winner-announcement", "contest_winner_announcement", "announcedAt",
            ANNOUNCEMENT_FIELDS, "발표일은 필수입니다"
        ),
        EVENT_ANNOUNCEMENT(
            "PUT", "$EVENTS/{id}/winner-announcement", "event_winner_announcement", "announcedAt",
            ANNOUNCEMENT_FIELDS, "발표일은 필수입니다"
        ),
        DAILY_MESSAGE_CREATE("POST", DAILY_MESSAGES, "daily_message", "date", DAILY_MESSAGE_FIELDS, "날짜는 필수입니다"),
        DAILY_MESSAGE_UPDATE(
            "PUT", "$DAILY_MESSAGES/{id}", "daily_message", "date", DAILY_MESSAGE_FIELDS, "날짜는 필수입니다"
        );

        fun body(dateJson: String?): String =
            if (dateJson == null) "{$otherFields}" else "{$otherFields,\"$dateField\":$dateJson}"
    }

    companion object {
        private const val CONTESTS = "/admin/api/v1/contests"
        private const val EVENTS = "/admin/api/v1/events"
        private const val FAN_NOTES = "/admin/api/v1/fannotes"
        private const val BOARDS = "/admin/api/v1/boards"
        private const val DAILY_MESSAGES = "/admin/api/v1/dailymessages"
        private const val THUMBNAIL_URL = "https://test-bucket.s3.amazonaws.com/images/thumbnail.jpg"
        private const val ANNOUNCEMENT_FIELDS = """"title":"공지","content":"본문""""
        private const val DAILY_MESSAGE_FIELDS = """"title":"덕담","content":"내용""""
        private val DATE: LocalDate = LocalDate.of(2026, 1, 1)
        private val PAST: LocalDateTime = LocalDateTime.of(2026, 1, 31, 23, 59, 59)
        private val FUTURE: LocalDateTime = LocalDateTime.of(2099, 1, 31, 23, 59, 59)
        private val MESSAGES = mapOf(
            "title" to "제목은 필수입니다",
            "startedAt" to "시작일은 필수입니다",
            "expiredAt" to "종료일은 필수입니다",
            "productionDate" to "제작일은 필수입니다",
            "thumbnailImage" to "썸네일 이미지는 필수입니다",
            "logo" to "로고는 필수입니다"
        )
        private val DATE_FIELDS = setOf("startedAt", "expiredAt", "productionDate")
        private val MALFORMED_DATES = mapOf(
            "형식 오류" to "\"2026/02/01\"",
            "빈 배열" to "[]",
            "빈 문자열" to "\"\"",
            "공백 문자열" to "\" \"",
            "탭 문자열" to "\"\\t\"",
            "NUL 문자열" to "\"\\u0000\""
        )

        private fun periodParts(): Map<String, MultiPartSpecification> = mapOf(
            "title" to text("title", "검증 제목"),
            "startedAt" to text("startedAt", "2099-01-01T00:00:00"),
            "expiredAt" to text("expiredAt", "2099-01-31T00:00:00")
        )

        private fun fanNoteParts(): Map<String, MultiPartSpecification> =
            mapOf("title" to text("title", "노트"), "productionDate" to text("productionDate", "2026-01-01"))

        private fun keep(name: String): Pair<String, MultiPartSpecification> = name to text(name, "on")

        private fun thumbnail(): Pair<String, MultiPartSpecification> = "thumbnailImage" to image("thumbnailImage")

        private fun tag(): Pair<String, MultiPartSpecification> = "tags" to text("tags", "덕질")

        private fun boardParts(): Map<String, MultiPartSpecification> =
            mapOf("title" to text("title", "게시판"), "logo" to image("logo"))

        @JvmStatic
        fun missingPartCases(): List<MissingPartCase> = listOf(
            MultipartForm.CONTEST_CREATE to listOf("startedAt", "expiredAt", "title", "thumbnailImage"),
            MultipartForm.CONTEST_UPDATE to listOf("startedAt", "expiredAt", "title"),
            MultipartForm.EVENT_CREATE to listOf("startedAt", "expiredAt", "title", "thumbnailImage"),
            MultipartForm.EVENT_UPDATE to listOf("startedAt", "expiredAt", "title"),
            MultipartForm.FAN_NOTE_CREATE to listOf("productionDate", "title"),
            MultipartForm.FAN_NOTE_UPDATE to listOf("productionDate", "title"),
            MultipartForm.BOARD_CREATE to listOf("logo", "title"),
            MultipartForm.BOARD_UPDATE to listOf("title")
        ).flatMap { (form, fields) -> fields.flatMap { cases(form, it) } }

        private fun cases(form: MultipartForm, field: String): List<MissingPartCase> {
            val missing = MissingPartCase("${form.name} - $field 없음", form, field, MESSAGES.getValue(field), false)
            if (field !in DATE_FIELDS) return listOf(missing)
            return listOf(missing, missing.copy(name = "${form.name} - $field 빈 값", blank = true))
        }

        @JvmStatic
        fun missingJsonDateCases(): List<JsonDateCase> = JsonForm.entries.flatMap { form ->
            listOf(
                JsonDateCase("${form.name} - ${form.dateField} 없음", form, form.body(null)),
                JsonDateCase("${form.name} - ${form.dateField} null", form, form.body("null"))
            )
        }

        @JvmStatic
        fun malformedJsonDateCases(): List<JsonDateCase> = JsonForm.entries.flatMap { form ->
            MALFORMED_DATES.map { (label, json) ->
                JsonDateCase("${form.name} - ${form.dateField} $label", form, form.body(json))
            }
        }
    }
}
