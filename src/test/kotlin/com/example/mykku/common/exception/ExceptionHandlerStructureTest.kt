package com.example.mykku.common.exception

import com.example.mykku.BaseControllerTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext
import org.springframework.core.MethodIntrospector
import org.springframework.core.Ordered
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.stereotype.Controller
import org.springframework.util.ReflectionUtils
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.method.ControllerAdviceBean
import java.lang.reflect.Method

/**
 * 예외 핸들러의 등록 구조를 고정한다. 응답 본문은 계약 골든(wire/error-codes 등)이 따로 고정한다.
 *
 * 어드바이스마다 적용 순서, 적용 범위 선택자와 실제 적용 대상, 처리 예외 타입, 응답 본문 타입을 본다.
 * 패키지는 com.example.mykku. 를 뺀 이름으로 적는다. 컨트롤러 안의 지역 핸들러도 함께 본다.
 * 순서나 처리 예외 타입이 바뀌면 같은 예외가 다른 핸들러로 가서 code가 조용히 바뀐다(예: AU102 → C101).
 */
@DisplayName("예외 핸들러 등록 구조 - 순서·적용 범위·처리 예외 타입은 그대로")
class ExceptionHandlerStructureTest : BaseControllerTest() {

    @Autowired
    private lateinit var context: ApplicationContext

    @Test
    fun `전역 어드바이스의 순서와 적용 범위와 처리 예외 타입은 그대로다`() {
        val controllers = projectControllers()
        val lines = ControllerAdviceBean.findAnnotatedBeans(context)
            .filter { it.beanType!!.name.startsWith(PROJECT_PACKAGE) }
            .flatMap { advice ->
                val type = advice.beanType!!
                val applies = appliesTo(controllers.filter { advice.isApplicableToBeanType(it) }, controllers)
                describe(type, "${orderName(advice.order)}${selectors(type)} applies=$applies")
            }
            .sorted()

        assertThat(lines.joinToString("\n")).isEqualTo(EXPECTED_ADVICE.trimIndent())
    }

    @Test
    fun `컨트롤러 안의 지역 예외 핸들러는 없다`() {
        val lines = projectControllers()
            .flatMap { describe(it, "local") }
            .sorted()

        assertThat(lines.joinToString("\n")).isEqualTo(EXPECTED_LOCAL.trimIndent())
    }

    private fun describe(type: Class<*>, scope: String): List<String> =
        handlerMethods(userClass(type)).map { method ->
            // exception 별칭까지 풀린 값. 비어 있으면 Spring처럼 메서드 인자의 예외 타입을 쓴다
            val mapping = AnnotatedElementUtils.findMergedAnnotation(method, ExceptionHandler::class.java)!!
            val declared = mapping.exception.map { it.java }
            val handled = declared
                .ifEmpty { method.parameterTypes.filter { Throwable::class.java.isAssignableFrom(it) } }
                .map { it.simpleName }
                .sorted()
            val body = method.genericReturnType.typeName.replace(Regex("""[\w.]+\."""), "")
                .removePrefix("ResponseEntity<").removeSuffix(">")
            val produces = if (mapping.produces.isEmpty()) "" else " produces=${mapping.produces.joinToString(",")}"
            "${userClass(type).simpleName} $scope (${handled.joinToString(",")})$produces $body"
        }

    // 실제로 적용되는 컨트롤러: 전부(all), 한 패키지 아래 전부(<패키지>.*), 그 밖이면 클래스 이름 목록
    private fun appliesTo(applicable: List<Class<*>>, controllers: List<Class<*>>): String {
        if (applicable.size == controllers.size) return "all"
        val common = applicable.map { it.packageName.split(".") }
            .reduce { acc, segments -> acc.zip(segments).takeWhile { (a, b) -> a == b }.map { it.first } }
            .joinToString(".")
        val underCommon = controllers.filter { it.packageName == common || it.packageName.startsWith("$common.") }
        return if (applicable.isNotEmpty() && underCommon.toSet() == applicable.toSet()) {
            "${common.removePrefix(PROJECT_PACKAGE)}.*"
        } else {
            applicable.map { it.simpleName }.sorted().joinToString(",")
        }
    }

    private fun projectControllers(): List<Class<*>> =
        context.getBeanNamesForAnnotation(Controller::class.java)
            .map { userClass(context.getType(it)!!) }
            .filter { it.name.startsWith(PROJECT_PACKAGE) }

    // ExceptionHandlerMethodResolver와 같은 방식: 상속받은 메서드와 합쳐진 어노테이션까지 본다
    private fun handlerMethods(type: Class<*>): List<Method> =
        MethodIntrospector.selectMethods(type, ReflectionUtils.MethodFilter {
            AnnotatedElementUtils.hasAnnotation(it, ExceptionHandler::class.java)
        }).sortedBy { it.toGenericString() }

    // 적용 범위를 정하는 선택자 네 가지. 비어 있으면 모든 컨트롤러에 적용된다
    private fun selectors(type: Class<*>): String {
        val advice = AnnotatedElementUtils.findMergedAnnotation(userClass(type), ControllerAdvice::class.java)!!
        return listOf(
            "basePackages" to advice.basePackages.map { it.removePrefix(PROJECT_PACKAGE) },
            "basePackageClasses" to advice.basePackageClasses.map { it.java.simpleName },
            "assignableTypes" to advice.assignableTypes.map { it.java.simpleName },
            "annotations" to advice.annotations.map { it.java.simpleName },
        ).filter { it.second.isNotEmpty() }
            .joinToString("") { (name, values) -> " $name=${values.joinToString(",")}" }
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
            AdminExceptionHandler HIGHEST basePackages=admin applies=admin.controller.* (AdminException) ErrorResponse
            AdminExceptionHandler HIGHEST basePackages=admin applies=admin.controller.* (FeedsNotInBoardException) FeedsNotInBoardResponse
            AdminExceptionHandler HIGHEST basePackages=admin applies=admin.controller.* (OfficialAccountException) ErrorResponse
            AdminExceptionHandler HIGHEST basePackages=admin applies=admin.controller.* (PinnedFeedChangedException) ErrorResponse
            AuthExceptionHandler HIGHEST applies=all (AuthException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (BaseException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (DataIntegrityViolationException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (Exception) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (HttpMediaTypeNotAcceptableException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (HttpMediaTypeNotSupportedException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (HttpMessageNotReadableException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (HttpRequestMethodNotSupportedException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (MaxUploadSizeExceededException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (MethodArgumentNotValidException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (MethodArgumentTypeMismatchException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (MissingServletRequestParameterException,MissingServletRequestPartException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (MultipartException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (NoHandlerFoundException,NoResourceFoundException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (OptimisticLockingFailureException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (PessimisticLockingFailureException,QueryTimeoutException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (RedisException) ErrorResponse
            BaseExceptionHandler LOWEST applies=all (TextTooLongException) ErrorResponse
            BlockExceptionHandler HIGHEST applies=all (BlockException) ErrorResponse
            BoardExceptionHandler HIGHEST applies=all (BoardException) ErrorResponse
            BoardExceptionHandler HIGHEST applies=all (BoardOrderMismatchException) ErrorResponse
            ContestExceptionHandler HIGHEST applies=all (ContestException) ErrorResponse
            DailyMessageExceptionHandler HIGHEST applies=all (DailyMessageException) ErrorResponse
            EmailAuthExceptionHandler HIGHEST applies=all (EmailAuthException) ErrorResponse
            EventExceptionHandler HIGHEST applies=all (EventException) ErrorResponse
            EventExceptionHandler HIGHEST applies=all (InvalidWinnerMemberIdsException) InvalidWinnerMemberIdsResponse
            FanNoteExceptionHandler HIGHEST applies=all (FanNoteException) ErrorResponse
            FeedExceptionHandler HIGHEST applies=all (FeedException) ErrorResponse
            ImageExceptionHandler HIGHEST applies=all (ImageException) ErrorResponse
            LikeExceptionHandler HIGHEST applies=all (LikeException) ErrorResponse
            MemberExceptionHandler HIGHEST applies=all (MemberException) ErrorResponse
            NoticeExceptionHandler HIGHEST applies=all (NoticeException) ErrorResponse
            NotificationExceptionHandler HIGHEST applies=all (NotificationException) ErrorResponse
            PreferenceExceptionHandler HIGHEST applies=all (PreferenceException) ErrorResponse
            ReportExceptionHandler HIGHEST applies=all (ReportException) ErrorResponse
            RoleExceptionHandler HIGHEST applies=all (RoleException) ErrorResponse
        """

        const val EXPECTED_LOCAL = ""
    }
}
