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
import java.time.LocalDate

@DisplayName("어드민 공개 상태·테스터 화면 렌더링 테스트(이벤트·콘테스트·게시판·덕질노트·하루 덕담 목록·작성·수정, 회원 목록)")
class AdminVisibilityScreenTest : BaseAdminScreenTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var sessionId: String

    private var messageDays = 0L

    @BeforeEach
    fun setUp() {
        sessionId = getAdminSessionId()
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        "event, /admin/event", "contest, /admin/contest", "board, /admin/board", "fan_note, /admin/fannote",
        "daily_message, /admin/dailymessage"
    )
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
    @CsvSource("/admin/event/create", "/admin/contest/create", "/admin/board/create", "/admin/fannote/create")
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
        "contest, TESTER_ONLY, PRIVATE|PUBLIC", "contest, PUBLIC, PRIVATE|TESTER_ONLY",
        "board, PRIVATE, TESTER_ONLY|PUBLIC", "board, TESTER_ONLY, PRIVATE|PUBLIC",
        "board, PUBLIC, PRIVATE|TESTER_ONLY",
        "fan_note, PRIVATE, TESTER_ONLY|PUBLIC", "fan_note, TESTER_ONLY, PRIVATE|PUBLIC",
        "fan_note, PUBLIC, PRIVATE|TESTER_ONLY", "daily_message, PRIVATE, TESTER_ONLY|PUBLIC",
        "daily_message, TESTER_ONLY, PRIVATE|PUBLIC", "daily_message, PUBLIC, PRIVATE|TESTER_ONLY"
    )
    @DisplayName("수정 화면 - 지금 공개 상태 배지와 나머지 두 상태로 바꾸는 버튼을 그린다")
    fun `수정 화면 공개 상태 버튼`(table: String, visibility: String, targets: String) {
        val id = save(table, visibility)

        val html = renderScreen(sessionId, "${SCREEN_ROOTS.getValue(table)}/$id/edit")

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
    @DisplayName("하루 덕담 작성 화면 - 공개 상태 select는 공개를 미리 고르고, JSON 본문에 빈 값 없이 visibility를 넣는다")
    fun `덕담 작성 화면 공개 상태 select`() {
        val html = renderScreen(sessionId, "/admin/dailymessage/create")

        assertThat(OPTION.findAll(selectOf(html)).map { it.groupValues.drop(1) }.toList()).containsExactly(
            listOf("PRIVATE", "", "비공개"),
            listOf("TESTER_ONLY", "", "테스터만"),
            listOf("PUBLIC", " selected=\"selected\"", "공개")
        )
        assertThat(html).contains("formData.visibility = visibilitySelect.value || 'PUBLIC';", DATE_RULE_SENTENCE)
    }

    @Test
    @DisplayName("게시판·덕질노트·덕담 수정 화면 - 공용 함수에 확인창 고정 문구·PATCH 경로·없는 대상 코드·목록 경로를 넘긴다")
    fun `게시판 덕질노트 덕담 수정 화면 확인창 문구`() {
        val board = renderScreen(sessionId, "/admin/board/${save("board", "TESTER_ONLY")}/edit")
        val fanNote = renderScreen(sessionId, "/admin/fannote/${save("fan_note", "TESTER_ONLY")}/edit")
        val message = renderScreen(sessionId, "/admin/dailymessage/${save("daily_message", "TESTER_ONLY")}/edit")

        assertThat(board).contains("'$BOARD_TO_PUBLIC'", "'$BOARD_TO_HIDDEN'", "notFoundCode: 'BO001'")
            .contains("url: '/admin/api/v1/boards/' + boardId + '/visibility'", "listUrl: '/admin/board'")
            .contains(BOARD_FORM, BOARD_SUBMIT, "subject: '이 게시판'", "'이미 삭제된 게시판입니다. 목록으로 이동합니다.'")
        assertThat(fanNote).contains("'$CONTENT_TO_PUBLIC'", "'$FAN_NOTE_TO_HIDDEN'", "notFoundCode: 'FN001'")
            .contains("url: '/admin/api/v1/fannotes/' + fanNoteId + '/visibility'", "listUrl: '/admin/fannote'")
            .contains("subject: '이 덕질노트'", "'이미 삭제된 덕질노트입니다. 목록으로 이동합니다.'", KEPT_IMAGE_PENDING)
        assertThat(message).contains("'$CONTENT_TO_PUBLIC'", "'$MESSAGE_TO_HIDDEN'", "notFoundCode: 'DM001'")
            .contains("url: '/admin/api/v1/dailymessages/' + messageId + '/visibility'", HIDE_BY_VISIBILITY_SENTENCE)
            .contains("subject: '이 덕담'", "'이미 삭제된 덕담입니다. 목록으로 이동합니다.'")
        listOf(fanNote, message).forEach { assertThat(it).contains(EDIT_FORM, EDIT_SUBMIT) }
        listOf(board, fanNote, message).forEach { assertEditorWired(it) }
    }

    private fun assertEditorWired(html: String) {
        assertThat(html).contains(EDITOR_DEFINITION, EDITOR_CALL, "id=\"page-message\"").doesNotContain("FormEdited")
    }

    @Test
    @DisplayName("공용 공개 상태 함수 - 저장 전 확인은 처음 값과 비교하고, 응답을 받으면 잠금을 푼 뒤 새로고침·이동한다")
    fun `공용 공개 상태 함수`() {
        val html = renderScreen(sessionId, "/admin/board/${save("board", "TESTER_ONLY")}/edit")
        val shared = html.also { assertThat(it).contains(EDITOR_DEFINITION) }
            .substringAfter(EDITOR_DEFINITION).substringBefore("window.adminSendEdit")

        assertThat(shared).contains("if (!card) {", "button.disabled = false; });")
            .contains("if (leaving || options.submitButton.disabled) {")
            .contains("return control.value !== initialValue(control);", "probe.value = control.defaultValue;")
            .contains("return control.files.length > 0;", "control.checked !== control.defaultChecked")
            .contains("option.selected !== initial[index]", "selected[0] = true;", "if (hasPendingEdits()) {")
            .contains("options.hasPendingEdits && options.hasPendingEdits()")
            .doesNotContain("edited = true", "['input', 'change']")
        assertThat(shared).containsPattern(UNLOCK_BEFORE_NAVIGATION)
    }

    @Test
    @DisplayName("게시판 목록 - 삭제 모달에 글 옮기기 공개 상태 경고 고정 문구가 있고 열 6개는 그대로다")
    fun `게시판 삭제 모달 경고`() {
        save("board", "TESTER_ONLY")

        val html = renderScreen(sessionId, "/admin/board")

        assertThat(html).contains("id=\"move-visibility-warning\">$MOVE_WARNING<")
            .contains("<select id=\"move-target\" class=\"form-select mt-2 mb-1\"")
        assertThat(headerCount(html)).isEqualTo(6)
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource("/admin/board", "/admin/fannote", "/admin/dailymessage")
    @DisplayName("목록 - 행이 없어 visibilityById가 빈 맵이어도 화면을 그리고 배지가 없다")
    fun `빈 목록`(path: String) {
        val html = renderScreen(sessionId, path)

        assertThat(BADGE.findAll(html).count()).isZero()
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource("board, /admin/board", "fan_note, /admin/fannote", "daily_message, /admin/dailymessage")
    @DisplayName("목록 - 제목의 태그는 배지 옆 글자에서 이스케이프된다")
    fun `목록 제목 이스케이프`(table: String, path: String) {
        val id = save(table, "TESTER_ONLY")
        jdbcTemplate.update("UPDATE $table SET title = ? WHERE id = ?", ELEMENT_PAYLOAD, id)

        val html = renderScreen(sessionId, path)

        assertThat(html).contains(">$ESCAPED_ELEMENT<").doesNotContain(ELEMENT_PAYLOAD)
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
        val id = when (table) {
            "event" -> saveEvent("$visibility 이벤트").id!!
            "contest" -> saveContest("$visibility 콘테스트").id!!
            "board" -> createAndSaveBoard(title = "$visibility 게시판").id!!
            "fan_note" -> saveFanNote("$visibility 덕질노트").id!!
            else -> saveDailyMessage(MESSAGE_DATE.plusDays(messageDays++)).id!!
        }
        jdbcTemplate.update("UPDATE $table SET visibility = ? WHERE id = ?", visibility, id)
        return id
    }

    private fun selectOf(html: String): String =
        html.substringAfter("<select class=\"form-select\" id=\"visibility\" name=\"visibility\">")
            .substringBefore("</select>")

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
        val SCREEN_ROOTS = mapOf(
            "event" to "/admin/event", "contest" to "/admin/contest", "board" to "/admin/board",
            "fan_note" to "/admin/fannote", "daily_message" to "/admin/dailymessage"
        )
        val MESSAGE_DATE: LocalDate = LocalDate.of(2026, 12, 1)
        const val BOARD_TO_PUBLIC = "앱의 모든 사용자에게 보입니다.\\n테스터만 기간에 쓴 글·댓글·좋아요가 그대로 모든 사용자에게 " +
            "공개됩니다. 테스트용이면 공개하지 말고 지우세요. 숨겨 둔 동안 쓴 글은 공개 콘테스트에 참여하지 않았고, " +
            "공개한 뒤에도 소급하지 않습니다."
        const val BOARD_TO_HIDDEN = "이 게시판의 글·댓글이 일반 회원(작성자 본인 포함)에게서 사라집니다. " +
            "이 게시판 글이 공개 콘테스트에서 수상했으면 수상 목록에는 제목·이미지 없이 남습니다."
        const val CONTENT_TO_PUBLIC = "모든 사용자에게 보입니다."
        const val KEPT_IMAGE_PENDING =
            "hasPendingEdits: function () { return document.querySelector('.keep-image.removed') !== null; }"
        const val EDITOR_CALL = "window.adminVisibilityEditor({"
        const val EDITOR_DEFINITION = "window.adminVisibilityEditor = function (options) {"
        const val UNLOCK_BEFORE_NAVIGATION = "navigate = await send\\(target\\);\\s+} finally \\{" +
            "\\s+setBusy\\(false\\);\\s+}\\s+if \\(navigate\\) \\{\\s+leaving = true;"
        const val BOARD_FORM = "form: document.getElementById('boardForm'),"
        const val BOARD_SUBMIT = "submitButton: document.querySelector('#boardForm button[type=\"submit\"]'),"
        const val EDIT_FORM = "form: document.getElementById('edit-form'),"
        const val EDIT_SUBMIT = "submitButton: document.getElementById('submit-button'),"
        const val FAN_NOTE_TO_HIDDEN = "일반 회원의 덕질노트 목록과 상세에서 사라집니다."
        const val MESSAGE_TO_HIDDEN = "그날 덕담이 일반 회원 목록에서 사라집니다. 달린 댓글도 함께 숨습니다."
        const val MOVE_WARNING = "옮길 게시판의 공개 상태가 다르면 글이 바로 보이거나 숨습니다. 목록의 배지를 확인하세요."
        const val DATE_RULE_SENTENCE = "날짜마다 덕담은 공개 상태와 관계없이 하나만 둘 수 있습니다."
        const val HIDE_BY_VISIBILITY_SENTENCE = "숨기려면 날짜를 바꾸지 말고 위에서 공개 상태를 비공개로 바꾸세요."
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
