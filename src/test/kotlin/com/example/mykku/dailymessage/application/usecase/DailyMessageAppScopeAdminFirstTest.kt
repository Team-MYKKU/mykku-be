package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.application.dto.CreateDailyMessageCommentCommand
import com.example.mykku.dailymessage.application.dto.GetDailyMessageCommentsQuery
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import com.example.mykku.member.application.port.output.MemberRepository
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.springframework.data.domain.PageRequest

@DisplayName("앱 전용 덕담 댓글 포트는 ADMIN 범위를 저장소를 읽기 전에 거부한다(없는 회원·덕담이어도 MB001·DM001이 아니다)")
class DailyMessageAppScopeAdminFirstTest {

    private val dailyMessageRepository: DailyMessageRepository = mock()
    private val dailyMessageCommentRepository: DailyMessageCommentRepository = mock()
    private val memberRepository: MemberRepository = mock()

    @Test
    @DisplayName("덕담 댓글 작성")
    fun `덕담 댓글 작성`() {
        val useCase = CreateDailyMessageCommentUseCaseImpl(
            dailyMessageRepository, dailyMessageCommentRepository, mock(), mock(), memberRepository
        )

        assertThrows<IllegalStateException> {
            useCase.execute(CreateDailyMessageCommentCommand(MESSAGE_ID, MEMBER_PK, "댓글", null, ViewerScope.ADMIN))
        }

        verifyNoInteractions(memberRepository, dailyMessageRepository, dailyMessageCommentRepository)
    }

    @Test
    @DisplayName("덕담 댓글 목록")
    fun `덕담 댓글 목록`() {
        val useCase =
            GetDailyMessageCommentsUseCaseImpl(dailyMessageRepository, dailyMessageCommentRepository, mock(), mock())

        assertThrows<IllegalStateException> {
            useCase.execute(GetDailyMessageCommentsQuery(MESSAGE_ID, null, PageRequest.of(0, 20), ViewerScope.ADMIN))
        }

        verifyNoInteractions(dailyMessageRepository, dailyMessageCommentRepository)
    }

    private companion object {
        const val MESSAGE_ID = 5L
        const val MEMBER_PK = 7L
    }
}
