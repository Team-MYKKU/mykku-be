package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext
import org.springframework.context.expression.BeanFactoryResolver
import org.springframework.expression.spel.standard.SpelExpressionParser
import org.springframework.expression.spel.support.StandardEvaluationContext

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

    companion object {
        private const val TEMPLATE_EXPRESSION = "@adminCspNonce.next()"
    }
}
