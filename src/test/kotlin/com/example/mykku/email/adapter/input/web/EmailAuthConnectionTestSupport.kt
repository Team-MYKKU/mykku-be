package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.TemporaryPasswordIssuer
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.tool.EmailSender
import com.example.mykku.email.tool.RedisVerificationCodeManager
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.CallGate
import com.example.mykku.util.UnavailableRedis
import com.zaxxer.hikari.HikariDataSource
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.redisson.api.RBucket
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.test.util.AopTestUtils
import org.springframework.test.util.ReflectionTestUtils
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.nio.charset.StandardCharsets.UTF_8
import java.sql.Connection
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import javax.sql.DataSource

abstract class EmailAuthConnectionTestSupport : BaseControllerTest() {

    @Autowired
    protected lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    protected lateinit var redisVerificationCodeManager: RedisVerificationCodeManager

    @Autowired
    protected lateinit var passwordEncoder: PasswordEncoder

    @Autowired
    private lateinit var redissonClient: RedissonClient

    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var temporaryPasswordIssuer: TemporaryPasswordIssuer

    @Autowired
    private lateinit var limitRedisClient: LimitRedisClient

    protected fun storedCode(email: String, purpose: VerificationPurpose): String? =
        redisVerificationCodeManager.getVerificationCode(email, purpose.name)

    protected fun seedCode(email: String, purpose: VerificationPurpose, code: String) {
        redissonClient.getBucket<String>(RedisVerificationCodeManager.keyOf(email, purpose.name)).set(code, CODE_TTL)
    }

    protected fun storedPassword(member: MemberJpaEntity): String? =
        memberJpaRepository.findById(member.id).orElseThrow().password

    protected fun limitKeys(): List<String> = redissonClient.keys.getKeysByPattern(LIMIT_KEYS).toList()

    protected fun activeConnections(): Int = hikari().hikariPoolMXBean.activeConnections

    protected fun assertBody(response: Response, status: Int, body: String) {
        assertThat(response.statusCode).isEqualTo(status)
        assertThat(response.asByteArray()).isEqualTo(body.toByteArray(UTF_8))
    }

    protected fun <T> whileConnectionsExhausted(call: () -> T): T = holdingConnections(hikari().maximumPoolSize, call)

    protected fun <T> whileRemainingConnectionsExhausted(call: () -> T): T =
        holdingConnections(hikari().maximumPoolSize - activeConnections(), call)

    protected fun <T> withCodeStoreReadsHeld(gate: CallGate, block: () -> T): T {
        val original = ReflectionTestUtils.getField(redisVerificationCodeManager, CODE_STORE_FIELD) as RedissonClient
        ReflectionTestUtils.setField(redisVerificationCodeManager, CODE_STORE_FIELD, heldReads(original, gate))
        try {
            return block()
        } finally {
            gate.release()
            ReflectionTestUtils.setField(redisVerificationCodeManager, CODE_STORE_FIELD, original)
        }
    }

    protected fun <T> withLimitRedisCallHeld(method: String, occurrence: Int, gate: CallGate, block: () -> T): T {
        val original = ReflectionTestUtils.getField(limitRedisClient, LIMIT_CLIENT_FIELD) as RedissonClient
        ReflectionTestUtils.setField(limitRedisClient, LIMIT_CLIENT_FIELD, heldCall(original, method, occurrence, gate))
        try {
            return block()
        } finally {
            gate.release()
            ReflectionTestUtils.setField(limitRedisClient, LIMIT_CLIENT_FIELD, original)
        }
    }

    protected fun <T> withCodeStoreUnavailable(block: () -> T): T {
        val unavailable = UnavailableRedis.client(UnavailableRedis.closedPortAddress(), UNAVAILABLE_REDIS_TIMEOUT)
        val original = ReflectionTestUtils.getField(redisVerificationCodeManager, CODE_STORE_FIELD)
        ReflectionTestUtils.setField(redisVerificationCodeManager, CODE_STORE_FIELD, unavailable)
        try {
            return block()
        } finally {
            ReflectionTestUtils.setField(redisVerificationCodeManager, CODE_STORE_FIELD, original)
            UnavailableRedis.shutdown(unavailable)
        }
    }

    protected fun <T> withTemporaryPasswordMailHeld(gate: CallGate, block: () -> T): T {
        val issuer = AopTestUtils.getTargetObject<TemporaryPasswordIssuer>(temporaryPasswordIssuer)
        val original = ReflectionTestUtils.getField(issuer, EMAIL_SENDER_FIELD) as EmailSender
        ReflectionTestUtils.setField(issuer, EMAIL_SENDER_FIELD, HeldTemporaryPasswordSender(original, gate))
        try {
            return block()
        } finally {
            gate.release()
            ReflectionTestUtils.setField(issuer, EMAIL_SENDER_FIELD, original)
        }
    }

    private fun <T> holdingConnections(count: Int, call: () -> T): T {
        val hikari = hikari()
        val held = mutableListOf<Connection>()
        val originalTimeout = hikari.connectionTimeout
        try {
            repeat(count) { held.add(hikari.connection) }
            setConnectionTimeout(hikari, SHORT_CONNECTION_TIMEOUT_MILLIS)
            return call()
        } finally {
            setConnectionTimeout(hikari, originalTimeout)
            held.forEach { it.close() }
        }
    }

    private fun hikari(): HikariDataSource = dataSource.unwrap(HikariDataSource::class.java)

    private fun setConnectionTimeout(hikari: HikariDataSource, millis: Long) {
        hikari.hikariConfigMXBean.connectionTimeout = millis
        ReflectionTestUtils.setField(hikari.hikariPoolMXBean, CONNECTION_TIMEOUT_FIELD, millis)
    }

    private fun heldReads(delegate: RedissonClient, gate: CallGate): RedissonClient =
        proxy(RedissonClient::class.java) { method, args ->
            val result = invoke(delegate, method, args)
            if (method.name == GET_BUCKET && result is RBucket<*>) heldBucket(result, gate) else result
        }

    private fun heldCall(delegate: RedissonClient, name: String, occurrence: Int, gate: CallGate): RedissonClient {
        val calls = AtomicInteger()
        return proxy(RedissonClient::class.java) { method, args ->
            if (method.name == name && calls.incrementAndGet() == occurrence) gate.holdFirstCall()
            invoke(delegate, method, args)
        }
    }

    private fun heldBucket(delegate: RBucket<*>, gate: CallGate): RBucket<*> =
        proxy(RBucket::class.java) { method, args ->
            if (method.name == GET && args.isNullOrEmpty()) gate.holdFirstCall()
            invoke(delegate, method, args)
        }

    private fun <T> proxy(type: Class<T>, call: (Method, Array<out Any?>?) -> Any?): T =
        type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args -> call(method, args) })

    private fun invoke(target: Any, method: Method, args: Array<out Any?>?): Any? = try {
        method.invoke(target, *(args ?: emptyArray()))
    } catch (exception: InvocationTargetException) {
        throw exception.targetException
    }

    private class HeldTemporaryPasswordSender(
        private val delegate: EmailSender,
        private val gate: CallGate
    ) : EmailSender by delegate {
        override fun sendTemporaryPassword(to: String, temporaryPassword: String) {
            gate.holdFirstCall()
            delegate.sendTemporaryPassword(to, temporaryPassword)
        }
    }

    protected companion object {
        const val OLD_PASSWORD = "oldPassword123!"
        const val SENT_CODE_BODY = """{"message":"인증 코드가 발송되었습니다","data":{}}"""
        const val VERIFIED_BODY = """{"message":"인증이 완료되었습니다","data":{}}"""
        const val TEMPORARY_BODY = """{"message":"임시 비밀번호가 발송되었습니다","data":{}}"""
        const val RESET_BODY = """{"message":"비밀번호가 재설정되었습니다","data":{}}"""
        const val GET_SCRIPT = "getScript"
        const val GET_KEYS = "getKeys"
        private const val LIMIT_KEYS = "email-auth:limit:*"
        private const val CONNECTION_TIMEOUT_FIELD = "connectionTimeout"
        private const val CODE_STORE_FIELD = "redissonClient"
        private const val LIMIT_CLIENT_FIELD = "redisson"
        private const val EMAIL_SENDER_FIELD = "emailSender"
        private const val GET_BUCKET = "getBucket"
        private const val GET = "get"
        private const val SHORT_CONNECTION_TIMEOUT_MILLIS = 250L
        private val UNAVAILABLE_REDIS_TIMEOUT: Duration = Duration.ofMillis(300)
        private val CODE_TTL: Duration = Duration.ofMinutes(3)
    }
}
