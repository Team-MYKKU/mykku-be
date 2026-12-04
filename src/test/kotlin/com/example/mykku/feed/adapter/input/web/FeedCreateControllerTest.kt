package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestTagJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestTagJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.feed.adapter.input.web.dto.CreateFeedRequestDto
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.Jackson2Mappers
import com.example.mykku.util.MultipartParts
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.path.json.JsonPath
import io.restassured.response.ValidatableResponse
import io.restassured.specification.MultiPartSpecification
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("피드 작성 API 통합 테스트")
class FeedCreateControllerTest : BaseControllerTest() {

    private val objectMapper = Jackson2Mappers.PLAIN

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestTagJpaRepository: ContestTagJpaRepository

    @Test
    @DisplayName("피드 작성 - 태그는 trim·빈 값 제외·중복 제거 뒤 입력 순서로, 이미지 2장은 업로드 결과로 저장된다")
    fun `createFeed - 태그를 정규화하고 이미지 2장을 저장한다`() {
        val (member, boardId) = saveMemberAndBoardWithDistinctIds()
        val request = request(boardId, listOf(" a ", "a", "", "b"))

        val json = postFeed(member.id, request, images = 2)
            .statusCode(200)
            .body("message", equalTo("피드가 성공적으로 작성되었습니다."))
            .body("data.tags", contains("a", "b"))
            .body("data.authorId", equalTo(member.memberId))
            .extract().jsonPath()

        assertThat(testImageUploadService.uploadedUrls).hasSize(2)
        assertImagesMatchUploads(json)
        assertThat(tagTitles(json.getLong("data.id"))).containsExactly("a", "b")
    }

    @Test
    @DisplayName("피드 작성 - 태그는 정렬하지 않고 정규화 뒤 처음 나온 순서대로 응답·저장된다")
    fun `createFeed - 태그는 정렬하지 않고 처음 나온 순서를 지킨다`() {
        val (member, boardId) = saveMemberAndBoardWithDistinctIds()
        val request = request(boardId, listOf("b", " a ", "", "b"))

        val feedId = postFeed(member.id, request)
            .statusCode(200)
            .body("data.tags", contains("b", "a"))
            .extract().jsonPath().getLong("data.id")

        assertThat(tagTitles(feedId)).containsExactly("b", "a")
    }

    @Test
    @DisplayName("피드 작성 - 이미지 10장은 저장된다")
    fun `createFeed - 이미지 10장은 저장된다`() {
        val (member, boardId) = saveMemberAndBoardWithDistinctIds()

        val json = postFeed(member.id, request(boardId, listOf("a")), images = 10)
            .statusCode(200)
            .extract().jsonPath()

        assertThat(testImageUploadService.uploadedUrls).hasSize(10)
        assertImagesMatchUploads(json)
    }

    @Test
    @DisplayName("피드 작성 - 서로 다른 태그 7개는 상한(7개) 안이라 200이고 7개 모두 입력 순서로 응답·저장된다")
    fun `createFeed - 서로 다른 태그 7개는 저장된다`() {
        val (member, boardId) = saveMemberAndBoardWithDistinctIds()

        val feedId = postFeed(member.id, request(boardId, SEVEN_TAGS))
            .statusCode(200)
            .body("data.tags", equalTo(SEVEN_TAGS))
            .extract().jsonPath().getLong("data.id")

        assertThat(tagTitles(feedId)).isEqualTo(SEVEN_TAGS)
    }

    @Test
    @DisplayName("피드 작성 - 없는 boardId는 404 BO001이고 피드 행이 생기지 않는다")
    fun `createFeed - 없는 게시판은 404 BO001`() {
        val member = createAndSaveMember()

        postFeed(member.id, request(NON_EXISTENT_BOARD_ID, listOf("a")), images = 1)
            .statusCode(404)
            .body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))

        assertThat(testImageUploadService.uploadedUrls).isEmpty()
        assertThat(countRows("feed")).isZero()
    }

    @Test
    @DisplayName("피드 작성 - 이미지 11장은 컨트롤러에서 400 FD102로 막혀 업로드와 피드 행이 없다")
    fun `createFeed - 이미지 11장은 업로드 전에 400 FD102`() {
        val member = createAndSaveMember()

        postFeed(member.id, request(createAndSaveBoard().id!!, listOf("a")), images = 11)
            .statusCode(400)
            .body("code", equalTo(FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED.code))

        assertThat(testImageUploadService.uploadedUrls).isEmpty()
        assertThat(countRows("feed")).isZero()
    }

    @ParameterizedTest(name = "{displayName} [{1}]")
    @MethodSource("invalidTags")
    @DisplayName("피드 작성 - 규칙을 어긴 태그는 400이고 롤백되어 피드·태그·이미지 행이 없다")
    fun `createFeed - 규칙을 어긴 태그는 400이고 롤백된다`(tag: String, errorCode: FeedErrorCode) {
        val member = createAndSaveMember()

        postFeed(member.id, request(createAndSaveBoard().id!!, listOf("정상", tag)), images = 1)
            .statusCode(400)
            .body("code", equalTo(errorCode.code))

        assertThat(listOf("feed", "feed_tag", "feed_image").map(::countRows)).containsOnly(0)
    }

    @Test
    @DisplayName("콘테스트 자동 참여 - 요구 태그를 모두 포함하면 contest·feed·member가 맞는 참여 행 1개가 생긴다")
    fun `createFeed - 요구 태그를 모두 포함하면 참여 1행`() {
        offsetMemberAndContestIds()
        val member = createAndSaveMember()
        val contest = saveContest(listOf("태그A", "태그B"))

        val feedId = createFeedWithTags(member, listOf("태그B", "기타", "태그A"))

        assertThat(participations()).containsExactly(listOf(contest.id!!, feedId, member.id))
    }

    @Test
    @DisplayName("콘테스트 자동 참여 - 요구 태그 2개 중 1개만 있으면 참여 행이 없다")
    fun `createFeed - 요구 태그 일부만 맞으면 참여 0행`() {
        val member = createAndSaveMember()
        saveContest(listOf("태그A", "태그B"))

        createFeedWithTags(member, listOf("태그A"))

        assertThat(participations()).isEmpty()
    }

    @Test
    @DisplayName("콘테스트 자동 참여 - 마감이 지난 ACTIVE 콘테스트는 태그가 맞아도 참여 행이 없다")
    fun `createFeed - 마감 지난 ACTIVE 콘테스트는 참여 0행`() {
        val member = createAndSaveMember()
        saveContest(listOf("태그A"), startedAt = daysFromNow(-8), expiredAt = daysFromNow(-1))

        createFeedWithTags(member, listOf("태그A"))

        assertThat(participations()).isEmpty()
    }

    @Test
    @DisplayName("콘테스트 자동 참여 - 마감 전이어도 WINNER_SELECTED 콘테스트는 참여 행이 없다")
    fun `createFeed - WINNER_SELECTED 콘테스트는 참여 0행`() {
        val member = createAndSaveMember()
        saveContest(listOf("태그A"), status = ContestStatusType.WINNER_SELECTED)

        createFeedWithTags(member, listOf("태그A"))

        assertThat(participations()).isEmpty()
    }

    @Test
    @DisplayName("콘테스트 자동 참여 - 태그가 없는 ACTIVE 콘테스트는 참여 행이 없다")
    fun `createFeed - 태그 없는 콘테스트는 참여 0행`() {
        val member = createAndSaveMember()
        saveContest(emptyList())

        createFeedWithTags(member, listOf("태그A"))

        assertThat(participations()).isEmpty()
    }

    @Test
    @DisplayName("콘테스트 자동 참여 - 요구 태그와 대소문자만 다르면(요구 Tag, 피드 tag) 참여 행이 없다")
    fun `createFeed - 대소문자만 다른 태그는 참여 0행`() {
        val member = createAndSaveMember()
        saveContest(listOf("Tag"))

        createFeedWithTags(member, listOf("tag"))

        assertThat(participations()).isEmpty()
    }

    @Test
    @DisplayName("콘테스트 자동 참여 - 두 콘테스트의 요구 태그를 함께 만족하면 참여 행이 2개 생긴다")
    fun `createFeed - 두 콘테스트를 함께 만족하면 참여 2행`() {
        offsetMemberAndContestIds()
        val member = createAndSaveMember()
        val first = saveContest(listOf("태그A"))
        val second = saveContest(listOf("태그A", "태그B"))

        val feedId = createFeedWithTags(member, listOf("태그A", "태그B"))

        assertThat(participations())
            .containsExactly(listOf(first.id!!, feedId, member.id), listOf(second.id!!, feedId, member.id))
    }

    @Test
    @DisplayName("콘테스트 자동 참여 - 콘테스트마다 자기 요구 태그로 판정해 [태그A] 피드는 [태그A, 태그B] 콘테스트에는 참여하지 않는다")
    fun `createFeed - 콘테스트마다 자기 요구 태그로 판정한다`() {
        offsetMemberAndContestIds()
        val member = createAndSaveMember()
        val satisfied = saveContest(listOf("태그A"))
        saveContest(listOf("태그A", "태그B"))

        val feedId = createFeedWithTags(member, listOf("태그A"))

        assertThat(participations()).containsExactly(listOf(satisfied.id!!, feedId, member.id))
    }

    @Test
    @DisplayName("콘테스트 자동 참여 - 시작 전(startedAt이 미래)인 ACTIVE 콘테스트도 참여 행이 생긴다")
    fun `createFeed - 시작 전 ACTIVE 콘테스트도 참여 1행`() {
        offsetMemberAndContestIds()
        val member = createAndSaveMember()
        val contest = saveContest(listOf("태그A"), startedAt = daysFromNow(1), expiredAt = daysFromNow(7))

        val feedId = createFeedWithTags(member, listOf("태그A"))

        assertThat(participations()).containsExactly(listOf(contest.id!!, feedId, member.id))
    }

    @Test
    @DisplayName("콘테스트 자동 참여 - 피드 태그는 앞뒤 공백을 지운 뒤 비교해 \" 태그 \"가 요구 태그 \"태그\"를 만족한다")
    fun `createFeed - 앞뒤 공백을 지운 피드 태그로 비교한다`() {
        offsetMemberAndContestIds()
        val member = createAndSaveMember()
        val contest = saveContest(listOf("태그"))

        val feedId = createFeedWithTags(member, listOf(" 태그 "))

        assertThat(participations()).containsExactly(listOf(contest.id!!, feedId, member.id))
    }

    private fun assertImagesMatchUploads(json: JsonPath) {
        val feedId = json.getLong("data.id")
        assertThat(json.getList<String>("data.images.url")).isEqualTo(testImageUploadService.uploadedUrls)
        assertThat(json.getList<Int>("data.images.width")).containsOnly(800)
        assertThat(json.getList<Int>("data.images.height")).containsOnly(600)
        assertThat(json.getList<Number>("data.images.id").map { it.toLong() }).isEqualTo(imageIds(feedId))
        assertThat(imageUrls(feedId)).isEqualTo(testImageUploadService.uploadedUrls)
    }

    private fun postFeed(memberPk: Long, request: CreateFeedRequestDto, images: Int = 0): ValidatableResponse {
        val spec = RestAssured.given()
            .headers(createAuthHeaders(memberPk))
            .contentType(ContentType.MULTIPART)
            .multiPart(jsonPart(request))
        repeat(images) { spec.multiPart(MultipartParts.image("images")) }
        return spec.`when`().post("/api/v1/feeds").then()
    }

    private fun jsonPart(request: CreateFeedRequestDto): MultiPartSpecification =
        MultiPartSpecBuilder(objectMapper.writeValueAsString(request))
            .controlName("request")
            .mimeType("application/json")
            .charset(Charsets.UTF_8)
            .build()

    private fun request(boardId: Long, tags: List<String>): CreateFeedRequestDto =
        CreateFeedRequestDto(title = "새 피드", content = "새 피드 본문", boardId = boardId, tags = tags)

    private fun saveMemberAndBoardWithDistinctIds(): Pair<MemberJpaEntity, Long> {
        createAndSaveMember(memberId = "decoy", email = "decoy@example.com", socialId = "decoy")
        repeat(2) { createAndSaveBoard(title = "다른 게시판") }
        return createAndSaveMember() to createAndSaveBoard().id!!
    }

    private fun createFeedWithTags(member: MemberJpaEntity, tags: List<String>): Long =
        postFeed(member.id, request(createAndSaveBoard().id!!, tags))
            .statusCode(200)
            .extract().jsonPath().getLong("data.id")

    private fun saveContest(
        tags: List<String>,
        status: ContestStatusType = ContestStatusType.ACTIVE,
        startedAt: LocalDateTime = daysFromNow(-1),
        expiredAt: LocalDateTime = daysFromNow(7)
    ): ContestJpaEntity {
        val contest = contestJpaRepository.save(
            ContestJpaEntity(
                title = "콘테스트",
                startedAt = startedAt,
                expiredAt = expiredAt,
                status = status,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
        tags.forEach { contestTagJpaRepository.save(ContestTagJpaEntity(title = it, contest = contest)) }
        return contest
    }

    private fun offsetMemberAndContestIds() {
        repeat(3) { createAndSaveMember(memberId = "other$it", email = "other$it@example.com", socialId = "other$it") }
        saveContest(emptyList(), status = ContestStatusType.EXPIRED)
    }

    private fun daysFromNow(days: Long): LocalDateTime = LocalDateTime.now().plusDays(days)

    private fun participations(): List<List<Long>> =
        jdbcTemplate.query(SELECT_PARTICIPATIONS) { rs, _ ->
            listOf(rs.getLong("contest_id"), rs.getLong("feed_id"), rs.getLong("member_id"))
        }

    private fun countRows(table: String): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $table", Int::class.java)!!

    private fun tagTitles(feedId: Long): List<String> =
        jdbcTemplate.queryForList(SELECT_TAG_TITLES, String::class.java, feedId).requireNoNulls()

    private fun imageIds(feedId: Long): List<Long> =
        jdbcTemplate.queryForList(SELECT_IMAGE_IDS, Long::class.java, feedId).requireNoNulls()

    private fun imageUrls(feedId: Long): List<String> =
        jdbcTemplate.queryForList(SELECT_IMAGE_URLS, String::class.java, feedId).requireNoNulls()

    companion object {
        private const val NON_EXISTENT_BOARD_ID = 99999L
        private const val SELECT_TAG_TITLES = "SELECT title FROM feed_tag WHERE feed_id = ? ORDER BY id"
        private const val SELECT_IMAGE_IDS = "SELECT id FROM feed_image WHERE feed_id = ? ORDER BY id"
        private const val SELECT_IMAGE_URLS = "SELECT url FROM feed_image WHERE feed_id = ? ORDER BY id"
        private const val SELECT_PARTICIPATIONS =
            "SELECT contest_id, feed_id, member_id FROM contest_participation ORDER BY contest_id"
        private val SEVEN_TAGS = (1..7).map { "태그$it" }

        @JvmStatic
        fun invalidTags(): List<Arguments> = listOf(
            Arguments.of("ㅋㅋ", FeedErrorCode.TAG_INVALID_FORMAT),
            Arguments.of("a".repeat(21), FeedErrorCode.TAG_TITLE_TOO_LONG)
        )
    }
}
