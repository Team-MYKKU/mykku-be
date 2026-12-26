package com.example.mykku.dailymessage.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import com.example.mykku.dailymessage.domain.entity.DailyMessage
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import com.example.mykku.util.HibernateStatisticsDelta
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

@DisplayName("DailyMessageRepositoryAdapter 공개 상태 통합 테스트")
class DailyMessageVisibilityRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dailyMessageRepository: DailyMessageRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentRepository: DailyMessageCommentRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Nested
    @DisplayName("매핑·저장")
    inner class Mapping {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(ContentVisibility::class)
        @DisplayName("visibility 컬럼 값을 findById로 그대로 읽는다")
        fun `공개 상태를 읽는다`(visibility: ContentVisibility) {
            val id = saveMessage(visibility, LocalDate.of(2026, 1, 1))
            flushAndClear()

            assertThat(dailyMessageRepository.findById(DailyMessageId(id))!!.visibility).isEqualTo(visibility)
        }

        @Test
        @DisplayName("생성 저장은 도메인의 공개 상태로 INSERT하고, 수정 저장은 공개 상태를 쓰지 않는다")
        fun `수정 저장은 공개 상태를 쓰지 않는다`() {
            val created = dailyMessageRepository.save(
                DailyMessage.create("새 덕담", "본문", LocalDate.of(2026, 1, 1), ContentVisibility.TESTER_ONLY)
            )
            flushAndClear()
            assertThat(row(created.id.value)).containsEntry("visibility", "TESTER_ONLY")
            val message = dailyMessageRepository.findById(created.id)!!
            jdbcTemplate.update("UPDATE daily_message SET visibility = 'PRIVATE' WHERE id = ?", created.id.value)

            dailyMessageRepository.save(message.update("바뀐 제목", "본문", LocalDate.of(2026, 2, 1)))
            flushAndClear()

            assertThat(row(created.id.value)).containsEntry("visibility", "PRIVATE").containsEntry("title", "바뀐 제목")
        }
    }

    @Nested
    @DisplayName("updateVisibility 메서드는")
    inner class UpdateVisibility {

        @Test
        @DisplayName("그 행의 공개 상태만 바꾸고 참이며, 같은 값도 참이고, 없는 덕담이면 거짓이다")
        fun `바꾼다`() {
            val target = DailyMessageId(saveMessage(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, 1)))
            val other = saveMessage(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, 2))

            assertThat(dailyMessageRepository.updateVisibility(target, ContentVisibility.TESTER_ONLY)).isTrue()
            assertThat(dailyMessageRepository.updateVisibility(target, ContentVisibility.TESTER_ONLY)).isTrue()
            assertThat(dailyMessageRepository.updateVisibility(DailyMessageId(other + 1000), ContentVisibility.PRIVATE))
                .isFalse()

            assertThat(row(target.value)).containsEntry("visibility", "TESTER_ONLY")
            assertThat(row(other)).containsEntry("visibility", "PUBLIC")
        }

        @Test
        @DisplayName("같은 트랜잭션에서 바꾸기 전에 읽어 둔 덕담을 바꾼 뒤 다시 읽으면 새 값이다")
        fun `바꾼 뒤 다시 읽으면 새 값`() {
            val id = DailyMessageId(saveMessage(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, 1)))
            assertThat(dailyMessageRepository.findById(id)!!.visibility).isEqualTo(ContentVisibility.PUBLIC)

            dailyMessageRepository.updateVisibility(id, ContentVisibility.PRIVATE)

            assertThat(dailyMessageRepository.findById(id)!!.visibility).isEqualTo(ContentVisibility.PRIVATE)
        }
    }

    @Nested
    @DisplayName("findByDateBeforeOrEqual 보는 범위")
    inner class ListScope {

        @Test
        @DisplayName("일반은 공개만, 테스터는 공개·테스터만, 어드민은 전부를 날짜 최신순으로 읽고 개수도 범위 안만 센다")
        fun `범위별 목록`() {
            val ids = listOf(
                saveMessage(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, 1)),
                saveMessage(ContentVisibility.TESTER_ONLY, LocalDate.of(2026, 1, 3)),
                saveMessage(ContentVisibility.PRIVATE, LocalDate.of(2026, 1, 4)),
                saveMessage(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, 2))
            )

            assertThat(page(ViewerScope.GENERAL, 10)).containsExactly(ids[3], ids[0])
            assertThat(page(ViewerScope.TESTER, 10)).containsExactly(ids[1], ids[3], ids[0])
            assertThat(page(ViewerScope.ADMIN, 10)).containsExactly(ids[2], ids[1], ids[3], ids[0])
            assertThat(list(ViewerScope.GENERAL, 1).totalElements).isEqualTo(2)
            assertThat(list(ViewerScope.TESTER, 1).totalElements).isEqualTo(3)
        }

        @Test
        @DisplayName("읽은 쪽에는 숨긴 덕담이 없고 다른 쪽에만 있어도 개수·쪽 수는 보이는 덕담만 센다")
        fun `숨긴 행이 쪽 밖에만 있어도 개수는 보이는 행만`() {
            (1..3).forEach { saveMessage(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, it)) }
            saveMessage(ContentVisibility.PRIVATE, LocalDate.of(2025, 12, 1))

            val first = list(ViewerScope.GENERAL, 2)

            assertThat(first.content.map { it.visibility }).containsOnly(ContentVisibility.PUBLIC)
            assertThat(first.totalElements to first.totalPages).isEqualTo(3L to 2)
        }

        @Test
        @DisplayName("보는 범위 밖 덕담이 없으면 공개 상태 조건 없는 지금 쿼리만, 있으면 그 쿼리를 먼저 읽은 뒤 조건 붙은 쿼리로 다시 읽는다")
        fun `숨긴 덕담이 없으면 지금 쿼리`() {
            saveMessage(ContentVisibility.PUBLIC, LocalDate.of(2026, 1, 1))
            saveMessage(ContentVisibility.TESTER_ONLY, LocalDate.of(2026, 1, 2))

            assertThat(listQueries(ViewerScope.TESTER)).containsExactly(1L, 0L)
            assertThat(listQueries(ViewerScope.GENERAL)).containsExactly(1L, 1L)
        }

        private fun page(scope: ViewerScope, size: Int): List<Long> = list(scope, size).content.map { it.id.value }

        private fun list(scope: ViewerScope, size: Int) =
            dailyMessageRepository.findByDateBeforeOrEqual(UNTIL, scope, PageRequest.of(0, size, LATEST))

        private fun listQueries(scope: ViewerScope): List<Long> {
            val delta = HibernateStatisticsDelta(entityManagerFactory)
            val unfiltered = delta.queryExecutions({ it.startsWith(UNFILTERED_LIST) && "visibility" !in it }) {
                list(scope, 10)
            }
            val filtered = delta.queryExecutions({ it.contains("dm.visibility IN") }) { list(scope, 10) }
            return listOf(unfiltered, filtered)
        }
    }

    @Nested
    @DisplayName("findDailyMessageVisibilityByCommentId 메서드는")
    inner class CommentVisibility {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(ContentVisibility::class)
        @DisplayName("댓글이 달린 덕담의 공개 상태를 돌려준다")
        fun `덕담 공개 상태`(visibility: ContentVisibility) {
            val commentId = saveComment(saveMessage(visibility, LocalDate.of(2026, 1, 1)))

            assertThat(dailyMessageCommentRepository.findDailyMessageVisibilityByCommentId(commentId))
                .isEqualTo(visibility)
        }

        @Test
        @DisplayName("없는 댓글이면 null이다")
        fun `없는 댓글`() {
            val commentId = saveComment(saveMessage(ContentVisibility.TESTER_ONLY, LocalDate.of(2026, 1, 1)))

            assertThat(
                dailyMessageCommentRepository.findDailyMessageVisibilityByCommentId(
                    DailyMessageCommentId(commentId.value + 1000)
                )
            ).isNull()
        }
    }

    private fun saveMessage(visibility: ContentVisibility, date: LocalDate): Long =
        dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "덕담", content = "본문", date = date, visibility = visibility)
        ).id!!

    private fun saveComment(messageId: Long): DailyMessageCommentId {
        val member = createAndSaveMember()
        val comment = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(
                content = "댓글",
                dailyMessage = dailyMessageJpaRepository.getReferenceById(messageId),
                member = member
            )
        )
        flushAndClear()
        return DailyMessageCommentId(comment.id!!)
    }

    private fun row(id: Long): Map<String, Any?> =
        jdbcTemplate.queryForMap("SELECT visibility, title FROM daily_message WHERE id = ?", id)

    private companion object {
        val UNTIL: LocalDate = LocalDate.of(2026, 12, 31)
        val LATEST: Sort = Sort.by(Sort.Direction.DESC, "date")
        const val UNFILTERED_LIST = "SELECT dm FROM DailyMessageJpaEntity dm WHERE dm.date <= :date"
    }
}
