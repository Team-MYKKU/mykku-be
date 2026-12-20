package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.adapter.output.persistence.repository.MemberActivityCountJpaRepository
import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.TitleThreshold
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.application.port.input.CreateFeedUseCase
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.MultiPartSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.util.AopTestUtils
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.CopyOnWriteArrayList

@DisplayName("피드 작성 - 활동 발행 뒤 롤백된 요청은 활동 집계·칭호를 남기지 않는다 (AFTER_COMMIT 현재 계약, TEST-069)")
class FeedCreateRollbackActivityControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var createFeedUseCase: CreateFeedUseCase

    @Autowired
    private lateinit var activityEventPublisher: ActivityEventPublisher

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var memberActivityCountJpaRepository: MemberActivityCountJpaRepository

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    private val published = CopyOnWriteArrayList<ActivityEvent>()

    private lateinit var firstFeedTitle: RoleJpaEntity

    @BeforeEach
    fun seedFirstFeedTitle() {
        firstFeedTitle = roleJpaRepository.save(
            RoleJpaEntity(name = TitleThreshold.FEED_FIRST.roleName, description = "게시글 1회 업로드")
        )
    }

    @Test
    @DisplayName(
        "현재 동작: 태그 '태그!'로 피드를 쓰면 FEED_UPLOAD를 발행한 뒤 400 FD107로 롤백되고, " +
            "집계 행·member_role·대표 칭호가 없으며 /roles/me/new는 빈 배열이다"
    )
    fun rolledBackFeedCreationLeavesNoActivityCountOrTitle() {
        val member = createAndSaveMember()
        val boardId = createAndSaveBoard().id!!

        val response = recordingPublishes { postFeed(member.id, boardId, "태그!") }

        assertErrorBody(response, FeedErrorCode.TAG_INVALID_FORMAT)
        assertThat(published).containsExactly(ActivityEvent(member.id, ActivityType.FEED_UPLOAD))
        assertThat(feedJpaRepository.count()).isZero()
        assertNoActivityCountOrTitle(member.id)
    }

    @Test
    @DisplayName("대조: 같은 회원·게시판이 올바른 태그로 쓰면 200이고 FEED_UPLOAD 집계 1과 '이 몸 등장' 대표 칭호가 남는다")
    fun committedFeedCreationCountsActivityAndAwardsTitle() {
        val member = createAndSaveMember()
        val boardId = createAndSaveBoard().id!!

        val response = recordingPublishes { postFeed(member.id, boardId, "태그") }

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(published).containsExactly(ActivityEvent(member.id, ActivityType.FEED_UPLOAD))
        assertCountedWithFirstFeedTitle(member.id)
    }

    @Test
    @DisplayName("현재 동작: 트랜잭션 안에서 FEED_UPLOAD를 발행한 뒤 롤백 전용으로 끝내면 집계 행·member_role·대표 칭호가 없다")
    fun publishInsideRolledBackTransactionIsNotCounted() {
        val member = createAndSaveMember()

        transactionTemplate.executeWithoutResult { status ->
            activityEventPublisher.publish(ActivityEvent(member.id, ActivityType.FEED_UPLOAD))
            status.setRollbackOnly()
        }

        assertNoActivityCountOrTitle(member.id)
    }

    @Test
    @DisplayName("대조: 트랜잭션 안에서 FEED_UPLOAD를 발행하고 커밋하면 집계 1과 '이 몸 등장' 대표 칭호가 남는다")
    fun publishInsideCommittedTransactionIsCounted() {
        val member = createAndSaveMember()

        transactionTemplate.executeWithoutResult {
            activityEventPublisher.publish(ActivityEvent(member.id, ActivityType.FEED_UPLOAD))
        }

        assertCountedWithFirstFeedTitle(member.id)
    }

    private fun assertNoActivityCountOrTitle(memberPk: Long) {
        assertThat(feedUploadCount(memberPk)).isNull()
        assertThat(memberRoleJpaRepository.findByMemberId(memberPk)).isEmpty()
        assertThat(memberJpaRepository.findById(memberPk).get().role).isNull()
        assertThat(requestNewRoles(memberPk).extract().asString()).isEqualTo(EMPTY_NEW_ROLES)
    }

    private fun assertCountedWithFirstFeedTitle(memberPk: Long) {
        assertThat(feedUploadCount(memberPk)).isEqualTo(1L)
        assertThat(memberRoleJpaRepository.findByMemberIdWithRole(memberPk).map { it.role.id })
            .containsExactly(firstFeedTitle.id)
        assertThat(memberJpaRepository.findById(memberPk).get().role?.id).isEqualTo(firstFeedTitle.id)
    }

    private fun feedUploadCount(memberPk: Long): Long? =
        memberActivityCountJpaRepository.findByMemberIdAndActivityType(memberPk, ActivityType.FEED_UPLOAD)?.count

    private fun <T> recordingPublishes(block: () -> T): T {
        val target = AopTestUtils.getUltimateTargetObject<Any>(createFeedUseCase)
        val original = ReflectionTestUtils.getField(target, PUBLISHER_FIELD) as ActivityEventPublisher
        ReflectionTestUtils.setField(target, PUBLISHER_FIELD, RecordingPublisher(original, published))
        try {
            return block()
        } finally {
            ReflectionTestUtils.setField(target, PUBLISHER_FIELD, original)
        }
    }

    private fun postFeed(memberPk: Long, boardId: Long, tag: String): Response =
        RestAssured.given()
            .headers(createAuthHeaders(memberPk))
            .contentType(ContentType.MULTIPART)
            .multiPart(feedRequestPart(boardId, tag))
            .post("/api/v1/feeds")

    private fun feedRequestPart(boardId: Long, tag: String): MultiPartSpecification =
        MultiPartSpecBuilder("""{"title":"롤백 피드","content":"본문","boardId":$boardId,"tags":["$tag"]}""")
            .controlName("request")
            .mimeType(MediaType.APPLICATION_JSON_VALUE)
            .charset(Charsets.UTF_8)
            .build()

    private fun assertErrorBody(response: Response, errorCode: DomainErrorCode) {
        val expected = """{"code":"${errorCode.code}","message":"${errorCode.message}"}"""
        assertThat(response.statusCode).isEqualTo(errorCode.status.value())
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(expected)
    }

    private class RecordingPublisher(
        private val delegate: ActivityEventPublisher,
        private val published: MutableList<ActivityEvent>
    ) : ActivityEventPublisher {

        override fun publish(event: ActivityEvent) {
            published.add(event)
            delegate.publish(event)
        }
    }

    private companion object {
        const val PUBLISHER_FIELD = "activityEventPublisher"
        const val EMPTY_NEW_ROLES = """{"message":"새로 획득한 칭호 조회 성공","data":[]}"""
    }
}
