package com.example.mykku.member.application.usecase

import com.example.mykku.member.application.dto.ChangeTesterCommand
import com.example.mykku.member.application.dto.ListTestersQuery
import com.example.mykku.member.application.dto.TesterResult
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("테스터 지정·해제·목록 UseCase 단위 테스트")
class ChangeTesterUseCaseImplTest {

    @Mock
    private lateinit var memberRepository: MemberRepository

    @ParameterizedTest(name = "{displayName} [isTester={0}]")
    @ValueSource(booleans = [true, false])
    @DisplayName("지정·해제 UPDATE가 한 행을 바꾸면 다시 읽은 회원으로 결과를 만든다")
    fun `바꾼 뒤 다시 읽은 회원을 돌려준다`(isTester: Boolean) {
        whenever(memberRepository.updateTester(PK, isTester)).thenReturn(true)
        whenever(memberRepository.findById(PK)).thenReturn(member(isTester))

        val result = ChangeTesterUseCaseImpl(memberRepository).execute(ChangeTesterCommand(PK.value, isTester))

        assertThat(result).isEqualTo(TesterResult(PK.value, "tester01", "테스터", isTester))
        verify(memberRepository).updateTester(PK, isTester)
        verify(memberRepository).findById(PK)
        verifyNoMoreInteractions(memberRepository)
    }

    @Test
    @DisplayName("UPDATE가 바꾼 행이 없으면 다시 읽지 않고 MB001이다")
    fun `없는 회원은 MB001`() {
        whenever(memberRepository.updateTester(PK, true)).thenReturn(false)

        val exception = assertThrows<MemberException> {
            ChangeTesterUseCaseImpl(memberRepository).execute(ChangeTesterCommand(PK.value, true))
        }

        assertThat(exception.errorCode).isEqualTo(MemberErrorCode.MEMBER_NOT_FOUND)
        verify(memberRepository).updateTester(PK, true)
        verifyNoMoreInteractions(memberRepository)
    }

    @Test
    @DisplayName("UPDATE 뒤 다시 읽을 때 회원이 없으면(그사이 탈퇴) MB001이다")
    fun `다시 읽을 때 없으면 MB001`() {
        whenever(memberRepository.updateTester(PK, true)).thenReturn(true)
        whenever(memberRepository.findById(PK)).thenReturn(null)

        val exception = assertThrows<MemberException> {
            ChangeTesterUseCaseImpl(memberRepository).execute(ChangeTesterCommand(PK.value, true))
        }

        assertThat(exception.errorCode).isEqualTo(MemberErrorCode.MEMBER_NOT_FOUND)
    }

    @Test
    @DisplayName("테스터 목록은 Query의 상한으로 읽은 회원을 그 순서대로 결과로 바꾼다")
    fun `테스터 목록`() {
        whenever(memberRepository.findTesters(100)).thenReturn(listOf(member(true), member(true, id = 3L)))

        val result = ListTestersUseCaseImpl(memberRepository).execute(ListTestersQuery(limit = 100))

        assertThat(result.map { it.id }).containsExactly(PK.value, 3L)
        assertThat(result).allMatch { it.isTester }
    }

    private fun member(isTester: Boolean, id: Long = PK.value): Member = Member.reconstitute(
        id = id, memberId = "tester01", nickname = "테스터", roleId = null, profileImage = "",
        provider = SocialProvider.GOOGLE, socialId = "social-$id", email = "t$id@example.com", password = null,
        emailVerified = true, createdAt = LocalDateTime.of(2026, 12, 1, 9, 0), isTester = isTester
    )

    private companion object {
        val PK: MemberPk = MemberPk.of(7L)
    }
}
