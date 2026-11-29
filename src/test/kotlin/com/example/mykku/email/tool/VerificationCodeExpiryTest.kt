package com.example.mykku.email.tool

import com.example.mykku.BaseControllerTest
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.uniqueEmail
import com.example.mykku.email.domain.VerificationPurpose
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.redisson.api.RBucket
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import java.time.Duration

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

    private fun codeBucket(purpose: VerificationPurpose): RBucket<String> =
        redissonClient.getBucket("$VERIFICATION_KEY_PREFIX$email:${purpose.name}")

    private companion object {
        const val VERIFICATION_KEY_PREFIX = "email:verification:"
        val CODE_TTL: Duration = Duration.ofMinutes(3)
        val FRESH_TTL_FLOOR: Duration = Duration.ofSeconds(175)
    }
}
