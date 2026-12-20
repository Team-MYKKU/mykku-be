package com.example.mykku.notification.application.event

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("알림 이벤트 발행처 - 좋아요·댓글 알림 이벤트는 피드 좋아요·피드 댓글에서만 만들고 발행 어댑터만 낸다 (BUG-32, 명세 D1·D2·D19)")
class NotificationEventPublishSitesTest {

    @Test
    fun `두 알림 이벤트 이름은 정의 파일·리스너·피드 좋아요 서비스·피드 댓글 유스케이스에만 나온다`() {
        val mentioning = mainSources().filter { EVENT_NAME.containsMatchIn(read(it)) }.map(::relative)

        assertThat(mentioning).`as`(GUIDE)
            .containsExactlyInAnyOrder(DEFINITION, LISTENER, LIKE_SERVICE, COMMENT_USE_CASE)
    }

    @Test
    fun `좋아요 알림 이벤트는 피드 좋아요 서비스만, 댓글 알림 이벤트는 피드 댓글 유스케이스만 만든다`() {
        assertThat(constructing(LIKED_EVENT)).`as`(GUIDE).containsExactly(LIKE_SERVICE)
        assertThat(constructing(COMMENTED_EVENT)).`as`(GUIDE).containsExactly(COMMENT_USE_CASE)
    }

    @Test
    fun `커뮤니티 알림 이벤트 묶음은 정의·발행 포트·발행 어댑터만 쓴다`() {
        val mentioning = mainSources().filter { COMMUNITY_EVENT.containsMatchIn(read(it)) }.map(::relative)

        assertThat(mentioning).`as`(GUIDE).containsExactlyInAnyOrder(DEFINITION, PORT, ADAPTER)
    }

    @Test
    fun `좋아요·댓글 알림 이벤트를 ApplicationEventPublisher로 내는 곳은 발행 어댑터뿐이다`() {
        val publishing = mainSources().filter { publishesNotificationEvent(read(it)) }.map(::relative)

        assertThat(publishing).`as`(GUIDE).containsExactly(ADAPTER)
    }

    private fun constructing(event: String): List<String> {
        val call = Regex("(?<!class )\\b$event\\s*\\(")
        val reference = Regex("::\\s*$event\\b")
        return mainSources().filter { call.containsMatchIn(read(it)) || reference.containsMatchIn(read(it)) }
            .map(::relative)
    }

    private fun publishesNotificationEvent(source: String): Boolean =
        PUBLISH_EVENT.containsMatchIn(source) &&
            (EVENT_NAME.containsMatchIn(source) || COMMUNITY_EVENT.containsMatchIn(source))

    private fun mainSources(): List<Path> = Files.walk(SOURCE_ROOT).use { paths ->
        paths.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".kt") }.toList()
    }

    private fun read(path: Path): String = Files.readString(path, UTF_8)

    private fun relative(path: Path): String = SOURCE_ROOT.relativize(path).joinToString("/")

    private companion object {
        val SOURCE_ROOT: Path = Path.of("src/main/kotlin")
        const val LIKED_EVENT = "FeedLikedEvent"
        const val COMMENTED_EVENT = "FeedCommentedEvent"
        val EVENT_NAME = Regex("\\b($LIKED_EVENT|$COMMENTED_EVENT)\\b")
        val COMMUNITY_EVENT = Regex("\\bCommunityNotificationEvent\\b")
        val PUBLISH_EVENT = Regex("\\bpublishEvent\\s*\\(")
        const val EVENT_PACKAGE = "com/example/mykku/notification/application/event"
        const val DEFINITION = "$EVENT_PACKAGE/NotificationEvent.kt"
        const val LISTENER = "$EVENT_PACKAGE/NotificationEventListener.kt"
        const val PORT = "com/example/mykku/notification/application/port/output/NotificationEventPublisher.kt"
        const val ADAPTER = "com/example/mykku/notification/adapter/output/event/NotificationEventPublisherAdapter.kt"
        const val LIKE_SERVICE = "com/example/mykku/like/application/usecase/LikeFeedUseCaseImpl.kt"
        const val COMMENT_USE_CASE = "com/example/mykku/feed/application/usecase/CreateFeedCommentUseCaseImpl.kt"
        const val GUIDE = "좋아요·댓글 알림은 피드 좋아요와 보이는 피드 댓글·답글에서만 발행한다(명세 D1·D2). 다른 쓰기 경로에 " +
            "붙이면 새 타입이나 받는 사람이 생기는 규약 변경이라 따로 정한다. 발행은 플래그를 보는 발행 어댑터로만 한다(D18·D19)"
    }
}
