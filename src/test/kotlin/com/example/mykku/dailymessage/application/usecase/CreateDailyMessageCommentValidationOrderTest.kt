package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.exception.BaseException
import com.example.mykku.dailymessage.application.dto.CreateDailyMessageCommentCommand
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.exception.MemberErrorCode
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

/**
 * P34 ①: 덕담 댓글 작성의 첫 검사는 회원 재조회(MB001)다. @CurrentMember가 회원을 이미 찾은 뒤라 HTTP로는 닿지 않아
 * 유스케이스에서 고정한다. 공통 Reader로 옮겨도 덕담·부모·저장보다 먼저여야 한다.
 */
@ExtendWith(MockitoExtension::class)
@DisplayName("덕담 댓글 작성 검사 순서 현재 동작 - 회원이 없으면 덕담·부모를 보기 전에 MB001 (P34 ①)")
class CreateDailyMessageCommentValidationOrderTest {

    @Mock private lateinit var dailyMessageRepository: DailyMessageRepository
    @Mock private lateinit var dailyMessageCommentRepository: DailyMessageCommentRepository
    @Mock private lateinit var activityEventPublisher: ActivityEventPublisher
    @Mock private lateinit var dailyMessageCommentResultReader: DailyMessageCommentResultReader
    @Mock private lateinit var memberRepository: MemberRepository

    @InjectMocks private lateinit var useCase: CreateDailyMessageCommentUseCaseImpl

    @Test
    @DisplayName("회원 재조회가 비면 없는 덕담·없는 부모·1001자여도 MB001이고 다른 포트를 부르지 않는다")
    fun `MB001 먼저`() {
        whenever(memberRepository.findById(MemberPk.of(1L))).thenReturn(null)

        assertThatThrownBy {
            useCase.execute(
                CreateDailyMessageCommentCommand(
                    dailyMessageId = 999L,
                    memberPk = 1L,
                    content = "가".repeat(1001),
                    parentCommentId = 998L,
                    scope = ViewerScope.GENERAL
                )
            )
        }.isInstanceOfSatisfying(BaseException::class.java) {
            assertThat(it.errorCode).isEqualTo(MemberErrorCode.MEMBER_NOT_FOUND)
        }
        verifyNoInteractions(dailyMessageRepository, dailyMessageCommentRepository, activityEventPublisher)
        verifyNoInteractions(dailyMessageCommentResultReader)
    }
}
