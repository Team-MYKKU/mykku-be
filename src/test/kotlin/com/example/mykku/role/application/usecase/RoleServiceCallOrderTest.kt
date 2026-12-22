package com.example.mykku.role.application.usecase

import com.example.mykku.role.application.dto.AcquireRoleCommand
import com.example.mykku.role.application.dto.AcquireRoleResult
import com.example.mykku.role.application.dto.MemberRoleResult
import com.example.mykku.role.application.dto.RoleResult
import com.example.mykku.role.application.port.output.MemberRoleRepository
import com.example.mykku.role.application.port.output.MemberRoleWithRole
import com.example.mykku.role.application.port.output.RoleHolderPort
import com.example.mykku.role.application.port.output.RoleRepository
import com.example.mykku.role.domain.entity.MemberRole
import com.example.mykku.role.domain.entity.Role
import com.example.mykku.role.domain.vo.MemberRoleId
import com.example.mykku.role.domain.vo.RoleId
import com.example.mykku.role.exception.RoleErrorCode
import com.example.mykku.role.exception.RoleException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.Mockito.mockingDetails
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("칭호 신규 조회·부여의 포트 호출 순서와 결과 - 신규 조회의 행별 markChecked, 부여의 upsert 뒤 재조회 (READ-17 기준)")
class RoleServiceCallOrderTest {

    @Mock
    private lateinit var memberRoleRepository: MemberRoleRepository

    @Mock
    private lateinit var roleRepository: RoleRepository

    @Mock
    private lateinit var roleHolderPort: RoleHolderPort

    @InjectMocks
    private lateinit var service: RoleService

    @Test
    @DisplayName(
        "신규 칭호 조회는 미확인 행을 한 번 읽고 그 순서대로 행마다 markChecked를 한 번 부른 뒤, 잡은 행이 있으면 " +
            "같은 트랜잭션에서 대표 칭호 id를 읽어 true인 행만 그 순서로 돌려준다 (BUG-55)"
    )
    fun `신규 칭호 조회`() {
        val rows = listOf(row(FIRST, ROLE_A), row(SECOND, ROLE_B), row(THIRD, ROLE_C))
        whenever(memberRoleRepository.findUncheckedByMemberIdWithRole(MEMBER_PK)).thenReturn(rows)
        whenever(memberRoleRepository.markChecked(MemberRoleId.of(FIRST))).thenReturn(true)
        whenever(memberRoleRepository.markChecked(MemberRoleId.of(SECOND))).thenReturn(false)
        whenever(memberRoleRepository.markChecked(MemberRoleId.of(THIRD))).thenReturn(true)
        whenever(roleHolderPort.findRepresentativeRoleId(MEMBER_PK)).thenReturn(ROLE_C.id.value)

        val results = service.getNewRoles(MEMBER_PK)

        assertThat(results).containsExactly(result(FIRST, ROLE_A, false), result(THIRD, ROLE_C, true))
        assertThat(calls()).containsExactly(
            call("findUncheckedByMemberIdWithRole", MEMBER_PK),
            call("markChecked", MemberRoleId.of(FIRST)),
            call("markChecked", MemberRoleId.of(SECOND)),
            call("markChecked", MemberRoleId.of(THIRD)),
            call("findRepresentativeRoleId", MEMBER_PK)
        )
    }

    @Test
    @DisplayName("잡은 신규 칭호가 없으면 대표 칭호 id를 읽지 않고 빈 목록이다 (BUG-55)")
    fun `잡은 신규 칭호가 없으면 대표 칭호를 읽지 않는다`() {
        val rows = listOf(row(FIRST, ROLE_A))
        whenever(memberRoleRepository.findUncheckedByMemberIdWithRole(MEMBER_PK)).thenReturn(rows)
        whenever(memberRoleRepository.markChecked(MemberRoleId.of(FIRST))).thenReturn(false)

        assertThat(service.getNewRoles(MEMBER_PK)).isEmpty()
        assertThat(calls().map { it.first }).containsExactly("findUncheckedByMemberIdWithRole", "markChecked")
    }

    @Test
    @DisplayName("칭호 부여는 칭호 조회 → 대표 칭호 확인 → 대표 지정 → upsert → 같은 회원·칭호 재조회 순서이고 결과는 upsert 결과와 재조회한 행이다")
    fun `칭호 부여`() {
        stubAcquire(currentRoleId = null, acquired = false, reloaded = memberRole(FIRST, ROLE_A))
        whenever(roleHolderPort.assignRepresentativeRoleIfAbsent(MEMBER_PK, ROLE_A.id.value)).thenReturn(true)

        val result = service.acquireRole(ACQUIRE_COMMAND)

        assertThat(result).isEqualTo(AcquireRoleResult(false, result(FIRST, ROLE_A, true)))
        assertThat(calls()).containsExactly(
            call("findById", ROLE_A.id),
            call("requireRepresentativeRoleId", MEMBER_PK),
            call("assignRepresentativeRoleIfAbsent", MEMBER_PK, ROLE_A.id.value),
            call("saveIfAbsent", MEMBER_PK, ROLE_A.id),
            call("findByMemberIdAndRoleId", MEMBER_PK, ROLE_A.id)
        )
    }

    @Test
    @DisplayName("upsert 뒤 재조회가 행을 찾지 못하면 upsert까지 부른 뒤 RL001 RoleException이다")
    fun `upsert 뒤 재조회가 비면 RL001`() {
        stubAcquire(currentRoleId = ROLE_B.id.value, acquired = true, reloaded = null)

        val exception = assertThrows<RoleException> { service.acquireRole(ACQUIRE_COMMAND) }

        assertThat(exception.errorCode).isEqualTo(RoleErrorCode.ROLE_NOT_FOUND)
        assertThat(calls()).containsExactly(
            call("findById", ROLE_A.id),
            call("requireRepresentativeRoleId", MEMBER_PK),
            call("saveIfAbsent", MEMBER_PK, ROLE_A.id),
            call("findByMemberIdAndRoleId", MEMBER_PK, ROLE_A.id)
        )
    }

    private fun stubAcquire(currentRoleId: Long?, acquired: Boolean, reloaded: MemberRole?) {
        whenever(roleRepository.findById(ROLE_A.id)).thenReturn(ROLE_A)
        whenever(roleHolderPort.requireRepresentativeRoleId(MEMBER_PK)).thenReturn(currentRoleId)
        whenever(memberRoleRepository.saveIfAbsent(MEMBER_PK, ROLE_A.id)).thenReturn(acquired)
        whenever(memberRoleRepository.findByMemberIdAndRoleId(MEMBER_PK, ROLE_A.id)).thenReturn(reloaded)
    }

    private fun calls(): List<Pair<String, List<Any?>>> =
        listOf(memberRoleRepository, roleRepository, roleHolderPort)
            .flatMap { mockingDetails(it).invocations }
            .sortedBy { it.sequenceNumber }
            .map { it.method.name.substringBefore('-') to it.rawArguments.toList() }

    private fun call(method: String, vararg arguments: Any?): Pair<String, List<Any?>> =
        method to arguments.map(::unwrapId)

    private fun unwrapId(argument: Any?): Any? = when (argument) {
        is MemberRoleId -> argument.value
        is RoleId -> argument.value
        else -> argument
    }

    private fun row(memberRoleId: Long, role: Role): MemberRoleWithRole =
        MemberRoleWithRole(memberRole(memberRoleId, role), role)

    private fun memberRole(id: Long, role: Role): MemberRole =
        MemberRole.reconstitute(MemberRoleId.of(id), MEMBER_PK, role.id, null, earnedAt(id), earnedAt(id))

    private fun result(id: Long, role: Role, representative: Boolean): MemberRoleResult =
        MemberRoleResult(id, RoleResult(role.id.value, role.name, role.description), representative, earnedAt(id))

    private fun earnedAt(id: Long): LocalDateTime = BASE_TIME.plusMinutes(id)

    private companion object {
        const val MEMBER_PK = 7L
        const val FIRST = 11L
        const val SECOND = 12L
        const val THIRD = 13L
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        val ROLE_A = role(1L, "칭호A")
        val ROLE_B = role(2L, "칭호B")
        val ROLE_C = role(3L, "칭호C")
        val ACQUIRE_COMMAND = AcquireRoleCommand(MEMBER_PK, ROLE_A.id.value)

        fun role(id: Long, name: String): Role =
            Role.reconstitute(RoleId.of(id), name, "$name 설명", BASE_TIME, BASE_TIME)
    }
}
