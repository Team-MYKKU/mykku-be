package com.example.mykku.config

import com.example.mykku.config.RecordingEmailSender.SentCode
import com.example.mykku.config.RecordingEmailSender.SentTemporaryPassword
import com.example.mykku.email.domain.VerificationPurpose
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.mail.MailSendException
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@DisplayName("발송 기록용 EmailSender 대역")
class RecordingEmailSenderTest {

    private val sender = RecordingEmailSender()

    @Test
    fun `기본 동작은 예전 no-op처럼 예외 없이 끝나고 보낸 인증 코드와 임시 비밀번호를 순서대로 기록한다`() {
        sender.sendVerificationCode(RECIPIENT, "482915", VerificationPurpose.SIGNUP)
        sender.sendTemporaryPassword(RECIPIENT, TEMPORARY_PASSWORD)
        sender.sendVerificationCode(OTHER, "000173", VerificationPurpose.PASSWORD_RESET)

        assertThat(sender.sentCodes).containsExactly(
            SentCode(RECIPIENT, "482915", VerificationPurpose.SIGNUP),
            SentCode(OTHER, "000173", VerificationPurpose.PASSWORD_RESET)
        )
        assertThat(sender.sentTemporaryPasswords).containsExactly(SentTemporaryPassword(RECIPIENT, TEMPORARY_PASSWORD))
        assertThat(sender.failurePending).isFalse()
    }

    @Test
    fun `failNext는 다음 발송 한 번만 MailSendException으로 실패시키고 그 발송은 기록하지 않는다`() {
        sender.failNext()

        assertThatThrownBy { sender.sendTemporaryPassword(RECIPIENT, TEMPORARY_PASSWORD) }
            .isInstanceOf(MailSendException::class.java)
        sender.sendVerificationCode(RECIPIENT, "482915", VerificationPurpose.SIGNUP)

        assertThat(sender.sentTemporaryPasswords).isEmpty()
        assertThat(sender.sentCodes).containsExactly(SentCode(RECIPIENT, "482915", VerificationPurpose.SIGNUP))
        assertThat(sender.failurePending).isFalse()
    }

    @Test
    fun `failNext는 인증 코드 발송에도 한 번만 적용된다`() {
        sender.failNext()

        assertThatThrownBy { sender.sendVerificationCode(RECIPIENT, "482915", VerificationPurpose.SIGNUP) }
            .isInstanceOf(MailSendException::class.java)
        sender.sendVerificationCode(RECIPIENT, "482916", VerificationPurpose.SIGNUP)

        assertThat(sender.sentCodes).containsExactly(SentCode(RECIPIENT, "482916", VerificationPurpose.SIGNUP))
    }

    @Test
    fun `failNextAfter는 다음 발송 한 번만 주어진 시간이 지난 뒤 실패시키고 그 발송은 기록하지 않는다`() {
        sender.failNextAfter(DELAY)

        val started = System.nanoTime()
        assertThatThrownBy { sender.sendVerificationCode(RECIPIENT, "482915", VerificationPurpose.SIGNUP) }
            .isInstanceOf(MailSendException::class.java)
        val elapsed = Duration.ofNanos(System.nanoTime() - started)
        sender.sendVerificationCode(RECIPIENT, "482916", VerificationPurpose.SIGNUP)

        assertThat(elapsed).isGreaterThanOrEqualTo(DELAY)
        assertThat(sender.sentCodes).containsExactly(SentCode(RECIPIENT, "482916", VerificationPurpose.SIGNUP))
        assertThat(sender.failurePending).isFalse()
    }

    @Test
    fun `reset은 지연 뒤 실패 예약도 지워 다음 발송이 기다리지 않고 성공한다`() {
        sender.failNextAfter(Duration.ofSeconds(30))

        sender.reset()

        assertThat(sender.failurePending).isFalse()
        assertTimeoutPreemptively(Duration.ofSeconds(5)) { sender.sendTemporaryPassword(RECIPIENT, TEMPORARY_PASSWORD) }
        assertThat(sender.sentTemporaryPasswords).hasSize(1)
    }

    @Test
    fun `delayNext는 다음 발송 한 번을 주어진 시간 동안 붙잡았다가 성공시켜 기록하고 붙잡힌 동안만 delayedSendInProgress가 참이다`() {
        sender.delayNext(HOLD)
        val started = System.nanoTime()

        val send = CompletableFuture.runAsync { sender.sendTemporaryPassword(RECIPIENT, TEMPORARY_PASSWORD) }
        await().pollInterval(POLL).atMost(AWAIT_LIMIT).until { sender.delayedSendInProgress }
        val recordedWhileHeld = sender.sentTemporaryPasswords.size
        send.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)

        assertThat(recordedWhileHeld).isZero()
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isGreaterThanOrEqualTo(HOLD)
        assertThat(sender.delayedSendInProgress).isFalse()
        assertThat(sender.sentTemporaryPasswords).containsExactly(SentTemporaryPassword(RECIPIENT, TEMPORARY_PASSWORD))
    }

    @Test
    fun `delayNext는 인증 코드 발송에도 한 번만 적용되고 그다음 발송은 기다리지 않는다`() {
        sender.delayNext(HOLD)

        val first = timed { sender.sendVerificationCode(RECIPIENT, "482915", VerificationPurpose.SIGNUP) }
        val second = timed { sender.sendVerificationCode(RECIPIENT, "482916", VerificationPurpose.SIGNUP) }

        assertThat(first).isGreaterThanOrEqualTo(HOLD)
        assertThat(second).isLessThan(HOLD)
        assertThat(sender.sentCodes.map { it.code }).containsExactly("482915", "482916")
    }

    @Test
    fun `reset은 지연 예약도 지워 다음 발송이 붙잡히지 않는다`() {
        sender.delayNext(Duration.ofSeconds(30))

        sender.reset()

        assertTimeoutPreemptively(Duration.ofSeconds(5)) { sender.sendTemporaryPassword(RECIPIENT, TEMPORARY_PASSWORD) }
        assertThat(sender.sentTemporaryPasswords).hasSize(1)
        assertThat(sender.delayedSendInProgress).isFalse()
    }

    @Test
    fun `reset은 기록과 실패 예약을 모두 지운다`() {
        sender.sendVerificationCode(RECIPIENT, "482915", VerificationPurpose.SIGNUP)
        sender.sendTemporaryPassword(RECIPIENT, TEMPORARY_PASSWORD)
        sender.failNext()

        sender.reset()

        assertThat(sender.sentCodes).isEmpty()
        assertThat(sender.sentTemporaryPasswords).isEmpty()
        assertThat(sender.failurePending).isFalse()
        sender.sendTemporaryPassword(RECIPIENT, TEMPORARY_PASSWORD)
        assertThat(sender.sentTemporaryPasswords).hasSize(1)
    }

    @Test
    fun `여러 스레드가 함께 보내도 기록을 잃지 않고 failNext는 정확히 한 발송에만 걸린다`() {
        sender.failNext()
        val executor = Executors.newFixedThreadPool(THREADS)
        try {
            val futures = List(SENDS) { index ->
                executor.submit(Callable { runCatching { sender.sendTemporaryPassword("u$index@x.com", "p$index") } })
            }
            val failures = futures.map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }.count { it.isFailure }

            assertThat(failures).isEqualTo(1)
            assertThat(sender.sentTemporaryPasswords).hasSize(SENDS - 1)
        } finally {
            executor.shutdownNow()
        }
    }

    private fun timed(send: () -> Unit): Duration {
        val started = System.nanoTime()
        send()
        return Duration.ofNanos(System.nanoTime() - started)
    }

    private companion object {
        const val RECIPIENT = "mail-receiver@example.com"
        const val OTHER = "other-receiver@example.com"
        const val TEMPORARY_PASSWORD = "Qw7#Lp2\$Rt"
        const val THREADS = 8
        const val SENDS = 200
        const val TIMEOUT_SECONDS = 10L
        val DELAY: Duration = Duration.ofMillis(200)
        val HOLD: Duration = Duration.ofMillis(500)
        val POLL: Duration = Duration.ofMillis(5)
        val AWAIT_LIMIT: Duration = Duration.ofSeconds(5)
    }
}
