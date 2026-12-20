package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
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
    "현재 동작 - 어드민 입력 검증: multipart 필수 인자 누락은 C101 빈 message, JSON 날짜 오류는 C101 기본 문구, " +
        "DB 길이 초과는 409 C302 (READ-01·BUG-37)"
)
class AdminRequestValidationCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("missingPartCases")
    fun `현재 동작 - multipart 생성·수정에서 non-null 인자 파트를 빼면 400 C101이고 message가 빈 문자열이며 행이 바뀌지 않는다`(
        case: MissingPartCase
    ) {
        val path = case.form.pathFor(saveTarget(case))
        val before = rowCount(case.form.table)

        val response = multipart(case.form.method, path, case.form.parts.filterKeys { it != case.omitted }.values)

        assertBody(response, 400, """{"code":"${CommonErrorCode.INVALID_INPUT.code}","message":""}""")
        assertThat(rowCount(case.form.table)).isEqualTo(before)
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("jsonDateCases")
    fun `현재 동작 - JSON 요청의 날짜를 빼거나 null 또는 형식이 틀리게 보내면 400 C101 기본 문구다`(case: JsonDateCase) {
        val id = saveJsonTarget(case.form)

        val response = json(case.form.method, case.form.path.replace("{id}", id.toString()), case.body)

        assertBody(response, 400, invalidInputBody())
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Announcement::class)
    fun `현재 동작 - 당첨 공지 본문이 65535바이트를 넘으면 409 C302이고 공지가 저장되지 않는다`(announcement: Announcement) {
        val id = saveAnnouncementTarget(announcement)

        val response = putAnnouncement(announcement, id, "a".repeat(TEXT_MAX_BYTES) + "b")

        assertBody(response, 409, dataIntegrityBody())
        assertThat(rowCount(announcement.table)).isZero()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Announcement::class)
    fun `현재 동작 - 당첨 공지 본문이 65535바이트를 넘어도 초과분이 끝 공백뿐이면 200이고 65535바이트로 잘려 저장된다`(
        announcement: Announcement
    ) {
        val id = saveAnnouncementTarget(announcement)
        val content = "가".repeat(TEXT_MAX_BYTES / 3) + "   "

        val response = putAnnouncement(announcement, id, content)

        assertThat(response.statusCode).isEqualTo(200)
        val stored = jdbcTemplate.queryForObject("SELECT content FROM ${announcement.table}", String::class.java)!!
        assertThat(stored).isEqualTo("가".repeat(TEXT_MAX_BYTES / 3))
        assertThat(stored.toByteArray(UTF_8)).hasSize(TEXT_MAX_BYTES)
    }

    @Test
    fun `현재 동작 - 콘테스트 생성 설명이 65535바이트를 넘으면 409 C302이고 콘테스트가 생기지 않는다`() {
        val parts = MultipartForm.CONTEST_CREATE.parts.values + text("description", "a".repeat(TEXT_MAX_BYTES + 1))

        val response = multipart("POST", CONTESTS, parts)

        assertBody(response, 409, dataIntegrityBody())
        assertThat(rowCount("contest")).isZero()
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("savedWinnerDescriptions")
    fun `현재 동작 - 수상 설명은 255자(코드 포인트)까지 저장되고 초과분이 끝 공백뿐이면 255자로 잘려 저장된다`(
        case: WinnerDescriptionCase
    ) {
        val (contest, participationId) = saveExpiredContestWithParticipation()

        val response = postWinner(contest.id!!, participationId, case.sent)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(jdbcTemplate.queryForObject(SELECT_WINNER_DESCRIPTION, String::class.java)).isEqualTo(case.stored)
    }

    @Test
    fun `현재 동작 - 수상 설명이 마지막 문자가 공백이 아닌 256자면 409 C302이고 수상자와 콘테스트 상태가 저장되지 않는다`() {
        val (contest, participationId) = saveExpiredContestWithParticipation()

        val response = postWinner(contest.id!!, participationId, "가".repeat(VARCHAR_MAX) + "나")

        assertBody(response, 409, dataIntegrityBody())
        assertThat(rowCount("contest_winner")).isZero()
        assertThat(jdbcTemplate.queryForObject(SELECT_STATUS, String::class.java, contest.id))
            .isEqualTo(ContestStatusType.ACTIVE.name)
    }

    private fun multipart(method: String, path: String, parts: Collection<MultiPartSpecification>): Response {
        var spec = RestAssured.given().sessionId(adminSessionId).contentType("multipart/form-data")
        parts.forEach { spec = spec.multiPart(it) }
        return spec.request(method, path)
    }

    private fun json(method: String, path: String, body: String): Response =
        RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON).body(body).request(method, path)

    private fun putAnnouncement(announcement: Announcement, id: Long, content: String): Response = json(
        "PUT",
        announcement.path.replace("{id}", id.toString()),
        """{"title":"당첨 공지","content":"$content","announcedAt":"2026-02-01"}"""
    )

    private fun postWinner(contestId: Long, participationId: Long, description: String): Response = json(
        "POST",
        "$CONTESTS/$contestId/winners",
        """{"winners":[{"participationId":$participationId,"winnerRank":1,"description":"$description"}]}"""
    )

    private fun assertBody(response: Response, status: Int, body: String) {
        assertThat(response.statusCode).isEqualTo(status)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(body)
    }

    private fun invalidInputBody(): String =
        """{"code":"${CommonErrorCode.INVALID_INPUT.code}","message":"${CommonErrorCode.INVALID_INPUT.message}"}"""

    private fun dataIntegrityBody(): String {
        val error = CommonErrorCode.DATA_INTEGRITY_VIOLATION
        return """{"code":"${error.code}","message":"${error.message}"}"""
    }

    private fun rowCount(table: String): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $table", Int::class.java)!!

    private fun saveTarget(case: MissingPartCase): Long? = if (!case.form.update) null else when (case.form.table) {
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

    private fun saveAnnouncementTarget(announcement: Announcement): Long =
        if (announcement == Announcement.CONTEST) saveContest(ContestStatusType.WINNER_SELECTED, PAST).id!!
        else saveEvent().id!!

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

    private fun saveExpiredContestWithParticipation(): Pair<ContestJpaEntity, Long> {
        val contest = saveContest(ContestStatusType.ACTIVE, PAST)
        val member = createAndSaveMember()
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여작", content = "참여작 내용", member = member, board = createAndSaveBoard())
        )
        val participation = ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        return contest to contestParticipationJpaRepository.save(participation).id!!
    }

    data class MissingPartCase(val name: String, val form: MultipartForm, val omitted: String) {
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

    enum class JsonForm(val method: String, val path: String, val dateField: String, val otherFields: String) {
        CONTEST_ANNOUNCEMENT("PUT", "$CONTESTS/{id}/winner-announcement", "announcedAt", ANNOUNCEMENT_FIELDS),
        EVENT_ANNOUNCEMENT("PUT", "$EVENTS/{id}/winner-announcement", "announcedAt", ANNOUNCEMENT_FIELDS),
        DAILY_MESSAGE_CREATE("POST", DAILY_MESSAGES, "date", DAILY_MESSAGE_FIELDS),
        DAILY_MESSAGE_UPDATE("PUT", "$DAILY_MESSAGES/{id}", "date", DAILY_MESSAGE_FIELDS);

        fun body(dateJson: String?): String =
            if (dateJson == null) "{$otherFields}" else "{$otherFields,\"$dateField\":$dateJson}"
    }

    enum class Announcement(val path: String, val table: String) {
        CONTEST("$CONTESTS/{id}/winner-announcement", "contest_winner_announcement"),
        EVENT("$EVENTS/{id}/winner-announcement", "event_winner_announcement")
    }

    data class WinnerDescriptionCase(val name: String, val sent: String, val stored: String) {
        override fun toString(): String = name
    }

    companion object {
        private const val CONTESTS = "/admin/api/v1/contests"
        private const val EVENTS = "/admin/api/v1/events"
        private const val FAN_NOTES = "/admin/api/v1/fannotes"
        private const val BOARDS = "/admin/api/v1/boards"
        private const val DAILY_MESSAGES = "/admin/api/v1/dailymessages"
        private const val TEXT_MAX_BYTES = 65_535
        private const val VARCHAR_MAX = 255
        private const val THUMBNAIL_URL = "https://test-bucket.s3.amazonaws.com/images/thumbnail.jpg"
        private const val SELECT_STATUS = "SELECT status FROM contest WHERE id = ?"
        private const val SELECT_WINNER_DESCRIPTION = "SELECT description FROM contest_winner"
        private const val ANNOUNCEMENT_FIELDS = """"title":"공지","content":"본문""""
        private const val DAILY_MESSAGE_FIELDS = """"title":"덕담","content":"내용""""
        private val DATE: LocalDate = LocalDate.of(2026, 1, 1)
        private val PAST: LocalDateTime = LocalDateTime.of(2026, 1, 31, 23, 59, 59)
        private val FUTURE: LocalDateTime = LocalDateTime.of(2099, 1, 31, 23, 59, 59)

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
        ).flatMap { (form, omitted) -> omitted.map { MissingPartCase("${form.name} - $it 없음", form, it) } }

        @JvmStatic
        fun jsonDateCases(): List<JsonDateCase> = JsonForm.entries.flatMap { form ->
            listOf(
                JsonDateCase("${form.name} - ${form.dateField} 없음", form, form.body(null)),
                JsonDateCase("${form.name} - ${form.dateField} null", form, form.body("null")),
                JsonDateCase("${form.name} - ${form.dateField} 형식 오류", form, form.body("\"2026/02/01\""))
            )
        }

        @JvmStatic
        fun savedWinnerDescriptions(): List<WinnerDescriptionCase> = listOf(
            WinnerDescriptionCase("255자", "가".repeat(VARCHAR_MAX), "가".repeat(VARCHAR_MAX)),
            WinnerDescriptionCase("255자 + 끝 공백", "가".repeat(VARCHAR_MAX) + " ", "가".repeat(VARCHAR_MAX)),
            WinnerDescriptionCase("이모지 섞은 255 코드 포인트", EMOJI_DESCRIPTION, EMOJI_DESCRIPTION)
        )

        private val EMOJI_DESCRIPTION = "😀".repeat(10) + "가".repeat(VARCHAR_MAX - 10)
    }
}
