package com.example.mykku.email.tool

import com.example.mykku.BaseControllerTest
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.domain.VerificationPurpose
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.redisson.api.RBucket
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.thymeleaf.context.Context
import org.thymeleaf.spring6.SpringTemplateEngine
import org.thymeleaf.templatemode.TemplateMode
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver
import java.time.Duration
import kotlin.math.ceil

@DisplayName("인증 코드 유효시간 (BUG-46)")
class VerificationCodeExpiryTest : BaseControllerTest() {

    @Autowired
    private lateinit var redissonClient: RedissonClient

    private val email = uniqueEmail("expiry")

    @AfterEach
    fun deleteOwnCodes() {
        VerificationPurpose.entries.forEach { codeBucket(it).delete() }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(VerificationPurpose::class)
    fun `코드를 발송한 직후 Redis에 남은 유효시간은 175초 초과 180초 이하다`(purpose: VerificationPurpose) {
        sendCode(email, purpose).then().statusCode(200)

        assertThat(codeBucket(purpose).remainTimeToLive())
            .isGreaterThan(FRESH_TTL_FLOOR.toMillis())
            .isLessThanOrEqualTo(CODE_TTL.toMillis())
    }

    @Test
    fun `인증 메일이 안내하는 유효시간 분 수는 실제로 저장된 코드의 유효시간과 같다`() {
        sendCode(email, VerificationPurpose.SIGNUP).then().statusCode(200)
        val storedMinutes = ceil(codeBucket(VerificationPurpose.SIGNUP).remainTimeToLive() / MILLIS_PER_MINUTE).toInt()

        val mailMinutes = MAIL_EXPIRY.findAll(renderedMail()).map { it.groupValues[1].toInt() }.toList()

        assertThat(mailMinutes).containsExactly(storedMinutes)
    }

    private fun renderedMail(): String {
        val resolver = ClassLoaderTemplateResolver().apply {
            prefix = "templates/"
            suffix = ".html"
            templateMode = TemplateMode.HTML
            characterEncoding = "UTF-8"
        }
        val engine = SpringTemplateEngine().apply { setTemplateResolver(resolver) }
        val context = Context().apply { setVariable("title", "회원가입 인증"); setVariable("code", "482915") }
        return engine.process("email/verification-code", context)
    }

    private fun codeBucket(purpose: VerificationPurpose): RBucket<String> =
        redissonClient.getBucket("$VERIFICATION_KEY_PREFIX$email:${purpose.name}")

    private companion object {
        const val VERIFICATION_KEY_PREFIX = "email:verification:"
        val CODE_TTL: Duration = Duration.ofMinutes(3)
        val FRESH_TTL_FLOOR: Duration = Duration.ofSeconds(175)
        val MAIL_EXPIRY = Regex("(\\d+)분간")
        const val MILLIS_PER_MINUTE = 60_000.0
    }
}
