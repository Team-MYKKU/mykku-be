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
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Named.named
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("키워드 차단의 정규화·길이·개수 경계와 검사 순서 통합 테스트")
class KeywordBlockBoundaryControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var keywordBlockJpaRepository: KeywordBlockJpaRepository

    @Test
    @DisplayName("키워드 차단 - 앞뒤 공백과 대문자가 섞인 키워드는 앞뒤 공백을 지우고 소문자로 바꿔 201로 응답하고 그 값으로 저장한다")
    fun `blockKeyword - 정규화한 키워드로 응답하고 저장한다`() {
        val viewer = member("viewer")

        block(viewer, " SPOILER ")
            .statusCode(201)
            .body("data.keyword", equalTo("spoiler"))

        assertThat(storedKeywords(viewer)).containsExactly("spoiler")
    }

    @Test
    @DisplayName("키워드 차단 - ' SPOILER '를 차단한 뒤 대소문자만 다른 Spoiler를 다시 보내면 409 BL302이고 행은 spoiler 하나다")
    fun `blockKeyword - 대소문자만 다른 키워드를 다시 보내면 409 BL302다`() {
        val viewer = member("viewer")
        block(viewer, " SPOILER ").statusCode(201)

        block(viewer, "Spoiler")
            .statusCode(409)
            .body("code", equalTo(BlockErrorCode.KEYWORD_ALREADY_BLOCKED.code))

        assertThat(storedKeywords(viewer)).containsExactly("spoiler")
    }

    @Test
    @DisplayName("키워드 차단 해제 - 경로에 대문자 SPOILER를 보내도 저장된 spoiler를 지우고 200으로 응답한다")
    fun `unblockKeyword - 대문자로 보낸 키워드도 지운다`() {
        val viewer = member("viewer")
        saveKeywords(viewer, "spoiler")

        unblock(viewer, "SPOILER").statusCode(200)

        assertThat(storedKeywords(viewer)).isEmpty()
    }

    @Test
    @DisplayName("키워드 차단 해제 - 다른 회원만 차단한 키워드를 해제하면 404 BL003이고 그 회원의 행은 그대로다")
    fun `unblockKeyword - 내가 차단하지 않은 키워드는 404 BL003이다`() {
        val viewer = member("viewer")
        val other = member("other")
        saveKeywords(other, "spoiler")

        unblock(viewer, "spoiler")
            .statusCode(404)
            .body("code", equalTo(BlockErrorCode.KEYWORD_BLOCK_NOT_FOUND.code))

        assertThat(storedKeywords(other)).containsExactly("spoiler")
    }

    @Test
    @DisplayName("키워드 차단 - 앞뒤 공백을 합쳐 52자여도 공백을 지운 뒤 50자면 201이고 50자로 저장한다")
    fun `blockKeyword - 정규화 후 50자는 201이다`() {
        val viewer = member("viewer")
        val keyword = "k".repeat(50)

        block(viewer, " $keyword ")
            .statusCode(201)
            .body("data.keyword", equalTo(keyword))

        assertThat(storedKeywords(viewer)).containsExactly(keyword)
    }

    @Test
    @DisplayName("키워드 차단 - 앞뒤 공백을 지운 뒤 51자면 400 BL102이고 저장하지 않는다")
    fun `blockKeyword - 정규화 후 51자는 400 BL102다`() {
        val viewer = member("viewer")

        block(viewer, " ${"k".repeat(51)} ")
            .statusCode(400)
            .body("code", equalTo(BlockErrorCode.KEYWORD_TOO_LONG.code))

        assertThat(storedKeywords(viewer)).isEmpty()
    }

    @Test
    @DisplayName("키워드 차단 - 공백만 60자인 키워드는 50자를 넘어도 앞뒤 공백을 지운 빈 값으로 봐 BL102가 아니라 400 BL103이다")
    fun `blockKeyword - 50자를 넘는 공백만 있는 키워드는 400 BL103이다`() {
        val viewer = member("viewer")

        block(viewer, " ".repeat(60))
            .statusCode(400)
            .body("code", equalTo(BlockErrorCode.KEYWORD_EMPTY.code))

        assertThat(storedKeywords(viewer)).isEmpty()
    }

    @Test
    @DisplayName("키워드 차단 - 99개를 가진 회원의 100번째 키워드는 201이고 101번째는 400 BL104이며 100개가 남는다")
    fun `blockKeyword - 100개까지 등록하고 101번째는 400 BL104다`() {
        val viewer = member("viewer")
        saveKeywords(viewer, *numberedKeywords(99))

        block(viewer, "keyword100").statusCode(201)
        block(viewer, "keyword101")
            .statusCode(400)
            .body("code", equalTo(BlockErrorCode.KEYWORD_LIMIT_EXCEEDED.code))

        assertThat(storedKeywords(viewer)).hasSize(100).contains("keyword100").doesNotContain("keyword101")
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @MethodSource("inputsCheckedBeforeLimit")
    @DisplayName("키워드 차단 - 100개를 가진 회원도 빈 값·길이·중복 검사를 개수 제한보다 먼저 받아 그 코드로 거절되고 100개 그대로다")
    fun `blockKeyword - 100개 상태에서도 개수 제한보다 앞선 검사의 코드로 거절한다`(keyword: String, expected: BlockErrorCode) {
        val viewer = member("viewer")
        saveKeywords(viewer, *numberedKeywords(100))

        block(viewer, keyword)
            .statusCode(expected.status.value())
            .body("code", equalTo(expected.code))

        assertThat(storedKeywords(viewer)).hasSize(100)
    }

    @Test
    @DisplayName("키워드 차단 - 다른 회원이 100개를 가졌고 그중 같은 키워드가 있어도 내 중복·개수 검사에 들어가지 않아 201이다")
    fun `blockKeyword - 다른 회원의 키워드는 내 중복·개수 검사에 들어가지 않는다`() {
        val viewer = member("viewer")
        val other = member("other")
        saveKeywords(other, *numberedKeywords(100))

        block(viewer, "keyword1").statusCode(201)

        assertThat(storedKeywords(viewer)).containsExactly("keyword1")
        assertThat(storedKeywords(other)).hasSize(100)
    }

    private fun member(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = "$memberId-social")

    private fun block(viewer: MemberJpaEntity, keyword: String): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .contentType(ContentType.JSON)
            .body(BlockKeywordRequest(keyword = keyword))
            .`when`()
            .post("/api/v1/blocks/keywords")
            .then()

    private fun unblock(viewer: MemberJpaEntity, keyword: String): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .delete("/api/v1/blocks/keywords/{keyword}", keyword)
            .then()

    private fun numberedKeywords(count: Int): Array<String> = Array(count) { "keyword${it + 1}" }

    private fun saveKeywords(owner: MemberJpaEntity, vararg keywords: String) {
        keywordBlockJpaRepository.saveAll(keywords.map { KeywordBlockJpaEntity(member = owner, keyword = it) })
    }

    private fun storedKeywords(owner: MemberJpaEntity): List<String> =
        keywordBlockJpaRepository.findKeywordsByMemberId(owner.id)

    companion object {
        @JvmStatic
        fun inputsCheckedBeforeLimit(): List<Arguments> = listOf(
            Arguments.of(named("공백만 BL103", "   "), BlockErrorCode.KEYWORD_EMPTY),
            Arguments.of(named("정규화 후 51자 BL102", "k".repeat(51)), BlockErrorCode.KEYWORD_TOO_LONG),
            Arguments.of(named("이미 차단한 키워드 BL302", "keyword1"), BlockErrorCode.KEYWORD_ALREADY_BLOCKED),
            Arguments.of(named("대소문자·앞뒤 공백만 다른 기존 키워드 BL302", " KEYWORD1 "), BlockErrorCode.KEYWORD_ALREADY_BLOCKED)
        )
    }
}
