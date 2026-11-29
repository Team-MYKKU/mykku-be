package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.adapter.output.persistence.entity.NotificationJpaEntity
import com.example.mykku.notification.adapter.output.persistence.repository.NotificationJpaRepository
import com.example.mykku.notification.domain.vo.NotificationType
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("알림 목록·읽지 않은 알림 목록의 createdAt 최신순 정렬과 페이지 정보 통합 테스트")
class NotificationListOrderControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var notificationJpaRepository: NotificationJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var sender: MemberJpaEntity
    private lateinit var receiver: MemberJpaEntity
    private lateinit var ids: List<Int>

    @BeforeEach
    fun setUp() {
        sender = createAndSaveMember(memberId = "sender", email = "sender@example.com", socialId = "sender1")
        receiver = createAndSaveMember(memberId = "receiver", email = "receiver@example.com", socialId = "receiver1")
        val otherReceiver = createAndSaveMember(memberId = "other", email = "other@example.com", socialId = "other1")
        saveAt(6, receivedBy = otherReceiver)
        ids = listOf(saveAt(2), saveAt(5), saveAt(1), saveAt(4, isRead = true), saveAt(3))
    }

    @Test
    @DisplayName("알림 목록 조회 - created_at 순서가 id 순서와 달라도 읽음 여부와 상관없이 createdAt 최신순이다")
    fun `getNotifications - created_at이 id 순서와 다른 알림을 createdAt 최신순으로 돌려준다`() {
        requestPage(LIST_PATH, page = 0, size = 20)
            .body("data.content.id", contains(ids[1], ids[3], ids[4], ids[0], ids[2]))
    }

    @Test
    @DisplayName("알림 목록 조회 - size=2이면 첫 페이지는 최신 2건·last=false, 마지막 페이지는 가장 오래된 1건·last=true다")
    fun `getNotifications - size 2의 첫 페이지와 마지막 페이지 정보와 정렬 플래그를 돌려준다`() {
        requestPage(LIST_PATH, page = 0, size = 2)
            .pageInfo(first = true, last = false, numberOfElements = 2, totalElements = 5, totalPages = 3)
            .body("data.content.id", contains(ids[1], ids[3]))

        requestPage(LIST_PATH, page = 2, size = 2)
            .pageInfo(first = false, last = true, numberOfElements = 1, totalElements = 5, totalPages = 3)
            .body("data.content.id", contains(ids[2]))
    }

    @Test
    @DisplayName("읽지 않은 알림 목록 조회 - created_at 순서가 id 순서와 달라도 읽은 알림을 빼고 createdAt 최신순이다")
    fun `getUnreadNotifications - created_at이 id 순서와 다른 알림을 createdAt 최신순으로 돌려준다`() {
        requestPage(UNREAD_PATH, page = 0, size = 20)
            .body("data.content.id", contains(ids[1], ids[4], ids[0], ids[2]))
    }

    @Test
    @DisplayName("읽지 않은 알림 목록 조회 - size=3이면 첫 페이지는 최신 3건·last=false, 마지막 페이지는 가장 오래된 1건·last=true다")
    fun `getUnreadNotifications - size 3의 첫 페이지와 마지막 페이지 정보와 정렬 플래그를 돌려준다`() {
        requestPage(UNREAD_PATH, page = 0, size = 3)
            .pageInfo(first = true, last = false, numberOfElements = 3, totalElements = 4, totalPages = 2)
            .body("data.content.id", contains(ids[1], ids[4], ids[0]))

        requestPage(UNREAD_PATH, page = 1, size = 3)
            .pageInfo(first = false, last = true, numberOfElements = 1, totalElements = 4, totalPages = 2)
            .body("data.content.id", contains(ids[2]))
    }

    private fun saveAt(second: Long, isRead: Boolean = false, receivedBy: MemberJpaEntity = receiver): Int {
        val notification = notificationJpaRepository.save(
            NotificationJpaEntity(
                type = NotificationType.FEED_LIKE, sender = sender, receiver = receivedBy,
                content = "알림 $second", isRead = isRead
            )
        )
        jdbcTemplate.update(UPDATE_CREATED_AT, BASE_TIME.plusSeconds(second), notification.id)
        return notification.id!!.toInt()
    }

    private fun requestPage(path: String, page: Int, size: Int): ValidatableResponse =
        RestAssured.given()
            .header("Authorization", getBearerToken(receiver.id))
            .queryParam("page", page)
            .queryParam("size", size)
            .`when`()
            .get(path)
            .then()
            .statusCode(200)

    private fun ValidatableResponse.pageInfo(
        first: Boolean,
        last: Boolean,
        numberOfElements: Int,
        totalElements: Int,
        totalPages: Int
    ): ValidatableResponse = body("data.first", equalTo(first))
        .body("data.last", equalTo(last))
        .body("data.numberOfElements", equalTo(numberOfElements))
        .body("data.totalElements", equalTo(totalElements))
        .body("data.totalPages", equalTo(totalPages))
        .body("data.sort", equalTo(SORTED))
        .body("data.pageable.sort", equalTo(SORTED))

    private companion object {
        const val LIST_PATH = "/api/v1/notifications"
        const val UNREAD_PATH = "/api/v1/notifications/unread"
        const val UPDATE_CREATED_AT = "UPDATE notification SET created_at = ? WHERE id = ?"
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 3, 1, 10, 0, 0)
        val SORTED = mapOf("empty" to false, "sorted" to true, "unsorted" to false)
    }
}
