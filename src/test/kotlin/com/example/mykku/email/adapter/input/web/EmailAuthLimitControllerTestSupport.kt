package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.TemporaryPasswordIssuer
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.exception.EmailAuthErrorCode
import com.example.mykku.email.limit.EmailAuthLimitProperties
import com.example.mykku.email.tool.RedisVerificationCodeManager
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.util.UnavailableRedis
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.redisson.api.RedissonClient
import org.redisson.client.RedisConnectionException
import org.redisson.client.codec.StringCodec
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.test.util.AopTestUtils
import org.springframework.test.util.ReflectionTestUtils
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

abstract class EmailAuthLimitControllerTestSupport : BaseControllerTest() {

    @Autowired
    protected lateinit var limitProperties: EmailAuthLimitProperties

    @Autowired
    protected lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    protected lateinit var redissonClient: RedissonClient

    @Autowired
    protected lateinit var redisVerificationCodeManager: RedisVerificationCodeManager

    @Autowired
    protected lateinit var passwordEncoder: PasswordEncoder

    @Autowired
    private lateinit var limitRedisClient: LimitRedisClient

    @Autowired
    private lateinit var temporaryPasswordIssuer: TemporaryPasswordIssuer

    private val responses = CopyOnWriteArrayList<Response>()

    protected abstract val enforced: Boolean

    @BeforeEach
    fun applyLimitMode() {
        limitProperties.enforce = enforced
    }

    @AfterEach
    fun restoreLimitModeAfterCheckingCodes() {
        try {
            assertThat(responses.map { it.statusCode }).doesNotContain(TOO_MANY_REQUESTS)
            assertThat(responses.mapNotNull { it.path<String?>("code") }).isSubsetOf(EXISTING_CODES)
            assertThat(limitKeys()).allSatisfy { assertThat(ttlMillis(it)).`as`("TTL 없는 한도 키").isPositive() }
        } finally {
            limitProperties.enforce = false
        }
    }

    protected fun record(response: Response): Response = response.also { responses.add(it) }

    protected fun storedCode(email: String, purpose: VerificationPurpose): String? =
        redisVerificationCodeManager.getVerificationCode(email, purpose.name)

    protected fun limitKeys(): List<String> = redissonClient.keys.getKeysByPattern(LIMIT_KEYS).toList()

    protected fun counterValue(key: String): String? = redissonClient.getBucket<String>(key, StringCodec.INSTANCE).get()

    protected fun ttlMillis(key: String): Long = redissonClient.keys.remainTimeToLive(key)

    protected fun assertBody(response: Response, status: Int, body: String) {
        assertThat(response.statusCode).isEqualTo(status)
        assertThat(response.asByteArray()).isEqualTo(body.toByteArray(UTF_8))
    }

    protected fun errorBody(errorCode: EmailAuthErrorCode): String =
        """{"code":"${errorCode.code}","message":"${errorCode.message}"}"""

    protected fun <T> withLimitRedis(replacement: RedissonClient, block: () -> T): T {
        val original = ReflectionTestUtils.getField(limitRedisClient, REDISSON_FIELD)
        ReflectionTestUtils.setField(limitRedisClient, REDISSON_FIELD, replacement)
        try {
            return block()
        } finally {
            ReflectionTestUtils.setField(limitRedisClient, REDISSON_FIELD, original)
            UnavailableRedis.shutdown(replacement)
        }
    }

    protected fun <T> withLimitRedisCallFailing(method: String, block: () -> T): T {
        val original = ReflectionTestUtils.getField(limitRedisClient, REDISSON_FIELD) as RedissonClient
        ReflectionTestUtils.setField(limitRedisClient, REDISSON_FIELD, failingOn(original, method))
        try {
            return block()
        } finally {
            ReflectionTestUtils.setField(limitRedisClient, REDISSON_FIELD, original)
        }
    }

    protected fun <T> withCodeStoreRedis(replacement: RedissonClient, block: () -> T): T {
        val original = ReflectionTestUtils.getField(redisVerificationCodeManager, CODE_STORE_FIELD)
        ReflectionTestUtils.setField(redisVerificationCodeManager, CODE_STORE_FIELD, replacement)
        try {
            return block()
        } finally {
            ReflectionTestUtils.setField(redisVerificationCodeManager, CODE_STORE_FIELD, original)
            UnavailableRedis.shutdown(replacement)
        }
    }

    protected fun reservationKey(member: MemberJpaEntity): String = "email-auth:limit:temporary-password:${member.id}"

    protected fun reservedEntries(member: MemberJpaEntity): Collection<String> =
        redissonClient.getScoredSortedSet<String>(reservationKey(member), StringCodec.INSTANCE).readAll()

    protected fun seedReservations(member: MemberJpaEntity, vararg ages: Duration) {
        val entries = redissonClient.getScoredSortedSet<String>(reservationKey(member), StringCodec.INSTANCE)
        val now = System.currentTimeMillis()
        ages.forEachIndexed { index, age -> entries.add((now - age.toMillis()).toDouble(), "seeded-$index") }
        entries.expire(Duration.ofHours(24))
    }

    protected fun storedPassword(member: MemberJpaEntity): String? =
        memberJpaRepository.findById(member.id).orElseThrow().password

    protected fun <T> withFailingMemberSave(block: () -> T): T =
        withIssuerMemberRepository({ FailingSaveMemberRepository(it) }, block)

    protected fun <T> withSlowMemberLookup(delay: Duration, block: () -> T): T =
        withIssuerMemberRepository({ SlowLookupMemberRepository(it, delay) }, block)

    protected fun slowerThanBudget(): Duration = limitProperties.redisBudget.plus(BEYOND_BUDGET)

    private fun <T> withIssuerMemberRepository(wrap: (MemberRepository) -> MemberRepository, block: () -> T): T {
        val issuer = AopTestUtils.getTargetObject<TemporaryPasswordIssuer>(temporaryPasswordIssuer)
        val original = ReflectionTestUtils.getField(issuer, MEMBER_REPOSITORY_FIELD) as MemberRepository
        ReflectionTestUtils.setField(issuer, MEMBER_REPOSITORY_FIELD, wrap(original))
        try {
            return block()
        } finally {
            ReflectionTestUtils.setField(issuer, MEMBER_REPOSITORY_FIELD, original)
        }
    }

    private fun failingOn(delegate: RedissonClient, method: String): RedissonClient = Proxy.newProxyInstance(
        RedissonClient::class.java.classLoader,
        arrayOf(RedissonClient::class.java),
        FailingCall(delegate, method)
    ) as RedissonClient

    private class FailingCall(private val delegate: RedissonClient, private val failing: String) : InvocationHandler {
        override fun invoke(proxy: Any, method: Method, args: Array<out Any?>?): Any? {
            if (method.name == failing) {
                throw RedisConnectionException("한도용 Redis 호출 실패 주입")
            }
            return try {
                method.invoke(delegate, *(args ?: emptyArray()))
            } catch (exception: InvocationTargetException) {
                throw exception.targetException
            }
        }
    }

    private class FailingSaveMemberRepository(delegate: MemberRepository) : MemberRepository by delegate {
        override fun updatePassword(id: MemberPk, encodedPassword: String): Boolean =
            throw DataAccessResourceFailureException("저장 실패 주입")
    }

    private class SlowLookupMemberRepository(
        private val delegate: MemberRepository,
        private val delay: Duration
    ) : MemberRepository by delegate {
        override fun findAllByEmailOrderByIdAsc(email: String): List<Member> {
            Thread.sleep(delay.toMillis())
            return delegate.findAllByEmailOrderByIdAsc(email)
        }
    }

    protected companion object {
        const val LIMIT_KEYS = "email-auth:limit:*"
        const val KEY_COMMANDS = "getKeys"
        const val SCRIPT_CALLS = "getScript"
        const val TOO_MANY_REQUESTS = 429
        const val OLD_PASSWORD = "oldPassword123!"
        const val NEW_PASSWORD = "newPassword123!"
        const val SENT_CODE_BODY = """{"message":"인증 코드가 발송되었습니다","data":{}}"""
        const val VERIFIED_BODY = """{"message":"인증이 완료되었습니다","data":{}}"""
        const val RESET_BODY = """{"message":"비밀번호가 재설정되었습니다","data":{}}"""
        const val TEMPORARY_BODY = """{"message":"임시 비밀번호가 발송되었습니다","data":{}}"""
        private const val REDISSON_FIELD = "redisson"
        private const val CODE_STORE_FIELD = "redissonClient"
        private const val MEMBER_REPOSITORY_FIELD = "memberRepository"
        private val BEYOND_BUDGET: Duration = Duration.ofMillis(300)
        private val EXISTING_CODES = listOf(
            EmailAuthErrorCode.VERIFICATION_CODE_EXPIRED,
            EmailAuthErrorCode.INVALID_VERIFICATION_CODE,
            EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD,
            EmailAuthErrorCode.EMAIL_ALREADY_EXISTS,
            EmailAuthErrorCode.EMAIL_SEND_FAILED,
            CommonErrorCode.INVALID_INPUT,
            CommonErrorCode.REDIS_CONNECTION_FAILURE,
            CommonErrorCode.INTERNAL_SERVER_ERROR
        ).map { it.code }
    }
}
