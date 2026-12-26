package com.example.mykku.achievement

import com.example.mykku.achievement.domain.TitleThreshold
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.achievement.support.ProductionTitleAwardExecutor
import com.example.mykku.achievement.support.TitleAwardRecoveryTestSupport
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@DisplayName("칭호 활동 집계 - 종료 드레인과 같은 회원의 처리 순서, 롤백된 활동 (BUG-05)")
class TitleAwardDrainAndOrderTest : TitleAwardRecoveryTestSupport() {

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    @Test
    fun `종료가 시작된 뒤에도 대기 중이던 열람 3번은 종료 대기 시간 안에 처리되어 종료가 끝나면 3으로 집계돼 있다`() {
        val member = createAndSaveMember(memberId = "drained", socialId = "drained-1")
        val fanNoteId = saveFanNote()

        ProductionTitleAwardExecutor.open(LONG_DRAIN).use { production ->
            val release = production.block()
            withListenerExecutor(production.executor) {
                repeat(VIEWS) { assertThat(viewFanNote(member.id, fanNoteId).statusCode).isEqualTo(200) }
            }
            val closing = CompletableFuture.runAsync { production.close() }
            await().atMost(RECOVERY_TIMEOUT).until { production.isShutdown() }
            release.countDown()
            closing.get(RECOVERY_TIMEOUT.toSeconds(), TimeUnit.SECONDS)
        }

        assertThat(activityCount(member.id, ActivityType.FANNOTE_VIEW)).isEqualTo(VIEWS.toLong())
    }

    @Test
    fun `피드 작성 집계가 처리 중 실패하면 같은 회원의 다음 활동이 그 행부터 처리해 칭호·대표 칭호 순서가 실패 없는 실행과 같다`() {
        val titles = seedTitles()
        val member = createAndSaveMember(memberId = "ordered", socialId = "ordered-1", role = null)
        val boardId = createAndSaveBoard().id!!

        val feed = withFailingActivityCountWrites(FEED_ONLY) { createFeed(member.id, boardId) }
        assertThat(feed.statusCode).isEqualTo(200)
        val feedId = feed.path<Number>("data.id").toLong()
        assertThat(commentOnFeed(member.id, feedId).statusCode).isEqualTo(200)
        assertThat(likeFeed(member.id, feedId).statusCode).isEqualTo(200)

        assertThat(ORDERED_ACTIVITIES.map { activityCount(member.id, it) }).containsExactly(1L, 1L, 1L)
        assertThat(awardedTitleIdsInIdOrder(member.id)).containsExactlyElementsOf(titles.map { it.id })
        assertThat(memberJpaRepository.findById(member.id).get().role?.id).isEqualTo(titles.first().id)
    }

    @Test
    fun `발행 뒤 400 FD107로 롤백된 피드 작성은 아웃박스 행·집계를 남기지 않는다`() {
        val member = createAndSaveMember(memberId = "rolledback", socialId = "rolledback-1")
        val boardId = createAndSaveBoard().id!!

        assertThat(createFeed(member.id, boardId, tag = "태그!").statusCode).isEqualTo(400)

        assertThat(outboxRowCount(member.id)).isZero()
        assertThat(activityCount(member.id, ActivityType.FEED_UPLOAD)).isNull()
    }

    private fun seedTitles(): List<RoleJpaEntity> = ORDERED_TITLES.map {
        roleJpaRepository.save(RoleJpaEntity(name = it.roleName, description = it.roleName))
    }

    private fun awardedTitleIdsInIdOrder(memberPk: Long): List<Long?> =
        memberRoleJpaRepository.findByMemberIdWithRole(memberPk).sortedBy { it.id }.map { it.role.id }

    private companion object {
        const val VIEWS = 3
        const val LONG_DRAIN = "achievement.activity-outbox.drain-timeout=20s"
        const val FEED_ONLY = "NEW.activity_type = 'FEED_UPLOAD'"
        val ORDERED_ACTIVITIES = listOf(ActivityType.FEED_UPLOAD, ActivityType.COMMENT_CREATE, ActivityType.LIKE_PRESS)
        val ORDERED_TITLES = listOf(TitleThreshold.FEED_FIRST, TitleThreshold.COMMENT_FIRST, TitleThreshold.LIKE_FIRST)
    }
}
