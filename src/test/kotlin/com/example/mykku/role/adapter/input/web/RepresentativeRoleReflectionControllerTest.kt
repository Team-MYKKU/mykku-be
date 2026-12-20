package com.example.mykku.role.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("대표 칭호 변경 반영 범위 - 회원 프로필 role, 피드 작성자 author.role, 피드 댓글·답글과 하루 덕담 댓글·답글 작성자 author.role")
class RepresentativeRoleReflectionControllerTest : BaseControllerTest() {

    @Autowired private lateinit var feedJpaRepository: FeedJpaRepository
    @Autowired private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository
    @Autowired private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository
    @Autowired private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Test
    @DisplayName("대표 칭호를 바꾸면 프로필·피드 상세·게시판 피드 목록과 피드·하루 덕담 댓글 목록의 댓글·답글 작성자 칭호가 이전 칭호에서 새 칭호로 바뀐다")
    fun `대표 칭호 변경 - 프로필과 피드·댓글·답글 작성자 칭호에 반영된다`() {
        val fixture = saveFixture()
        assertRepresentativeRole(fixture, fixture.oldRole)

        changeRepresentative(fixture.member, fixture.newMemberRoleId)

        assertRepresentativeRole(fixture, fixture.newRole)
    }

    private fun assertRepresentativeRole(fixture: Fixture, role: RoleJpaEntity) {
        val expected = roleMap(role)
        get(fixture.member, "/api/v1/members/me").body("data.role", equalTo(expected))
        get(fixture.member, "/api/v1/feeds/{feedId}", fixture.feedId).body("data.author.role", equalTo(expected))
        get(fixture.member, "/api/v1/boards/{boardId}/feeds", fixture.boardId)
            .body("data.feeds[0].author.role", equalTo(expected))
        get(fixture.member, "/api/v1/feeds/{feedId}/comments", fixture.feedId).hasCommentRoles(expected)
        get(fixture.member, "/api/v1/daily-messages/{dailyMessageId}/comments", fixture.dailyMessageId)
            .hasCommentRoles(expected)
    }

    private fun saveFixture(): Fixture {
        val (oldRole, newRole) = saveRoles()
        val member = createAndSaveMember(memberId = "roleswitch", nickname = "칭호변경", role = oldRole)
        val newMemberRoleId = saveMemberRole(member.id, newRole).id.value
        saveMemberRole(member.id, oldRole)
        val boardId = createAndSaveBoard().id!!
        return Fixture(
            member = member,
            oldRole = oldRole,
            newRole = newRole,
            newMemberRoleId = newMemberRoleId,
            boardId = boardId,
            feedId = saveFeedThread(member, boardId),
            dailyMessageId = saveDailyMessageThread(member)
        )
    }

    private fun saveRoles(): Pair<RoleJpaEntity, RoleJpaEntity> {
        roleJpaRepository.save(RoleJpaEntity(name = "미끼 칭호", description = "아무도 대표로 두지 않는 칭호"))
        val oldRole = roleJpaRepository.save(RoleJpaEntity(name = "이전 칭호", description = "이전 설명"))
        val newRole = roleJpaRepository.save(RoleJpaEntity(name = "새 칭호", description = "새 설명"))
        return oldRole to newRole
    }

    private fun saveFeedThread(member: MemberJpaEntity, boardId: Long): Long {
        val board = boardJpaRepository.findById(boardId).orElseThrow()
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "칭호 피드", content = "본문", member = member, board = board)
        )
        val parent = feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "댓글", feed = feed, member = member))
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "답글", feed = feed, member = member, parentComment = parent)
        )
        return feed.id!!
    }

    private fun saveDailyMessageThread(member: MemberJpaEntity): Long {
        val dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "칭호 덕담", content = "내용", date = LocalDate.now())
        )
        val parent = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "댓글", dailyMessage = dailyMessage, member = member)
        )
        dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(
                content = "답글",
                dailyMessage = dailyMessage,
                member = member,
                parentComment = parent
            )
        )
        return dailyMessage.id!!
    }

    private fun changeRepresentative(member: MemberJpaEntity, memberRoleId: Long) {
        RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().patch("/api/v1/roles/{memberRoleId}/representative", memberRoleId)
            .then().statusCode(200)
    }

    private fun get(member: MemberJpaEntity, path: String, vararg params: Any): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().get(path, *params)
            .then().statusCode(200)

    private fun ValidatableResponse.hasCommentRoles(expected: Map<String, Any?>): ValidatableResponse =
        body("data.comments.size()", equalTo(1))
            .body("data.comments[0].author.role", equalTo(expected))
            .body("data.comments[0].replies.size()", equalTo(1))
            .body("data.comments[0].replies[0].author.role", equalTo(expected))

    private fun roleMap(role: RoleJpaEntity): Map<String, Any?> =
        mapOf("id" to role.id!!.toInt(), "name" to role.name, "description" to role.description)

    private data class Fixture(
        val member: MemberJpaEntity,
        val oldRole: RoleJpaEntity,
        val newRole: RoleJpaEntity,
        val newMemberRoleId: Long,
        val boardId: Long,
        val feedId: Long,
        val dailyMessageId: Long
    )
}
