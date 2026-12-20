package com.example.mykku.like.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.like.adapter.output.persistence.entity.LikeBoardJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeBoardJpaRepository
import com.example.mykku.like.exception.LikeErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.anEmptyMap
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("게시판 즐겨찾기 API 통합 테스트")
class LikeBoardControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var likeBoardJpaRepository: LikeBoardJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @BeforeEach
    fun separateMemberIdsFromTargetIds() {
        createAndSaveMember(memberId = "idspacer", email = "idspacer@example.com", socialId = "idspacer")
    }

    @Test
    @DisplayName("게시판 즐겨찾기 - 프로필(아이디)을 설정하지 않은 회원")
    fun `likeBoard - memberId가 없는 회원도 200이고 data는 즐겨찾기 레코드 id와 null memberId와 boardId이며 행이 하나 생긴다`() {
        val liker = createAndSaveMember(memberId = null, email = "nomemberid@example.com", socialId = "nomemberid")
        val board = createAndSaveBoard(title = "즐겨찾기 게시판")
        val otherBoard = createAndSaveBoard(title = "다른 게시판")
        val existingLikes = listOf(saveLike(liker, otherBoard), saveLike(createMember("boardother"), board))

        val likeId = likeBoard(liker, board.id!!)
            .statusCode(200)
            .body("message", equalTo("게시판 즐겨찾기가 성공적으로 처리되었습니다."))
            .body("data.keySet()", containsInAnyOrder("id", "memberId", "boardId"))
            .body("data.memberId", nullValue())
            .body("data.boardId", equalTo(board.id!!.toInt()))
            .extract().jsonPath().getLong("data.id")

        assertThat(likeRows())
            .containsExactlyInAnyOrderElementsOf(existingLikes.map(::rowOf) + LikeRow(likeId, liker.id, board.id!!))
    }

    @Test
    @DisplayName("게시판 즐겨찾기 - 이미 즐겨찾기한 게시판")
    fun `likeBoard - 이미 즐겨찾기한 게시판이면 400 LK101이고 즐겨찾기 행은 그대로다`() {
        val liker = createMember("dupboard")
        val board = createAndSaveBoard()
        val existing = saveLike(liker, board)

        likeBoard(liker, board.id!!)
            .statusCode(400)
            .body("code", equalTo(LikeErrorCode.LIKE_BOARD_ALREADY_LIKED.code))

        assertThat(likeRows()).containsExactly(rowOf(existing))
    }

    @Test
    @DisplayName("게시판 즐겨찾기 - 존재하지 않는 게시판")
    fun `likeBoard - 없는 게시판이면 404 BO001이고 즐겨찾기 행이 생기지 않는다`() {
        val liker = createMember("noboard")

        likeBoard(liker, MISSING_ID)
            .statusCode(404)
            .body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))

        assertThat(likeRows()).isEmpty()
    }

    @Test
    @DisplayName("게시판 즐겨찾기 - 인증되지 않은 사용자")
    fun `likeBoard - 토큰이 없으면 401 AU201이고 즐겨찾기 행이 생기지 않는다`() {
        val board = createAndSaveBoard()

        RestAssured.given()
            .`when`()
            .post(BOARD_LIKE_PATH, board.id)
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(likeRows()).isEmpty()
    }

    @Test
    @DisplayName("게시판 즐겨찾기 해제 - 정상 케이스")
    fun `unlikeBoard - 200이고 data는 빈 객체이며 본인의 그 게시판 즐겨찾기만 지워지고 다른 즐겨찾기는 남는다`() {
        val liker = createMember("unlikeboard")
        val board = createAndSaveBoard(title = "해제 게시판")
        saveLike(liker, board)
        val otherBoard = createAndSaveBoard(title = "다른 게시판")
        val remaining = listOf(saveLike(liker, otherBoard), saveLike(createMember("boardkept"), board))

        unlikeBoard(liker, board.id!!)
            .statusCode(200)
            .body("message", equalTo("게시판 즐겨찾기 해제가 성공적으로 처리되었습니다."))
            .body("data", anEmptyMap<String, Any>())

        assertThat(likeRows()).containsExactlyInAnyOrderElementsOf(remaining.map(::rowOf))
    }

    @Test
    @DisplayName("게시판 즐겨찾기 해제 - 즐겨찾기하지 않은 게시판")
    fun `unlikeBoard - 즐겨찾기하지 않은 게시판이면 404 LK001이고 다른 회원의 그 게시판 즐겨찾기는 남는다`() {
        val requester = createMember("notfavorite")
        val board = createAndSaveBoard()
        val othersLike = saveLike(createMember("otherfavorite"), board)

        unlikeBoard(requester, board.id!!)
            .statusCode(404)
            .body("code", equalTo(LikeErrorCode.LIKE_BOARD_NOT_FOUND.code))

        assertThat(likeRows()).containsExactly(rowOf(othersLike))
    }

    @Test
    @DisplayName("게시판 즐겨찾기 해제 - 존재하지 않는 게시판")
    fun `unlikeBoard - 없는 게시판이면 BO001이 아니라 404 LK001이다`() {
        val requester = createMember("missingboard")

        unlikeBoard(requester, MISSING_ID)
            .statusCode(404)
            .body("code", equalTo(LikeErrorCode.LIKE_BOARD_NOT_FOUND.code))
    }

    @Test
    @DisplayName("게시판 즐겨찾기 해제 - 즐겨찾기한 게시판이 삭제된 뒤")
    fun `unlikeBoard - 즐겨찾기한 게시판이 삭제되면 즐겨찾기 행도 함께 지워져 BO001이 아니라 404 LK001이다`() {
        val liker = createMember("deletedboard")
        val board = createAndSaveBoard()
        saveLike(liker, board)
        boardJpaRepository.deleteById(board.id!!)

        unlikeBoard(liker, board.id!!)
            .statusCode(404)
            .body("code", equalTo(LikeErrorCode.LIKE_BOARD_NOT_FOUND.code))

        assertThat(likeRows()).isEmpty()
    }

    @Test
    @DisplayName("게시판 즐겨찾기 해제 - 인증되지 않은 사용자")
    fun `unlikeBoard - 토큰이 없으면 401 AU201이고 즐겨찾기 행은 남는다`() {
        val board = createAndSaveBoard()
        val like = saveLike(createMember("keptboard"), board)

        RestAssured.given()
            .`when`()
            .delete(BOARD_LIKE_PATH, board.id)
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(likeRows()).containsExactly(rowOf(like))
    }

    private fun likeBoard(member: MemberJpaEntity, boardId: Long): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .post(BOARD_LIKE_PATH, boardId)
            .then()

    private fun unlikeBoard(member: MemberJpaEntity, boardId: Long): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .delete(BOARD_LIKE_PATH, boardId)
            .then()

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun saveLike(member: MemberJpaEntity, board: BoardJpaEntity): LikeBoardJpaEntity =
        likeBoardJpaRepository.save(LikeBoardJpaEntity(member = member, board = board))

    private fun rowOf(like: LikeBoardJpaEntity): LikeRow = LikeRow(like.id!!, like.member.id, like.board.id!!)

    private fun likeRows(): List<LikeRow> =
        jdbcTemplate.query("SELECT id, member_id, board_id FROM like_board") { rs, _ ->
            LikeRow(rs.getLong("id"), rs.getLong("member_id"), rs.getLong("board_id"))
        }

    private data class LikeRow(val id: Long, val memberId: Long, val boardId: Long)

    private companion object {
        const val BOARD_LIKE_PATH = "/api/v1/likes/boards/{boardId}"
        const val MISSING_ID = 999999L
    }
}
