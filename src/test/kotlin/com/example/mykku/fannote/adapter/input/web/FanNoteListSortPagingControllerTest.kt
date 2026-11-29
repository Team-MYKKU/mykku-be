package com.example.mykku.fannote.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("덕질노트 목록의 고정 정렬(제작일 내림차순)과 size=1 페이지 경계 통합 테스트")
class FanNoteListSortPagingControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @BeforeEach
    fun saveFanNotes() {
        saveFanNote("덕질노트 C", LocalDate.of(2024, 3, 10))
        saveFanNote("덕질노트 A", LocalDate.of(2024, 1, 5))
        saveFanNote("덕질노트 B", LocalDate.of(2024, 5, 20))
    }

    @Test
    @DisplayName("덕질노트 목록 조회 - sort 없는 URL은 제작일 내림차순이고 data.sort.sorted=true다")
    fun `getFanNoteList - sort 없이 요청하면 제작일 내림차순이다`() {
        getFanNotes(mapOf("page" to "0", "size" to "20"))
            .statusCode(200)
            .body("data.content.title", contains("덕질노트 B", "덕질노트 C", "덕질노트 A"))
            .body("data.content.productionDate", contains("2024-05-20", "2024-03-10", "2024-01-05"))
            .body("data.sort.sorted", equalTo(true))
    }

    @Test
    @DisplayName("덕질노트 목록 조회 - sort=title,asc는 무시해 제작일 내림차순·data.sort.sorted=true이고 본문이 sort 없는 요청과 같다")
    fun `getFanNoteList - sort 파라미터는 무시한다`() {
        val withoutSort = getFanNotes(mapOf("page" to "0", "size" to "20")).statusCode(200).extract().asString()

        getFanNotes(mapOf("page" to "0", "size" to "20", "sort" to "title,asc"))
            .statusCode(200)
            .body("data.content.title", contains("덕질노트 B", "덕질노트 C", "덕질노트 A"))
            .body("data.sort.sorted", equalTo(true))
            .body(equalTo(withoutSort))
    }

    @Test
    @DisplayName("덕질노트 목록 조회 - size=1의 page=0은 제작일이 가장 늦은 1건이고 totalElements 3·totalPages 3·last=false다")
    fun `getFanNoteList - size 1의 첫 페이지`() {
        getFanNotes(mapOf("page" to "0", "size" to "1"))
            .statusCode(200)
            .body("data.content.title", contains("덕질노트 B"))
            .body("data.number", equalTo(0))
            .body("data.totalElements", equalTo(3))
            .body("data.totalPages", equalTo(3))
            .body("data.first", equalTo(true))
            .body("data.last", equalTo(false))
    }

    @Test
    @DisplayName("덕질노트 목록 조회 - size=1의 page=1은 제작일이 두 번째로 늦은 1건이고 totalPages 3·last=false다")
    fun `getFanNoteList - size 1의 둘째 페이지`() {
        getFanNotes(mapOf("page" to "1", "size" to "1"))
            .statusCode(200)
            .body("data.content.title", contains("덕질노트 C"))
            .body("data.number", equalTo(1))
            .body("data.totalElements", equalTo(3))
            .body("data.totalPages", equalTo(3))
            .body("data.first", equalTo(false))
            .body("data.last", equalTo(false))
    }

    @Test
    @DisplayName("덕질노트 목록 조회 - size=1에서 범위 밖 page=5는 200에 content []·number 5·totalElements 3·totalPages 3·last=true다")
    fun `getFanNoteList - 범위 밖 page는 빈 content를 준다`() {
        getFanNotes(mapOf("page" to "5", "size" to "1"))
            .statusCode(200)
            .body("data.content", empty<Any>())
            .body("data.number", equalTo(5))
            .body("data.numberOfElements", equalTo(0))
            .body("data.totalElements", equalTo(3))
            .body("data.totalPages", equalTo(3))
            .body("data.empty", equalTo(true))
            .body("data.first", equalTo(false))
            .body("data.last", equalTo(true))
    }

    private fun saveFanNote(title: String, productionDate: LocalDate): FanNoteJpaEntity =
        fanNoteJpaRepository.save(
            FanNoteJpaEntity(
                title = title,
                subtitle = null,
                content = "$title 내용",
                productionDate = productionDate,
                coverImageUrl = null
            )
        )

    private fun getFanNotes(params: Map<String, String>): ValidatableResponse =
        RestAssured.given()
            .queryParams(params)
            .`when`()
            .get("/api/v1/fan-notes")
            .then()
}
