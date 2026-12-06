package com.example.mykku.block.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.KeywordBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.KeywordBlockJpaRepository
import com.example.mykku.block.exception.BlockErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("키워드 차단 등록·해제의 정규화(Kotlin trim·lowercase)와 해제 경로의 검증 없음 현재 동작 통합 테스트 (MAINT-09)")
class KeywordNormalizationControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var keywordBlockJpaRepository: KeywordBlockJpaRepository

    private lateinit var viewer: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        viewer = createAndSaveMember(memberId = "viewer", email = "viewer@example.com", socialId = "viewer-social")
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["\u00A0SPOILER\u00A0", "\u3000Spoiler\u3000", "\u00A0 SPOILER \u3000"])
    @DisplayName("현재 동작 - 앞뒤 NBSP·전각 공백도 지우고 소문자로 바꿔 201로 저장한다")
    fun `blockKeyword - 현재 동작 - NBSP와 전각 공백을 지우고 소문자로 저장한다`(keyword: String) {
        register(keyword)
            .statusCode(201)
            .body("data.keyword", equalTo("spoiler"))

        assertThat(storedKeywords()).containsExactly("spoiler")
    }

    @Test
    @DisplayName("현재 동작 - '\u0130' 25개는 소문자로 바꾸면 50자가 되어 201이고 26개는 52자가 되어 400 BL102다")
    fun `blockKeyword - 현재 동작 - 소문자로 바꾼 뒤의 길이로 검사한다`() {
        register("\u0130".repeat(25))
            .statusCode(201)
            .body("data.keyword", equalTo("i\u0307".repeat(25)))
        register("\u0130".repeat(26))
            .statusCode(400)
            .body("code", equalTo(BlockErrorCode.KEYWORD_TOO_LONG.code))

        assertThat(storedKeywords()).containsExactly("i\u0307".repeat(25))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @MethodSource("invalidKeywords")
    @DisplayName("현재 동작 - 해제는 빈 값이나 정규화 후 51자 키워드도 검증하지 않고 내 키워드에 없으니 404 BL003이다")
    fun `unblockKeyword - 현재 동작 - 빈 값과 51자 키워드도 400이 아니라 404 BL003이다`(keyword: String) {
        saveKeyword("spoiler")

        unblock(keyword)
            .statusCode(404)
            .body("code", equalTo(BlockErrorCode.KEYWORD_BLOCK_NOT_FOUND.code))

        assertThat(storedKeywords()).containsExactly("spoiler")
    }

    @Test
    @DisplayName("현재 동작 - 해제도 앞뒤 NBSP·전각 공백을 지우고 소문자로 바꿔 비교해 저장된 키워드를 200으로 지운다")
    fun `unblockKeyword - 현재 동작 - NBSP와 전각 공백을 지우고 소문자로 바꿔 지운다`() {
        saveKeyword("spoiler")

        unblock("\u00A0SPOILER\u3000").statusCode(200)

        assertThat(storedKeywords()).isEmpty()
    }

    @Test
    @DisplayName(
        "현재 동작 - 정규화는 trim·lowercase뿐이고 NFC·NFKC를 하지 않아 분해형 café(e + U+0301)는 5자 그대로, " +
            "전각 대문자 ＡＢＣ는 전각 소문자 ａｂｃ로만 바뀌어 저장되고 목록에 그 값으로 나온다"
    )
    fun `blockKeyword - 현재 동작 - 분해형과 전각 문자를 NFC·NFKC로 바꾸지 않는다`() {
        register(DECOMPOSED_CAFE).statusCode(201).body("data.keyword", equalTo(DECOMPOSED_CAFE))
        register(FULL_WIDTH_UPPER).statusCode(201).body("data.keyword", equalTo(FULL_WIDTH_LOWER))

        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .get("/api/v1/blocks/keywords")
            .then()
            .statusCode(200)
            .body("data.blocks.keyword", containsInAnyOrder(DECOMPOSED_CAFE, FULL_WIDTH_LOWER))
        assertThat(storedKeywords()).containsExactlyInAnyOrder(DECOMPOSED_CAFE, FULL_WIDTH_LOWER)
        assertThat(DECOMPOSED_CAFE).hasSize(5)
    }

    private fun register(keyword: String): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .contentType(ContentType.JSON)
            .body(BlockKeywordRequest(keyword = keyword))
            .`when`()
            .post("/api/v1/blocks/keywords")
            .then()

    private fun unblock(keyword: String): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .delete("/api/v1/blocks/keywords/{keyword}", keyword)
            .then()

    private fun saveKeyword(keyword: String) {
        keywordBlockJpaRepository.save(KeywordBlockJpaEntity(member = viewer, keyword = keyword))
    }

    private fun storedKeywords(): List<String> = keywordBlockJpaRepository.findKeywordsByMemberId(viewer.id)

    private companion object {
        const val DECOMPOSED_CAFE = "cafe\u0301"
        const val FULL_WIDTH_UPPER = "\uFF21\uFF22\uFF23"
        const val FULL_WIDTH_LOWER = "\uFF41\uFF42\uFF43"

        @JvmStatic
        fun invalidKeywords(): List<String> = listOf("   ", "\u00A0\u3000", " " + "k".repeat(51) + " ")
    }
}
