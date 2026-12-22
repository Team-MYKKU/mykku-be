package com.example.mykku.dailymessage.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.exception.BaseExceptionHandler
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.ErrorResponse
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import com.example.mykku.dailymessage.domain.entity.DailyMessage
import com.example.mykku.dailymessage.domain.entity.DailyMessageComment
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowable
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.ResponseEntity
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("덕담·덕담 댓글 어댑터 save의 도달 불가 분기 현재 동작 (P34-② MAINT-26 기준)")
class DailyMessageSaveFallbackCurrentBehaviorTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dailyMessageRepository: DailyMessageRepository

    @Autowired
    private lateinit var dailyMessageCommentRepository: DailyMessageCommentRepository

    @Test
    @DisplayName("행이 없는 id로 덕담 댓글을 save하면 전역 핸들러에서 500 C402가 되는 예외이고 행이 생기지 않는다")
    fun `행 없는 덕담 댓글 수정`() {
        val dailyMessage = saveDailyMessage()
        val member = createAndSaveMember(memberId = "fallback", email = "fb@example.com", socialId = "fb")

        val thrown = catchThrowable {
            dailyMessageCommentRepository.save(missingComment(dailyMessage.id, member.id))
            flushAndClear()
        }

        assertMapsToInternalServerError(thrown)
        assertThat(dailyMessageCommentRepository.findById(DailyMessageCommentId.of(MISSING_ID))).isNull()
    }

    @Test
    @DisplayName("행이 없는 id로 덕담을 save하면 전역 핸들러에서 500 C402가 되는 예외이고 행이 생기지 않는다")
    fun `행 없는 덕담 수정`() {
        val thrown = catchThrowable {
            dailyMessageRepository.save(missingDailyMessage())
            flushAndClear()
        }

        assertMapsToInternalServerError(thrown)
        assertThat(dailyMessageRepository.findById(DailyMessageId.of(MISSING_ID))).isNull()
    }

    private fun assertMapsToInternalServerError(thrown: Throwable?) {
        assertThat(thrown).isInstanceOf(Exception::class.java)
        val exception = thrown as Exception
        val handler = BaseExceptionHandler()
        val method = ExceptionHandlerMethodResolver(BaseExceptionHandler::class.java).resolveMethod(exception)!!
        val response = method.invoke(handler, exception) as ResponseEntity<*>

        assertThat(response.statusCode.value()).isEqualTo(CommonErrorCode.INTERNAL_SERVER_ERROR.status.value())
        assertThat((response.body as ErrorResponse).code).isEqualTo(CommonErrorCode.INTERNAL_SERVER_ERROR.code)
    }

    private fun saveDailyMessage(): DailyMessage =
        dailyMessageRepository.save(
            DailyMessage.create("기준 덕담", "본문", LocalDate.of(2026, 2, 1), visibility = ContentVisibility.PUBLIC)
        )

    private fun missingComment(dailyMessageId: DailyMessageId, memberId: Long): DailyMessageComment =
        DailyMessageComment.reconstitute(
            id = DailyMessageCommentId.of(MISSING_ID),
            dailyMessageId = dailyMessageId,
            memberPk = memberId,
            content = "없는 댓글",
            likeCount = 0,
            parentCommentId = null,
            createdAt = STAMP,
            updatedAt = STAMP
        )

    private fun missingDailyMessage(): DailyMessage =
        DailyMessage.reconstitute(
            id = DailyMessageId.of(MISSING_ID),
            title = "없는 덕담",
            content = "본문",
            date = LocalDate.of(2026, 2, 2),
            createdAt = STAMP,
            updatedAt = STAMP,
            visibility = ContentVisibility.PUBLIC
        )

    private companion object {
        const val MISSING_ID = 987_654L
        val STAMP: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
    }
}
