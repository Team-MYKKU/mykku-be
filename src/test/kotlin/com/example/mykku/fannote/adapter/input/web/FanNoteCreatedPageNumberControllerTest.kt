package com.example.mykku.fannote.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNotePageJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNotePageJpaRepository
import com.example.mykku.util.MultipartParts.image
import com.example.mykku.util.MultipartParts.text
import io.restassured.RestAssured
import io.restassured.specification.MultiPartSpecification
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("관리자 API로 만든 덕질노트의 공개 상세 pageNumber 통합 테스트")
class FanNoteCreatedPageNumberControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var fanNotePageJpaRepository: FanNotePageJpaRepository

    @Test
    @DisplayName("덕질노트 상세 조회 - 관리자 생성 API에 페이지 이미지 3장을 올리면 공개 상세 pages[].pageNumber가 1·2·3이고 올린 순서의 이미지다")
    fun `관리자 생성 덕질노트의 공개 상세 pageNumber는 1부터 올린 순서대로 이어진다`() {
        saveDecoyFanNoteWithPages()
        val fanNoteId = createFanNoteAsAdmin(List(3) { image("pageImages", "page-$it.png") })
        val uploadedPageUrls = testImageUploadService.uploadedUrls

        RestAssured.given()
            .`when`()
            .get("/api/v1/fan-notes/{fanNoteId}", fanNoteId)
            .then()
            .statusCode(200)
            .body("data.id", equalTo(fanNoteId.toInt()))
            .body("data.pages.pageNumber", contains(1, 2, 3))
            .body("data.pages.imageUrl", contains(*uploadedPageUrls.toTypedArray()))
    }

    private fun createFanNoteAsAdmin(pageImages: List<MultiPartSpecification>): Long {
        var spec = RestAssured.given()
            .sessionId(getAdminSessionId())
            .contentType("multipart/form-data")
        val parts = listOf(text("title", "페이지 번호 덕질노트"), text("productionDate", "2024-02-01")) + pageImages
        parts.forEach { spec = spec.multiPart(it) }
        return spec.`when`().post("/admin/api/v1/fannotes")
            .then().statusCode(200)
            .extract().path<Int>("data.id").toLong()
    }

    private fun saveDecoyFanNoteWithPages() {
        val decoy = fanNoteJpaRepository.save(
            FanNoteJpaEntity(
                title = "미끼 덕질노트",
                subtitle = null,
                content = null,
                productionDate = LocalDate.of(2024, 1, 1),
                coverImageUrl = null
            )
        )
        listOf(7, 8).forEach { number ->
            fanNotePageJpaRepository.save(
                FanNotePageJpaEntity(pageNumber = number, imageUrl = "$DECOY_URL/$number.jpg", fanNote = decoy)
            )
        }
    }

    companion object {
        private const val DECOY_URL = "https://test-bucket.s3.amazonaws.com/decoy"
    }
}
