package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.tool.RedisVerificationCodeManager
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.CallGate
import com.zaxxer.hikari.HikariDataSource
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.redisson.api.RBucket
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.test.util.ReflectionTestUtils
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.nio.charset.StandardCharsets.UTF_8
import java.sql.Connection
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

    protected fun storedCode(email: String, purpose: VerificationPurpose): String? =
        redisVerificationCodeManager.getVerificationCode(email, purpose.name)

    protected fun storedPassword(member: MemberJpaEntity): String? =
        memberJpaRepository.findById(member.id).orElseThrow().password

    protected fun limitKeys(): List<String> = redissonClient.keys.getKeysByPattern(LIMIT_KEYS).toList()

    protected fun activeConnections(): Int = hikari().hikariPoolMXBean.activeConnections

    protected fun assertBody(response: Response, status: Int, body: String) {
        assertThat(response.statusCode).isEqualTo(status)
        assertThat(response.asByteArray()).isEqualTo(body.toByteArray(UTF_8))
    }

    protected fun <T> whileConnectionsExhausted(call: () -> T): T {
        val hikari = hikari()
        val held = mutableListOf<Connection>()
        val originalTimeout = hikari.connectionTimeout
        try {
            repeat(hikari.maximumPoolSize) { held.add(hikari.connection) }
            setConnectionTimeout(hikari, SHORT_CONNECTION_TIMEOUT_MILLIS)
            return call()
        } finally {
            setConnectionTimeout(hikari, originalTimeout)
            held.forEach { it.close() }
        }
    }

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

    protected companion object {
        const val OLD_PASSWORD = "oldPassword123!"
        const val SENT_CODE_BODY = """{"message":"인증 코드가 발송되었습니다","data":{}}"""
        const val VERIFIED_BODY = """{"message":"인증이 완료되었습니다","data":{}}"""
        const val TEMPORARY_BODY = """{"message":"임시 비밀번호가 발송되었습니다","data":{}}"""
        private const val LIMIT_KEYS = "email-auth:limit:*"
        private const val CONNECTION_TIMEOUT_FIELD = "connectionTimeout"
        private const val CODE_STORE_FIELD = "redissonClient"
        private const val GET_BUCKET = "getBucket"
        private const val GET = "get"
        private const val SHORT_CONNECTION_TIMEOUT_MILLIS = 250L
    }
}
