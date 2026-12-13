package com.example.mykku.common.exception

import com.example.mykku.BaseControllerTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext
import org.springframework.core.Ordered
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.ControllerAdviceBean
import java.lang.reflect.Method

/**
 * 예외 핸들러의 등록 구조를 고정한다. 응답 본문은 계약 골든(wire/error-codes 등)이 따로 고정한다.
 *
 * 어드바이스마다 적용 순서, basePackages, 처리 예외 타입, 응답 본문 타입을 본다. 컨트롤러 안의 지역 핸들러도 함께 본다.
 * 순서나 처리 예외 타입이 바뀌면 같은 예외가 다른 핸들러로 가서 code가 조용히 바뀐다(예: AU102 → C101).
 */
@DisplayName("예외 핸들러 등록 구조 - 순서·적용 범위·처리 예외 타입은 그대로")
class ExceptionHandlerStructureTest : BaseControllerTest() {

    @Autowired
    private lateinit var context: ApplicationContext

    @Test
    fun `전역 어드바이스의 순서와 적용 범위와 처리 예외 타입은 그대로다`() {
        val lines = ControllerAdviceBean.findAnnotatedBeans(context)
            .filter { it.beanType!!.name.startsWith(PROJECT_PACKAGE) }
            .flatMap { advice ->
                val type = advice.beanType!!
                describe(type, "${orderName(advice.order)}${basePackages(type)}")
            }
            .sorted()

        assertThat(lines.joinToString("\n")).isEqualTo(EXPECTED_ADVICE.trimIndent())
    }

    @Test
    fun `컨트롤러 안의 지역 예외 핸들러는 그대로다`() {
        val lines = context.getBeanNamesForAnnotation(Controller::class.java)
            .map { context.getType(it)!! }
            .filter { it.name.startsWith(PROJECT_PACKAGE) }
            .flatMap { describe(it, "local") }
            .sorted()

        assertThat(lines.joinToString("\n")).isEqualTo(EXPECTED_LOCAL.trimIndent())
    }

    private fun describe(type: Class<*>, scope: String): List<String> =
        handlerMethods(userClass(type)).map { method ->
            val declared = method.getAnnotation(ExceptionHandler::class.java).value.map { it.java }
            val handled = declared
                .ifEmpty { method.parameterTypes.filter { Throwable::class.java.isAssignableFrom(it) } }
                .map { it.simpleName }
                .sorted()
            val body = method.genericReturnType.typeName.replace(Regex("""[\w.]+\."""), "")
                .removePrefix("ResponseEntity<").removeSuffix(">")
            "${userClass(type).simpleName} $scope (${handled.joinToString(",")}) $body"
        }

    private fun handlerMethods(type: Class<*>): List<Method> =
        type.declaredMethods.filter { it.isAnnotationPresent(ExceptionHandler::class.java) && !it.isSynthetic }

    private fun basePackages(type: Class<*>): String {
        val advice = AnnotatedElementUtils.findMergedAnnotation(userClass(type), RestControllerAdvice::class.java)
        val packages = advice?.basePackages.orEmpty()
        return if (packages.isEmpty()) "" else " basePackages=${packages.joinToString(",")}"
    }

    private fun orderName(order: Int): String = when (order) {
        Ordered.HIGHEST_PRECEDENCE -> "HIGHEST"
        Ordered.LOWEST_PRECEDENCE -> "LOWEST"
        else -> order.toString()
    }

    private fun userClass(type: Class<*>): Class<*> =
        if (type.name.contains("$$")) type.superclass else type

    private companion object {
        const val PROJECT_PACKAGE = "com.example.mykku."

        const val EXPECTED_ADVICE = """
            AdminExceptionHandler HIGHEST basePackages=com.example.mykku.admin (AdminException) ErrorResponse
            AdminExceptionHandler HIGHEST basePackages=com.example.mykku.admin (FeedsNotInBoardException) FeedsNotInBoardResponse
            AdminExceptionHandler HIGHEST basePackages=com.example.mykku.admin (OfficialAccountException) ErrorResponse
            AdminExceptionHandler HIGHEST basePackages=com.example.mykku.admin (PinnedFeedChangedException) ErrorResponse
            AuthExceptionHandler HIGHEST (AuthException) ErrorResponse
            BaseExceptionHandler LOWEST (BaseException) ErrorResponse
            BaseExceptionHandler LOWEST (DataIntegrityViolationException) ErrorResponse
            BaseExceptionHandler LOWEST (Exception) ErrorResponse
            BaseExceptionHandler LOWEST (HttpMediaTypeNotAcceptableException) ErrorResponse
            BaseExceptionHandler LOWEST (HttpMediaTypeNotSupportedException) ErrorResponse
            BaseExceptionHandler LOWEST (HttpMessageNotReadableException) ErrorResponse
            BaseExceptionHandler LOWEST (HttpRequestMethodNotSupportedException) ErrorResponse
            BaseExceptionHandler LOWEST (MaxUploadSizeExceededException) ErrorResponse
            BaseExceptionHandler LOWEST (MethodArgumentNotValidException) ErrorResponse
            BaseExceptionHandler LOWEST (MethodArgumentTypeMismatchException) ErrorResponse
            BaseExceptionHandler LOWEST (MissingServletRequestParameterException,MissingServletRequestPartException) ErrorResponse
            BaseExceptionHandler LOWEST (MultipartException) ErrorResponse
            BaseExceptionHandler LOWEST (NoHandlerFoundException,NoResourceFoundException) ErrorResponse
            BaseExceptionHandler LOWEST (OptimisticLockingFailureException) ErrorResponse
            BaseExceptionHandler LOWEST (PessimisticLockingFailureException,QueryTimeoutException) ErrorResponse
            BaseExceptionHandler LOWEST (RedisException) ErrorResponse
            BlockExceptionHandler HIGHEST (BlockException) ErrorResponse
            BoardExceptionHandler HIGHEST (BoardException) ErrorResponse
            BoardExceptionHandler HIGHEST (BoardOrderMismatchException) ErrorResponse
            ContestExceptionHandler HIGHEST (ContestException) ErrorResponse
            DailyMessageExceptionHandler HIGHEST (DailyMessageException) ErrorResponse
            EmailAuthExceptionHandler HIGHEST (EmailAuthException) ErrorResponse
            EventExceptionHandler HIGHEST (EventException) ErrorResponse
            FanNoteExceptionHandler HIGHEST (FanNoteException) ErrorResponse
            FeedExceptionHandler HIGHEST (FeedException) ErrorResponse
            ImageExceptionHandler HIGHEST (ImageException) ErrorResponse
            LikeExceptionHandler HIGHEST (LikeException) ErrorResponse
            MemberExceptionHandler HIGHEST (MemberException) ErrorResponse
            NotificationExceptionHandler HIGHEST (NotificationException) ErrorResponse
            PreferenceExceptionHandler HIGHEST (PreferenceException) ErrorResponse
            ReportExceptionHandler HIGHEST (ReportException) ErrorResponse
            RoleExceptionHandler HIGHEST (RoleException) ErrorResponse
        """

        const val EXPECTED_LOCAL = """
            AdminEventApiController local (InvalidWinnerMemberIdsException) InvalidWinnerMemberIdsResponse
        """
    }
}
