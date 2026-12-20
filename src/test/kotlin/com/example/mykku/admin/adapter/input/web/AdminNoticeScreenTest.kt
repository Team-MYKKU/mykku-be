package com.example.mykku.admin.adapter.input.web

import com.example.mykku.notice.domain.vo.NoticeStatus
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("어드민 공지사항 화면 렌더링 테스트(목록·작성·수정, 사이드바·대시보드)")
class AdminNoticeScreenTest : BaseAdminScreenTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var sessionId: String

    @BeforeEach
    fun setUp() {
        sessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("목록 - id 내림차순 행마다 상태·고정 배지, 게시 시각(없으면 -)·작성 시각과 지금 상태를 뺀 두 전환 버튼이 있고 공지사항 메뉴만 활성이다")
    fun `목록 - 행과 배지`() {
        val draft = saveNotice("비공개 초안", status = NoticeStatus.DRAFT, publishedAt = null, pinned = false).id!!
        val published = saveNotice("게시 공지").id!!
        setTimes(published, createdAt = "2026-11-30 08:15:00", updatedAt = "2026-12-05 11:22:33")

        val html = renderScreen(sessionId, "/admin/notice")

        assertThat(ROW_ID.findAll(html).map { it.groupValues[1].toLong() }.toList()).containsExactly(published, draft)
        assertThat(rowOf(html, published)).contains("게시 중", "pinned-badge", "href=\"/admin/notice/$published/edit\"")
        assertThat(targets(rowOf(html, published))).containsExactly("TESTER_ONLY" to "테스터만", "DRAFT" to "비공개로")
        assertThat(rowOf(html, draft)).contains("비공개").doesNotContain("pinned-badge", "게시 중")
        assertThat(targets(rowOf(html, draft))).containsExactly("PUBLISHED" to "게시", "TESTER_ONLY" to "테스터만")
        assertThat(timeCells(html, published)).containsExactly("2026-12-01 10:00", "2026-11-30 08:15")
        assertThat(timeCells(html, draft).first()).isEqualTo("-")
        assertThat(html).contains("총 2건")
        assertThat(ACTIVE_MENU.findAll(html).map { it.groupValues[1] }.toList()).containsExactly("/admin/notice")
    }

    @Test
    @DisplayName("목록 - 테스터만 공지는 '테스터만' 배지와 게시·비공개 버튼이고, 게시한 적 없으면 게시 시각이 -다")
    fun `목록 - 테스터만 공지`() {
        val tester = saveNotice("테스터 공지", status = NoticeStatus.TESTER_ONLY, publishedAt = null, pinned = false).id!!

        val row = rowOf(renderScreen(sessionId, "/admin/notice"), tester)

        assertThat(row).contains("status-badge\">테스터만<").doesNotContain("게시 중", "pinned-badge")
        assertThat(targets(row)).containsExactly("PUBLISHED" to "게시", "DRAFT" to "비공개로")
        assertThat(PUBLISHED_AT_CELL.find(row)!!.groupValues[1]).isEqualTo("-")
    }

    @Test
    @DisplayName("목록 - 공지가 없으면 빈 안내와 보이는 고정 0개를 보이고 페이지 이동·경고가 없다")
    fun `목록 - 빈 상태`() {
        val html = renderScreen(sessionId, "/admin/notice")

        assertThat(html).contains("id=\"notice-empty\"", "등록된 공지사항이 없습니다", "총 0건")
            .contains("id=\"visible-pinned-count\">0개<")
            .doesNotContain("notice-pagination", "notice-row", "id=\"pinned-warning\"")
    }

    @Test
    @DisplayName("목록 - 보이는 고정 수는 비공개·미래 게시 고정을 세지 않고, 3개까지는 경고가 없으며 4개부터 경고 문구가 보인다")
    fun `목록 - 보이는 고정 수와 경고`() {
        repeat(3) { saveNotice("고정 $it") }
        saveNotice("비공개 고정", status = NoticeStatus.DRAFT, publishedAt = null)
        saveNotice("테스터만 고정", status = NoticeStatus.TESTER_ONLY, publishedAt = NOTICE_PUBLISHED_AT)
        insertFuturePinned()
        assertThat(renderScreen(sessionId, "/admin/notice")).contains("id=\"visible-pinned-count\">3개<")
            .contains("게시 중인 고정 공지만 셉니다(테스터만 공지 제외).")
            .doesNotContain("id=\"pinned-warning\"")

        saveNotice("넷째 고정")
        val html = renderScreen(sessionId, "/admin/notice")

        assertThat(html).contains("id=\"visible-pinned-count\">4개<", "id=\"pinned-warning\"", "alert-warning")
            .contains("고정 공지가 3개를 넘었습니다")
    }

    @Test
    @DisplayName("목록 - 마지막 페이지를 넘은 page는 빈 목록이고 페이지 번호는 있는 페이지만 그리며 다음은 꺼진다")
    fun `목록 - 범위 밖 page`() {
        repeat(3) { saveNotice("공지 $it", pinned = false) }

        val html = renderPage("/admin/notice?page=10&size=2")

        assertThat(html).contains("id=\"notice-empty\"", "총 3건", "id=\"notice-pagination\"")
        assertThat(PAGE_NUMBER.findAll(html).map { it.groupValues[1] }.toList()).containsExactly("1", "2")
        assertThat(html).containsPattern("<li class=\"page-item disabled\">\\s*<a class=\"page-link\"[^>]*>다음</a>")
    }

    @Test
    @DisplayName("목록 - 제목의 태그와 따옴표는 표의 글자와 버튼 data 속성 모두에서 이스케이프된다")
    fun `목록 - 이스케이프`() {
        saveNotice(ATTRIBUTE_PAYLOAD)
        saveNotice(ELEMENT_PAYLOAD)

        val html = renderScreen(sessionId, "/admin/notice")

        assertThat(html).contains(">$ESCAPED_ELEMENT</a>", "data-notice-title=\"$ESCAPED_ATTRIBUTE\"")
            .doesNotContain(ELEMENT_PAYLOAD, ATTRIBUTE_PAYLOAD)
    }

    @Test
    @DisplayName("작성 화면 - 속성 없는 noticeForm에 제목 100자·본문 10,000자 상한, 고정 체크와 비공개 저장·테스터에게만 저장·게시 저장 버튼이 있다")
    fun `작성 화면`() {
        val html = renderScreen(sessionId, "/admin/notice/create")

        assertThat(html).contains("<form id=\"noticeForm\">", "id=\"notice-title\" maxlength=\"100\"")
            .contains("id=\"notice-content\" rows=\"14\" maxlength=\"10000\"", "id=\"notice-pinned\"")
            .contains("id=\"save-draft-button\" data-status=\"DRAFT\"")
            .contains("id=\"save-tester-button\" data-status=\"TESTER_ONLY\"")
            .contains("id=\"save-publish-button\" data-status=\"PUBLISHED\"")
            .contains("SAVED_TEXTS.hasOwnProperty(button.dataset.status) ? button.dataset.status : 'DRAFT'")
    }

    @Test
    @DisplayName("수정 화면 - 제목·본문(앞 줄바꿈 포함)·고정을 미리 채우고 상태·게시 시각·마지막 수정 시각과 전환 버튼, 숫자 id를 그린다")
    fun `수정 화면 - 미리 채움`() {
        val notice = saveNotice("점검 안내", content = "\n첫 줄은 비었다\n둘째 줄")
        setTimes(notice.id!!, createdAt = "2026-11-30 08:15:00", updatedAt = "2026-12-05 11:22:33")

        val html = renderScreen(sessionId, "/admin/notice/${notice.id}/edit")

        assertThat(html).contains("id=\"notice-title\" maxlength=\"100\" value=\"점검 안내\"", "checked=\"checked\"")
            .contains("id=\"notice-status-badge\">게시 중<")
            .contains("id=\"notice-published-at\">2026-12-01 10:00:00<")
            .contains("id=\"notice-created-at\">2026-11-30 08:15:00<", "id=\"notice-updated-at\">2026-12-05 11:22:33<")
            .contains("const noticeId = ${notice.id};", "<form id=\"edit-form\">", "id=\"submit-button\"")
        assertThat(TEXTAREA.find(html)!!.groupValues[1]).isEqualTo("\n\n첫 줄은 비었다\n둘째 줄")
        assertThat(editTargets(html)).containsExactly("TESTER_ONLY" to "테스터에게만 보이기", "DRAFT" to "비공개로 내리기")
    }

    @Test
    @DisplayName("수정 화면 - 게시한 적 없는 테스터만 공지는 '테스터만' 배지와 '게시한 적 없음', 게시·비공개 버튼이고 안내에 게시 시각 규칙이 있다")
    fun `수정 화면 - 테스터만`() {
        val notice = saveNotice("테스터 공지", status = NoticeStatus.TESTER_ONLY, publishedAt = null, pinned = false)

        val html = renderScreen(sessionId, "/admin/notice/${notice.id}/edit")

        assertThat(html).contains("id=\"notice-status-badge\">테스터만<", "id=\"notice-published-at\">게시한 적 없음<")
            .contains("테스터만 상태에서는 게시 시각이 정해지지 않습니다.")
        assertThat(editTargets(html)).containsExactly("PUBLISHED" to "게시하기", "DRAFT" to "비공개로 내리기")
    }

    @Test
    @DisplayName("수정 화면 - 게시한 적 없는 비공개 공지는 '게시한 적 없음'과 게시 버튼이고 고정 체크가 비어 있다")
    fun `수정 화면 - 게시한 적 없는 비공개`() {
        val notice = saveNotice("초안", status = NoticeStatus.DRAFT, publishedAt = null, pinned = false)

        val html = renderScreen(sessionId, "/admin/notice/${notice.id}/edit")

        assertThat(html).contains("id=\"notice-published-at\">게시한 적 없음<", "id=\"notice-status-badge\">비공개<")
            .doesNotContain("checked=\"checked\"")
        assertThat(editTargets(html)).containsExactly("PUBLISHED" to "게시하기", "TESTER_ONLY" to "테스터에게만 보이기")
    }

    @Test
    @DisplayName("수정 화면 - 제목은 value 속성에서, 본문은 textarea 글자에서 이스케이프된다")
    fun `수정 화면 - 이스케이프`() {
        val notice = saveNotice(ATTRIBUTE_PAYLOAD, content = ELEMENT_PAYLOAD)

        val html = renderScreen(sessionId, "/admin/notice/${notice.id}/edit")

        assertThat(html).contains("value=\"$ESCAPED_ATTRIBUTE\"")
            .doesNotContain(ELEMENT_PAYLOAD, ATTRIBUTE_PAYLOAD)
        assertThat(TEXTAREA.find(html)!!.groupValues[1]).isEqualTo("\n$ESCAPED_ELEMENT")
    }

    @Test
    @DisplayName("사이드바(신고 뒤)와 대시보드 카드에 공지사항 링크가 있다")
    fun `사이드바와 대시보드`() {
        val html = renderScreen(sessionId, "/admin")

        val sidebar = html.substringAfter("<nav class=\"sidebar\">").substringBefore("</nav>")
        assertThat(sidebar.indexOf("href=\"/admin/notice\"")).isGreaterThan(sidebar.indexOf("href=\"/admin/report\""))
        assertThat(sidebar).contains("bi-megaphone", "공지사항")
        assertThat(html.substringAfter("</nav>")).contains("<a href=\"/admin/notice\" class=\"text-decoration-none\">")
    }

    private fun renderPage(pathWithQuery: String): String {
        return RestAssured.given().sessionId(sessionId).redirects().follow(false)
            .`when`().get(pathWithQuery)
            .then().statusCode(200).contentType(HTML_UTF8)
            .extract().asString()
    }

    private fun insertFuturePinned() {
        jdbcTemplate.update(
            "INSERT INTO notice (title, content, status, is_pinned, published_at, created_at, updated_at) " +
                "VALUES ('미래 고정', '본문', 'PUBLISHED', TRUE, DATE_ADD(NOW(6), INTERVAL 1 DAY), NOW(6), NOW(6))"
        )
    }

    private fun setTimes(noticeId: Long, createdAt: String, updatedAt: String) {
        jdbcTemplate.update(
            "UPDATE notice SET created_at = ?, updated_at = ? WHERE id = ?", createdAt, updatedAt, noticeId
        )
    }

    private fun timeCells(html: String, noticeId: Long): List<String> {
        val row = rowOf(html, noticeId)
        return listOf(PUBLISHED_AT_CELL, CREATED_AT_CELL).map { it.find(row)!!.groupValues[1] }
    }

    private fun targets(row: String): List<Pair<String, String>> =
        LIST_TARGET.findAll(row).map { it.groupValues[1] to it.groupValues[2] }.toList()

    private fun editTargets(html: String): List<Pair<String, String>> =
        EDIT_TARGET.findAll(html).map { it.groupValues[1] to it.groupValues[2] }.toList()

    private fun rowOf(html: String, noticeId: Long): String {
        val start = html.indexOf("data-notice-row=\"$noticeId\"")
        return html.substring(start, html.indexOf("</tr>", start))
    }

    private companion object {
        const val ELEMENT_PAYLOAD = "<script>alert(1)</script>"
        const val ESCAPED_ELEMENT = "&lt;script&gt;alert(1)&lt;/script&gt;"
        const val ATTRIBUTE_PAYLOAD = "\"><script>alert(2)</script>"
        const val ESCAPED_ATTRIBUTE = "&quot;&gt;&lt;script&gt;alert(2)&lt;/script&gt;"
        val ROW_ID = Regex("data-notice-row=\"(\\d+)\"")
        val ACTIVE_MENU = Regex("class=\"nav-link active\" href=\"([^\"]+)\"")
        val PUBLISHED_AT_CELL = Regex("class=\"notice-published-at text-nowrap\">([^<]*)</td>")
        val CREATED_AT_CELL = Regex("class=\"notice-created-at text-nowrap\">([^<]*)</td>")
        val PAGE_NUMBER = Regex(">(\\d+)</a>")
        val TEXTAREA = Regex("<textarea[^>]*id=\"notice-content\"[^>]*>([\\s\\S]*?)</textarea>")
        val LIST_TARGET = Regex("class=\"[^\"]*change-status\"[^>]*data-target-status=\"([A-Z_]+)\">([^<]+)</button>")
        val EDIT_TARGET = Regex("change-status-button\"\\s+data-target-status=\"([A-Z_]+)\">([^<]+)</button>")
    }
}
