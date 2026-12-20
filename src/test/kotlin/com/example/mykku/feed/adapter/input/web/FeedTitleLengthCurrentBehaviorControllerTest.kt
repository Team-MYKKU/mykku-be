package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.Jackson2Mappers
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("현재 동작 - 피드 제목은 255자(코드 포인트)까지 저장되고, 초과분이 끝 공백뿐이면 잘려 저장되며 그 밖의 초과는 409 C302다 (BUG-37)")
class FeedTitleLengthCurrentBehaviorControllerTest : BaseControllerTest() {

    private val objectMapper = Jackson2Mappers.PLAIN

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var author: MemberJpaEntity

    private lateinit var board: BoardJpaEntity

    @BeforeEach
    fun setUpAuthor() {
        author = createAndSaveMember()
        board = createAndSaveBoard()
    }

    @ParameterizedTest(name = "끝 공백 {0}개")
    @ValueSource(ints = [1, 2])
    fun `현재 동작 - 255자 뒤에 끝 공백을 붙인 제목으로 작성하면 200이고 응답 title은 보낸 값, 저장과 재조회는 255자다`(spaces: Int) {
        val title = MAX_TITLE + " ".repeat(spaces)

        val response = create(title)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.title")).isEqualTo(title)
        assertStoredAndFetched(response.path<Int>("data.id").toLong(), MAX_TITLE)
    }

    @ParameterizedTest(name = "끝 공백 {0}개")
    @ValueSource(ints = [1, 2])
    fun `현재 동작 - 255자 뒤에 끝 공백을 붙인 제목으로 수정하면 200이고 응답 title은 보낸 값, 저장과 재조회는 255자다`(spaces: Int) {
        val feedId = saveFeed()
        val title = MAX_TITLE + " ".repeat(spaces)

        val response = update(feedId, title)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.title")).isEqualTo(title)
        assertStoredAndFetched(feedId, MAX_TITLE)
    }

    @Test
    fun `현재 동작 - 이모지를 섞은 255 코드 포인트 제목은 UTF-16 길이가 255를 넘어도 작성과 수정 모두 200이고 그대로 저장된다`() {
        assertThat(EMOJI_TITLE.length).isGreaterThan(MAX_CODE_POINTS)
        val created = create(EMOJI_TITLE)
        val updatedFeedId = saveFeed()
        val updated = update(updatedFeedId, EMOJI_TITLE)

        assertThat(listOf(created.statusCode, updated.statusCode)).containsOnly(200)
        assertStoredAndFetched(created.path<Int>("data.id").toLong(), EMOJI_TITLE)
        assertStoredAndFetched(updatedFeedId, EMOJI_TITLE)
    }

    @Test
    fun `현재 동작 - 초과분에 공백이 아닌 문자가 있으면 중간에 공백이 있어도 작성은 409 C302이고 피드 행이 생기지 않는다`() {
        val response = create("가".repeat(MAX_CODE_POINTS - 1) + " 가")

        assertThat(response.statusCode).isEqualTo(409)
        assertThat(response.path<String>("code")).isEqualTo(CommonErrorCode.DATA_INTEGRITY_VIOLATION.code)
        assertThat(jdbcTemplate.queryForObject(COUNT_FEEDS, Int::class.java)).isZero()
    }

    private fun create(title: String): Response =
        multipart(mapOf("title" to title, "content" to CONTENT, "boardId" to board.id)).post(FEEDS_PATH)

    private fun update(feedId: Long, title: String): Response =
        multipart(mapOf("title" to title)).patch(FEED_PATH, feedId)

    private fun multipart(request: Map<String, Any?>): RequestSpecification =
        RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.MULTIPART)
            .multiPart(
                MultiPartSpecBuilder(objectMapper.writeValueAsString(request))
                    .controlName("request")
                    .mimeType("application/json")
                    .charset(Charsets.UTF_8)
                    .build()
            )

    private fun saveFeed(): Long = feedJpaRepository.save(
        FeedJpaEntity(title = "원래 제목", content = CONTENT, member = author, board = board)
    ).id!!

    private fun assertStoredAndFetched(feedId: Long, expectedTitle: String) {
        assertThat(jdbcTemplate.queryForObject(SELECT_TITLE, String::class.java, feedId)).isEqualTo(expectedTitle)
        val fetched = RestAssured.given().get(FEED_PATH, feedId)
        assertThat(fetched.statusCode).isEqualTo(200)
        assertThat(fetched.path<String>("data.title")).isEqualTo(expectedTitle)
    }

    private companion object {
        const val FEEDS_PATH = "/api/v1/feeds"
        const val FEED_PATH = "/api/v1/feeds/{feedId}"
        const val CONTENT = "제목 길이 경계 본문"
        const val MAX_CODE_POINTS = 255
        const val COUNT_FEEDS = "SELECT COUNT(*) FROM feed"
        const val SELECT_TITLE = "SELECT title FROM feed WHERE id = ?"
        val MAX_TITLE = "가".repeat(MAX_CODE_POINTS)
        val EMOJI_TITLE = "😀".repeat(10) + "가".repeat(MAX_CODE_POINTS - 10)
    }
}
