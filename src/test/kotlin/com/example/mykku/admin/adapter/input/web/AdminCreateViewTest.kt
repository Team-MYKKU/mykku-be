package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("어드민 생성 화면 통합 테스트")
class AdminCreateViewTest : BaseControllerTest() {

    @ParameterizedTest(name = "{displayName} [{0}]")
    @CsvSource(
        "/admin/board/create, 게시판 생성 - MyKKU Admin, boardForm, /admin/board",
        "/admin/contest/create, 콘테스트 생성 - MyKKU Admin, contestForm, /admin/contest",
        "/admin/fannote/create, 덕질 노트 생성 - MyKKU Admin, fanNoteForm, /admin/fannote",
        "/admin/dailymessage/create, 데일리 메시지 생성 - MyKKU Admin, createForm, /admin/dailymessage",
        "/admin/notice/create, 공지사항 생성 - MyKKU Admin, noticeForm, /admin/notice"
    )
    @DisplayName("생성 화면은 관리자 세션으로 200 HTML을 그리고 화면 제목과 입력 폼을 담으며 사이드바에서 그 메뉴만 활성화한다")
    fun `createPage - 렌더링과 활성 메뉴`(path: String, pageTitle: String, formId: String, menuHref: String) {
        val html = RestAssured.given()
            .sessionId(getAdminSessionId())
            .redirects().follow(false)
            .`when`()
            .get(path)
            .then()
            .statusCode(200)
            .contentType(containsString("text/html"))
            .body(containsString("<title>$pageTitle</title>"))
            .body(containsString("<form id=\"$formId\">"))
            .extract().asString()

        assertThat(ACTIVE_MENU.findAll(html).map { it.groupValues[1] }.toList()).containsExactly(menuHref)
    }

    companion object {
        private val ACTIVE_MENU = Regex("class=\"nav-link active\" href=\"([^\"]+)\"")
    }
}
