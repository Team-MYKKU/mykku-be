package com.example.mykku.like.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.like.adapter.output.persistence.LikeBoardJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeBoardJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("LikeController 통합 테스트")
class LikeControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var likeBoardJpaRepository: LikeBoardJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("게시판 좋아요 목록 조회 - 정상 케이스")
    fun `getLikedBoards - 정상적으로 좋아요한 게시판 목록을 조회한다`() {
        val requester = createAndSaveMember(memberId = "likeowner", email = "owner@example.com", socialId = "owner")
        val other = createAndSaveMember(memberId = "likeother", email = "other@example.com", socialId = "other")
        val (free, info, qna, review) = BOARDS.map { (title, logo) -> createAndSaveBoard(title, logo) }
        saveLikes(other, listOf(review to 4L, free to 5L, info to 6L))
        val (qnaLike, freeLike, infoLike) = saveLikes(requester, listOf(qna to 2L, free to 3L, info to 1L))

        requestLikedBoards(requester.id)
            .statusCode(200)
            .body("message", equalTo("즐겨찾기한 게시판 목록을 성공적으로 조회하였습니다."))
            .body("data.content.title", contains("자유게시판", "질문게시판", "정보게시판"))
            .body("data.content.id", contains(freeLike.id!!.toInt(), qnaLike.id!!.toInt(), infoLike.id!!.toInt()))
            .body("data.content.logo", contains("free.png", "qna.png", "info.png"))
            .body("data.totalElements", equalTo(3))
    }

    @Test
    @DisplayName("게시판 좋아요 목록 조회 - 현재 동작: 항목은 즐겨찾기 레코드 id·title·logo뿐이고 게시판 ID(boardId) 필드는 없다")
    fun `getLikedBoards - 현재 동작 목록 항목에 boardId 필드가 없다`() {
        val requester = createAndSaveMember(memberId = "likeowner", email = "owner@example.com", socialId = "owner")
        val (free, info) = BOARDS.take(2).map { (title, logo) -> createAndSaveBoard(title, logo) }
        saveLikes(requester, listOf(info to 1L, free to 2L))

        val response = requestLikedBoards(requester.id).statusCode(200).extract()

        val itemKeys = response.jsonPath().getList<Map<String, Any>>("data.content").map { it.keys.toList() }
        assertThat(itemKeys).containsExactly(ITEM_KEYS, ITEM_KEYS)
        assertThat(response.asString()).doesNotContain("boardId")
    }

    private fun saveLikes(
        member: MemberJpaEntity,
        boardsWithHours: List<Pair<BoardJpaEntity, Long>>
    ): List<LikeBoardJpaEntity> = boardsWithHours.map { (board, hours) ->
        val like = likeBoardJpaRepository.save(LikeBoardJpaEntity(member = member, board = board))
        jdbcTemplate.update(UPDATE_LIKE_BOARD_CREATED_AT, BASE_TIME.plusHours(hours), like.id)
        like
    }

    private fun requestLikedBoards(memberPk: Long): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(memberPk))
            .`when`()
            .get("/api/v1/likes/boards")
            .then()

    @Test
    @DisplayName("게시판 좋아요 목록 조회 - 인증되지 않은 사용자")
    fun `getLikedBoards - 인증되지 않은 사용자는 조회할 수 없다`() {
        // when & then
        RestAssured.given()
            .`when`()
            .get("/api/v1/likes/boards")
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    @Test
    @DisplayName("게시판 좋아요 - 정상 케이스")
    fun `likeBoard - 정상적으로 게시판을 좋아요한다`() {
        // given
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "member1",
                socialId = "member1",
                provider = SocialProvider.GOOGLE,
                email = "member1@example.com",
                nickname = "Member1",
                role = null,
                profileImage = ""
            )
        )
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "테스트 게시판",
                logo = "test_logo.png"
            )
        )
        val authHeader = getBearerToken(member.id)

        // when & then
        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .`when`()
            .post("/api/v1/likes/boards/{boardId}", board.id!!)
            .then()
            .statusCode(200)
            .body("message", equalTo("게시판 즐겨찾기가 성공적으로 처리되었습니다."))
            .body("data.memberId", equalTo(member.memberId))
            .body("data.boardId", equalTo(board.id!!.toInt()))
    }

    @Test
    @DisplayName("게시판 좋아요 - 인증되지 않은 사용자")
    fun `likeBoard - 인증되지 않은 사용자는 좋아요할 수 없다`() {
        // when & then
        RestAssured.given()
            .contentType(ContentType.JSON)
            .`when`()
            .post("/api/v1/likes/boards/{boardId}", 1L)
            .then()
            .statusCode(401)
    }

    private companion object {
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        const val UPDATE_LIKE_BOARD_CREATED_AT = "UPDATE like_board SET created_at = ? WHERE id = ?"
        val ITEM_KEYS = listOf("id", "title", "logo")
        val BOARDS = listOf(
            "자유게시판" to "free.png",
            "정보게시판" to "info.png",
            "질문게시판" to "qna.png",
            "후기게시판" to "review.png"
        )
    }
}
