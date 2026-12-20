package com.example.mykku.member.adapter.output.persistence

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import javax.sql.DataSource

@DisplayName("테스터 지정과 겹친 회원 저장 - 먼저 읽어 둔 회원을 저장해도 그사이 커밋된 is_tester를 되돌리지 않는다")
class MemberTesterOverwriteTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberRepository: MemberRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("회원을 읽은 뒤 다른 연결이 테스터로 지정·커밋하고 같은 트랜잭션이 프로필을 저장하면 is_tester는 참으로 남는다")
    fun `먼저 읽은 회원의 프로필 저장은 테스터 지정을 덮어쓰지 않는다`() {
        val pk = MemberPk.of(createAndSaveMember(nickname = "원래닉").id)

        transactionTemplate.executeWithoutResult {
            val member = memberRepository.findById(pk)!!
            commitOnOtherConnection(pk, tester = true)
            member.updateProfile("새닉네임", null)
            memberRepository.save(member)
        }

        assertThat(row(pk)).containsEntry("is_tester", true).containsEntry("nickname", "새닉네임")
    }

    @Test
    @DisplayName("테스터를 읽은 뒤 다른 연결이 해제·커밋하고 같은 트랜잭션이 프로필을 저장하면 is_tester는 거짓으로 남는다")
    fun `먼저 읽은 테스터의 프로필 저장은 해제를 덮어쓰지 않는다`() {
        val pk = MemberPk.of(createAndSaveMember(nickname = "원래닉").id)
        commitOnOtherConnection(pk, tester = true)

        transactionTemplate.executeWithoutResult {
            val member = memberRepository.findById(pk)!!
            commitOnOtherConnection(pk, tester = false)
            member.updateProfile("새닉네임", null)
            memberRepository.save(member)
        }

        assertThat(row(pk)).containsEntry("is_tester", false).containsEntry("nickname", "새닉네임")
    }

    private fun commitOnOtherConnection(pk: MemberPk, tester: Boolean) {
        dataSource.connection.use { connection ->
            connection.autoCommit = true
            connection.prepareStatement("UPDATE member SET is_tester = ? WHERE id = ?").use {
                it.setBoolean(1, tester)
                it.setLong(2, pk.value)
                assertThat(it.executeUpdate()).isEqualTo(1)
            }
        }
    }

    private fun row(pk: MemberPk): Map<String, Any?> =
        jdbcTemplate.queryForMap("SELECT is_tester, nickname FROM member WHERE id = ?", pk.value)
}
