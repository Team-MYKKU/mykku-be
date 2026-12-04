package com.example.mykku.notification.application.event

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("알림 이벤트 발행처 0건 - 운영 코드는 좋아요·댓글 알림 이벤트를 만들지 않는다 (BUG-32·D13 보류)")
class NotificationEventPublisherAbsenceTest {

    @Test
    fun `운영 코드에서 두 알림 이벤트 이름은 정의 파일과 미호출 리스너에만 나온다`() {
        val mentioning = mainSources().filter { EVENT_NAME.containsMatchIn(read(it)) }.map(::relative)

        assertThat(mentioning).`as`(GUIDE).containsExactlyInAnyOrder(DEFINITION, LISTENER)
    }

    @Test
    fun `운영 코드는 두 알림 이벤트 객체를 만들지 않는다`() {
        val constructing = mainSources().filter { constructsEvent(read(it)) }.map(::relative)

        assertThat(constructing).`as`(GUIDE).isEmpty()
    }

    private fun constructsEvent(source: String): Boolean =
        CONSTRUCTOR_CALL.containsMatchIn(source) || CONSTRUCTOR_REFERENCE.containsMatchIn(source)

    private fun mainSources(): List<Path> = Files.walk(SOURCE_ROOT).use { paths ->
        paths.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".kt") }.toList()
    }

    private fun read(path: Path): String = Files.readString(path, UTF_8)

    private fun relative(path: Path): String = SOURCE_ROOT.relativize(path).joinToString("/")

    private companion object {
        val SOURCE_ROOT: Path = Path.of("src/main/kotlin")
        const val EVENTS = "(FeedLikedEvent|FeedCommentedEvent)"
        val EVENT_NAME = Regex("\\b$EVENTS\\b")
        val CONSTRUCTOR_CALL = Regex("(?<!class )\\b$EVENTS\\s*\\(")
        val CONSTRUCTOR_REFERENCE = Regex("::\\s*$EVENTS\\b")
        const val DEFINITION = "com/example/mykku/notification/application/event/NotificationEvent.kt"
        const val LISTENER = "com/example/mykku/notification/application/event/NotificationEventListener.kt"
        const val GUIDE = "D13(보류)로 좋아요·댓글 알림 이벤트는 발행하지 않는다. 발행을 붙이면 알림 목록·미읽음 수·푸시가 새로 " +
            "생기는 규약 변경(BUG-32, C)이라 앱과 함께 따로 정한다"
    }
}
