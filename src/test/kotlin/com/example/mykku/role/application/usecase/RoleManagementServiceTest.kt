package com.example.mykku.role.application.usecase

import com.example.mykku.role.application.dto.CreateRoleCommand
import com.example.mykku.role.application.dto.RoleResult
import com.example.mykku.role.application.dto.UpdateRoleCommand
import com.example.mykku.role.application.port.output.AwardConditionRolePort
import com.example.mykku.role.application.port.output.MemberRoleRepository
import com.example.mykku.role.application.port.output.RoleHolderPort
import com.example.mykku.role.application.port.output.RoleRepository
import com.example.mykku.role.domain.entity.Role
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
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("칭호 생성·수정·삭제 유스케이스 단위 테스트 (ARCH-04)")
class RoleManagementServiceTest {

    @Mock
    private lateinit var roleRepository: RoleRepository

    @Mock
    private lateinit var memberRoleRepository: MemberRoleRepository

    @Mock
    private lateinit var roleHolderPort: RoleHolderPort

    @Mock
    private lateinit var awardConditionRolePort: AwardConditionRolePort

    @InjectMocks
    private lateinit var service: RoleManagementService

    @Test
    @DisplayName("생성은 이름·설명을 담은 새 칭호를 저장하고 저장 결과를 돌려주며 조건 키를 보지 않는다")
    fun `생성`() {
        whenever(roleRepository.save(any())).thenReturn(role(NAME, "설명"))

        val result = service.execute(CreateRoleCommand(NAME, "설명"))

        val saved = argumentCaptor<Role>().apply { verify(roleRepository).save(capture()) }.firstValue
        assertThat(Triple(saved.id, saved.name, saved.description)).isEqualTo(Triple(RoleId(0), NAME, "설명"))
        assertThat(result).isEqualTo(RoleResult(ROLE_ID.value, NAME, "설명"))
        verifyNoInteractions(awardConditionRolePort, roleHolderPort, memberRoleRepository)
    }

    @Test
    @DisplayName("이름이 같은 수정은 조건 키를 보지 않고 설명만 바꿔 저장한다")
    fun `이름이 같은 수정`() {
        whenever(roleRepository.findById(ROLE_ID)).thenReturn(role(NAME, "옛 설명"))
        whenever(roleRepository.save(any())).thenAnswer { it.getArgument<Role>(0) }

        val result = service.execute(UpdateRoleCommand(ROLE_ID.value, NAME, "새 설명"))

        assertThat(result).isEqualTo(RoleResult(ROLE_ID.value, NAME, "새 설명"))
        verifyNoInteractions(awardConditionRolePort)
    }

    @Test
    @DisplayName("조건 키 칭호의 이름을 바꾸면 RL105이고 저장하지 않는다. 판정은 바꾸기 전 이름으로 한다")
    fun `조건 키 칭호 이름 변경`() {
        whenever(roleRepository.findById(ROLE_ID)).thenReturn(role(NAME, null))
        whenever(awardConditionRolePort.isAwardConditionKey(NAME)).thenReturn(true)

        val exception = assertThrows<RoleException> { service.execute(UpdateRoleCommand(ROLE_ID.value, "새 이름", null)) }

        assertThat(exception.errorCode).isEqualTo(RoleErrorCode.ROLE_NAME_IS_AWARD_CONDITION_KEY)
        verify(roleRepository, never()).save(any())
    }

    @Test
    @DisplayName("없는 칭호의 수정·삭제는 RL001이다")
    fun `없는 칭호`() {
        whenever(roleRepository.findById(ROLE_ID)).thenReturn(null)

        val update = assertThrows<RoleException> { service.execute(UpdateRoleCommand(ROLE_ID.value, NAME, null)) }
        val delete = assertThrows<RoleException> { service.execute(ROLE_ID.value) }

        assertThat(listOf(update.errorCode, delete.errorCode)).containsOnly(RoleErrorCode.ROLE_NOT_FOUND)
        verifyNoInteractions(awardConditionRolePort, roleHolderPort, memberRoleRepository)
    }

    @Test
    @DisplayName("삭제는 RL001 → RL105 → 대표 칭호 RL102 → 보유 칭호 RL102 순서로 본 뒤 지운다")
    fun `삭제 순서`() {
        val role = role(NAME, null)
        whenever(roleRepository.findById(ROLE_ID)).thenReturn(role)

        service.execute(ROLE_ID.value)

        inOrder(roleRepository, awardConditionRolePort, roleHolderPort, memberRoleRepository) {
            verify(roleRepository).findById(ROLE_ID)
            verify(awardConditionRolePort).isAwardConditionKey(NAME)
            verify(roleHolderPort).existsByRepresentativeRoleId(ROLE_ID.value)
            verify(memberRoleRepository).existsByRoleId(ROLE_ID)
            verify(roleRepository).delete(role)
        }
    }

    @Test
    @DisplayName("조건 키 칭호 삭제는 사용 여부를 보지 않고 RL105다")
    fun `조건 키 칭호 삭제`() {
        whenever(roleRepository.findById(ROLE_ID)).thenReturn(role(NAME, null))
        whenever(awardConditionRolePort.isAwardConditionKey(NAME)).thenReturn(true)

        val exception = assertThrows<RoleException> { service.execute(ROLE_ID.value) }

        assertThat(exception.errorCode).isEqualTo(RoleErrorCode.ROLE_NAME_IS_AWARD_CONDITION_KEY)
        verifyNoInteractions(roleHolderPort, memberRoleRepository)
        verify(roleRepository, never()).delete(any())
    }

    @Test
    @DisplayName("대표 칭호로 쓰이면 보유 칭호를 보지 않고 RL102다")
    fun `대표 칭호로 쓰이는 칭호 삭제`() {
        whenever(roleRepository.findById(ROLE_ID)).thenReturn(role(NAME, null))
        whenever(roleHolderPort.existsByRepresentativeRoleId(ROLE_ID.value)).thenReturn(true)

        val exception = assertThrows<RoleException> { service.execute(ROLE_ID.value) }

        assertThat(exception.errorCode).isEqualTo(RoleErrorCode.ROLE_IN_USE)
        verifyNoInteractions(memberRoleRepository)
        verify(roleRepository, never()).delete(any())
    }

    private fun role(name: String, description: String?): Role =
        Role.reconstitute(ROLE_ID, name, description, STAMP, STAMP)

    private companion object {
        val ROLE_ID = RoleId(11L)
        const val NAME = "관리칭호"
        val STAMP: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
    }
}
