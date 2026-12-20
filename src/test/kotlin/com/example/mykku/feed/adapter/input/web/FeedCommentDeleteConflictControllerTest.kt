package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contract.support.ContractGolden
import com.example.mykku.contract.support.ContractJson
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("피드 댓글 삭제 - 답글이 남은 댓글의 409 C302 현재 동작 통합 테스트 (BUG-18)")
class FeedCommentDeleteConflictControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    private lateinit var board: BoardJpaEntity
    private lateinit var author: MemberJpaEntity
    private lateinit var replier: MemberJpaEntity
    private lateinit var feed: FeedJpaEntity

    @BeforeEach
    fun setUp() {
        offsetMemberPks()
        board = createAndSaveBoard()
        author = saveMember("fccfauthor")
        replier = saveMember("fccfreplier")
        feed = feedJpaRepository.save(FeedJpaEntity(title = "피드", content = "내용", member = author, board = board))
    }

    @Test
    @DisplayName("현재 동작 - 남의 답글이 남은 댓글을 작성자가 지우면 409 C302이고, 응답은 하루 덕담 댓글 삭제 409 스니펫 골든과 상태·Content-Type·본문 바이트가 같다")
    fun `deleteComment - 현재 동작 - 답글이 남은 댓글 삭제의 409 응답은 하루 덕담 댓글 삭제 409 스니펫과 같은 바이트다`() {
        val parent = saveComment(author, "부모 댓글")
        val reply = saveComment(replier, "남의 답글", parent)

        val response = requestDelete(parent.id!!, author)

        ErrorResponseBytes.assertExact(response, CommonErrorCode.DATA_INTEGRITY_VIOLATION)
        assertThat(renderedSnippet(response)).isEqualTo(dailyMessageCommentConflictSnippet())
        assertKept(parent.id!!, author.id, null)
        assertKept(reply.id!!, replier.id, parent.id)
    }

    @Test
    @DisplayName("현재 동작 - 답글 작성자가 탈퇴 API로 탈퇴하면 그 답글은 부모 댓글 작성자도 지울 수 없어 403 FD202이고, 부모 댓글 삭제도 409 C302이며 두 행이 남는다")
    fun `deleteComment - 현재 동작 - 탈퇴한 회원의 답글이 남은 댓글은 답글도 부모도 지울 수 없다`() {
        val parent = saveComment(author, "부모 댓글")
        val reply = saveComment(replier, "탈퇴자 답글", parent)
        withdrawByApi(replier)

        ErrorResponseBytes.assertExact(requestDelete(reply.id!!, author), FeedErrorCode.FEED_COMMENT_FORBIDDEN_ACCESS)
        ErrorResponseBytes.assertExact(requestDelete(parent.id!!, author), CommonErrorCode.DATA_INTEGRITY_VIOLATION)
        assertKept(parent.id!!, author.id, null)
        assertKept(reply.id!!, null, parent.id)
    }

    @Test
    @DisplayName("현재 동작 - 답글 ID를 parentCommentId로 보내 만든 답글이 남아 있으면 그 부모 답글을 작성자가 지워도 409 C302이고 세 행이 남는다")
    fun `deleteComment - 현재 동작 - 답글을 부모로 둔 답글이 남은 답글 삭제도 409 C302이다`() {
        val parent = saveComment(author, "부모 댓글")
        val reply = saveComment(replier, "답글", parent)
        val nestedId = postReply(author, reply.id!!)

        ErrorResponseBytes.assertExact(requestDelete(reply.id!!, replier), CommonErrorCode.DATA_INTEGRITY_VIOLATION)
        assertKept(parent.id!!, author.id, null)
        assertKept(reply.id!!, replier.id, parent.id)
        assertKept(nestedId, author.id, reply.id)
    }

    private fun offsetMemberPks() {
        repeat(MEMBER_PK_OFFSET) { saveMember("fccfoffset$it") }
    }

    private fun saveMember(name: String): MemberJpaEntity =
        createAndSaveMember(memberId = name, email = "$name@example.com", socialId = name)

    private fun saveComment(
        member: MemberJpaEntity,
        content: String,
        parent: FeedCommentJpaEntity? = null
    ): FeedCommentJpaEntity = feedCommentJpaRepository.save(
        FeedCommentJpaEntity(content = content, feed = feed, member = member, parentComment = parent)
    )

    private fun postReply(member: MemberJpaEntity, parentCommentId: Long): Long {
        val response = RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .contentType(ContentType.JSON)
            .body("""{"content":"답글의 답글","parentCommentId":$parentCommentId}""")
            .`when`()
            .post("/api/v1/feeds/{feedId}/comments", feed.id)
        assertThat(response.statusCode).isEqualTo(200)
        return response.path<Number>("data.id").toLong()
    }

    private fun withdrawByApi(member: MemberJpaEntity) {
        val response = RestAssured.given().headers(createAuthHeaders(member.id)).`when`().delete("/api/v1/members/me")
        assertThat(response.statusCode).isEqualTo(204)
    }

    private fun requestDelete(commentId: Long, member: MemberJpaEntity): Response =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .delete("/api/v1/feeds/comments/{commentId}", commentId)

    private fun assertKept(commentId: Long, memberPk: Long?, parentId: Long?) {
        val saved = feedCommentJpaRepository.findById(commentId).orElseThrow()
        assertThat(saved.member?.id).isEqualTo(memberPk)
        assertThat(saved.parentComment?.id).isEqualTo(parentId)
        assertThat(saved.feed.id).isEqualTo(feed.id)
    }

    private fun renderedSnippet(response: Response): String {
        val status = HttpStatus.valueOf(response.statusCode)
        return listOf(
            "[source,http,options=\"nowrap\"]",
            "----",
            "HTTP/1.1 ${status.value()} ${status.reasonPhrase}",
            "Content-Type: ${response.contentType}",
            "",
            ContractJson.render(response.asByteArray()),
            "----"
        ).joinToString("\n")
    }

    private fun dailyMessageCommentConflictSnippet(): String =
        ContractJson.decodeUtf8(Files.readAllBytes(DAILY_MESSAGE_COMMENT_CONFLICT_SNIPPET))

    companion object {
        private const val MEMBER_PK_OFFSET = 5
        private val DAILY_MESSAGE_COMMENT_CONFLICT_SNIPPET: Path = ContractGolden.CONTRACT_ROOT
            .resolve("wire/snippets/daily-message-comment/delete/DATA_INTEGRITY_VIOLATION/http-response.adoc")
    }
}
