package com.example.mykku.admin.adapter.input.web

import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("어드민 공개 상태·테스터 화면 렌더링 테스트(이벤트·콘테스트 목록·작성·수정, 회원 목록)")
class AdminVisibilityScreenTest : BaseAdminScreenTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var sessionId: String

    @BeforeEach
    fun setUp() {
        sessionId = getAdminSessionId()
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource("event, /admin/event", "contest, /admin/contest")
    @DisplayName("목록 - 행마다 공개 상태 배지(비공개·테스터만·공개)를 그린다")
    fun `목록 공개 상태 배지`(table: String, path: String) {
        val ids = VISIBILITIES.associateWith { save(table, it) }

        val html = renderScreen(sessionId, path)

        ids.forEach { (visibility, id) ->
            val badge = "data-visibility-of=\"$id\" data-visibility=\"$visibility\">${label(visibility)}<"
            assertThat(html).contains(badge)
        }
        assertThat(BADGE.findAll(html).count()).isEqualTo(3)
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource("/admin/event/create", "/admin/contest/create")
    @DisplayName("작성 화면 - 공개 상태 select는 비공개를 미리 고르고, 폼은 빈 값 없이 visibility를 보낸다")
    fun `작성 화면 공개 상태 select`(path: String) {
        val html = renderScreen(sessionId, path)

        val select = html.substringAfter("<select class=\"form-select\" id=\"visibility\" name=\"visibility\">")
            .substringBefore("</select>")
        assertThat(OPTION.findAll(select).map { it.groupValues.drop(1) }.toList()).containsExactly(
            listOf("PRIVATE", " selected=\"selected\"", "비공개"),
            listOf("TESTER_ONLY", "", "테스터만"),
            listOf("PUBLIC", "", "공개")
        )
        assertThat(html).contains("formData.append('visibility', visibilitySelect.value || 'PRIVATE');")
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource(
        "event, PRIVATE, TESTER_ONLY|PUBLIC", "event, TESTER_ONLY, PRIVATE|PUBLIC",
        "event, PUBLIC, PRIVATE|TESTER_ONLY", "contest, PRIVATE, TESTER_ONLY|PUBLIC",
        "contest, TESTER_ONLY, PRIVATE|PUBLIC", "contest, PUBLIC, PRIVATE|TESTER_ONLY"
    )
    @DisplayName("수정 화면 - 지금 공개 상태 배지와 나머지 두 상태로 바꾸는 버튼을 그린다")
    fun `수정 화면 공개 상태 버튼`(table: String, visibility: String, targets: String) {
        val id = save(table, visibility)

        val html = renderScreen(sessionId, "/admin/$table/$id/edit")

        assertThat(html).containsPattern("id=\"visibility-card\"\\s+data-current-visibility=\"$visibility\"")
            .contains("id=\"visibility-badge\">${label(visibility)}<")
        assertThat(TARGET.findAll(html).map { it.groupValues[1] }.toList())
            .containsExactlyElementsOf(targets.split("|"))
    }

    @Test
    @DisplayName("수정 화면 - 확인창 고정 문구(공개로 바꿀 때는 지금 상태와 관계없이)와 PATCH 경로가 있다(태그 문장은 콘테스트만)")
    fun `수정 화면 확인창 문구`() {
        val event = renderScreen(sessionId, "/admin/event/${save("event", "TESTER_ONLY")}/edit")
        val contest = renderScreen(sessionId, "/admin/contest/${save("contest", "TESTER_ONLY")}/edit")

        assertThat(event).contains("'$EVENT_TESTER_TO_PUBLIC'", "'$PUBLIC_TO_HIDDEN'", TO_PUBLIC_BRANCH)
            .contains("'/admin/api/v1/events/' + eventId + '/visibility'").doesNotContain(TAG_SENTENCE)
        assertThat(contest).contains("'$CONTEST_TESTER_TO_PUBLIC'", "'$PUBLIC_TO_HIDDEN'", TO_PUBLIC_BRANCH)
            .contains("'/admin/api/v1/contests/' + contestId + '/visibility'").doesNotContain("출석·응모")
    }

    @Test
    @DisplayName("회원 목록 - 테스터 행은 배지와 해제 버튼, 아닌 행은 지정 버튼이고, 위 패널에 테스터만 나온다(열 7개 그대로)")
    fun `회원 목록 테스터`() {
        val tester = saveMember("tester01")
        saveMember("general01")
        markTester(tester.id)

        val html = renderScreen(sessionId, "/admin/member")

        assertThat(rowOf(html, "tester01@example.com")).contains("tester-badge\">테스터<")
            .contains("data-tester-action=\"release\">테스터 해제<")
        assertThat(rowOf(html, "general01@example.com")).contains("data-tester-action=\"assign\">테스터 지정<")
            .doesNotContain("tester-badge")
        assertThat(PANEL_ITEM.findAll(panelOf(html)).map { it.groupValues[1] }.toList()).containsExactly("${tester.id}")
        assertThat(headerCount(html)).isEqualTo(7)
        assertThat(html).contains("'/admin/api/v1/members/' + encodeURIComponent(button.dataset.testerPk) + '/tester'")
    }

    @Test
    @DisplayName("회원 목록 - 테스터가 없으면 패널에 빈 안내만 있다")
    fun `회원 목록 테스터 없음`() {
        saveMember("general01")

        val panel = panelOf(renderScreen(sessionId, "/admin/member"))

        assertThat(panel).contains("id=\"tester-empty\">지정된 테스터가 없습니다<").doesNotContain("tester-list")
    }

    @Test
    @DisplayName("회원 목록 - 테스터 닉네임의 태그와 따옴표는 패널 글자와 버튼 data 속성에서 이스케이프된다")
    fun `회원 목록 이스케이프`() {
        markTester(saveTester(ATTRIBUTE_PAYLOAD, "a@example.com").id)
        markTester(saveTester(ELEMENT_PAYLOAD, "e@example.com").id)

        val html = renderScreen(sessionId, "/admin/member")

        assertThat(panelOf(html)).contains(">$ESCAPED_ELEMENT<", "data-tester-name=\"$ESCAPED_ATTRIBUTE\"")
        assertThat(html).doesNotContain(ELEMENT_PAYLOAD, ATTRIBUTE_PAYLOAD)
    }

    private fun save(table: String, visibility: String): Long {
        val id = if (table == "event") saveEvent("$visibility 이벤트").id!! else saveContest("$visibility 콘테스트").id!!
        jdbcTemplate.update("UPDATE $table SET visibility = ? WHERE id = ?", visibility, id)
        return id
    }

    private fun saveTester(nickname: String, email: String): MemberJpaEntity =
        createAndSaveMember(memberId = null, nickname = nickname, email = email, socialId = email)

    private fun panelOf(html: String): String =
        html.substringAfter("id=\"tester-panel\"").substringBefore("<div class=\"card\">")

    private fun rowOf(html: String, email: String): String {
        val emailIndex = html.indexOf(email)
        return html.substring(html.lastIndexOf("<tr", emailIndex), html.indexOf("</tr>", emailIndex))
    }

    private fun label(visibility: String): String = LABELS.getValue(visibility)

    private fun headerCount(html: String): Int =
        Regex("<th ").findAll(html.substringAfter("<thead>").substringBefore("</thead>")).count()

    private companion object {
        val VISIBILITIES = listOf("PRIVATE", "TESTER_ONLY", "PUBLIC")
        val LABELS = mapOf("PRIVATE" to "비공개", "TESTER_ONLY" to "테스터만", "PUBLIC" to "공개")
        val BADGE = Regex("class=\"badge [^\"]*visibility-badge\"")
        val OPTION = Regex("<option value=\"([A-Z_]+)\"((?: selected=\"selected\")?)>([^<]+)</option>")
        val TARGET = Regex("change-visibility\"\\s+data-target-visibility=\"([A-Z_]+)\">")
        val PANEL_ITEM = Regex("class=\"[^\"]*tester-item\"\\s+data-tester-pk=\"(\\d+)\"")
        const val TAG_SENTENCE = "테스터가 이미 남긴 참여 기록은 그대로 남고, 공개 전에 참여로 잡히지 않았던 피드는 공개 뒤에도 소급해 참여로 잡히지 않습니다."
        const val EVENT_TESTER_TO_PUBLIC = "테스터만 기간에 생긴 출석·응모·참여·당첨 기록과 발표가 그대로 공개됩니다. " +
            "테스트용이면 공개하지 말고 지우세요."
        const val CONTEST_TESTER_TO_PUBLIC = "테스터만 기간에 생긴 참여·당첨 기록과 발표가 그대로 공개됩니다. " +
            "테스트용이면 공개하지 말고 지우세요. $TAG_SENTENCE"
        const val TO_PUBLIC_BRANCH = "if (target === 'PUBLIC') {\n" +
            "                    return '앱의 모든 사용자에게 보입니다.\\n' + TESTER_TO_PUBLIC_WARNING;"
        const val PUBLIC_TO_HIDDEN = "참여·당첨한 일반 회원에게서도 사라집니다."
        const val ELEMENT_PAYLOAD = "<i>x</i>"
        const val ESCAPED_ELEMENT = "&lt;i&gt;x&lt;/i&gt;"
        const val ATTRIBUTE_PAYLOAD = "\"><b>x</b>"
        const val ESCAPED_ATTRIBUTE = "&quot;&gt;&lt;b&gt;x&lt;/b&gt;"
    }
}
