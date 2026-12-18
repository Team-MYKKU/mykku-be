package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.MultipartParts.image
import com.example.mykku.util.MultipartParts.text
import io.restassured.RestAssured
import io.restassured.response.Response
import io.restassured.specification.MultiPartSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("현재 동작 - 어드민 생성은 부제목·설명·본문을 받은 값 그대로(콘테스트 부제목만 공백→null), 수정은 공백→null이고 trim하지 않는다 (MAINT-03)")
class AdminContentNormalizationCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String

    private lateinit var viewer: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        viewer = createAndSaveMember()
    }

    @Test
    fun `현재 동작 - 덕질노트 생성은 빈 부제목과 공백 본문을 그대로 저장하고 앱 목록·상세도 그 값이다`() {
        send("POST", FAN_NOTES, fanNoteParts() + Kind.FAN_NOTE.parts("", BLANK)).then().statusCode(200)

        assertValues(Kind.FAN_NOTE, singleId(Kind.FAN_NOTE), "", BLANK)
    }

    @Test
    fun `현재 동작 - 이벤트 생성은 공백 부제목과 빈 설명을 그대로 저장하고 앱 목록·상세도 그 값이다`() {
        val parts = periodParts("이벤트") + Kind.EVENT.parts(BLANK, "") + image("thumbnailImage")

        send("POST", EVENTS, parts).then().statusCode(200)

        assertValues(Kind.EVENT, singleId(Kind.EVENT), BLANK, "")
    }

    @Test
    fun `현재 동작 - 콘테스트 생성은 공백 부제목만 null로 바꾸고 공백 설명은 그대로 저장하며 앱 목록·상세·참여 목록도 그 값이다`() {
        val parts = periodParts("콘테스트") + contestTag() + Kind.CONTEST.parts(BLANK, BLANK) + image("thumbnailImage")

        send("POST", CONTESTS, parts).then().statusCode(200)

        val contestId = singleId(Kind.CONTEST)
        participate(contestId)
        assertValues(Kind.CONTEST, contestId, null, BLANK)
        assertMemberContestValues(null, BLANK)
    }

    @Test
    fun `현재 동작 - 콘테스트 생성은 빈 부제목을 null로 바꾸고 빈 설명은 빈 문자열 그대로 저장하며 앱 목록·상세·참여 목록도 그 값이다`() {
        val parts = periodParts("콘테스트") + contestTag() + Kind.CONTEST.parts("", "") + image("thumbnailImage")

        send("POST", CONTESTS, parts).then().statusCode(200)

        val contestId = singleId(Kind.CONTEST)
        participate(contestId)
        assertValues(Kind.CONTEST, contestId, null, "")
        assertMemberContestValues(null, "")
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["", "   ", "\t"])
    fun `현재 동작 - 덕질노트 수정은 빈 값과 공백만 있는 부제목·본문을 null로 저장하고 앱 목록·상세도 null이다`(blank: String) {
        val id = saveFanNote()

        send("PUT", "$FAN_NOTES/$id", fanNoteUpdateParts() + Kind.FAN_NOTE.parts(blank, blank)).then().statusCode(200)

        assertValues(Kind.FAN_NOTE, id, null, null)
    }

    @Test
    fun `현재 동작 - 덕질노트 수정은 공백이 아닌 부제목·본문의 앞뒤 공백을 지우지 않는다`() {
        val id = saveFanNote()
        val parts = fanNoteUpdateParts() + Kind.FAN_NOTE.parts(PADDED_SUB, PADDED_DESC)

        send("PUT", "$FAN_NOTES/$id", parts).then().statusCode(200)

        assertValues(Kind.FAN_NOTE, id, PADDED_SUB, PADDED_DESC)
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["", "   ", "\t"])
    fun `현재 동작 - 이벤트 수정은 빈 값과 공백만 있는 부제목·설명을 null로 저장하고 앱 목록·상세도 null이다`(blank: String) {
        val id = saveEvent()

        send("PUT", "$EVENTS/$id", imageUpdateParts("이벤트") + Kind.EVENT.parts(blank, blank)).then().statusCode(200)

        assertValues(Kind.EVENT, id, null, null)
    }

    @Test
    fun `현재 동작 - 이벤트 수정은 공백이 아닌 부제목·설명의 앞뒤 공백을 지우지 않는다`() {
        val id = saveEvent()
        val parts = imageUpdateParts("이벤트") + Kind.EVENT.parts(PADDED_SUB, PADDED_DESC)

        send("PUT", "$EVENTS/$id", parts).then().statusCode(200)

        assertValues(Kind.EVENT, id, PADDED_SUB, PADDED_DESC)
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["", "   ", "\t"])
    fun `현재 동작 - 콘테스트 수정은 빈 값과 공백만 있는 부제목·설명을 null로 저장하고 앱 목록·상세·참여 목록도 null이다`(blank: String) {
        val id = saveContest()
        participate(id)

        val parts = imageUpdateParts("콘테스트") + contestTag() + Kind.CONTEST.parts(blank, blank)

        send("PUT", "$CONTESTS/$id", parts).then().statusCode(200)

        assertValues(Kind.CONTEST, id, null, null)
        assertMemberContestValues(null, null)
    }

    @Test
    fun `현재 동작 - 콘테스트 수정은 공백이 아닌 부제목·설명의 앞뒤 공백을 지우지 않는다`() {
        val id = saveContest()
        participate(id)
        val parts = imageUpdateParts("콘테스트") + contestTag() + Kind.CONTEST.parts(PADDED_SUB, PADDED_DESC)

        send("PUT", "$CONTESTS/$id", parts).then().statusCode(200)

        assertValues(Kind.CONTEST, id, PADDED_SUB, PADDED_DESC)
        assertMemberContestValues(PADDED_SUB, PADDED_DESC)
    }

    private fun send(method: String, path: String, parts: List<MultiPartSpecification>): Response {
        var spec = RestAssured.given().sessionId(adminSessionId).contentType("multipart/form-data")
        parts.forEach { spec = spec.multiPart(it) }
        return spec.request(method, path)
    }

    private fun assertValues(kind: Kind, id: Long, sub: String?, desc: String?) {
        val row = jdbcTemplate.queryForMap(kind.selectSql, id)
        assertThat(listOf(row["s"], row["d"])).`as`("DB").containsExactly(sub, desc)
        val detail = appGet(kind.detailPath.replace("{id}", id.toString()))
        assertThat(kind.valuesIn(detail, "data")).`as`("앱 상세").containsExactly(sub, desc)
        val list = appGet(kind.listPath)
        assertThat(list.path<List<Any>>("data.content")).`as`("앱 목록 개수").hasSize(1)
        assertThat(kind.valuesIn(list, "data.content[0]")).`as`("앱 목록").containsExactly(sub, desc)
    }

    private fun assertMemberContestValues(sub: String?, desc: String?) {
        val list = appGet("/api/v1/members/me/contests")
        assertThat(list.path<List<Any>>("data.content")).hasSize(1)
        assertThat(Kind.CONTEST.valuesIn(list, "data.content[0]")).`as`("앱 참여 목록").containsExactly(sub, desc)
    }

    private fun appGet(path: String): Response {
        val response = RestAssured.given().headers(createAuthHeaders(viewer.id)).get(path)
        assertThat(response.statusCode).`as`(path).isEqualTo(200)
        return response
    }

    private fun singleId(kind: Kind): Long =
        jdbcTemplate.queryForObject("SELECT id FROM ${kind.table}", Long::class.java)!!

    private fun participate(contestId: Long) {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여 피드", content = "참여 본문", member = viewer, board = createAndSaveBoard())
        )
        val contest = contestJpaRepository.findById(contestId).orElseThrow()
        contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = viewer, contest = contest, feed = feed)
        )
    }

    private fun fanNoteParts(): List<MultiPartSpecification> =
        listOf(text("title", "노트"), text("productionDate", "2026-01-01"))

    private fun fanNoteUpdateParts(): List<MultiPartSpecification> =
        fanNoteParts() + text("_keepPageImageUrls", "on")

    private fun periodParts(title: String): List<MultiPartSpecification> = listOf(
        text("title", title),
        text("startedAt", "2026-01-01T00:00:00"),
        text("expiredAt", "2099-01-31T00:00:00")
    )

    private fun imageUpdateParts(title: String): List<MultiPartSpecification> =
        periodParts(title) + text("_keepImageUrls", "on")

    private fun contestTag(): MultiPartSpecification = text("tags", "덕질")

    private fun saveFanNote(): Long = fanNoteJpaRepository.save(
        FanNoteJpaEntity(
            title = "노트", subtitle = "기존 부제", content = "기존 본문", productionDate = LocalDate.of(2025, 12, 1)
        )
    ).id!!

    private fun saveEvent(): Long = eventJpaRepository.save(
        EventJpaEntity(
            title = "이벤트", subTitle = "기존 부제", description = "기존 설명", startedAt = STARTED_AT,
            expiredAt = EXPIRED_AT, status = EventStatusType.ACTIVE, thumbnailUrl = THUMBNAIL_URL
        )
    ).id!!

    private fun saveContest(): Long = contestJpaRepository.save(
        ContestJpaEntity(
            title = "콘테스트", subTitle = "기존 부제", description = "기존 설명", startedAt = STARTED_AT,
            expiredAt = EXPIRED_AT, status = ContestStatusType.ACTIVE, thumbnailUrl = THUMBNAIL_URL
        )
    ).id!!

    enum class Kind(
        val table: String,
        val subField: String,
        val descField: String,
        val detailPath: String,
        val listPath: String,
        private val subColumn: String
    ) {
        FAN_NOTE("fan_note", "subtitle", "content", "/api/v1/fan-notes/{id}", "/api/v1/fan-notes", "subtitle"),
        EVENT("event", "subTitle", "description", "/api/v1/events/{id}", "/api/v1/events?status=ALL", "sub_title"),
        CONTEST(
            "contest", "subTitle", "description", "/api/v1/contests/{id}", "/api/v1/contests?status=ALL", "sub_title"
        );

        val selectSql: String
            get() = "SELECT $subColumn s, $descField d FROM $table WHERE id = ?"

        fun parts(sub: String, desc: String): List<MultiPartSpecification> =
            listOf(text(subField, sub), text(descField, desc))

        fun valuesIn(response: Response, prefix: String): List<String?> =
            listOf(response.path<String?>("$prefix.$subField"), response.path<String?>("$prefix.$descField"))
    }

    private companion object {
        const val FAN_NOTES = "/admin/api/v1/fannotes"
        const val EVENTS = "/admin/api/v1/events"
        const val CONTESTS = "/admin/api/v1/contests"
        const val BLANK = "   "
        const val PADDED_SUB = "  앞뒤 공백 부제  "
        const val PADDED_DESC = "\t앞뒤 공백 설명\n"
        const val THUMBNAIL_URL = "https://test-bucket.s3.amazonaws.com/images/thumbnail.jpg"
        val STARTED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
        val EXPIRED_AT: LocalDateTime = LocalDateTime.of(2099, 1, 31, 0, 0)
    }
}
