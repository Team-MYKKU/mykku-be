package com.example.mykku.email.tool

import com.example.mykku.email.domain.VerificationPurpose
import jakarta.mail.BodyPart
import jakarta.mail.Session
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeMessage
import jakarta.mail.internet.MimeMultipart
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender
import org.thymeleaf.spring6.SpringTemplateEngine
import org.thymeleaf.templatemode.TemplateMode
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver
import java.io.InputStream
import java.nio.charset.StandardCharsets.UTF_8
import java.util.Properties

@DisplayName("SmtpEmailSender 메일 템플릿 렌더링·발송 단위 테스트")
class SmtpEmailSenderTest {

    private val mailSender = RecordingJavaMailSender()

    private val emailSender = SmtpEmailSender(mailSender, emailTemplateEngine())

    @ParameterizedTest(name = "{0}: 제목 \"{1}\", 본문 제목 \"{2}\"")
    @CsvSource(
        "SIGNUP, [MyKKU] 회원가입 인증 코드, 회원가입 인증",
        "PASSWORD_RESET, [MyKKU] 비밀번호 재설정 인증 코드, 비밀번호 재설정"
    )
    fun `인증 코드 메일은 purpose별 제목과 본문 제목, 인증 코드를 HTML로 렌더링해 수신자 한 명에게 한 통 보낸다`(
        purpose: VerificationPurpose,
        subject: String,
        title: String
    ) {
        emailSender.sendVerificationCode(RECIPIENT, VERIFICATION_CODE, purpose)

        val message = mailSender.sent.single()
        assertThat(recipients(message)).containsExactly(RECIPIENT)
        assertThat(message.subject).isEqualTo(subject)
        assertThat(htmlPart(message).dataHandler.contentType).isEqualTo(HTML_UTF8)
        assertThat(htmlBody(message)).contains("<h1>$title</h1>", "<div class=\"code\">$VERIFICATION_CODE</div>")
    }

    @Test
    fun `임시 비밀번호 메일은 고정 제목과 임시 비밀번호를 HTML로 렌더링해 수신자 한 명에게 한 통 보낸다`() {
        emailSender.sendTemporaryPassword(RECIPIENT, TEMPORARY_PASSWORD)

        val message = mailSender.sent.single()
        assertThat(recipients(message)).containsExactly(RECIPIENT)
        assertThat(message.subject).isEqualTo("[MyKKU] 임시 비밀번호 발급")
        assertThat(htmlPart(message).dataHandler.contentType).isEqualTo(HTML_UTF8)
        assertThat(htmlBody(message)).contains("<div class=\"password\">$TEMPORARY_PASSWORD</div>")
    }

    @Test
    fun `인증 코드 메일 본문은 코드 저장 만료·email-auth 문서와 같은 3분간 유효하다고 안내하고 5분은 적지 않는다`() {
        emailSender.sendVerificationCode(RECIPIENT, VERIFICATION_CODE, VerificationPurpose.SIGNUP)

        assertThat(htmlBody(mailSender.sent.single()))
            .contains("<strong>3분간</strong> 유효합니다")
            .doesNotContain("5분")
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(VerificationPurpose::class)
    fun `인증 코드 메일 본문은 BUG-46 수정 전 렌더링 기준본에서 5분간이 3분간으로 바뀐 것만 다르다`(purpose: VerificationPurpose) {
        val baseline = renderedBaseline(purpose)
        assertThat(baseline.split(STALE_EXPIRY)).hasSize(2)

        emailSender.sendVerificationCode(RECIPIENT, VERIFICATION_CODE, purpose)

        assertThat(htmlBody(mailSender.sent.single())).isEqualTo(baseline.replace(STALE_EXPIRY, ACTUAL_EXPIRY))
    }

    private fun renderedBaseline(purpose: VerificationPurpose): String {
        val resource = "/email/verification-code-${purpose.name}.html"
        val stream = requireNotNull(javaClass.getResourceAsStream(resource)) { "렌더링 기준본 $resource 이 없다" }
        return stream.use { String(it.readAllBytes(), UTF_8) }
    }

    private fun emailTemplateEngine(): SpringTemplateEngine {
        val resolver = ClassLoaderTemplateResolver().apply {
            prefix = "templates/"
            suffix = ".html"
            templateMode = TemplateMode.HTML
            characterEncoding = "UTF-8"
        }
        return SpringTemplateEngine().apply { setTemplateResolver(resolver) }
    }

    private fun recipients(message: MimeMessage): List<String> {
        return message.allRecipients.map { (it as InternetAddress).address }
    }

    private fun htmlPart(message: MimeMessage): BodyPart {
        val mixed = message.content as MimeMultipart
        val related = mixed.getBodyPart(0).content as MimeMultipart
        return related.getBodyPart(0)
    }

    private fun htmlBody(message: MimeMessage): String {
        return htmlPart(message).content as String
    }

    private class RecordingJavaMailSender : JavaMailSender {

        val sent = mutableListOf<MimeMessage>()

        private val session = Session.getInstance(Properties())

        override fun createMimeMessage(): MimeMessage = MimeMessage(session)

        override fun createMimeMessage(contentStream: InputStream): MimeMessage = MimeMessage(session, contentStream)

        override fun send(vararg mimeMessages: MimeMessage) {
            sent.addAll(mimeMessages)
        }

        override fun send(vararg simpleMessages: SimpleMailMessage) {
            throw UnsupportedOperationException("SmtpEmailSender는 SimpleMailMessage를 보내지 않는다")
        }
    }

    companion object {
        private const val RECIPIENT = "mail-receiver@example.com"
        private const val VERIFICATION_CODE = "482915"
        private const val TEMPORARY_PASSWORD = "Qw7#Lp2\$Rt"
        private const val HTML_UTF8 = "text/html;charset=UTF-8"
        private const val STALE_EXPIRY = "<strong>5분간</strong>"
        private const val ACTUAL_EXPIRY = "<strong>3분간</strong>"
    }
}
