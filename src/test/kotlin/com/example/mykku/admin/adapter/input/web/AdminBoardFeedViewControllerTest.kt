package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.endsWith
import org.hamcrest.Matchers.equalTo
import org.hibernate.SessionFactory
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("AdminBoardFeedViewController 통합 테스트")
class AdminBoardFeedViewControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private lateinit var adminSession: String
    private lateinit var otherBoard: BoardJpaEntity
    private lateinit var board: BoardJpaEntity
    private lateinit var author: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        adminSession = getAdminSessionId()
        createMember("first")
        otherBoard = createAndSaveBoard(title = "다른 게시판")
        board = createAndSaveBoard(title = "자유게시판")
        author = createMember("author", nickname = "작성자")
    }

    @Test
    @DisplayName("목록은 최신순으로 보여 주고 작성일이 같으면 ID가 큰 글을 먼저 보여 준다")
    fun `listPage - 최신순, 동률은 ID 내림차순`() {
        val older = saveFeed("오래된 글", at(11, 1, 10, 0))
        val tieFirst = saveFeed("같은 시각 1", at(11, 2, 9, 30))
        val tieSecond = saveFeed("같은 시각 2", at(11, 2, 9, 30))

        assertThat(rowIds(listBody())).containsExactly(tieSecond.id, tieFirst.id, older.id)
    }

    @Test
    @DisplayName("행은 상세 링크가 걸린 제목, 작성자 닉네임, 작성일(KST), 좋아요·댓글·이미지 수, 삭제 버튼을 보여 준다")
    fun `listPage - 행 내용`() {
        val feed = saveFeed("행 내용 글", at(11, 2, 9, 30))
        likeFeed(feed, author)
        likeFeed(feed, createMember("liker"))
        val parent = saveComment(feed, author, null)
        saveComment(feed, author, parent)
        saveComment(feed, author, null)
        createAndSaveFeedImages(feed, "a.jpg")

        assertThat(rowOf(listBody(), feed.id!!)).contains(
            "href=\"/admin/board/${board.id}/feeds/${feed.id}\"", ">행 내용 글</a>", ">작성자</span>",
            ">2026-11-02 09:30<", "feed-like-count\">2<", "feed-comment-count\">3<", "feed-image-count\">1<",
            "data-feed-id=\"${feed.id}\""
        )
    }

    @Test
    @DisplayName("탈퇴한 회원의 글은 작성자를 '탈퇴 회원'으로, 닉네임이 없는 회원은 '(미설정)'으로 보여 준다")
    fun `listPage - 탈퇴 회원과 닉네임 없는 회원`() {
        val leaving = createMember("leaving", nickname = "떠난 회원")
        val withdrawnFeed = saveFeed("탈퇴 회원 글", at(11, 3, 0, 0), leaving)
        val unnamedFeed = saveFeed("닉네임 없는 글", at(11, 4, 0, 0), createMember("unnamed", nickname = null))
        withdraw(leaving)

        val body = listBody()

        assertThat(rowOf(body, withdrawnFeed.id!!)).contains("탈퇴 회원").doesNotContain("떠난 회원")
        assertThat(rowOf(body, unnamedFeed.id!!)).contains("(미설정)")
    }

    @Test
    @DisplayName("createdBefore는 그 시각 미만으로 걸러서 그 시각 정각에 쓴 글은 빼고, 입력값을 그대로 채운다")
    fun `listPage - createdBefore 경계는 미만`() {
        val boundary = at(12, 1, 0, 0)
        val justBefore = saveFeed("직전 글", boundary.minusNanos(1_000))
        saveFeed("정각 글", boundary)
        saveFeed("이후 글", boundary.plusMinutes(1))

        val body = listBody("createdBefore" to "2026-12-01T00:00")

        assertThat(rowIds(body)).containsExactly(justBefore.id)
        assertThat(body).contains("value=\"2026-12-01T00:00\"", "이 시각 미만")
    }

    @Test
    @DisplayName("keyword는 제목만 부분 일치로 찾고 앞뒤 공백·대소문자를 무시하며 %와 _는 글자 그대로 찾는다")
    fun `listPage - keyword 제목 부분 일치`() {
        val upper = saveFeed("공지 HELLO", at(11, 1, 0, 0))
        val lower = saveFeed("hello 인사", at(11, 2, 0, 0))
        val percent = saveFeed("50% 할인", at(11, 3, 0, 0))
        saveFeed("500 할인", at(11, 4, 0, 0))
        saveFeed("본문에만", at(11, 5, 0, 0), content = "hello 50% 본문")

        assertThat(rowIds(listBody("keyword" to " Hello "))).containsExactly(lower.id, upper.id)
        assertThat(rowIds(listBody("keyword" to "50%"))).containsExactly(percent.id)
        assertThat(rowIds(listBody("keyword" to "_"))).isEmpty()
        assertThat(listBody("keyword" to " Hello ")).contains("value=\"Hello\"")
    }

    @Test
    @DisplayName("다른 게시판의 글은 목록과 건수에 나오지 않는다")
    fun `listPage - 다른 게시판 글 제외`() {
        val mine = saveFeed("이 게시판 글", at(11, 1, 0, 0))
        saveFeed("다른 게시판 글", at(11, 2, 0, 0), targetBoard = otherBoard)

        val body = listBody()

        assertThat(rowIds(body)).containsExactly(mine.id)
        assertThat(body).contains("총 1건")
    }

    @Test
    @DisplayName("페이지 이동 링크는 크기와 필터를 유지해서 다음 페이지의 글을 보여 준다")
    fun `listPage - 페이지 이동`() {
        val feeds = (1..3).map { saveFeed("필터 글 $it", at(11, it, 0, 0)) }
        saveFeed("필터 밖", at(11, 4, 0, 0))
        val filters = arrayOf("size" to 2, "keyword" to "필터 글", "createdBefore" to "2026-12-01T00:00")

        val first = listBody(*filters)
        val second = getPage(nextPageLink(first)).statusCode(200).extract().asString()

        assertThat(rowIds(first)).containsExactly(feeds[2].id, feeds[1].id)
        assertThat(first).contains("총 3건")
        assertThat(rowIds(second)).containsExactly(feeds[0].id)
        assertThat(second).contains("value=\"필터 글\"", "value=\"2026-12-01T00:00\"")
    }

    @Test
    @DisplayName("마지막 페이지를 넘은 page를 주면 빈 목록과 있는 페이지 링크만 보여 준다")
    fun `listPage - 범위 밖 page`() {
        (1..3).forEach { saveFeed("글 $it", at(11, it, 0, 0)) }

        val beyond = listBody("page" to 10, "size" to 2)
        val overflow = listBody("page" to Int.MAX_VALUE, "size" to 1)

        assertThat(rowIds(beyond)).isEmpty()
        assertThat(pageNumbers(beyond)).containsExactly("1", "2")
        assertThat(rowIds(overflow)).isEmpty()
        assertThat(pageNumbers(overflow)).containsExactly("1", "2", "3")
    }

    @Test
    @DisplayName("조건 전체 삭제 스크립트가 읽는 적용 조건(data-*)을 화면에 싣고, 조건이 없으면 조건 전체 삭제 버튼을 끈다")
    fun `listPage - 조건 전체 삭제가 쓰는 적용 조건`() {
        saveFeed("필터 글", at(11, 1, 0, 0))

        val filtered = mainTagOf(listBody("createdBefore" to "2026-12-01T00:00", "keyword" to " 필터 글 "))
        val unfiltered = listBody()

        assertThat(filtered).contains(
            "data-board-id=\"${board.id}\"", "data-board-title=\"자유게시판\"",
            "data-created-before=\"2026-12-01T00:00\"", "data-keyword=\"필터 글\""
        )
        assertThat(buttonOf(unfiltered, "delete-by-filter")).contains("disabled")
        assertThat(buttonOf(listBody("keyword" to "필터"), "delete-by-filter")).doesNotContain("disabled")
    }

    @Test
    @DisplayName("검색 폼이 날짜 칸을 비워 보내면(createdBefore=) 제목 조건만 적용하고, 초까지 준 createdBefore도 그 초 미만으로 거른다")
    fun `listPage - 빈 createdBefore와 초 단위`() {
        val boundary = LocalDateTime.of(2026, 12, 1, 0, 0, 30)
        val before = saveFeed("공지 직전", boundary.minusSeconds(1))
        val atBoundary = saveFeed("공지 정각", boundary)

        assertThat(rowIds(listBody("createdBefore" to "", "keyword" to "공지"))).containsExactly(atBoundary.id, before.id)
        assertThat(rowIds(listBody("createdBefore" to "2026-12-01T00:00:30"))).containsExactly(before.id)
    }

    @Test
    @DisplayName("글이 없는 게시판은 빈 목록 문구와 0건을 보여 준다")
    fun `listPage - 빈 게시판`() {
        val body = listBody()

        assertThat(body).contains("id=\"feed-empty\"", "총 0건", ">자유게시판")
        assertThat(rowIds(body)).isEmpty()
    }

    @Test
    @DisplayName("없는 게시판의 글 목록은 404 BO001")
    fun `listPage - 없는 게시판`() {
        getPage("/admin/board/999999/feeds")
            .statusCode(404)
            .body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))
    }

    @Test
    @DisplayName("page와 size는 PageableValidator 규칙(C103, C104)으로 검사한다")
    fun `listPage - page size 검증`() {
        getPage("/admin/board/${board.id}/feeds?page=-1")
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_NUMBER.code))
        getPage("/admin/board/${board.id}/feeds?size=0")
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_SIZE.code))
    }

    @Test
    @DisplayName("제목과 닉네임은 HTML 이스케이프해서 보여 준다")
    fun `listPage - XSS 이스케이프`() {
        val feed = saveFeed("<script>alert(1)</script>", at(11, 1, 0, 0), createMember("xss", nickname = "<b>닉</b>"))

        val row = rowOf(listBody(), feed.id!!)

        assertThat(row).contains("&lt;script&gt;alert(1)&lt;/script&gt;", "&lt;b&gt;닉&lt;/b&gt;")
        assertThat(row).doesNotContain("<script>alert(1)", "<b>닉")
    }

    @Test
    @DisplayName("요청으로 받은 keyword는 입력칸·data 속성·페이지 링크에 이스케이프해서 싣는다")
    fun `listPage - keyword 반사 이스케이프`() {
        (1..3).forEach { saveFeed("\"><script>alert(9)</script> $it", at(11, it, 0, 0)) }

        val body = listBody("keyword" to "\"><script>alert(9)</script>", "size" to 2)

        assertThat(rowIds(body)).hasSize(2)
        assertThat(body).doesNotContain("<script>alert(9)")
        assertThat(mainTagOf(body)).contains("data-keyword=\"&quot;&gt;&lt;script&gt;alert(9)&lt;/script&gt;\"")
        assertThat(body).contains("value=\"&quot;&gt;&lt;script&gt;alert(9)&lt;/script&gt;\"")
        assertThat(nextPageLink(body)).contains("keyword=%22%3E%3Cscript%3Ealert(9)%3C/script%3E")
    }

    @Test
    @DisplayName("목록 조회에 쓰는 SQL 문장 수는 글 수와 관계없이 같다")
    fun `listPage - N+1 없음`() {
        saveFeedWithActivity("하나", 1)
        val single = countStatements { listBody() }
        (2..5).forEach { saveFeedWithActivity("여럿 $it", it) }
        val many = countStatements { listBody() }

        assertThat(rowIds(listBody())).hasSize(5)
        assertThat(many).isEqualTo(single)
        assertThat(single).isBetween(1L, 3L)
    }

    @Test
    @DisplayName("상세는 게시판, 제목, 본문, 이미지, 태그, 작성자, 작성일, 좋아요·댓글 수와 삭제 버튼을 보여 준다")
    fun `detailPage - 글 내용`() {
        val feed = saveFeed("상세 제목", at(11, 2, 9, 30), content = "첫 줄\n둘째 줄")
        createAndSaveFeedImages(feed, "one.jpg", "two.jpg")
        saveTags(feed, "태그하나", "태그둘")
        likeFeed(feed, author)
        saveComment(feed, author, saveComment(feed, author, null))

        val body = detailBody(feed)

        assertThat(body).contains(
            ">자유게시판<", ">상세 제목<", "첫 줄\n둘째 줄", "src=\"https://test-bucket.s3.amazonaws.com/feed-images/one.jpg\"",
            "src=\"https://test-bucket.s3.amazonaws.com/feed-images/two.jpg\"", "#태그하나", "#태그둘", "author · 작성자",
            ">2026-11-02 09:30<", "id=\"feed-like-count\">1<", "id=\"feed-comment-count\">2<",
            "id=\"delete-feed\"", "href=\"/admin/board/${board.id}/feeds\""
        )
    }

    @Test
    @DisplayName("상세의 댓글은 원댓글 최신순, 답글은 오래된 순으로 깊이를 붙여 펼치고 작성자·작성일·좋아요 수를 보여 준다")
    fun `detailPage - 댓글 트리`() {
        val feed = saveFeed("댓글 트리", at(11, 1, 0, 0))
        val olderRoot = saveComment(feed, author, null, at(11, 2, 0, 0))
        val newerRoot = saveComment(feed, createMember("writer", nickname = "다른 작성자"), null, at(11, 3, 0, 0))
        val laterReply = saveComment(feed, author, olderRoot, at(11, 5, 0, 0))
        val earlierReply = saveComment(feed, author, olderRoot, at(11, 4, 0, 0))
        val nested = saveComment(feed, author, earlierReply, at(11, 6, 0, 0))
        likeComment(author, earlierReply)
        val body = detailBody(feed)

        assertThat(commentTree(body)).containsExactly(
            newerRoot.id!! to 0, olderRoot.id!! to 0, earlierReply.id!! to 1, nested.id!! to 2, laterReply.id!! to 1
        )
        assertThat(commentOf(body, earlierReply.id!!)).contains(">작성자<", ">2026-11-04 00:00<", "좋아요 1")
        assertThat(commentOf(body, newerRoot.id!!)).contains(">다른 작성자<", "좋아요 0")
        assertThat(body).contains("data-comment-id=\"${olderRoot.id}\" data-descendant-count=\"3\"")
    }

    @Test
    @DisplayName("상세 조회에 쓰는 SQL 문장 수는 댓글·답글·작성자 수와 관계없이 같다")
    fun `detailPage - N+1 없음`() {
        val feed = saveFeed("댓글 많은 글", at(11, 1, 0, 0))
        saveCommentThread(feed, 1)
        val single = countStatements { detailBody(feed) }
        (2..5).forEach { saveCommentThread(feed, it) }
        val many = countStatements { detailBody(feed) }

        assertThat(commentTree(detailBody(feed))).hasSize(10)
        assertThat(many).isEqualTo(single)
    }

    @Test
    @DisplayName("탈퇴한 회원의 글과 댓글은 작성자를 '탈퇴 회원'으로 보여 준다")
    fun `detailPage - 탈퇴 회원`() {
        val leaving = createMember("leaving", nickname = "떠난 회원")
        val feed = saveFeed("탈퇴 회원 글", at(11, 1, 0, 0), leaving)
        val comment = saveComment(feed, leaving, null)
        withdraw(leaving)

        val body = detailBody(feed)

        assertThat(body).doesNotContain("떠난 회원")
        assertThat(body.substringAfter("id=\"feed-author\"").substringBefore("</dd>")).contains("탈퇴 회원")
        assertThat(commentOf(body, comment.id!!)).contains("탈퇴 회원")
    }

    @Test
    @DisplayName("다른 게시판의 글은 없는 글과 같이 404 FD001, 없는 게시판은 404 BO001")
    fun `detailPage - 다른 게시판 글과 없는 대상`() {
        val foreign = saveFeed("다른 게시판 글", at(11, 1, 0, 0), targetBoard = otherBoard)

        getPage("/admin/board/${board.id}/feeds/${foreign.id}")
            .statusCode(404)
            .body("code", equalTo(FeedErrorCode.FEED_NOT_FOUND.code))
        getPage("/admin/board/${board.id}/feeds/999999")
            .statusCode(404)
            .body("code", equalTo(FeedErrorCode.FEED_NOT_FOUND.code))
        getPage("/admin/board/999999/feeds/${foreign.id}")
            .statusCode(404)
            .body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))
    }

    @Test
    @DisplayName("상세의 제목·본문·태그·닉네임·댓글은 HTML 이스케이프한다")
    fun `detailPage - XSS 이스케이프`() {
        val writer = createMember("xss", nickname = "<i>닉</i>")
        val feed = saveFeed("<script>alert(1)</script>", at(11, 1, 0, 0), writer, "<script>alert(2)</script>")
        saveTags(feed, "<b>tag</b>")
        saveComment(feed, writer, null, content = "<script>alert(3)</script>")

        val body = detailBody(feed)

        assertThat(body).contains("&lt;script&gt;alert(1)", "&lt;script&gt;alert(2)", "&lt;script&gt;alert(3)")
        assertThat(body).contains("&lt;b&gt;tag&lt;/b&gt;", "&lt;i&gt;닉&lt;/i&gt;")
        assertThat(body).doesNotContain("<script>alert(", "<b>tag", "<i>닉")
    }

    @Test
    @DisplayName("세션 없이 글 목록·상세에 접근하면 로그인으로 리다이렉트된다")
    fun `미인증이면 302`() {
        listOf("/admin/board/${board.id}/feeds", "/admin/board/${board.id}/feeds/1").forEach { path ->
            RestAssured.given()
                .redirects().follow(false)
                .`when`()
                .get(path)
                .then()
                .statusCode(302)
                .header("Location", endsWith("/admin/login"))
        }
    }

    private fun createMember(memberId: String, nickname: String? = "회원 $memberId"): MemberJpaEntity {
        val member = createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)
        member.nickname = nickname
        return memberJpaRepository.save(member)
    }

    private fun saveFeed(
        title: String,
        createdAt: LocalDateTime,
        writer: MemberJpaEntity = author,
        content: String = "본문",
        targetBoard: BoardJpaEntity = board
    ): FeedJpaEntity {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = title, content = content, board = targetBoard, member = writer)
        )
        jdbcTemplate.update("UPDATE feed SET created_at = ? WHERE id = ?", createdAt, feed.id)
        return feed
    }

    private fun saveFeedWithActivity(title: String, index: Int) {
        val writer = createMember("writer$index")
        val feed = saveFeed(title, at(11, index, 0, 0), writer)
        likeFeed(feed, writer)
        saveComment(feed, writer, null)
        createAndSaveFeedImages(feed, "$index.jpg")
    }

    private fun saveComment(
        feed: FeedJpaEntity,
        writer: MemberJpaEntity,
        parent: FeedCommentJpaEntity?,
        createdAt: LocalDateTime? = null,
        content: String = "댓글"
    ): FeedCommentJpaEntity {
        val comment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = content, feed = feed, member = writer, parentComment = parent)
        )
        createdAt?.let { jdbcTemplate.update("UPDATE feed_comment SET created_at = ? WHERE id = ?", it, comment.id) }
        return comment
    }

    private fun saveCommentThread(feed: FeedJpaEntity, index: Int) {
        val writer = createMember("cmt$index")
        val root = saveComment(feed, writer, null)
        saveComment(feed, writer, root)
        likeComment(writer, root)
    }

    private fun saveTags(feed: FeedJpaEntity, vararg titles: String) {
        titles.forEach {
            jdbcTemplate.update(
                "INSERT INTO feed_tag (feed_id, title, created_at, updated_at) VALUES (?, ?, NOW(), NOW())",
                feed.id,
                it
            )
        }
    }

    private fun likeFeed(feed: FeedJpaEntity, member: MemberJpaEntity) {
        jdbcTemplate.update(
            "INSERT INTO like_feed (member_id, feed_id, created_at, updated_at) VALUES (?, ?, NOW(), NOW())",
            member.id,
            feed.id
        )
    }

    private fun likeComment(member: MemberJpaEntity, comment: FeedCommentJpaEntity) {
        jdbcTemplate.update(
            "INSERT INTO like_feed_comment (member_id, feed_comment_id, created_at, updated_at) " +
                "VALUES (?, ?, NOW(), NOW())",
            member.id,
            comment.id
        )
    }

    private fun countStatements(action: () -> Unit): Long {
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        statistics.clear()
        statistics.isStatisticsEnabled = true
        try {
            action()
        } finally {
            statistics.isStatisticsEnabled = false
        }
        return statistics.prepareStatementCount
    }

    private fun listBody(vararg params: Pair<String, Any>): String {
        return RestAssured.given()
            .sessionId(adminSession)
            .queryParams(params.toMap())
            .`when`()
            .get("/admin/board/{boardId}/feeds", board.id)
            .then()
            .statusCode(200)
            .extract().asString()
    }

    private fun detailBody(feed: FeedJpaEntity): String {
        return getPage("/admin/board/${board.id}/feeds/${feed.id}").statusCode(200).extract().asString()
    }

    private fun getPage(path: String): ValidatableResponse {
        return RestAssured.given()
            .sessionId(adminSession)
            .urlEncodingEnabled(false)
            .`when`()
            .get(path)
            .then()
    }

    private fun rowIds(body: String): List<Long> {
        return ROW_ID.findAll(body).map { it.groupValues[1].toLong() }.toList()
    }

    private fun rowOf(body: String, feedId: Long): String {
        val start = body.indexOf("data-feed-row=\"$feedId\"")
        assertThat(start).`as`("feed row $feedId").isNotNegative()
        return body.substring(start, body.indexOf("</tr>", start))
    }

    private fun nextPageLink(body: String): String {
        val navigation = body.substringAfter("id=\"feed-pagination\"")
        val next = navigation.substringBefore(">다음</a>").substringAfterLast("href=\"").substringBefore("\"")
        return next.replace("&amp;", "&")
    }

    private fun pageNumbers(body: String): List<String> {
        val navigation = body.substringAfter("id=\"feed-pagination\"").substringBefore("</nav>")
        return PAGE_NUMBER.findAll(navigation).map { it.groupValues[1] }.toList()
    }

    private fun mainTagOf(body: String): String {
        val start = body.indexOf("id=\"feed-page\"")
        assertThat(start).`as`("feed-page main tag").isNotNegative()
        return body.substring(start, body.indexOf(">", start))
    }

    private fun buttonOf(body: String, id: String): String {
        val start = body.indexOf("id=\"$id\"")
        assertThat(start).`as`("button $id").isNotNegative()
        return body.substring(body.lastIndexOf("<button", start), body.indexOf(">", start))
    }

    private fun commentTree(body: String): List<Pair<Long, Int>> {
        return COMMENT_ITEM.findAll(body).map { it.groupValues[1].toLong() to it.groupValues[2].toInt() }.toList()
    }

    private fun commentOf(body: String, commentId: Long): String {
        val start = body.indexOf("data-comment-item=\"$commentId\"")
        assertThat(start).`as`("comment $commentId").isNotNegative()
        return body.substring(start, body.indexOf("</li>", start))
    }

    private fun at(month: Int, day: Int, hour: Int, minute: Int): LocalDateTime {
        return LocalDateTime.of(2026, month, day, hour, minute)
    }

    companion object {
        private val ROW_ID = Regex("data-feed-row=\"(\\d+)\"")
        private val COMMENT_ITEM = Regex("data-comment-item=\"(\\d+)\" data-depth=\"(\\d+)\"")
        private val PAGE_NUMBER = Regex(">(\\d+)</a>")
    }
}
