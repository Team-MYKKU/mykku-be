package com.example.mykku.contest.adapter.output.persistence

import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.vo.ContestContent
import com.example.mykku.contest.domain.vo.ContestId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime
import javax.sql.DataSource

@DisplayName("공개 상태 변경과 겹친 콘테스트 저장 - 먼저 읽어 둔 콘테스트를 저장해도 그사이 커밋된 공개 상태를 되돌리지 않는다")
class ContestVisibilityOverwriteTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestRepository: ContestRepository

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("콘테스트를 읽은 뒤 다른 연결이 테스터만으로 바꿔 커밋하고, 같은 트랜잭션이 내용을 수정해 저장하면 테스터만이 남는다")
    fun `수정 저장은 그사이 바뀐 공개 상태를 덮어쓰지 않는다`() {
        val id = saveContest()

        transactionTemplate.executeWithoutResult {
            val contest = contestRepository.findById(ContestId(id))!!
            commitVisibilityOnOtherConnection(id, "TESTER_ONLY")
            contest.update(contentOf(contest, title = "바뀐 제목"), thumbnailUrl = null, tagsChanged = false)
            contestRepository.save(contest)
        }

        assertThat(row(id)).containsEntry("visibility", "TESTER_ONLY").containsEntry("title", "바뀐 제목")
    }

    @Test
    @DisplayName("콘테스트를 읽은 뒤 다른 연결이 공개로 바꿔 커밋하고, 같은 트랜잭션이 수상자 지정으로 저장하면 공개가 남는다")
    fun `수상자 지정 저장은 그사이 바뀐 공개 상태를 덮어쓰지 않는다`() {
        val id = saveContest()
        commitVisibilityOnOtherConnection(id, "PRIVATE")

        transactionTemplate.executeWithoutResult {
            val contest = contestRepository.findById(ContestId(id))!!
            commitVisibilityOnOtherConnection(id, "PUBLIC")
            contest.markWinnerSelected()
            contestRepository.save(contest)
        }

        assertThat(row(id)).containsEntry("visibility", "PUBLIC").containsEntry("status", "WINNER_SELECTED")
    }

    private fun saveContest(): Long {
        val entity = ContestJpaEntity(
            title = "원래 제목", startedAt = NOW.minusDays(10), expiredAt = NOW.minusDays(1),
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
        return contestJpaRepository.save(entity).id!!
    }

    private fun contentOf(contest: Contest, title: String): ContestContent = ContestContent(
        title = title, subTitle = contest.subTitle, description = contest.description,
        startedAt = contest.startedAt, expiredAt = contest.expiredAt
    )

    private fun commitVisibilityOnOtherConnection(id: Long, visibility: String) {
        dataSource.connection.use { connection ->
            connection.autoCommit = true
            connection.prepareStatement("UPDATE contest SET visibility = ? WHERE id = ?").use {
                it.setString(1, visibility)
                it.setLong(2, id)
                assertThat(it.executeUpdate()).isEqualTo(1)
            }
        }
    }

    private fun row(id: Long): Map<String, Any?> =
        jdbcTemplate.queryForMap("SELECT visibility, title, status FROM contest WHERE id = ?", id)

    private companion object {
        val NOW: LocalDateTime = LocalDateTime.now()
    }
}
