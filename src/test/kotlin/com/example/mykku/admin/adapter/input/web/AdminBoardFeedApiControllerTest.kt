package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.dto.feed.BulkDeleteFeedsRequest
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.config.ImageCleanupAsyncConfig
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.application.dto.BulkDeleteFeedsCommand
import com.example.mykku.feed.application.usecase.AdminBulkDeleteFeedsUseCaseImpl
import com.example.mykku.feed.exception.FeedsNotInBoardException
import com.example.mykku.image.ImageCleanupService
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasKey
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("AdminBoardFeedApiController 통합 테스트")
class AdminBoardFeedApiControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSession: String
    private lateinit var otherBoard: BoardJpaEntity
    private lateinit var board: BoardJpaEntity
    private lateinit var author: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        adminSession = getAdminSessionId()
        createAndSaveMember(memberId = "first", email = "first@example.com", socialId = "first")
        otherBoard = createAndSaveBoard(title = "다른 게시판")
        board = createAndSaveBoard(title = "자유게시판")
        author = createAndSaveMember(memberId = "author", email = "author@example.com", socialId = "author")
    }

    @Test
    @DisplayName("count는 이 게시판에서 createdBefore(미만)와 제목 keyword에 맞는 글 수를 돌려준다")
    fun `count - 조건에 맞는 글 수`() {
        saveFeed("공지 하나", at(11, 30, 23, 59))
        saveFeed("공지 정각", BOUNDARY)
        saveFeed("잡담", at(11, 1, 0, 0))
        saveFeed("공지 다른 게시판", at(11, 1, 0, 0), otherBoard)

        assertThat(count()).isEqualTo(3)
        assertThat(count("createdBefore" to BOUNDARY_TEXT)).isEqualTo(2)
        assertThat(count("keyword" to " 공지 ")).isEqualTo(2)
        assertThat(count("createdBefore" to BOUNDARY_TEXT, "keyword" to "공지")).isEqualTo(1)
    }

    @Test
    @DisplayName("count는 그 조건에 맞는 글 중 작성 시각이 아니라 ID가 가장 큰 글의 ID(maxFeedId)를 함께 주고, 맞는 글이 없으면 null이다")
    fun `count - 조건에 맞는 최대 글 ID`() {
        saveFeed("공지 새 글", at(11, 2, 0, 0))
        saveFeed("공지 정각", BOUNDARY)
        saveFeed("잡담", at(11, 3, 0, 0))
        saveFeed("공지 다른 게시판", at(11, 4, 0, 0), otherBoard)
        val largestId = saveFeed("공지 과거 시각", at(10, 1, 0, 0))

        countRequest(board.id!!, "createdBefore" to BOUNDARY_TEXT, "keyword" to "공지")
            .statusCode(200)
            .body("data.count", equalTo(2))
            .body("data.maxFeedId", equalTo(largestId.id!!.toInt()))
        countRequest(board.id!!, "keyword" to "없는 제목")
            .statusCode(200)
            .body("data.count", equalTo(0))
            .body("data", hasKey("maxFeedId"))
            .body("data.maxFeedId", nullValue())
    }

    @Test
    @DisplayName("count는 없는 게시판이면 404 BO001, createdBefore 형식이 틀리면 400 C106")
    fun `count - 없는 게시판과 잘못된 형식`() {
        countRequest(999999L).statusCode(404).body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))
        countRequest(board.id!!, "createdBefore" to "2026-12-01")
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PARAMETER_TYPE.code))
    }

    @Test
    @DisplayName("feedIds로 고른 글만 지우고 deletedCount와 remainingCount 0을 돌려준다")
    fun `bulkDelete - 선택 삭제`() {
        val picked = saveFeed("고른 글 1", at(11, 1, 0, 0))
        val pickedToo = saveFeed("고른 글 2", at(11, 2, 0, 0))
        val unpicked = saveFeed("안 고른 글", at(11, 3, 0, 0))
        val foreign = saveFeed("다른 게시판 글", at(11, 4, 0, 0), otherBoard)

        bulkDelete(board.id!!, mapOf("feedIds" to listOf(picked.id, pickedToo.id, picked.id)))
            .statusCode(200)
            .body("data.deletedCount", equalTo(2))
            .body("data.remainingCount", equalTo(0))

        assertThat(remainingFeedIds()).containsExactlyInAnyOrder(unpicked.id, foreign.id)
    }

    @Test
    @DisplayName("feedIds에 다른 게시판 글이나 없는 ID가 하나라도 있으면 아무것도 지우지 않고 400 C101과 그 ID를 돌려준다")
    fun `bulkDelete - 다른 게시판 ID가 섞이면 전부 안 지운다`() {
        val mine = saveFeed("이 게시판 글", at(11, 1, 0, 0))
        createAndSaveFeedImages(mine, "mine.jpg")
        val foreign = saveFeed("다른 게시판 글", at(11, 2, 0, 0), otherBoard)

        bulkDelete(board.id!!, mapOf("feedIds" to listOf(999999L, mine.id, foreign.id, 999999L, foreign.id)))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .body("message", equalTo(FeedsNotInBoardException.MESSAGE))
            .body("invalidFeedIds", contains(999999, foreign.id!!.toInt()))

        assertThat(remainingFeedIds()).containsExactlyInAnyOrder(mine.id, foreign.id)
        assertThat(count("SELECT COUNT(*) FROM feed_image")).isEqualTo(1)
        assertThat(awaitDeletedImageUrls()).isEmpty()
    }

    @Test
    @DisplayName("조건 삭제는 이 게시판의 createdBefore(미만)·keyword에 맞는 글만 지우고 조건 밖 글과 다른 게시판 글은 남긴다")
    fun `bulkDelete - 조건 삭제`() {
        val matched = saveFeed("공지 지울 글", at(11, 30, 23, 0))
        val atBoundary = saveFeed("공지 정각 글", BOUNDARY)
        val otherTitle = saveFeed("잡담", at(11, 1, 0, 0))
        val foreign = saveFeed("공지 다른 게시판", at(11, 1, 0, 0), otherBoard)

        bulkDelete(board.id!!, mapOf("createdBefore" to BOUNDARY_TEXT, "keyword" to "공지"))
            .statusCode(200)
            .body("data.deletedCount", equalTo(1))
            .body("data.remainingCount", equalTo(0))

        assertThat(remainingFeedIds()).containsExactlyInAnyOrder(atBoundary.id, otherTitle.id, foreign.id)
        assertThat(remainingFeedIds()).doesNotContain(matched.id)
    }

    @Test
    @DisplayName("지운 글의 댓글·답글·댓글 좋아요·좋아요·태그·이미지·콘테스트 참여와 수상을 함께 지우고 이미지는 커밋 뒤 S3 삭제를 예약하며, 그 글을 가리키는 알림은 남긴다(D4)")
    fun `bulkDelete - 딸린 기록을 함께 지운다`() {
        val doomed = saveFeed("지울 글", at(11, 1, 0, 0))
        val kept = saveFeed("남길 글", at(11, 2, 0, 0))
        saveFeedExtras(doomed, "doomed.jpg")
        saveFeedExtras(kept, "kept.jpg")
        saveContestWinner(doomed)
        saveFeedNotification(doomed)

        bulkDelete(board.id!!, mapOf("feedIds" to listOf(doomed.id))).statusCode(200)

        assertThat(count("SELECT COUNT(*) FROM notification WHERE related_resource_id = ${doomed.id}")).isEqualTo(1)
        FEED_CHILD_TABLES.forEach { assertThat(countByFeed(it, doomed.id!!)).`as`(it).isZero() }
        FEED_CHILD_TABLES.dropLast(1).forEach { assertThat(countByFeed(it, kept.id!!)).`as`(it).isPositive() }
        assertThat(count("SELECT COUNT(*) FROM contest_winner")).isZero()
        assertThat(count("SELECT COUNT(*) FROM like_feed_comment")).isEqualTo(2)
        assertThat(awaitDeletedImageUrls()).containsExactly(imageUrl("doomed.jpg"))
    }

    @Test
    @DisplayName("한 번의 일괄 삭제로 지운 글들의 이미지는 커밋 뒤 정리 실행기 스레드에서 일괄 호출 한 번으로 지운다")
    fun `bulkDelete - 이미지는 커밋 뒤 한 번에 비동기로 지운다`() {
        val first = saveFeed("공지 1", at(11, 1, 0, 0))
        val second = saveFeed("공지 2", at(11, 2, 0, 0))
        val images = createAndSaveFeedImages(first, "a.jpg", "b.jpg") + createAndSaveFeedImages(second, "c.jpg")

        bulkDelete(board.id!!, mapOf("keyword" to "공지")).statusCode(200).body("data.deletedCount", equalTo(2))
        awaitImageCleanup()

        val call = testImageUploadService.deleteAllCalls.single()
        assertThat(call.urls).containsExactlyInAnyOrderElementsOf(images)
        assertThat(call.threadName).startsWith(ImageCleanupAsyncConfig.THREAD_NAME_PREFIX)
    }

    @Test
    @DisplayName("S3 이미지 삭제가 실패해도 일괄 삭제 요청은 성공하고 글은 지워지며, 실패는 정리 실행기에서 이미지 URL과 함께 WARN 로그로 남는다")
    fun `bulkDelete - S3 삭제 실패는 요청을 깨지 않는다`() {
        val feed = saveFeed("지울 글", at(11, 1, 0, 0))
        createAndSaveFeedImages(feed, "fail.jpg")
        testImageUploadService.failDeleteAll(IllegalStateException("S3 오류"))

        val warnings = LogCapture(ImageCleanupService::class.java).use { capture ->
            bulkDelete(board.id!!, mapOf("feedIds" to listOf(feed.id))).statusCode(200)
            awaitImageCleanup()
            capture.messages(Level.WARN)
        }

        assertThat(remainingFeedIds()).isEmpty()
        assertThat(testImageUploadService.deleteAllCalls).hasSize(1)
        assertThat(warnings).containsExactly("이미지 1개를 지우지 못했습니다: urls=[${imageUrl("fail.jpg")}]")
    }

    @Test
    @DisplayName("조건 삭제는 한 번에 최신순 500건만 지우고 remainingCount로 남은 건수를 알려 주며 다시 부르면 나머지를 지운다")
    fun `bulkDelete - 500건 상한과 remainingCount`() {
        val limit = BulkDeleteFeedsCommand.MAX_FEEDS_PER_CALL
        val oldestId = insertFeeds(limit + 1)
        val condition = mapOf("createdBefore" to BOUNDARY_TEXT)

        bulkDelete(board.id!!, condition)
            .statusCode(200)
            .body("data.deletedCount", equalTo(limit))
            .body("data.remainingCount", equalTo(1))
        assertThat(remainingFeedIds()).containsExactly(oldestId)
        bulkDelete(board.id!!, condition)
            .statusCode(200)
            .body("data.deletedCount", equalTo(1))
            .body("data.remainingCount", equalTo(0))
    }

    @Test
    @DisplayName("조건 삭제에 확인 때 받은 maxFeedId를 주면 같은 조건이어도 그 뒤에 들어온 글(ID가 더 큰 글)은 작성 시각과 관계없이 남긴다")
    fun `bulkDelete - maxFeedId 뒤의 글은 남긴다`() {
        saveFeed("공지 1", at(11, 1, 0, 0))
        saveFeed("공지 2", at(11, 2, 0, 0))
        val maxFeedId = countMaxFeedId("keyword" to "공지")
        val arrivedLater = saveFeed("공지 3", at(11, 3, 0, 0))
        val backdatedLater = saveFeed("공지 과거 시각", at(10, 1, 0, 0))

        bulkDelete(board.id!!, mapOf("keyword" to "공지", "maxFeedId" to maxFeedId))
            .statusCode(200)
            .body("data.deletedCount", equalTo(2))
            .body("data.remainingCount", equalTo(0))

        assertThat(remainingFeedIds()).containsExactlyInAnyOrder(arrivedLater.id, backdatedLater.id)
    }

    @Test
    @DisplayName("maxFeedId를 준 조건 삭제는 최신순 500건씩 지우며 remainingCount도 그 상한 안에서만 센다")
    fun `bulkDelete - maxFeedId 범위의 remainingCount`() {
        val limit = BulkDeleteFeedsCommand.MAX_FEEDS_PER_CALL
        insertFeeds(limit + 1)
        val maxFeedId = countMaxFeedId("createdBefore" to BOUNDARY_TEXT)
        val arrivedLater = saveFeed("늦게 온 글", BOUNDARY.minusDays(2))
        val condition = mapOf("createdBefore" to BOUNDARY_TEXT, "maxFeedId" to maxFeedId)

        bulkDelete(board.id!!, condition)
            .statusCode(200)
            .body("data.deletedCount", equalTo(limit))
            .body("data.remainingCount", equalTo(1))
        bulkDelete(board.id!!, condition)
            .statusCode(200)
            .body("data.deletedCount", equalTo(1))
            .body("data.remainingCount", equalTo(0))
        assertThat(remainingFeedIds()).containsExactly(arrivedLater.id)
    }

    @Test
    @DisplayName("maxFeedId를 빼거나 null로 보내면 지금처럼 조건에 맞는 글을 모두 지운다")
    fun `bulkDelete - maxFeedId 없으면 기존 동작`() {
        saveFeed("공지 1", at(11, 1, 0, 0))
        val keep = saveFeed("잡담", at(11, 2, 0, 0))
        saveFeed("공지 2", at(11, 3, 0, 0))

        bulkDelete(board.id!!, mapOf("keyword" to "공지", "maxFeedId" to null))
            .statusCode(200)
            .body("data.deletedCount", equalTo(2))
            .body("data.remainingCount", equalTo(0))

        assertThat(remainingFeedIds()).containsExactly(keep.id)
    }

    @Test
    @DisplayName("maxFeedId는 조건 방식에만 쓴다: feedIds와 함께 보내거나 maxFeedId만 보내면 아무것도 지우지 않고 400 C101")
    fun `bulkDelete - maxFeedId도 정확히 하나 규칙`() {
        val feed = saveFeed("남을 글", at(11, 1, 0, 0))
        val bodies = listOf(
            mapOf("feedIds" to listOf(feed.id), "maxFeedId" to feed.id),
            mapOf("maxFeedId" to feed.id),
            mapOf("keyword" to "  ", "maxFeedId" to feed.id)
        )

        bodies.forEach { body ->
            bulkDelete(board.id!!, body)
                .statusCode(400)
                .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
                .body("message", equalTo(BulkDeleteFeedsRequest.SINGLE_MODE_MESSAGE))
        }
        assertThat(remainingFeedIds()).containsExactly(feed.id)
    }

    @Test
    @DisplayName("feedIds가 500개를 넘으면 아무것도 지우지 않고 400 C101")
    fun `bulkDelete - feedIds 500개 초과`() {
        val feed = saveFeed("남을 글", at(11, 1, 0, 0))
        val ids = listOf(feed.id!!) + (1L..BulkDeleteFeedsCommand.MAX_FEEDS_PER_CALL).map { it + 100_000 }

        bulkDelete(board.id!!, mapOf("feedIds" to ids))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .body("message", equalTo(BulkDeleteFeedsRequest.FEED_IDS_SIZE_MESSAGE))

        assertThat(remainingFeedIds()).containsExactly(feed.id)
    }

    @Test
    @DisplayName("feedIds가 정확히 500개면 검증을 통과해 게시판 소속 검사까지 간다")
    fun `bulkDelete - feedIds 500개 경계`() {
        val feed = saveFeed("남을 글", at(11, 1, 0, 0))
        val missing = (1L until BulkDeleteFeedsCommand.MAX_FEEDS_PER_CALL).map { it + 100_000 }

        bulkDelete(board.id!!, mapOf("feedIds" to listOf(feed.id!!) + missing))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .body("message", equalTo(FeedsNotInBoardException.MESSAGE))
            .body("invalidFeedIds.size()", equalTo(missing.size))

        assertThat(remainingFeedIds()).containsExactly(feed.id)
    }

    @Test
    @DisplayName("feedIds와 조건을 둘 다 보내거나 둘 다 안 보내면 400 C101")
    fun `bulkDelete - 정확히 하나 규칙`() {
        val feed = saveFeed("남을 글", at(11, 1, 0, 0))
        val bodies = listOf(
            mapOf("feedIds" to listOf(feed.id), "keyword" to "남을"),
            mapOf("feedIds" to listOf(feed.id), "createdBefore" to BOUNDARY_TEXT),
            emptyMap(),
            mapOf("keyword" to "   ", "createdBefore" to null)
        )

        bodies.forEach { body ->
            bulkDelete(board.id!!, body)
                .statusCode(400)
                .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
                .body("message", equalTo(BulkDeleteFeedsRequest.SINGLE_MODE_MESSAGE))
        }
        assertThat(remainingFeedIds()).containsExactly(feed.id)
    }

    @Test
    @DisplayName("feedIds가 비었거나 null 원소가 있으면 400 C101")
    fun `bulkDelete - 빈 feedIds와 null 원소`() {
        val feed = saveFeed("남을 글", at(11, 1, 0, 0))

        bulkDelete(board.id!!, mapOf("feedIds" to emptyList<Long>()))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .body("message", equalTo(BulkDeleteFeedsRequest.FEED_IDS_SIZE_MESSAGE))
        bulkDelete(board.id!!, mapOf("feedIds" to listOf(feed.id, null)))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .body("message", equalTo(BulkDeleteFeedsRequest.FEED_IDS_NULL_MESSAGE))

        assertThat(remainingFeedIds()).containsExactly(feed.id)
    }

    @Test
    @DisplayName("createdBefore 형식이 틀리면 400 C101, 없는 게시판이면 404 BO001")
    fun `bulkDelete - 잘못된 형식과 없는 게시판`() {
        val feed = saveFeed("남을 글", at(11, 1, 0, 0))

        bulkDelete(board.id!!, mapOf("createdBefore" to "어제"))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
        bulkDelete(999999L, mapOf("feedIds" to listOf(feed.id)))
            .statusCode(404)
            .body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))
        bulkDelete(999999L, mapOf("keyword" to "남을"))
            .statusCode(404)
            .body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))

        assertThat(remainingFeedIds()).containsExactly(feed.id)
    }

    @Test
    @DisplayName("관리자 세션이 없으면 count와 bulk-delete 모두 401 AD202")
    fun `미인증이면 401`() {
        val feed = saveFeed("남을 글", at(11, 1, 0, 0))

        RestAssured.given()
            .`when`()
            .get("/admin/api/v1/boards/{boardId}/feeds/count", board.id)
            .then()
            .statusCode(401)
            .body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code))
        bulkDeleteWithoutSession(mapOf("feedIds" to listOf(feed.id)))
            .statusCode(401)
            .body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code))
        assertThat(remainingFeedIds()).containsExactly(feed.id)
    }

    @Test
    @DisplayName("삭제하면 게시판·방식·조건·상한 ID·삭제 건수·남은 건수·지운 글 ID를 INFO 로그 한 줄로 남기고 검색어의 CR·LF는 이스케이프한다")
    fun `bulkDelete - INFO 로그`() {
        val picked = saveFeed("고른 글", at(11, 1, 0, 0))

        val condition = mapOf("createdBefore" to BOUNDARY_TEXT, "keyword" to "공지\r\n위조", "maxFeedId" to picked.id)

        val messages = captureInfoLogs {
            bulkDelete(board.id!!, mapOf("feedIds" to listOf(picked.id))).statusCode(200)
            bulkDelete(board.id!!, condition).statusCode(200)
        }

        assertThat(messages).containsExactly(
            "admin bulk delete feeds boardId=${board.id}, mode=ids, createdBefore=null, keyword=null, " +
                "maxFeedId=null, deleted=1, remaining=0, feedIds=[${picked.id}]",
            "admin bulk delete feeds boardId=${board.id}, mode=condition, createdBefore=2026-12-01T00:00, " +
                "keyword=공지\\r\\n위조, maxFeedId=${picked.id}, deleted=0, remaining=0, feedIds=[]"
        )
    }

    @Test
    @DisplayName("성공 응답은 ApiResponse 형식에 삭제 메시지를 담는다")
    fun `bulkDelete - 응답 형식`() {
        val feed = saveFeed("지울 글", at(11, 1, 0, 0))

        bulkDelete(board.id!!, mapOf("feedIds" to listOf(feed.id)))
            .statusCode(200)
            .body("message", containsString("삭제"))
            .body("data.invalidFeedIds", nullValue())
        countRequest(board.id!!).statusCode(200).body("message", containsString("조회"))
    }

    private fun saveFeed(title: String, createdAt: LocalDateTime, targetBoard: BoardJpaEntity = board): FeedJpaEntity {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = title, content = "본문", board = targetBoard, member = author)
        )
        jdbcTemplate.update("UPDATE feed SET created_at = ? WHERE id = ?", createdAt, feed.id)
        return feed
    }

    private fun insertFeeds(total: Int): Long {
        val rows = (0 until total).map { index ->
            val createdAt = BOUNDARY.minusDays(1).plusSeconds(index.toLong())
            arrayOf<Any>("대량 $index", "본문", board.id!!, author.id, createdAt, createdAt)
        }
        jdbcTemplate.batchUpdate(
            "INSERT INTO feed (title, content, like_count, comment_count, board_id, member_id, created_at, " +
                "updated_at) VALUES (?, ?, 0, 0, ?, ?, ?, ?)",
            rows
        )
        return jdbcTemplate.queryForObject("SELECT id FROM feed WHERE title = '대량 0'", Long::class.java)!!
    }

    private fun saveFeedExtras(feed: FeedJpaEntity, imageName: String) {
        val parent = saveComment(feed, null)
        val reply = saveComment(feed, parent)
        insertRow("like_feed_comment (member_id, feed_comment_id", author.id, parent.id)
        insertRow("like_feed_comment (member_id, feed_comment_id", author.id, reply.id)
        insertRow("like_feed (member_id, feed_id", author.id, feed.id)
        jdbcTemplate.update(
            "INSERT INTO feed_tag (feed_id, title, created_at, updated_at) VALUES (?, '태그', NOW(), NOW())",
            feed.id
        )
        createAndSaveFeedImages(feed, imageName)
    }

    private fun saveComment(feed: FeedJpaEntity, parent: FeedCommentJpaEntity?): FeedCommentJpaEntity {
        return feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "댓글", feed = feed, member = author, parentComment = parent)
        )
    }

    private fun insertRow(tableAndColumns: String, memberId: Long, targetId: Long?) {
        jdbcTemplate.update(
            "INSERT INTO $tableAndColumns, created_at, updated_at) VALUES (?, ?, NOW(), NOW())",
            memberId,
            targetId
        )
    }

    private fun saveFeedNotification(feed: FeedJpaEntity) {
        jdbcTemplate.update(
            "INSERT INTO notification (type, sender_id, receiver_id, content, is_read, related_resource_id, " +
                "related_resource_type, created_at, updated_at) " +
                "VALUES ('FEED_LIKE', ?, ?, '알림', false, ?, 'FEED', NOW(), NOW())",
            author.id,
            author.id,
            feed.id
        )
    }

    private fun saveContestWinner(feed: FeedJpaEntity) {
        val contest = saveContest()
        val participation = contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = author, contest = contest, feed = feed)
        )
        jdbcTemplate.update(
            "INSERT INTO contest_winner (winner_rank, description, acceptance_speech, contest_id, participation_id, " +
                "created_at, updated_at) VALUES (1, '대상', '소감', ?, ?, NOW(), NOW())",
            contest.id,
            participation.id
        )
    }

    private fun saveContest(): ContestJpaEntity {
        return contestJpaRepository.save(
            ContestJpaEntity(
                title = "콘테스트",
                startedAt = at(10, 1, 0, 0),
                expiredAt = at(10, 31, 0, 0),
                status = ContestStatusType.WINNER_SELECTED,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
    }

    private fun count(vararg params: Pair<String, Any>): Long {
        return countRequest(board.id!!, *params).statusCode(200).extract().jsonPath().getLong("data.count")
    }

    private fun countMaxFeedId(vararg params: Pair<String, Any>): Long {
        return countRequest(board.id!!, *params).statusCode(200).extract().jsonPath().getLong("data.maxFeedId")
    }

    private fun countRequest(boardId: Long, vararg params: Pair<String, Any>): ValidatableResponse {
        return RestAssured.given()
            .sessionId(adminSession)
            .queryParams(params.toMap())
            .`when`()
            .get("/admin/api/v1/boards/{boardId}/feeds/count", boardId)
            .then()
    }

    private fun bulkDeleteWithoutSession(body: Map<String, Any?>): ValidatableResponse {
        return RestAssured.given()
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .post("/admin/api/v1/boards/{boardId}/feeds/bulk-delete", board.id)
            .then()
    }

    private fun bulkDelete(boardId: Long, body: Map<String, Any?>): ValidatableResponse {
        return RestAssured.given()
            .sessionId(adminSession)
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .post("/admin/api/v1/boards/{boardId}/feeds/bulk-delete", boardId)
            .then()
    }

    private fun captureInfoLogs(action: () -> Unit): List<String> {
        val logger = LoggerFactory.getLogger(AdminBulkDeleteFeedsUseCaseImpl::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        logger.addAppender(appender)
        try {
            action()
            return appender.list.filter { it.level == Level.INFO }.map { it.formattedMessage }
        } finally {
            logger.detachAppender(appender)
        }
    }

    private fun remainingFeedIds(): List<Long> {
        return jdbcTemplate.queryForList("SELECT id FROM feed", Long::class.java).requireNoNulls()
    }

    private fun countByFeed(table: String, feedId: Long): Int {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $table WHERE feed_id = ?", Int::class.java, feedId)!!
    }

    private fun count(sql: String): Int {
        return jdbcTemplate.queryForObject(sql, Int::class.java)!!
    }

    private fun imageUrl(name: String): String = "https://test-bucket.s3.amazonaws.com/feed-images/$name"

    private fun at(month: Int, day: Int, hour: Int, minute: Int): LocalDateTime {
        return LocalDateTime.of(2026, month, day, hour, minute)
    }

    companion object {
        private val BOUNDARY: LocalDateTime = LocalDateTime.of(2026, 12, 1, 0, 0)
        private const val BOUNDARY_TEXT = "2026-12-01T00:00"
        private val FEED_CHILD_TABLES = listOf(
            "feed_comment",
            "like_feed",
            "feed_image",
            "feed_tag",
            "contest_participation"
        )
    }
}
