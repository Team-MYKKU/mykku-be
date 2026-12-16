package com.example.mykku.role.application.usecase

import com.example.mykku.role.application.dto.RoleResult
import com.example.mykku.role.application.port.output.RoleRepository
import com.example.mykku.role.domain.entity.Role
import com.example.mykku.role.domain.vo.RoleId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@DisplayName("RepresentativeRoleReader 단위 테스트")
class RepresentativeRoleReaderTest {

    private val roleRepository: RoleRepository = mock()
    private val reader = RepresentativeRoleReader(roleRepository)

    @Test
    @DisplayName("대표 칭호 id가 있으면 칭호를 RoleResult(id·name·description)로 읽는다")
    fun `read - 칭호를 RoleResult로 읽는다`() {
        whenever(roleRepository.findById(RoleId.of(7L))).thenReturn(role(7L, null))

        assertThat(reader.read(7L)).isEqualTo(RoleResult(7L, "칭호7", null))
    }

    @Test
    @DisplayName("대표 칭호 id가 없으면 조회하지 않고 null이며, 칭호 행이 없어도 null이다")
    fun `read - 없으면 null`() {
        whenever(roleRepository.findById(RoleId.of(8L))).thenReturn(null)

        assertThat(reader.read(null)).isNull()
        verifyNoInteractions(roleRepository)
        assertThat(reader.read(8L)).isNull()
    }

    @Test
    @DisplayName("여러 칭호는 중복 id를 한 번만 조회해 id별로 묶고, id가 없으면 조회하지 않는다")
    fun `readAll - 중복 없이 한 번에 읽는다`() {
        assertThat(reader.readAll(emptyList())).isEmpty()
        verifyNoInteractions(roleRepository)
        whenever(roleRepository.findByIds(listOf(RoleId.of(1L), RoleId.of(2L))))
            .thenReturn(listOf(role(1L, "설명1"), role(2L, null)))

        assertThat(reader.readAll(listOf(1L, 2L, 1L))).containsExactlyEntriesOf(
            mapOf(1L to RoleResult(1L, "칭호1", "설명1"), 2L to RoleResult(2L, "칭호2", null))
        )
        verify(roleRepository).findByIds(any())
    }

    private fun role(id: Long, description: String?): Role =
        Role.reconstitute(RoleId.of(id), "칭호$id", description, NOW, NOW)

    private companion object {
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
