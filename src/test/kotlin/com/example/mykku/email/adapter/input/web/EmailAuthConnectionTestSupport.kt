package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.tool.RedisVerificationCodeManager
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.zaxxer.hikari.HikariDataSource
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.test.util.ReflectionTestUtils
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

    private fun hikari(): HikariDataSource = dataSource.unwrap(HikariDataSource::class.java)

    private fun setConnectionTimeout(hikari: HikariDataSource, millis: Long) {
        hikari.hikariConfigMXBean.connectionTimeout = millis
        ReflectionTestUtils.setField(hikari.hikariPoolMXBean, CONNECTION_TIMEOUT_FIELD, millis)
    }

    protected companion object {
        const val OLD_PASSWORD = "oldPassword123!"
        private const val LIMIT_KEYS = "email-auth:limit:*"
        private const val CONNECTION_TIMEOUT_FIELD = "connectionTimeout"
        private const val SHORT_CONNECTION_TIMEOUT_MILLIS = 250L
    }
}
