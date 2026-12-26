package com.example.mykku.notification.application.usecase

import ch.qos.logback.classic.Level
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.CommonException
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.notification.application.dto.CreateNotificationCommand
import com.example.mykku.notification.application.dto.NotificationResult
import com.example.mykku.notification.application.dto.PushMessage
import com.example.mykku.notification.application.port.output.NotificationRepository
import com.example.mykku.notification.application.port.output.NotificationSettingRepository
import com.example.mykku.notification.application.port.output.PushNotificationPort
import com.example.mykku.notification.domain.entity.Notification
import com.example.mykku.notification.domain.entity.NotificationSetting
import com.example.mykku.notification.domain.vo.NotificationId
import com.example.mykku.notification.domain.vo.NotificationSettingId
import com.example.mykku.notification.domain.vo.NotificationType
import com.example.mykku.util.LogCapture
import com.example.mykku.util.MutableClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.core.task.TaskRejectedException
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.Clock
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("알림 생성·발송 서비스 단위 테스트")
class SendNotificationUseCaseImplTest {

    @Mock
    private lateinit var notificationRepository: NotificationRepository

    @Mock
    private lateinit var notificationSettingRepository: NotificationSettingRepository

    @Mock
    private lateinit var pushNotificationPort: PushNotificationPort

    @Mock
    private lateinit var memberRepository: MemberRepository

    @Mock
    private lateinit var feedRepository: FeedRepository

    private val clock: Clock = MutableClock.fixedAt(NOW)

    private val sendNotificationService: SendNotificationUseCaseImpl by lazy {
        SendNotificationUseCaseImpl(
            notificationRepository, notificationSettingRepository, pushNotificationPort, memberRepository,
            feedRepository, clock
        )
    }

    @Test
    @DisplayName("알림 생성 - 수신자가 그 타입 알림을 꺼 두면 null을 돌려주고 저장·푸시 발송·발신자 조회를 하지 않는다")
    fun `createAndSendNotification - 수신자의 그 타입 설정이 꺼져 있으면 null이고 save와 send를 부르지 않는다`() {
        val command = command(NotificationType.FEED_COMMENT)
        whenever(notificationSettingRepository.findByMemberIdAndNotificationType(RECEIVER_ID, command.type))
            .thenReturn(setting(command.type, isEnabled = false))

        val result = sendNotificationService.createAndSendNotification(command)

        assertThat(result).isNull()
        verify(notificationRepository, never()).save(any())
        verify(pushNotificationPort, never()).send(any())
        verifyNoInteractions(memberRepository)
    }

    @Test
    @DisplayName("알림 생성 - 수신자 설정이 없으면 켜짐으로 보고 알림을 저장한 뒤 푸시를 보내고 발신자 닉네임·프로필을 담아 돌려준다")
    fun `createAndSendNotification - 설정이 없으면 command 값으로 save한 뒤 같은 command로 send를 부른다`() {
        val command = command(NotificationType.FEED_LIKE)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())

        val result = sendNotificationService.createAndSendNotification(command)

        val saved = verifySavedThenSent(command)
        assertThat(saved.receiverPk).isEqualTo(RECEIVER_ID)
        assertThat(result).isEqualTo(expectedResult(command, saved.createdAt, SENDER_NICKNAME, SENDER_PROFILE_IMAGE))
    }

    @Test
    @DisplayName("알림 생성 - 수신자가 그 타입 알림을 켜 두면 알림을 저장한 뒤 푸시를 보낸다")
    fun `createAndSendNotification - 그 타입 설정이 켜져 있으면 save한 뒤 send를 부르고 저장된 알림으로 결과를 만든다`() {
        val command = command(NotificationType.FEED_COMMENT)
        stubSettingAndSave(command.type, setting(command.type, isEnabled = true))
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())

        val result = sendNotificationService.createAndSendNotification(command)

        val saved = verifySavedThenSent(command)
        assertThat(saved.receiverPk).isEqualTo(RECEIVER_ID)
        assertThat(result).isEqualTo(expectedResult(command, saved.createdAt, SENDER_NICKNAME, SENDER_PROFILE_IMAGE))
    }

    @Test
    @DisplayName("알림 생성 - 발신자 ID가 없으면 회원을 조회하지 않고 발신자 닉네임·프로필을 null로 돌려준다")
    fun `createAndSendNotification - senderPk가 null이면 findById를 부르지 않고 senderNickname과 senderProfileImage가 null이다`() {
        val command = command(NotificationType.FEED_LIKE).copy(senderPk = null)
        stubSettingAndSave(command.type, setting = null)

        val result = sendNotificationService.createAndSendNotification(command)

        val saved = verifySavedThenSent(command)
        assertThat(result).isEqualTo(expectedResult(command, saved.createdAt, null, null))
        verifyNoInteractions(memberRepository)
    }

    @Test
    @DisplayName("알림 생성 - 보낸 회원이 처리 전에 탈퇴해 없으면 알림을 저장·발송하지 않고 null을 돌려준다 (명세 D10)")
    fun `createAndSendNotification - 발신자 회원이 없으면 null이고 중복·쿨다운 조회와 save·send를 하지 않는다`() {
        val command = command(NotificationType.FEED_LIKE).copy(dedupe = true)
        whenever(notificationSettingRepository.findByMemberIdAndNotificationType(RECEIVER_ID, command.type))
            .thenReturn(null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(null)

        val result = sendNotificationService.createAndSendNotification(command)

        assertThat(result).isNull()
        verifyNoInteractions(notificationRepository, pushNotificationPort)
    }

    @Test
    @DisplayName("중복 확인 - 다시 누른 좋아요처럼 같은 받는 회원·보낸 회원·타입·피드 알림이 남아 있으면 저장·발송하지 않는다 (명세 D4)")
    fun `createAndSendNotification - dedupe이고 같은 알림이 있으면 null이고 save와 send를 부르지 않는다`() {
        val command = command(NotificationType.FEED_LIKE).copy(dedupe = true)
        stubSettingAndSender(command.type)
        whenever(notificationRepository.existsSameNotification(RECEIVER_ID, SENDER_ID, command.type, FEED_ID))
            .thenReturn(true)

        val result = sendNotificationService.createAndSendNotification(command)

        assertThat(result).isNull()
        verify(notificationRepository, never()).save(any())
        verifyNoInteractions(pushNotificationPort)
    }

    @Test
    @DisplayName("중복 확인 - 같은 알림이 없으면 저장하고 푸시한다")
    fun `createAndSendNotification - dedupe이고 같은 알림이 없으면 save한 뒤 send를 부른다`() {
        val command = command(NotificationType.FEED_LIKE).copy(dedupe = true)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())

        val result = sendNotificationService.createAndSendNotification(command)

        val saved = verifySavedThenSent(command)
        verify(notificationRepository).existsSameNotification(RECEIVER_ID, SENDER_ID, command.type, FEED_ID)
        assertThat(result).isEqualTo(expectedResult(command, saved.createdAt, SENDER_NICKNAME, SENDER_PROFILE_IMAGE))
    }

    @Test
    @DisplayName("중복 확인 - 중복 확인을 요청하지 않은 명령(댓글)은 같은 알림을 조회하지 않고 저장한다")
    fun `createAndSendNotification - dedupe가 아니면 existsSameNotification을 부르지 않는다`() {
        val command = command(NotificationType.FEED_COMMENT)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())

        sendNotificationService.createAndSendNotification(command)

        verifySavedThenSent(command)
        verify(notificationRepository, never()).existsSameNotification(any(), any(), any(), any())
    }

    @Test
    @DisplayName("설정 끔 - 수신자가 그 타입을 끄면 중복·쿨다운 조회도 하지 않는다")
    fun `createAndSendNotification - 설정이 꺼져 있으면 notificationRepository를 전혀 부르지 않는다`() {
        val command = command(NotificationType.FEED_LIKE).copy(dedupe = true)
        whenever(notificationSettingRepository.findByMemberIdAndNotificationType(RECEIVER_ID, command.type))
            .thenReturn(setting(command.type, isEnabled = false))

        assertThat(sendNotificationService.createAndSendNotification(command)).isNull()

        verifyNoInteractions(notificationRepository, pushNotificationPort, memberRepository)
    }

    @Test
    @DisplayName("푸시 쿨다운 - 최근 10분 안에 같은 보낸 회원이나 같은 피드·타입 알림을 받았으면 저장만 하고 푸시는 맡기지 않는다 (명세 D15)")
    fun `createAndSendNotification - 쿨다운 안이면 save하고 send를 부르지 않으며 결과를 돌려준다`() {
        val command = command(NotificationType.FEED_COMMENT)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())
        whenever(notificationRepository.existsRecentForPush(any(), anyOrNull(), any(), anyOrNull(), any()))
            .thenReturn(true)

        val result = sendNotificationService.createAndSendNotification(command)

        verify(notificationRepository).save(any())
        verifyNoInteractions(pushNotificationPort)
        assertThat(result?.id).isEqualTo(NOTIFICATION_ID)
    }

    @Test
    @DisplayName("푸시 쿨다운 - 받는 회원·보낸 회원·타입·피드와 주입된 시계의 지금에서 10분 전을 기준으로 조회한다")
    fun `createAndSendNotification - existsRecentForPush에 명령 값과 시계 기준 10분 전을 넘긴다`() {
        val command = command(NotificationType.FEED_LIKE)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())

        sendNotificationService.createAndSendNotification(command)

        verify(notificationRepository).existsRecentForPush(
            eq(RECEIVER_ID), eq(SENDER_ID), eq(command.type), eq(FEED_ID), eq(NOW.minusMinutes(10))
        )
    }

    @Test
    @DisplayName("알림 생성 - 트랜잭션 안에서는 알림만 저장하고 푸시는 그 트랜잭션이 커밋된 뒤에 보낸다")
    fun `createAndSendNotification - 트랜잭션 동기화 중이면 커밋 전에는 send를 부르지 않고 afterCommit에서 한 번 부른다`() {
        val command = command(NotificationType.FEED_LIKE)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())

        val synchronizations = inSynchronizedTransaction { sendNotificationService.createAndSendNotification(command) }

        verify(notificationRepository).save(any())
        verify(pushNotificationPort, never()).send(any())
        synchronizations.forEach { it.afterCommit() }
        verify(pushNotificationPort).send(PushMessage.from(command))
    }

    @Test
    @DisplayName("알림 생성 - 커밋 뒤 푸시 제출이 거절돼도 예외를 내지 않고 receiverId와 원인을 WARN 한 줄로 남긴다")
    fun `createAndSendNotification - afterCommit에서 send가 TaskRejectedException을 던져도 밖으로 내지 않고 WARN만 남긴다`() {
        val command = command(NotificationType.FEED_LIKE)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())
        doThrow(TaskRejectedException("실행기 종료됨")).whenever(pushNotificationPort).send(any())

        val synchronizations = inSynchronizedTransaction { sendNotificationService.createAndSendNotification(command) }
        val warnings = LogCapture(SendNotificationUseCaseImpl::class.java).use { logs ->
            synchronizations.forEach { it.afterCommit() }
            logs.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly(
            "알림은 저장했지만 푸시 발송을 맡기지 못해 건너뜁니다: receiverId=$RECEIVER_ID, error=${TaskRejectedException("실행기 종료됨")}"
        )
    }

    @Test
    @DisplayName("알림 생성 - 알림 트랜잭션이 롤백되면 푸시를 보내지 않는다")
    fun `createAndSendNotification - 커밋 없이 롤백으로 끝나면 send를 부르지 않는다`() {
        val command = command(NotificationType.FEED_COMMENT)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())

        val synchronizations = inSynchronizedTransaction { sendNotificationService.createAndSendNotification(command) }

        synchronizations.forEach { it.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK) }
        verify(pushNotificationPort, never()).send(any())
    }

    @Test
    @DisplayName("알림 생성 - 내용이 500자를 넘으면 C402 CommonException을 던지고 저장·푸시·발신자 조회를 하지 않는다")
    fun `createAndSendNotification - 501자 content면 INTERNAL_SERVER_ERROR CommonException이고 save와 send를 부르지 않는다`() {
        val command = command(NotificationType.FEED_LIKE).copy(content = "가".repeat(501))
        whenever(notificationSettingRepository.findByMemberIdAndNotificationType(RECEIVER_ID, command.type))
            .thenReturn(null)

        val exception = assertThrows<CommonException> { sendNotificationService.createAndSendNotification(command) }

        assertThat(exception.errorCode).isEqualTo(CommonErrorCode.INTERNAL_SERVER_ERROR)
        verify(notificationRepository, never()).save(any())
        verifyNoInteractions(pushNotificationPort, memberRepository)
    }

    private fun inSynchronizedTransaction(block: () -> Unit): List<TransactionSynchronization> {
        TransactionSynchronizationManager.initSynchronization()
        try {
            block()
            return TransactionSynchronizationManager.getSynchronizations()
        } finally {
            TransactionSynchronizationManager.clearSynchronization()
        }
    }

    @Test
    @DisplayName("푸시 본문 - 명령에 푸시 본문이 있으면 그 문구로, 없으면 알림 content로 보낸다 (명세 D23)")
    fun `createAndSendNotification - pushBody가 있으면 PushMessage body가 pushBody이고 content는 그대로 저장한다`() {
        val command = command(NotificationType.FEED_COMMENT).copy(pushBody = PUSH_BODY)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())

        sendNotificationService.createAndSendNotification(command)

        val sent = argumentCaptor<PushMessage>().apply { verify(pushNotificationPort).send(capture()) }.firstValue
        val saved = argumentCaptor<Notification>().apply { verify(notificationRepository).save(capture()) }.firstValue
        assertThat(sent.body).isEqualTo(PUSH_BODY)
        assertThat(saved.content).isEqualTo(CONTENT)
    }

    @Test
    @DisplayName("푸시 본문 - 명령에 푸시 본문이 없으면 알림 content를 그대로 푸시 본문으로 쓴다")
    fun `createAndSendNotification - pushBody가 없으면 PushMessage body가 content다`() {
        val command = command(NotificationType.FEED_LIKE)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())

        sendNotificationService.createAndSendNotification(command)

        val sent = argumentCaptor<PushMessage>().apply { verify(pushNotificationPort).send(capture()) }.firstValue
        assertThat(sent.body).isEqualTo(CONTENT)
    }

    @Test
    @DisplayName("알림 생성 - 댓글 알림도 보낸 회원이 처리 전에 탈퇴해 없으면 저장·발송하지 않고 null을 돌려준다 (명세 D10)")
    fun `createAndSendNotification - 댓글 명령도 발신자 회원이 없으면 null이고 save와 send를 부르지 않는다`() {
        val command = command(NotificationType.FEED_COMMENT)
        whenever(notificationSettingRepository.findByMemberIdAndNotificationType(RECEIVER_ID, command.type))
            .thenReturn(null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(null)

        assertThat(sendNotificationService.createAndSendNotification(command)).isNull()

        verifyNoInteractions(notificationRepository, pushNotificationPort)
    }

    @Test
    @DisplayName("관찰 로그 - 저장하면 커밋 뒤 ID와 푸시 결정만 담은 INFO 한 줄을 남기고 문구는 남기지 않는다")
    fun `createAndSendNotification - 저장하면 type·보낸 회원·받는 회원·리소스·알림 id와 push=SUBMITTED를 INFO로 남긴다`() {
        val command = command(NotificationType.FEED_LIKE)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())

        val infos = infoLogsWhile { sendNotificationService.createAndSendNotification(command) }

        assertThat(infos).containsExactly(createdLog(command.type, "SUBMITTED"))
    }

    @Test
    @DisplayName("관찰 로그 - 쿨다운으로 푸시를 건너뛰면 push=COOLDOWN으로 남긴다")
    fun `createAndSendNotification - 쿨다운이면 push=COOLDOWN INFO 한 줄을 남긴다`() {
        val command = command(NotificationType.FEED_COMMENT)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())
        whenever(notificationRepository.existsRecentForPush(any(), anyOrNull(), any(), anyOrNull(), any()))
            .thenReturn(true)

        val infos = infoLogsWhile { sendNotificationService.createAndSendNotification(command) }

        assertThat(infos).containsExactly(createdLog(command.type, "COOLDOWN"))
    }

    @Test
    @DisplayName("관찰 로그 - 커밋 뒤 푸시 제출이 거절되면 push=SUBMITTED를 남기지 않고 push=NOT_SUBMITTED 한 줄과 기존 WARN을 남긴다")
    fun `createAndSendNotification - send가 던지면 SUBMITTED 없이 NOT_SUBMITTED INFO 한 줄과 WARN 한 줄을 남긴다`() {
        val command = command(NotificationType.FEED_LIKE)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())
        doThrow(TaskRejectedException("실행기 종료됨")).whenever(pushNotificationPort).send(any())

        val logs = LogCapture(SendNotificationUseCaseImpl::class.java).use { capture ->
            sendNotificationService.createAndSendNotification(command)
            capture.messages(Level.INFO) to capture.messages(Level.WARN)
        }

        assertThat(logs.first).containsExactly(createdLog(command.type, "NOT_SUBMITTED"))
        assertThat(logs.second).containsExactly(
            "알림은 저장했지만 푸시 발송을 맡기지 못해 건너뜁니다: receiverId=$RECEIVER_ID, error=${TaskRejectedException("실행기 종료됨")}"
        )
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(SkipCase::class)
    @DisplayName("관찰 로그 - 만들지 않으면 이유와 ID만 담은 INFO 한 줄을 남긴다")
    fun `createAndSendNotification - 만들지 않은 이유를 INFO로 남긴다`(case: SkipCase) {
        val command = command(NotificationType.FEED_LIKE).copy(dedupe = true)
        stubSkip(case, command)

        val infos = infoLogsWhile { assertThat(sendNotificationService.createAndSendNotification(command)).isNull() }

        assertThat(infos).containsExactly(
            "알림을 만들지 않습니다: reason=${case.name}, type=FEED_LIKE, senderId=$SENDER_ID, " +
                "receiverId=$RECEIVER_ID, relatedResourceId=$FEED_ID"
        )
    }

    private fun infoLogsWhile(action: () -> Unit): List<String> =
        LogCapture(SendNotificationUseCaseImpl::class.java).use { logs ->
            action()
            logs.messages(Level.INFO)
        }

    private fun createdLog(type: NotificationType, push: String): String =
        "알림을 저장했습니다: type=${type.name}, senderId=$SENDER_ID, receiverId=$RECEIVER_ID, " +
            "relatedResourceId=$FEED_ID, notificationId=$NOTIFICATION_ID, push=$push"

    private fun stubSkip(case: SkipCase, command: CreateNotificationCommand) {
        val setting = if (case == SkipCase.TURNED_OFF) setting(command.type, isEnabled = false) else null
        whenever(notificationSettingRepository.findByMemberIdAndNotificationType(RECEIVER_ID, command.type))
            .thenReturn(setting)
        if (case == SkipCase.TURNED_OFF) return
        val sender = if (case == SkipCase.SENDER_GONE) null else sender()
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender)
        if (case != SkipCase.DUPLICATE) return
        whenever(notificationRepository.existsSameNotification(RECEIVER_ID, SENDER_ID, command.type, FEED_ID))
            .thenReturn(true)
    }

    enum class SkipCase { TURNED_OFF, SENDER_GONE, DUPLICATE }

    private fun stubSettingAndSender(type: NotificationType) {
        whenever(notificationSettingRepository.findByMemberIdAndNotificationType(RECEIVER_ID, type)).thenReturn(null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())
    }

    private fun stubSettingAndSave(type: NotificationType, setting: NotificationSetting?) {
        whenever(notificationSettingRepository.findByMemberIdAndNotificationType(RECEIVER_ID, type)).thenReturn(setting)
        whenever(notificationRepository.save(any())).thenAnswer { withId(it.getArgument(0)) }
    }

    private fun verifySavedThenSent(command: CreateNotificationCommand): Notification {
        val captor = argumentCaptor<Notification>()
        inOrder(notificationRepository, pushNotificationPort) {
            verify(notificationRepository).save(captor.capture())
            verify(pushNotificationPort).send(PushMessage.from(command))
        }
        return captor.firstValue
    }

    private fun expectedResult(
        command: CreateNotificationCommand,
        createdAt: LocalDateTime,
        senderNickname: String?,
        senderProfileImage: String?
    ): NotificationResult =
        NotificationResult(
            id = NOTIFICATION_ID,
            type = command.type,
            senderPk = command.senderPk,
            senderNickname = senderNickname,
            senderProfileImage = senderProfileImage,
            content = CONTENT,
            isRead = false,
            relatedResourceId = FEED_ID,
            relatedResourceType = "FEED",
            createdAt = createdAt
        )

    @Test
    @DisplayName("알림 생성 - 피드의 지금 게시판 공개 상태를 받는 회원이 볼 수 없으면 만들지 않고 사유를 남긴다(푸시도 없다)")
    fun `createAndSendNotification - 받는 회원이 볼 수 없는 지금 공개 상태면 null`() {
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())
        stubCurrentVisibility(ContentVisibility.TESTER_ONLY)
        whenever(memberRepository.findById(MemberPk.of(RECEIVER_ID))).thenReturn(receiver(isTester = false))

        LogCapture(SendNotificationUseCaseImpl::class.java).use { capture ->
            assertThat(sendNotificationService.createAndSendNotification(command(NotificationType.FEED_LIKE))).isNull()
            assertThat(capture.messages(Level.INFO)).anyMatch { it.startsWith("알림을 만들지 않습니다: reason=HIDDEN_CONTENT") }
        }
        verify(notificationRepository, never()).save(any())
        verifyNoInteractions(pushNotificationPort)
    }

    @Test
    @DisplayName("알림 생성 - 지금 공개 상태는 설정·보낸 회원·쿨다운을 본 뒤 저장 바로 전에 읽는다")
    fun `createAndSendNotification - 지금 공개 상태는 저장 직전에 읽는다`() {
        val command = command(NotificationType.FEED_LIKE)
        stubSettingAndSave(command.type, setting(command.type, isEnabled = true))
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())
        stubCurrentVisibility(ContentVisibility.PUBLIC)

        sendNotificationService.createAndSendNotification(command)

        inOrder(notificationSettingRepository, memberRepository, notificationRepository, feedRepository) {
            verify(notificationSettingRepository).findByMemberIdAndNotificationType(RECEIVER_ID, command.type)
            verify(memberRepository).findById(MemberPk.of(SENDER_ID))
            verify(notificationRepository).existsRecentForPush(any(), anyOrNull(), any(), anyOrNull(), any())
            verify(feedRepository).findBoardVisibilityById(FeedId.of(FEED_ID))
            verify(notificationRepository).save(any())
        }
    }

    @Test
    @DisplayName("알림 생성 - 지금 공개 게시판의 피드면 받는 회원을 읽지 않고 지금처럼 만든다")
    fun `createAndSendNotification - 공개 콘텐츠는 받는 회원 조회 없음`() {
        val command = command(NotificationType.FEED_LIKE)
        stubSettingAndSave(command.type, setting(command.type, isEnabled = true))
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())
        stubCurrentVisibility(ContentVisibility.PUBLIC)

        assertThat(sendNotificationService.createAndSendNotification(command)).isNotNull()

        verify(memberRepository, never()).findById(MemberPk.of(RECEIVER_ID))
    }

    @Test
    @DisplayName("알림 생성 - 지금 테스터만 게시판의 피드라도 받는 회원이 테스터면 만들고, 받는 회원이 없으면(탈퇴) 만들지 않는다")
    fun `createAndSendNotification - 테스터 받는 회원과 탈퇴 받는 회원`() {
        val command = command(NotificationType.FEED_LIKE)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(RECEIVER_ID))).thenReturn(receiver(isTester = true), null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())
        stubCurrentVisibility(ContentVisibility.TESTER_ONLY)

        assertThat(sendNotificationService.createAndSendNotification(command)).isNotNull()
        assertThat(sendNotificationService.createAndSendNotification(command)).isNull()

        verify(notificationRepository).save(any())
    }

    @Test
    @DisplayName("알림 생성 - 쓰기 때 공개 상태가 받는 회원에게 숨김이면 지금 공개 게시판이어도 만들지 않는다(둘 중 좁은 쪽)")
    fun `createAndSendNotification - 쓰기 때 숨김이면 지금 공개여도 null`() {
        val command = command(NotificationType.FEED_LIKE).copy(contentVisibility = ContentVisibility.TESTER_ONLY)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())
        stubCurrentVisibility(ContentVisibility.PUBLIC)
        whenever(memberRepository.findById(MemberPk.of(RECEIVER_ID))).thenReturn(receiver(isTester = false))

        assertThat(sendNotificationService.createAndSendNotification(command)).isNull()

        verify(notificationRepository, never()).save(any())
    }

    @Test
    @DisplayName("알림 생성 - 피드·게시판이 없어 지금 공개 상태를 못 읽으면(삭제된 피드·고아) 쓰기 때 공개 상태로만 판정한다")
    fun `createAndSendNotification - 지금 공개 상태를 못 읽으면 쓰기 때 값으로`() {
        val public = command(NotificationType.FEED_COMMENT)
        val hidden = public.copy(contentVisibility = ContentVisibility.TESTER_ONLY)
        stubSettingAndSave(public.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())
        whenever(memberRepository.findById(MemberPk.of(RECEIVER_ID))).thenReturn(receiver(isTester = false))

        assertThat(sendNotificationService.createAndSendNotification(public)).isNotNull()
        assertThat(sendNotificationService.createAndSendNotification(hidden)).isNull()

        verify(feedRepository, times(2)).findBoardVisibilityById(FeedId.of(FEED_ID))
        verify(notificationRepository).save(any())
    }

    @Test
    @DisplayName("알림 생성 - 관련 리소스가 피드가 아니면 피드 공개 상태를 읽지 않는다")
    fun `createAndSendNotification - 피드가 아닌 리소스는 공개 상태를 읽지 않는다`() {
        val command = command(NotificationType.FEED_LIKE).copy(relatedResourceType = null)
        stubSettingAndSave(command.type, setting = null)
        whenever(memberRepository.findById(MemberPk.of(SENDER_ID))).thenReturn(sender())

        assertThat(sendNotificationService.createAndSendNotification(command)).isNotNull()

        verifyNoInteractions(feedRepository)
    }

    private fun stubCurrentVisibility(visibility: ContentVisibility) {
        whenever(feedRepository.findBoardVisibilityById(FeedId.of(FEED_ID))).thenReturn(visibility)
    }

    private fun receiver(isTester: Boolean): Member = Member.reconstitute(
        id = RECEIVER_ID, memberId = "receiver", nickname = "받는덕후", roleId = null, profileImage = "",
        provider = SocialProvider.GOOGLE, socialId = "receiver-social", email = "receiver@example.com",
        password = null, emailVerified = true, createdAt = FIXED_TIME, isTester = isTester
    )

    private fun command(type: NotificationType): CreateNotificationCommand =
        CreateNotificationCommand(
            type = type,
            senderPk = SENDER_ID,
            receiverPk = RECEIVER_ID,
            content = CONTENT,
            relatedResourceId = FEED_ID,
            relatedResourceType = "FEED",
            contentVisibility = ContentVisibility.PUBLIC
        )

    private fun setting(type: NotificationType, isEnabled: Boolean): NotificationSetting =
        NotificationSetting.reconstitute(
            id = NotificationSettingId.of(SETTING_ID),
            memberPk = RECEIVER_ID,
            notificationType = type,
            isEnabled = isEnabled,
            createdAt = FIXED_TIME,
            updatedAt = FIXED_TIME
        )

    private fun withId(notification: Notification): Notification =
        Notification.reconstitute(
            id = NotificationId.of(NOTIFICATION_ID),
            type = notification.type,
            senderPk = notification.senderPk,
            receiverPk = notification.receiverPk,
            content = notification.content,
            isRead = notification.isRead,
            relatedResourceId = notification.relatedResourceId,
            relatedResourceType = notification.relatedResourceType,
            createdAt = notification.createdAt,
            updatedAt = notification.updatedAt
        )

    private fun sender(): Member =
        Member.reconstitute(
            id = SENDER_ID,
            memberId = "sender",
            nickname = SENDER_NICKNAME,
            roleId = null,
            profileImage = SENDER_PROFILE_IMAGE,
            provider = SocialProvider.GOOGLE,
            socialId = "sender-social",
            email = "sender@example.com",
            password = null,
            emailVerified = true,
            createdAt = FIXED_TIME
        )

    private companion object {
        const val SENDER_ID = 9L
        const val RECEIVER_ID = 7L
        const val FEED_ID = 42L
        const val NOTIFICATION_ID = 100L
        const val SETTING_ID = 300L
        const val CONTENT = "보낸덕후님이 회원님의 피드를 좋아합니다."
        const val PUSH_BODY = "보낸덕후님이 회원님의 피드에 댓글을 남겼습니다."
        const val SENDER_NICKNAME = "보낸덕후"
        const val SENDER_PROFILE_IMAGE = "https://example.com/profile/sender.png"
        val FIXED_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 15, 12, 0)
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 16, 21, 30, 15)
    }
}
