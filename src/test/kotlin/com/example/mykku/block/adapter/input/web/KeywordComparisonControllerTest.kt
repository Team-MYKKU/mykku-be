package com.example.mykku.block.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.KeywordBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.KeywordBlockJpaRepository
import com.example.mykku.block.exception.BlockErrorCode
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("차단 키워드의 중복·해제 비교와 숨김 필터·검색 비교 규칙 현재 동작 통합 테스트 (BUG-36, CI 기본 콜레이션 기준)")
class KeywordComparisonControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var keywordBlockJpaRepository: KeywordBlockJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var viewer: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        viewer = createAndSaveMember(memberId = "viewer", email = "viewer@example.com", socialId = "viewer-social")
    }

    @ParameterizedTest(name = "{displayName} [{0} / {1}]")
    @MethodSource("collationEqualPairs")
    @DisplayName(
        "현재 동작 - 등록한 키워드와 악센트·전각·히라가나/가타카나·탁점만 다른 키워드를 등록하면 " +
            "DB 비교가 같은 키워드로 봐 409 BL302이고 처음 키워드만 남는다"
    )
    fun `blockKeyword - 현재 동작 - DB 비교가 같게 보는 변형 키워드는 409 BL302다`(stored: String, variant: String) {
        saveKeyword(stored)

        register(variant)
            .statusCode(409)
            .body("code", equalTo(BlockErrorCode.KEYWORD_ALREADY_BLOCKED.code))

        assertThat(storedKeywords()).containsExactly(stored)
    }

    @ParameterizedTest(name = "{displayName} [{0} / {1}]")
    @MethodSource("collationEqualPairs")
    @DisplayName(
        "현재 동작 - 등록하지 않은 변형 키워드로 해제를 요청해도 DB 비교가 같은 키워드로 보면 " +
            "200이고 등록한 키워드가 지워진다"
    )
    fun `unblockKeyword - 현재 동작 - 변형 키워드로 해제하면 등록한 키워드가 지워진다`(stored: String, variant: String) {
        saveKeyword(stored)

        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .delete("/api/v1/blocks/keywords/{keyword}", variant)
            .then()
            .statusCode(200)

        assertThat(storedKeywords()).isEmpty()
    }

    @Test
    @DisplayName(
        "현재 동작 - cafe를 차단하면 보드 피드 목록은 소문자로 바꾼 뒤 글자 그대로 비교해 " +
            "CAFE 글만 빼고 café·전각 ｃａｆｅ 글은 남긴다"
    )
    fun `getBoardFeeds - 현재 동작 - 숨김 필터는 악센트와 전각을 다른 글자로 본다`() {
        val feeds = saveCafeFeeds()

        get("/api/v1/boards/{boardId}/feeds", feeds.board.id!!)
            .body("data.feeds.id", contains(feeds.fullWidth.id!!.toInt(), feeds.accented.id!!.toInt()))
    }

    @Test
    @DisplayName(
        "현재 동작 - cafe를 차단하면 게시판 안 피드 검색도 소문자로 바꾼 뒤 글자 그대로 비교해 " +
            "CAFE 글만 빼고 café·전각 ｃａｆｅ 글은 찾는다"
    )
    fun `searchBoardFeeds - 현재 동작 - 검색의 키워드 차단은 악센트와 전각을 다른 글자로 본다`() {
        val feeds = saveCafeFeeds()

        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .queryParam("keyword", "후기")
            .`when`()
            .get("/api/v1/search/feeds/boards/{boardId}", feeds.board.id)
            .then()
            .statusCode(200)
            .body("data.feeds.id", contains(feeds.fullWidth.id!!.toInt(), feeds.accented.id!!.toInt()))
    }

    private fun saveCafeFeeds(): CafeFeeds {
        saveKeyword("cafe")
        val board = createAndSaveBoard()
        return CafeFeeds(
            board = board,
            plain = saveFeedAt(board, "CAFE 후기", hours = 2),
            accented = saveFeedAt(board, "café 후기", hours = 1),
            fullWidth = saveFeedAt(board, "ｃａｆｅ 후기", hours = 0)
        )
    }

    private fun saveFeedAt(board: BoardJpaEntity, title: String, hours: Long): FeedJpaEntity {
        val feed = feedJpaRepository.save(FeedJpaEntity(title = title, content = "본문", board = board, member = null))
        jdbcTemplate.update("UPDATE feed SET created_at = ? WHERE id = ?", NEWEST.minusHours(hours), feed.id)
        return feed
    }

    private fun saveKeyword(keyword: String) {
        keywordBlockJpaRepository.save(KeywordBlockJpaEntity(member = viewer, keyword = keyword))
    }

    private fun storedKeywords(): List<String> = keywordBlockJpaRepository.findKeywordsByMemberId(viewer.id)

    private fun register(keyword: String): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .contentType(ContentType.JSON)
            .body(BlockKeywordRequest(keyword = keyword))
            .`when`()
            .post("/api/v1/blocks/keywords")
            .then()

    private fun get(path: String, id: Long): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .get(path, id)
            .then()
            .statusCode(200)

    private data class CafeFeeds(
        val board: BoardJpaEntity,
        val plain: FeedJpaEntity,
        val accented: FeedJpaEntity,
        val fullWidth: FeedJpaEntity
    )

    private companion object {
        val NEWEST: LocalDateTime = LocalDateTime.of(2026, 11, 20, 12, 0)

        @JvmStatic
        fun collationEqualPairs(): List<Arguments> = listOf(
            Arguments.of("cafe", "café"),
            Arguments.of("spoiler", "ｓｐｏｉｌｅｒ"),
            Arguments.of("はは", "ハハ"),
            Arguments.of("ハハ", "パパ"),
            Arguments.of("ハハ", "ババ")
        )
    }
}
