package com.example.mykku.achievement

import com.example.mykku.achievement.adapter.output.event.ActivityEventPublisherAdapter
import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityOutboxRepository
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.achievement.support.TitleAwardRecoveryTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestTagJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestTagJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.application.dto.GetDailyMessageQuery
import com.example.mykku.dailymessage.application.port.input.GetDailyMessageUseCase
import com.example.mykku.email.adapter.input.web.EmailAuthApi
import com.example.mykku.fannote.application.dto.GetFanNoteDetailQuery
import com.example.mykku.fannote.application.port.input.GetFanNoteDetailUseCase
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.CopyOnWriteArrayList

@DisplayName(
    "활동 API 10종(가입 2·피드·댓글 2·좋아요 3·상세 조회 2)과 콘테스트 참여는 실제 쓰기 트랜잭션에서 아웃박스 행을 남기고 " +
        "그 행으로 1씩 집계되며, 회원 없는 어드민 상세 조회와 비로그인 조회는 행을 남기지 않는다 (BUG-05)"
)
class ActivityOutboxPublishSitesTest : TitleAwardRecoveryTestSupport() {

    @Autowired private lateinit var activityEventPublisherAdapter: ActivityEventPublisherAdapter
    @Autowired private lateinit var contestJpaRepository: ContestJpaRepository
    @Autowired private lateinit var contestTagJpaRepository: ContestTagJpaRepository
    @Autowired private lateinit var feedJpaRepository: FeedJpaRepository
    @Autowired private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository
    @Autowired private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository
    @Autowired private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository
    @Autowired private lateinit var getFanNoteDetailUseCase: GetFanNoteDetailUseCase
    @Autowired private lateinit var getDailyMessageUseCase: GetDailyMessageUseCase

    private val recorded = CopyOnWriteArrayList<Pair<ActivityEvent, Long?>>()

    @Test
    fun `로그인 회원의 상세 조회 2·피드 작성(콘테스트 참여 포함)·댓글 2·좋아요 3은 모두 아웃박스 행으로 기록되고 처리 뒤 1씩 집계된다`() {
        val actor = createAndSaveMember(memberId = "actor", socialId = "actor-1")
        val targets = seedTargets(createAndSaveMember(memberId = "author", socialId = "author-1"))

        withRecordedOutbox { performMemberActivities(actor.id, targets) }

        assertThat(recorded.map { it.first.memberPk to it.first.activityType })
            .containsExactlyInAnyOrderElementsOf(MEMBER_ACTIVITIES.map { actor.id to it })
        assertThat(recorded.map { it.second }).doesNotContainNull()
        assertThat(outboxRowCount(actor.id)).isZero()
        assertThat(MEMBER_ACTIVITIES.distinct().associateWith { activityCount(actor.id, it) })
            .isEqualTo(MEMBER_ACTIVITIES.groupingBy { it }.eachCount().mapValues { it.value.toLong() })
    }

    @Test
    fun `이메일 회원가입과 소셜 첫 로그인은 새 회원의 FIRST_LOGIN을 아웃박스 행으로 기록하고 처리 뒤 1로 집계된다`() {
        val body = OauthProviderFixtures.upstreamBody(SocialProvider.GOOGLE, "outbox-social", "outbox-social@gmail.com")
        bindMockServer().expectUpstream(SocialProvider.GOOGLE, withSuccess(body, MediaType.APPLICATION_JSON))

        withRecordedOutbox {
            assertThat(EmailAuthApi.signup("outbox-signup@example.com", "password123!").statusCode).isEqualTo(200)
            assertThat(login(SocialProvider.GOOGLE, OauthProviderFixtures.ACCESS_TOKEN).statusCode).isEqualTo(200)
        }

        val members = memberJpaRepository.findAll().map { it.id }
        assertThat(recorded.map { it.first.memberPk to it.first.activityType })
            .containsExactlyInAnyOrderElementsOf(members.map { it to ActivityType.FIRST_LOGIN })
        assertThat(recorded.map { it.second }).doesNotContainNull()
        assertThat(members.map { activityCount(it, ActivityType.FIRST_LOGIN) }).containsOnly(1L)
    }

    @Test
    fun `회원 없는 어드민 상세 조회와 비로그인 상세 조회는 활동을 발행하지 않아 아웃박스 행과 집계가 없다`() {
        val targets = seedTargets(createAndSaveMember(memberId = "author", socialId = "author-1"))

        withRecordedOutbox {
            getFanNoteDetailUseCase.execute(GetFanNoteDetailQuery(targets.fanNoteId, null, ViewerScope.ADMIN))
            getDailyMessageUseCase.execute(GetDailyMessageQuery(targets.dailyMessageId, null, ViewerScope.ADMIN))
            assertThat(get("/api/v1/fan-notes/${targets.fanNoteId}", null).statusCode).isEqualTo(200)
            assertThat(get("/api/v1/daily-messages/${targets.dailyMessageId}", null).statusCode).isEqualTo(200)
        }

        assertThat(recorded).isEmpty()
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM activity_outbox", Long::class.java)).isZero()
        assertThat(memberActivityCountJpaRepository.findAll()).isEmpty()
    }

    private fun performMemberActivities(memberPk: Long, targets: Targets) {
        val responses = listOf(
            get("/api/v1/fan-notes/${targets.fanNoteId}", memberPk),
            get("/api/v1/daily-messages/${targets.dailyMessageId}", memberPk),
            createFeed(memberPk, targets.boardId, tag = CONTEST_TAG),
            commentOnFeed(memberPk, targets.feedId),
            post("/api/v1/daily-messages/${targets.dailyMessageId}/comments", memberPk, mapOf("content" to "덕담 댓글")),
            likeFeed(memberPk, targets.feedId),
            post("/api/v1/likes/feed-comments/${targets.feedCommentId}", memberPk),
            post("/api/v1/likes/daily-message-comments/${targets.dailyMessageCommentId}", memberPk)
        )
        assertThat(responses.map { it.statusCode }).containsOnly(200)
    }

    private fun seedTargets(author: MemberJpaEntity): Targets {
        val board = createAndSaveBoard()
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "대상 피드", content = "본문", board = board, member = author)
        )
        val feedComment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "댓글", feed = feed, member = author)
        )
        val (dailyMessageId, dailyMessageCommentId) = seedDailyMessageWithComment(author)
        seedActiveContest()
        return Targets(board.id!!, feed.id!!, feedComment.id!!, dailyMessageId, dailyMessageCommentId, saveFanNote())
    }

    private fun seedDailyMessageWithComment(author: MemberJpaEntity): Pair<Long, Long> {
        val dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "오늘의 덕담", content = "좋은 하루", date = LocalDate.of(2026, 12, 1))
        )
        val comment = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "덕담 댓글", dailyMessage = dailyMessage, member = author)
        )
        return dailyMessage.id!! to comment.id!!
    }

    private fun seedActiveContest() {
        val contest = contestJpaRepository.save(
            ContestJpaEntity(
                title = "아웃박스 콘테스트", description = "설명", startedAt = LocalDateTime.now().minusDays(1),
                expiredAt = LocalDateTime.now().plusDays(1), status = ContestStatusType.ACTIVE,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
        contestTagJpaRepository.save(ContestTagJpaEntity(title = CONTEST_TAG, contest = contest))
    }

    private fun <T> withRecordedOutbox(action: () -> T): T {
        val original = ReflectionTestUtils.getField(activityEventPublisherAdapter, OUTBOX_FIELD)
            as ActivityOutboxRepository
        ReflectionTestUtils.setField(activityEventPublisherAdapter, OUTBOX_FIELD, RecordingOutbox(original, recorded))
        try {
            return action()
        } finally {
            ReflectionTestUtils.setField(activityEventPublisherAdapter, OUTBOX_FIELD, original)
        }
    }

    private fun get(path: String, memberPk: Long?): Response =
        RestAssured.given().headers(memberPk?.let { createAuthHeaders(it) }.orEmpty()).`when`().get(path)

    private fun post(path: String, memberPk: Long, body: Map<String, String>? = null): Response {
        val request = RestAssured.given().headers(createAuthHeaders(memberPk))
        body?.let { request.contentType(ContentType.JSON).body(it) }
        return request.`when`().post(path)
    }

    private data class Targets(
        val boardId: Long,
        val feedId: Long,
        val feedCommentId: Long,
        val dailyMessageId: Long,
        val dailyMessageCommentId: Long,
        val fanNoteId: Long
    )

    private class RecordingOutbox(
        private val delegate: ActivityOutboxRepository,
        private val recorded: MutableList<Pair<ActivityEvent, Long?>>
    ) : ActivityOutboxRepository by delegate {
        override fun appendInCurrentTransaction(event: ActivityEvent): Long? =
            delegate.appendInCurrentTransaction(event).also { recorded.add(event to it) }
    }

    private companion object {
        const val OUTBOX_FIELD = "activityOutboxRepository"
        const val CONTEST_TAG = "아웃박스태그"
        val MEMBER_ACTIVITIES = listOf(
            ActivityType.FANNOTE_VIEW,
            ActivityType.DAILYMESSAGE_VIEW,
            ActivityType.FEED_UPLOAD,
            ActivityType.CONTEST_PARTICIPATE,
            ActivityType.COMMENT_CREATE,
            ActivityType.COMMENT_CREATE,
            ActivityType.LIKE_PRESS,
            ActivityType.LIKE_PRESS,
            ActivityType.LIKE_PRESS
        )
    }
}
