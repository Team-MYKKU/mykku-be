package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.config.AdminOfficialAccountProperties
import com.example.mykku.admin.dto.feed.OfficialFeedLimits
import com.example.mykku.admin.dto.feed.OfficialFeedUpdateRequest
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.admin.exception.OfficialAccountProblem
import com.example.mykku.admin.service.AdminOfficialFeedService
import com.example.mykku.admin.support.OfficialAccountFixture
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestTagJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestTagJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedTagJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedTagJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.LogCapture
import com.example.mykku.util.MultipartParts
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("어드민 공식 계정 글 작성·수정 API 통합 테스트")
class AdminOfficialFeedApiControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var officialAccountProperties: AdminOfficialAccountProperties

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedTagJpaRepository: FeedTagJpaRepository

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestTagJpaRepository: ContestTagJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String
    private lateinit var board: BoardJpaEntity

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        createAndSaveMember(memberId = "decoy", email = "decoy@example.com", socialId = "decoy")
        board = createAndSaveBoard(title = "공지게시판")
    }

    @Test
    @DisplayName("작성 - 설정한 공식 계정 회원으로 제목·본문·태그·이미지를 저장하고 200에 작성 결과를 준다")
    fun `작성 - 공식 계정 회원으로 저장한다`() {
        val official = saveOfficialMember()

        val feedId = create(board.id!!, """{"title":"공지 제목","content":"공지 본문","tags":["공지"," 공지 ","새소식"]}""", 2)
            .statusCode(200)
            .body("message", equalTo("공식 계정 글이 작성되었습니다"))
            .body("data.authorId", equalTo(OFFICIAL_MEMBER_ID))
            .body("data.tags", contains("공지", "새소식"))
            .body("data.images.size()", equalTo(2))
            .extract().jsonPath().getLong("data.id")

        assertThat(authorPkOf(feedId)).isEqualTo(official.id).isEqualTo(OfficialAccountFixture.MEMBER_PK)
        assertThat(testImageUploadService.uploadedUrls).hasSize(2)
    }

    @Test
    @DisplayName("작성 - 진행 중 콘테스트의 태그를 모두 달아도 공식 계정 글은 참여 기록을 만들지 않는다(같은 태그의 앱 작성은 만든다)")
    fun `작성 - 공식 계정 글은 콘테스트 참여 기록을 만들지 않는다`() {
        saveOfficialMember()
        saveActiveContest("공지")
        val appWriter = createAndSaveMember(memberId = "appwriter", email = "app@example.com", socialId = "app")

        create(board.id!!, """{"title":"공지","content":"본문","tags":["공지"]}""").statusCode(200)
        assertThat(participationCount()).isZero()

        appCreate(appWriter, """{"title":"앱 글","content":"본문","boardId":${board.id},"tags":["공지"]}""")
            .statusCode(200)
        assertThat(participationCount()).isEqualTo(1)
    }

    @Test
    @DisplayName("작성 - 제목 공백·본문 1000자 초과·태그 8개·태그 null은 400 C101, 이미지 11장은 400 FD102이고 아무것도 올리지 않는다")
    fun `작성 - 검증 실패`() {
        saveOfficialMember()
        val tooLong = "가".repeat(1001)
        val eightTags = (1..8).joinToString(",") { "\"태그$it\"" }

        assertInvalid(create(board.id!!, """{"title":" ","content":"본문"}"""), OfficialFeedLimits.TITLE_REQUIRED_MESSAGE)
        assertInvalid(
            create(board.id!!, """{"title":"제목","content":"$tooLong"}"""),
            OfficialFeedLimits.CONTENT_SIZE_MESSAGE
        )
        assertInvalid(
            create(board.id!!, """{"title":"제목","content":"본문","tags":[$eightTags]}"""),
            OfficialFeedLimits.TAG_COUNT_MESSAGE
        )
        assertInvalid(
            create(board.id!!, """{"title":"제목","content":"본문","tags":["공지",null]}"""),
            OfficialFeedLimits.TAG_NULL_MESSAGE
        )
        create(board.id!!, """{"title":"제목","content":"본문"}""", 11).statusCode(400)
            .body("code", equalTo(FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED.code))

        assertThat(testImageUploadService.uploadedUrls).isEmpty()
        assertThat(feedJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName("작성 - 없는 게시판이면 404 BO001이고 이미지를 올리지 않는다")
    fun `작성 - 없는 게시판`() {
        saveOfficialMember()

        create(999999L, """{"title":"제목","content":"본문"}""", 1)
            .statusCode(404)
            .body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))

        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("작성 - 공식 계정 PK의 회원이 없거나 프로필이 미완성이면 400 AD101에 원인별 메시지가 오고 글을 만들지 않는다")
    fun `작성 - 공식 계정 회원 없음과 프로필 미완성`() {
        assertOfficialProblem(OfficialAccountProblem.MEMBER_NOT_FOUND)

        OfficialAccountFixture.insert(jdbcTemplate, nickname = null)
        assertOfficialProblem(OfficialAccountProblem.PROFILE_INCOMPLETE)

        assertThat(feedJpaRepository.count()).isZero()
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("작성·수정 - 공식 계정 PK나 아이디 설정이 비어 있으면 400 AD101 NOT_CONFIGURED 메시지다")
    fun `작성·수정 - 공식 계정 미설정`() {
        val feed = saveFeed(saveOfficialMember())
        listOf<Pair<Long?, String>>(null to OFFICIAL_MEMBER_ID, OfficialAccountFixture.MEMBER_PK to " ").forEach {
            withOfficialAccountSetting(it.first, it.second) {
                assertOfficialProblem(OfficialAccountProblem.NOT_CONFIGURED)
                update(feed.id!!, """{"title":"새 제목"}""", 1).statusCode(400)
                    .body("code", equalTo(AdminErrorCode.INVALID_REQUEST.code))
                    .body("message", equalTo(OfficialAccountProblem.NOT_CONFIGURED.message))
            }
        }
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("작성·수정 - PK 회원의 아이디가 바뀌고 그 아이디를 다른 회원이 가져가면 둘 다 400 AD101 MEMBER_ID_MISMATCH로 막는다")
    fun `작성·수정 - 아이디가 다른 회원에게 넘어가면 막는다`() {
        val officialFeed = saveFeed(saveOfficialMember())
        jdbcTemplate.update("UPDATE member SET member_id = 'renamed' WHERE id = ?", OfficialAccountFixture.MEMBER_PK)
        val impostorFeed = saveFeed(saveOtherMember(OFFICIAL_MEMBER_ID))

        assertOfficialProblem(OfficialAccountProblem.MEMBER_ID_MISMATCH)
        listOf(officialFeed, impostorFeed).forEach { feed ->
            update(feed.id!!, """{"title":"바꾼 제목"}""").statusCode(400)
                .body("code", equalTo(AdminErrorCode.INVALID_REQUEST.code))
                .body("message", equalTo(OfficialAccountProblem.MEMBER_ID_MISMATCH.message))
        }
        assertThat(feedJpaRepository.findAll().map { it.title }).containsOnly("원래 제목")
    }

    @Test
    @DisplayName("작성 - PK 회원이 탈퇴하고 그 아이디를 다른 회원이 가져가도 그 회원의 글로 쓰지 않고 400 AD101 MEMBER_NOT_FOUND다")
    fun `작성 - 탈퇴 뒤 아이디를 다른 회원이 가져가도 막는다`() {
        withdraw(saveOfficialMember())
        saveOtherMember(OFFICIAL_MEMBER_ID)

        assertOfficialProblem(OfficialAccountProblem.MEMBER_NOT_FOUND)
        assertThat(feedJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName("수정 - 공식 계정 글은 제목·본문·태그를 바꾸고 고른 기존 이미지를 지우고 새 이미지를 더한다")
    fun `수정 - 공식 계정 글`() {
        val feed = saveFeed(saveOfficialMember())
        val imageUrls = createAndSaveFeedImages(feed, "keep.jpg", "drop.jpg")
        val dropId = imageIdOf(imageUrls[1])

        update(feed.id!!, """{"title":"새 제목","content":"새 본문","tags":["새태그"],"deleteImageIds":[$dropId]}""", 1)
            .statusCode(200)
            .body("message", equalTo("공식 계정 글이 수정되었습니다"))
            .body("data.title", equalTo("새 제목"))
            .body("data.content", equalTo("새 본문"))
            .body("data.tags.title", contains("새태그"))
            .body("data.images.url", contains(imageUrls[0], testImageUploadService.uploadedUrls.single()))
    }

    @Test
    @DisplayName("수정 - 공식 계정이 쓰지 않은 글은 403 FD201이고 글·이미지는 그대로이며 새 이미지를 올리지 않는다")
    fun `수정 - 공식 계정 글이 아니면 403`() {
        saveOfficialMember()
        val feed = saveFeed(createAndSaveMember(memberId = "someone", email = "someone@example.com", socialId = "s"))

        update(feed.id!!, """{"title":"바꾼 제목","content":"바꾼 본문"}""", 1)
            .statusCode(403)
            .body("code", equalTo(FeedErrorCode.FEED_FORBIDDEN_ACCESS.code))

        assertThat(feedJpaRepository.findById(feed.id!!).get().title).isEqualTo("원래 제목")
        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("수정 - 없는 글은 404 FD001, 제목을 공백으로 보내면 400 C101이다")
    fun `수정 - 없는 글과 공백 제목`() {
        val feed = saveFeed(saveOfficialMember())

        update(999999L, """{"title":"새 제목"}""").statusCode(404).body("code", equalTo(FeedErrorCode.FEED_NOT_FOUND.code))
        assertInvalid(update(feed.id!!, """{"title":" "}"""), OfficialFeedUpdateRequest.BLANK_TEXT_MESSAGE)
    }

    @Test
    @DisplayName("수정 - 남는 이미지와 새 이미지가 10장을 넘으면 400 FD102, 이 글의 이미지가 아닌 ID를 지우려 하면 400 FD103이다")
    fun `수정 - 이미지 개수 초과와 남의 이미지 삭제`() {
        val feed = saveFeed(saveOfficialMember())
        createAndSaveFeedImages(feed, *(1..9).map { "keep$it.jpg" }.toTypedArray())
        val otherImage = createAndSaveFeedImages(saveFeed(saveOtherMember("elsewhere")), "x.jpg")

        update(feed.id!!, """{"title":"새 제목"}""", 2).statusCode(400)
            .body("code", equalTo(FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED.code))
        update(feed.id!!, """{"deleteImageIds":[${imageIdOf(otherImage.single())}]}""").statusCode(400)
            .body("code", equalTo(FeedErrorCode.FEED_IMAGE_NOT_FOUND.code))

        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("관리자 세션이 없으면 작성·수정 모두 401 AD202다")
    fun `세션 없으면 401`() {
        val feed = saveFeed(saveOfficialMember())

        multipart(null, """{"title":"제목","content":"본문"}""", 0).post("/admin/api/v1/boards/${board.id}/feeds")
            .then().statusCode(401).body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code))
        multipart(null, """{"title":"제목"}""", 0).patch("/admin/api/v1/feeds/${feed.id}")
            .then().statusCode(401).body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code))
    }

    @Test
    @DisplayName("수정 - 제목만 보내면 본문·태그·이미지는 그대로 두고 제목만 바꾼다(앱 수정 규칙)")
    fun `수정 - 보내지 않은 항목은 그대로다`() {
        val feed = saveFeed(saveOfficialMember())
        val imageUrls = createAndSaveFeedImages(feed, "a.jpg", "b.jpg")
        listOf("공지", "안내").forEach { feedTagJpaRepository.save(FeedTagJpaEntity(feed = feed, title = it)) }

        update(feed.id!!, """{"title":"새 제목"}""").statusCode(200)
            .body("data.title", equalTo("새 제목"))
            .body("data.content", equalTo("원래 본문"))
            .body("data.tags.title", contains("공지", "안내"))
            .body("data.images.url", contains(*imageUrls.toTypedArray()))

        val stored = feedJpaRepository.findById(feed.id!!).get()
        assertThat(stored.content).isEqualTo("원래 본문")
        assertThat(feedTagJpaRepository.findByFeedOrderByIdAsc(stored).map { it.title }).containsExactly("공지", "안내")
    }

    @Test
    @DisplayName("수정 - 작성자가 탈퇴한 글(작성자 없음)도 공식 계정 글이 아니라 403 FD201이고 이미지를 올리지 않는다")
    fun `수정 - 탈퇴 회원 글은 403`() {
        saveOfficialMember()
        val leaver = createAndSaveMember(memberId = "leaver", email = "leaver@example.com", socialId = "leaver")
        val feed = saveFeed(leaver)
        withdraw(leaver)

        update(feed.id!!, """{"title":"바꾼 제목"}""", 1).statusCode(403)
            .body("code", equalTo(FeedErrorCode.FEED_FORBIDDEN_ACCESS.code))

        assertThat(testImageUploadService.uploadedUrls).isEmpty()
    }

    @Test
    @DisplayName("작성·수정에 성공하면 INFO 로그에 글 ID·게시판 ID·공식 계정 회원 PK를 남긴다")
    fun `작성·수정 로그`() {
        saveOfficialMember()
        var feedId = 0L

        val messages = LogCapture(AdminOfficialFeedService::class.java).use { logs ->
            feedId = create(board.id!!, """{"title":"공지","content":"본문"}""").statusCode(200)
                .extract().jsonPath().getLong("data.id")
            update(feedId, """{"title":"새 공지"}""").statusCode(200)
            logs.messages(Level.INFO)
        }

        assertThat(messages).containsExactly(
            "admin create official feed id=$feedId, boardId=${board.id}, memberPk=${OfficialAccountFixture.MEMBER_PK}",
            "admin update official feed id=$feedId, memberPk=${OfficialAccountFixture.MEMBER_PK}"
        )
    }

    private fun assertInvalid(response: ValidatableResponse, message: String) {
        response.statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .body("message", equalTo(message))
    }

    private fun assertOfficialProblem(problem: OfficialAccountProblem) {
        create(board.id!!, """{"title":"제목","content":"본문"}""", 1)
            .statusCode(400)
            .body("code", equalTo(AdminErrorCode.INVALID_REQUEST.code))
            .body("message", equalTo(problem.message))
    }

    private fun create(boardId: Long, json: String, images: Int = 0): ValidatableResponse =
        multipart(adminSessionId, json, images).post("/admin/api/v1/boards/$boardId/feeds").then()

    private fun update(feedId: Long, json: String, images: Int = 0): ValidatableResponse =
        multipart(adminSessionId, json, images).patch("/admin/api/v1/feeds/$feedId").then()

    private fun appCreate(member: MemberJpaEntity, json: String): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(member.id)).contentType(ContentType.MULTIPART)
            .multiPart(jsonPart(json)).`when`().post("/api/v1/feeds").then()

    private fun multipart(session: String?, json: String, images: Int) = RestAssured.given()
        .apply { session?.let { sessionId(it) } }
        .contentType(ContentType.MULTIPART)
        .multiPart(jsonPart(json))
        .apply { repeat(images) { multiPart(MultipartParts.image("images")) } }
        .`when`()

    private fun jsonPart(json: String) = MultiPartSpecBuilder(json).controlName("request")
        .mimeType("application/json").charset(Charsets.UTF_8).build()

    private fun saveOfficialMember(): MemberJpaEntity {
        OfficialAccountFixture.insert(jdbcTemplate)
        return memberJpaRepository.findById(OfficialAccountFixture.MEMBER_PK).get()
    }

    private fun saveOtherMember(memberId: String): MemberJpaEntity = createAndSaveEmailMember(
        email = "$memberId@example.com",
        password = "encoded",
        memberId = memberId,
        nickname = "다른"
    )

    private fun withOfficialAccountSetting(memberPk: Long?, memberId: String, block: () -> Unit) {
        val configured = officialAccountProperties.memberPk to officialAccountProperties.memberId
        officialAccountProperties.memberPk = memberPk
        officialAccountProperties.memberId = memberId
        try {
            block()
        } finally {
            officialAccountProperties.memberPk = configured.first
            officialAccountProperties.memberId = configured.second
        }
    }

    private fun saveFeed(author: MemberJpaEntity): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = "원래 제목", content = "원래 본문", board = board, member = author))

    private fun saveActiveContest(tag: String) {
        val contest = contestJpaRepository.save(
            ContestJpaEntity(
                title = "진행 콘테스트",
                startedAt = LocalDateTime.now().minusDays(1),
                expiredAt = LocalDateTime.now().plusDays(7),
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
        contestTagJpaRepository.save(ContestTagJpaEntity(title = tag, contest = contest))
    }

    private fun authorPkOf(feedId: Long): Long =
        jdbcTemplate.queryForObject("SELECT member_id FROM feed WHERE id = ?", Long::class.java, feedId)!!

    private fun imageIdOf(url: String): Long =
        jdbcTemplate.queryForObject("SELECT id FROM feed_image WHERE url = ?", Long::class.java, url)!!

    private fun participationCount(): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM contest_participation", Int::class.java)!!

    private companion object {
        const val OFFICIAL_MEMBER_ID = "testofficial"
    }
}
