package com.example.mykku.common.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.common.exception.ErrorCodeRegistry
import com.example.mykku.fannote.exception.FanNoteErrorCode
import com.example.mykku.role.exception.RoleErrorCode
import io.restassured.RestAssured
import io.restassured.path.json.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("에러 코드 조회 API 테스트")
class ErrorCodeControllerTest : BaseControllerTest() {

    @Test
    @DisplayName("도메인 목록은 레지스트리에 등록된 도메인 키 18개를 String 자연 순서로 돌려준다")
    fun `도메인 목록은 레지스트리 도메인 키를 자연 순서로 돌려준다`() {
        val registeredDomains = ErrorCodeRegistry.getAllErrorCodes().map { it.domain }.distinct()

        val domains = getData("/api/error-codes/domains").getList<String>("data")

        assertThat(domains).hasSize(18)
        assertThat(domains).containsExactlyElementsOf(registeredDomains.sorted())
    }

    @Test
    @DisplayName("도메인별 목록은 code 오름차순이 아니라 enum 선언 순서다 (role은 RL105가 RL103보다 앞)")
    fun `도메인별 목록은 enum 선언 순서다`() {
        val declaredCodes = RoleErrorCode.entries.map { it.code }
        assertThat(declaredCodes.indexOf(RoleErrorCode.ROLE_NAME_IS_AWARD_CONDITION_KEY.code))
            .isLessThan(declaredCodes.indexOf(RoleErrorCode.MEMBER_ROLE_ALREADY_EXISTS.code))

        val items = itemsOf("role")

        assertThat(items).containsExactlyElementsOf(RoleErrorCode.entries.map { itemOf("role", it) })
    }

    @Test
    @DisplayName("없는 도메인 키는 404가 아니라 200과 빈 배열을 돌려준다")
    fun `없는 도메인 키는 빈 배열이다`() {
        assertThat(itemsOf("notifications")).isEmpty()
    }

    @Test
    @DisplayName("도메인 키는 대소문자를 구분한다 (fanNote는 덕질노트 에러 코드, fannote는 빈 배열)")
    fun `도메인 키는 대소문자를 구분한다`() {
        assertThat(itemsOf("fanNote")).containsExactlyElementsOf(FanNoteErrorCode.entries.map { itemOf("fanNote", it) })
        assertThat(itemsOf("fannote")).isEmpty()
    }

    private fun itemsOf(domain: String): List<List<Any>> {
        val items = getData("/api/error-codes/$domain").getList<Map<String, Any>>("data")
        return items.map { item -> ITEM_FIELDS.map { item.getValue(it) } }
    }

    private fun itemOf(domain: String, errorCode: DomainErrorCode): List<Any> {
        return listOf(errorCode.code, domain, errorCode.name, errorCode.status.value(), errorCode.message)
    }

    private fun getData(path: String): JsonPath {
        return RestAssured.given()
            .`when`()
            .get(path)
            .then()
            .statusCode(200)
            .extract()
            .jsonPath()
    }

    companion object {
        private val ITEM_FIELDS = listOf("code", "domain", "name", "status", "message")
    }
}
