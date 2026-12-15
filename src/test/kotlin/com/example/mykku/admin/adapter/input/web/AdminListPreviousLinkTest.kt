package com.example.mykku.admin.adapter.input.web

import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.event.adapter.output.persistence.entity.EventEntryJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventEntryJpaRepository
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("어드민 목록 10곳의 첫 페이지 '이전' 링크 (BUG-42)")
class AdminListPreviousLinkTest : BaseAdminScreenTest() {

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var eventEntryJpaRepository: EventEntryJpaRepository

    private lateinit var sessionId: String

    @BeforeEach
    fun setUp() {
        sessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("'이전' 페이지 링크가 있는 어드민 화면 템플릿은 이 클래스가 보는 목록 10곳뿐이다")
    fun `목록 10곳 - 이전 링크가 있는 템플릿`() {
        val lists = screenSources().filterValues { SOURCE_PREVIOUS_LINK.containsMatchIn(it) }.keys

        assertThat(lists).containsExactlyInAnyOrderElementsOf(PAGED_LISTS)
    }

    @Test
    @DisplayName("데일리 메시지 목록 - 첫 페이지 '이전'은 href 없이 aria-disabled이고 둘째 페이지 '이전'은 page=0으로 간다")
    fun `데일리 메시지 목록`() {
        saveDailyMessage(LocalDate.of(2026, 12, 1))
        saveDailyMessage(LocalDate.of(2026, 12, 2))

        assertPreviousLinks("/admin/dailymessage", "/admin/dailymessage?page=0&amp;size=1")
    }

    @Test
    @DisplayName("콘테스트 목록 - 첫 페이지 '이전'은 href 없이 aria-disabled이고 둘째 페이지 '이전'은 page=0으로 간다")
    fun `콘테스트 목록`() {
        saveContest("첫 콘테스트")
        saveContest("둘째 콘테스트")

        assertPreviousLinks("/admin/contest", "/admin/contest?page=0&amp;status=ALL")
    }

    @Test
    @DisplayName("콘테스트 참여자 목록 - 첫 페이지 '이전'은 href 없이 aria-disabled이고 둘째 페이지 '이전'은 page=0으로 간다")
    fun `콘테스트 참여자 목록`() {
        val contest = saveContest("참여 콘테스트")
        val board = createAndSaveBoard()
        listOf("first", "second").forEach { participate(contest, board, saveMember(it)) }

        val path = "/admin/contest/${contest.id}/participants"
        assertPreviousLinks(path, "$path?page=0")
    }

    @Test
    @DisplayName("이벤트 목록 - 첫 페이지 '이전'은 href 없이 aria-disabled이고 둘째 페이지 '이전'은 page=0으로 간다")
    fun `이벤트 목록`() {
        saveEvent("첫 이벤트")
        saveEvent("둘째 이벤트")

        assertPreviousLinks("/admin/event", "/admin/event?page=0&amp;status=ALL")
    }

    @Test
    @DisplayName("이벤트 응모자 목록 - 첫 페이지 '이전'은 href 없이 aria-disabled이고 둘째 페이지 '이전'은 page=0으로 간다")
    fun `이벤트 응모자 목록`() {
        val event = saveEvent("응모 이벤트", EventType.ENTRY)
        listOf("first", "second").forEach {
            eventEntryJpaRepository.save(EventEntryJpaEntity(eventId = event.id!!, memberId = saveMember(it).id))
        }

        val path = "/admin/event/${event.id}/entrants"
        assertPreviousLinks(path, "$path?page=0&amp;size=1")
    }

    @Test
    @DisplayName("회원 목록 - 첫 페이지 '이전'은 href 없이 aria-disabled이고 둘째 페이지 '이전'은 page=0으로 간다")
    fun `회원 목록`() {
        saveMember("first")
        saveMember("second")

        assertPreviousLinks("/admin/member", "/admin/member?page=0&amp;keyword=")
    }

    @Test
    @DisplayName("신고 목록 - 첫 페이지 '이전'은 href 없이 aria-disabled이고 둘째 페이지 '이전'은 page=0으로 간다")
    fun `신고 목록`() {
        val feed = saveFeed(createAndSaveBoard(), saveMember("author"), "신고된 글")
        saveFeedReport(saveMember("first"), feed)
        saveFeedReport(saveMember("second"), feed)

        assertPreviousLinks("/admin/report", "/admin/report?page=0&amp;status=")
    }

    @Test
    @DisplayName("게시판 글 목록 - 첫 페이지 '이전'은 href 없이 aria-disabled이고 둘째 페이지 '이전'은 page=0으로 간다")
    fun `게시판 글 목록`() {
        val board = createAndSaveBoard()
        val author = saveMember("author")
        saveFeed(board, author, "첫 글")
        saveFeed(board, author, "둘째 글")

        val path = "/admin/board/${board.id}/feeds"
        assertPreviousLinks(path, "$path?page=0&amp;size=1&amp;createdBefore=&amp;keyword=")
    }

    @Test
    @DisplayName("덕질 노트 목록 - 첫 페이지 '이전'은 href 없이 aria-disabled이고 둘째 페이지 '이전'은 page=0으로 간다")
    fun `덕질 노트 목록`() {
        saveFanNote("첫 노트")
        saveFanNote("둘째 노트")

        assertPreviousLinks("/admin/fannote", "/admin/fannote?page=0")
    }

    @Test
    @DisplayName("공지사항 목록 - 첫 페이지 '이전'은 href 없이 aria-disabled이고 둘째 페이지 '이전'은 page=0으로 간다")
    fun `공지사항 목록`() {
        saveNotice("첫 공지")
        saveNotice("둘째 공지")

        assertPreviousLinks("/admin/notice", "/admin/notice?page=0&amp;size=1")
    }

    private fun participate(contest: ContestJpaEntity, board: BoardJpaEntity, member: MemberJpaEntity) {
        val feed = saveFeed(board, member, "${member.memberId} 참여작")
        val participation = ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        contestParticipationJpaRepository.save(participation)
    }

    private fun assertPreviousLinks(path: String, secondPagePrevious: String) {
        assertThat(previousItem(listPage(path, 0))).isEqualTo(FIRST_PAGE_PREVIOUS)
        assertThat(previousItem(listPage(path, 1)))
            .isEqualTo("<li class=\"page-item\"><a class=\"page-link\" href=\"$secondPagePrevious\">이전</a></li>")
    }

    private fun listPage(path: String, page: Int): String {
        return RestAssured.given().sessionId(sessionId).queryParam("page", page).queryParam("size", 1)
            .`when`().get(path)
            .then().statusCode(200)
            .extract().asString()
    }

    private fun previousItem(html: String): String {
        val items = PREVIOUS_ITEM.findAll(html).map { compact(it.value) }.toList()
        assertThat(items).`as`(html).hasSize(1)
        return items.single()
    }

    private fun compact(markup: String): String = markup.replace(BLANKS, " ").replace("> ", ">").replace(" <", "<")

    companion object {
        private const val FIRST_PAGE_PREVIOUS =
            "<li class=\"page-item disabled\"><a class=\"page-link\" aria-disabled=\"true\">이전</a></li>"
        private val PAGED_LISTS = listOf(
            "admin/dailymessage/list",
            "admin/contest/list",
            "admin/contest/participants",
            "admin/event/list",
            "admin/event/entrants",
            "admin/member/list",
            "admin/report/list",
            "admin/board/feeds",
            "admin/fannote/list",
            "admin/notice/list"
        )
        private val SOURCE_PREVIOUS_LINK = Regex("class=\"page-link\"[^>]*>\\s*이전\\s*</a>")
        private val PREVIOUS_ITEM =
            Regex("<li class=\"page-item[^\"]*\">\\s*(?:<a class=\"page-link\"[^>]*>\\s*이전\\s*</a>\\s*)+</li>")
        private val BLANKS = Regex("\\s+")
    }
}
