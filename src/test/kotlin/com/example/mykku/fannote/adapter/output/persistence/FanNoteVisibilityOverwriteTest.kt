package com.example.mykku.fannote.adapter.output.persistence

import com.example.mykku.BaseControllerTest
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.fannote.application.port.output.FanNoteRepository
import com.example.mykku.fannote.domain.vo.FanNoteId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import javax.sql.DataSource

@DisplayName("공개 상태 변경과 겹친 덕질노트 저장 - 먼저 읽어 둔 덕질노트를 저장해도 그사이 커밋된 공개 상태를 되돌리지 않는다")
class FanNoteVisibilityOverwriteTest : BaseControllerTest() {

    @Autowired
    private lateinit var fanNoteRepository: FanNoteRepository

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("덕질노트를 읽은 뒤 다른 연결이 테스터만으로 바꿔 커밋하고, 같은 트랜잭션이 제목을 수정해 저장하면 테스터만이 남는다")
    fun `수정 저장은 그사이 바뀐 공개 상태를 덮어쓰지 않는다`() {
        val id = fanNoteJpaRepository.save(FanNoteJpaEntity(title = "원래 제목", productionDate = DATE)).id!!

        transactionTemplate.executeWithoutResult {
            val note = fanNoteRepository.findById(FanNoteId(id))!!
            commitVisibilityOnOtherConnection(id, "TESTER_ONLY")
            fanNoteRepository.save(note.updateInfo("바뀐 제목", null, null, DATE, null))
        }

        assertThat(row(id)).containsEntry("visibility", "TESTER_ONLY").containsEntry("title", "바뀐 제목")
    }

    private fun commitVisibilityOnOtherConnection(id: Long, visibility: String) {
        dataSource.connection.use { connection ->
            connection.autoCommit = true
            connection.prepareStatement("UPDATE fan_note SET visibility = ? WHERE id = ?").use {
                it.setString(1, visibility)
                it.setLong(2, id)
                assertThat(it.executeUpdate()).isEqualTo(1)
            }
        }
    }

    private fun row(id: Long): Map<String, Any?> =
        jdbcTemplate.queryForMap("SELECT visibility, title FROM fan_note WHERE id = ?", id)

    private companion object {
        val DATE: LocalDate = LocalDate.of(2026, 1, 1)
    }
}
