package com.example.mykku.member.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.adapter.input.web.MemberArgumentResolver
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.util.AfterAuthentication
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LockWaits
import com.example.mykku.util.RowLockBlocker
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("같은 회원의 탈퇴 요청 두 건이 겹치면 늦은 쪽은 차례로 보낸 두 번째와 같은 401 AU201이다 (BUG-51)")
class MemberWithdrawConcurrencyControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberArgumentResolver: MemberArgumentResolver

    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val lockWaits by lazy { LockWaits(jdbcTemplate) }

    private lateinit var member: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        lockWaits.requirePerformanceSchema()
        fillConnectionPool(POOL_CONNECTIONS)
        member = createAndSaveMember(memberId = "twicegone", nickname = "두번탈퇴", email = "twice@example.com")
    }

    @Test
    fun `두 번째 요청의 인증 직후 첫 탈퇴가 커밋되면 두 번째는 401 AU201이다`() {
        val second = AfterAuthentication(memberArgumentResolver)
            .once(member.id, { withdrawOnAnotherThread() }) { withdraw() }

        ErrorResponseBytes.assertExact(second, AuthErrorCode.UNAUTHORIZED)
        assertThat(memberJpaRepository.existsById(member.id)).isFalse()
    }

    @Test
    fun `첫 탈퇴가 아직 커밋되지 않은 동안 두 번째가 회원 행을 기다리면 첫째는 204, 두 번째는 401 AU201이다`() {
        val heldRole = saveMemberRole(member.id, roleJpaRepository.save(RoleJpaEntity(name = "탈퇴 칭호"))).id.value

        val (first, second) = RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.lock("member_role", heldRole)
            val first = CompletableFuture.supplyAsync { withdraw() }
            blocker.awaitWaiting("member_role")
            val second = CompletableFuture.supplyAsync { withdraw() }
            lockWaits.awaitRowLockWaitsOrDone(BOTH_WAITING, second)
            blocker.commit()
            first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

        assertThat(first.statusCode).isEqualTo(WITHDRAWN)
        ErrorResponseBytes.assertExact(second, AuthErrorCode.UNAUTHORIZED)
    }

    private fun withdrawOnAnotherThread() {
        val status = AfterAuthentication.onAnotherThread { withdraw().statusCode }
        check(status == WITHDRAWN) { "인증 뒤 끼워 넣은 첫 탈퇴가 204가 아닙니다: $status" }
    }

    private fun withdraw(): Response = RestAssured.given().headers(createAuthHeaders(member.id)).delete(ME)

    private companion object {
        const val POOL_CONNECTIONS = 4
        const val BOTH_WAITING = 2
        const val WITHDRAWN = 204
        const val TIMEOUT_SECONDS = 30L
        const val ME = "/api/v1/members/me"
    }
}
