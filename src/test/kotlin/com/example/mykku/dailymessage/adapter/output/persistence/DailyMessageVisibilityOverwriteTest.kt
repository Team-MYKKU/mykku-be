package com.example.mykku.dailymessage.adapter.output.persistence

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import javax.sql.DataSource

@DisplayName("공개 상태 변경과 겹친 덕담 저장 - 먼저 읽어 둔 덕담을 저장해도 그사이 커밋된 공개 상태를 되돌리지 않는다")
class DailyMessageVisibilityOverwriteTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageRepository: DailyMessageRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("덕담을 읽은 뒤 다른 연결이 테스터만으로 바꿔 커밋하고, 같은 트랜잭션이 제목을 수정해 저장하면 테스터만이 남는다")
    fun `수정 저장은 그사이 바뀐 공개 상태를 덮어쓰지 않는다`() {
        val id = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "원래 제목", content = "본문", date = DATE)
        ).id!!

        transactionTemplate.executeWithoutResult {
            val message = dailyMessageRepository.findById(DailyMessageId(id))!!
            commitVisibilityOnOtherConnection(id, "TESTER_ONLY")
            dailyMessageRepository.save(message.update("바뀐 제목", "본문", DATE))
        }

        assertThat(row(id)).containsEntry("visibility", "TESTER_ONLY").containsEntry("title", "바뀐 제목")
    }

    private fun commitVisibilityOnOtherConnection(id: Long, visibility: String) {
        dataSource.connection.use { connection ->
            connection.autoCommit = true
            connection.prepareStatement("UPDATE daily_message SET visibility = ? WHERE id = ?").use {
                it.setString(1, visibility)
                it.setLong(2, id)
                assertThat(it.executeUpdate()).isEqualTo(1)
            }
        }
    }

    private fun row(id: Long): Map<String, Any?> =
        jdbcTemplate.queryForMap("SELECT visibility, title FROM daily_message WHERE id = ?", id)

    private companion object {
        val DATE: LocalDate = LocalDate.of(2026, 1, 1)
    }
}
