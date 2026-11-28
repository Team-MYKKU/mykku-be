package com.example.mykku.contest.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestImageJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestImageJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import io.restassured.RestAssured
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDateTime

@DisplayName("ContestController 상세 images 정렬 통합 테스트")
class ContestDetailImageOrderControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestImageJpaRepository: ContestImageJpaRepository

    @Test
    @DisplayName("현재 동작(지금 API 쓰기 경로로는 생기지 않는 상태) - 저장 순서가 orderIndex 역순이어도 images[]는 orderIndex 오름차순이다")
    fun `getContestDetail - 현재 동작 - 지금 API 쓰기 경로로는 생기지 않는 상태 - images는 orderIndex 오름차순이다`() {
        val member = createAndSaveMember()
        val contest = saveContest()
        saveImages(contest, "after.jpg" to 2, "detail.jpg" to 1, "cover.jpg" to 0)

        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .`when`()
            .get("/api/v1/contests/{contestId}", contest.id)
            .then()
            .statusCode(200)
            .body("data.images.orderIndex", contains(0, 1, 2))
            .body("data.images.url", contains(imageUrl("cover.jpg"), imageUrl("detail.jpg"), imageUrl("after.jpg")))
            .body("data.thumbnailUrl", equalTo(THUMBNAIL_URL))
            .body("data.images.url", not(hasItem(THUMBNAIL_URL)))
    }

    private fun saveContest(): ContestJpaEntity {
        val contest = ContestJpaEntity(
            title = "이미지 정렬 공모전",
            startedAt = LocalDateTime.now().minusDays(1),
            expiredAt = LocalDateTime.now().plusDays(7),
            thumbnailUrl = THUMBNAIL_URL
        )
        return contestJpaRepository.save(contest)
    }

    private fun saveImages(contest: ContestJpaEntity, vararg images: Pair<String, Int>) {
        images.forEach { (name, orderIndex) ->
            val image = ContestImageJpaEntity(url = imageUrl(name), orderIndex = orderIndex, contest = contest)
            contestImageJpaRepository.save(image)
        }
    }

    private fun imageUrl(name: String): String = "$BUCKET_URL/contest-images/$name"

    companion object {
        private const val BUCKET_URL = "https://test-bucket.s3.amazonaws.com"
        private const val THUMBNAIL_URL = "$BUCKET_URL/contest-thumbnails/thumbnail.jpg"
    }
}
