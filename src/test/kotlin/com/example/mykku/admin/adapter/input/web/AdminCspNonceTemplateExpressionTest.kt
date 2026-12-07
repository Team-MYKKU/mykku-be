package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext
import org.springframework.context.expression.BeanFactoryResolver
import org.springframework.expression.spel.SpelEvaluationException
import org.springframework.expression.spel.SpelMessage
import org.springframework.expression.spel.standard.SpelExpressionParser
import org.springframework.expression.spel.support.StandardEvaluationContext
import org.thymeleaf.context.Context
import org.thymeleaf.exceptions.TemplateProcessingException
import org.thymeleaf.spring6.SpringTemplateEngine
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext
import org.thymeleaf.templatemode.TemplateMode
import org.thymeleaf.templateresolver.StringTemplateResolver

@DisplayName("어드민 템플릿이 쓰는 CSP nonce 식")
class AdminCspNonceTemplateExpressionTest : BaseControllerTest() {

    @Autowired
    private lateinit var applicationContext: ApplicationContext

    @Test
    @DisplayName("템플릿의 @adminCspNonce.next() 식은 서버 컨텍스트에서 요청마다 새 nonce를 낸다 (SEC-16)")
    fun `템플릿 식 @adminCspNonce next`() {
        val expression = SpelExpressionParser().parseExpression(TEMPLATE_EXPRESSION)
        val context = StandardEvaluationContext().apply { beanResolver = BeanFactoryResolver(applicationContext) }

        val first = expression.getValue(context, String::class.java)
        val second = expression.getValue(context, String::class.java)

        assertThat(first).matches("[A-Za-z0-9_-]{22}")
        assertThat(second).matches("[A-Za-z0-9_-]{22}").isNotEqualTo(first)
    }

    @Test
    @DisplayName("Spring Thymeleaf 평가 경로(ThymeleafEvaluationContext)로 그리면 CSP meta와 모든 script nonce가 같다 (SEC-16)")
    fun `Thymeleaf 평가 경로 - meta와 script의 nonce가 같다`() {
        val html = render(springContext())

        val metaNonces = META_NONCE.findAll(html).map { it.groupValues[1] }.toList()
        val scriptNonces = SCRIPT_NONCE.findAll(html).map { it.groupValues[1] }.toList()

        assertThat(metaNonces).hasSize(1)
        assertThat(metaNonces.single()).matches("[A-Za-z0-9_-]{22}")
        assertThat(scriptNonces).hasSize(2).containsOnly(metaNonces.single())
    }

    @Test
    @DisplayName("ThymeleafEvaluationContext 없이 템플릿 엔진으로 직접 그리면 빈을 풀지 못해 렌더링이 실패한다 (SEC-16)")
    fun `직접 렌더 - 빈 리졸버가 없어 실패`() {
        assertThatThrownBy { render(Context()) }
            .isInstanceOf(TemplateProcessingException::class.java)
            .rootCause()
            .isInstanceOfSatisfying(SpelEvaluationException::class.java) {
                assertThat(it.messageCode).isEqualTo(SpelMessage.NO_BEAN_RESOLVER_REGISTERED)
            }
    }

    private fun springContext(): Context = Context().apply {
        setVariable(EVALUATION_CONTEXT, ThymeleafEvaluationContext(applicationContext, null))
    }

    private fun render(context: Context): String {
        val engine = SpringTemplateEngine()
        engine.setTemplateResolver(StringTemplateResolver().apply { templateMode = TemplateMode.HTML })
        return engine.process(NONCE_TEMPLATE, context)
    }

    companion object {
        private const val TEMPLATE_EXPRESSION = "@adminCspNonce.next()"
        private const val EVALUATION_CONTEXT =
            ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME
        private const val NONCE_TEMPLATE = "<html th:with=\"cspNonce=\${@adminCspNonce.next()}\"><head>" +
            "<meta http-equiv=\"Content-Security-Policy\" th:if=\"\${cspNonce != null}\"" +
            " th:content=\"|script-src 'nonce-\${cspNonce}' https://cdn.jsdelivr.net/x.js|\">" +
            "<script th:nonce=\"\${cspNonce}\"></script></head>" +
            "<body><script th:nonce=\"\${cspNonce}\"></script></body></html>"
        private val META_NONCE = Regex("content=\"script-src &#39;nonce-([A-Za-z0-9_-]{22})&#39; ")
        private val SCRIPT_NONCE = Regex("<script nonce=\"([A-Za-z0-9_-]{22})\">")
    }
}
