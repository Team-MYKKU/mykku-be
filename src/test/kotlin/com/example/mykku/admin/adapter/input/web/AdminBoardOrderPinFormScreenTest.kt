package com.example.mykku.admin.adapter.input.web

import com.example.mykku.admin.config.AdminOfficialAccountProperties
import com.example.mykku.admin.exception.OfficialAccountProblem
import com.example.mykku.admin.support.OfficialAccountFixture
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("어드민 게시판 순서·고정 글·공식 글 화면 렌더링 테스트")
class AdminBoardOrderPinFormScreenTest : BaseAdminScreenTest() {

    @Autowired
    private lateinit var officialAccountProperties: AdminOfficialAccountProperties

    @Autowired
    private lateinit var feedRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var sessionId: String
    private lateinit var board: BoardJpaEntity

    @BeforeEach
    fun setUp() {
        sessionId = getAdminSessionId()
        board = createAndSaveBoard(title = "공지 게시판")
    }

    @Test
    @DisplayName("게시판 목록 - 행은 표시 순서대로 data-order-id를 갖고, '순서 저장'은 처음에 잠겨 있다")
    fun `게시판 목록 - 표시 순서 행과 잠긴 순서 저장`() {
        val third = boardJpaRepository.save(BoardJpaEntity(title = "셋", logo = "logo.png", displayOrder = 3))
        val first = boardJpaRepository.save(BoardJpaEntity(title = "하나", logo = "logo.png", displayOrder = 1))

        val html = renderScreen(sessionId, "/admin/board")

        assertThat(ORDER_ID.findAll(html).map { it.groupValues[1].toLong() }.toList())
            .containsExactly(board.id, first.id, third.id)
        assertThat(html).contains("id=\"save-board-order\" disabled")
    }

    @Test
    @DisplayName("글 목록 - 고정 글 행에만 배지와 '고정 해제', 다른 행은 '고정'이고, 고정이 있으면 맨 위 안내와 조건용 고정 글 ID가 있다")
    fun `글 목록 - 고정 글 행과 안내`() {
        val pinned = saveFeed(board, saveMember("writer"), "공지", "본문")
        val other = saveFeed(board, saveMember("writer2"), "일반", "본문")
        val path = "/admin/board/${board.id}/feeds"
        assertThat(renderScreen(sessionId, path)).contains("id=\"pinned-feed-none\"")
            .doesNotContain("pinned-feed-banner", "data-pinned-feed-id")

        pin(pinned)
        val html = renderScreen(sessionId, path)

        assertThat(rowOf(html, pinned)).contains("pinned-badge", "unpin-feed").doesNotContainPattern(PIN_BUTTON.pattern)
        assertThat(rowOf(html, other)).containsPattern(PIN_BUTTON.pattern).doesNotContain("pinned-badge", "unpin-feed")
        assertThat(html).contains("id=\"pinned-feed-banner\"", "href=\"/admin/board/${board.id}/feeds/new\"")
            .contains("data-pinned-feed-id=\"${pinned.id}\"", "id=\"pinned-feed-id\"")
        assertThat(BANNER_LINK.find(html)!!.groupValues[1]).isEqualTo("공지")
    }

    @Test
    @DisplayName("글 목록 - 고정 글 제목이 공백뿐이면 맨 위 안내의 링크 글자는 #글ID이고, 따로 붙이던 #ID는 빼서 두 번 보이지 않는다")
    fun `글 목록 - 제목이 빈 고정 글의 링크`() {
        val untitled = saveFeed(board, saveMember("writer"), "   ", "본문")
        pin(untitled)

        val html = renderScreen(sessionId, "/admin/board/${board.id}/feeds")

        assertThat(BANNER_LINK.find(html)!!.groupValues[1]).isEqualTo("#${untitled.id}")
        assertThat(html).doesNotContain("id=\"pinned-feed-id\"")
    }

    @Test
    @DisplayName("글 상세 - 공식 글은 '수정'·공식 배지, 고정 글은 '고정 해제'이고, 두 글 모두 조건용 지금 고정 글 ID를 갖는다")
    fun `글 상세 - 수정과 고정 버튼`() {
        val officialFeed = saveFeed(board, saveOfficial(OfficialAccountFixture.NICKNAME), "공지", "본문")
        val other = saveFeed(board, saveMember("writer"), "일반", "본문")
        pin(officialFeed)

        val officialHtml = renderScreen(sessionId, detailPath(officialFeed))
        val otherHtml = renderScreen(sessionId, detailPath(other))

        assertThat(officialHtml).contains("id=\"edit-official-feed\"", "id=\"feed-official-badge\"")
            .contains("id=\"unpin-feed\"", "data-current-pinned-id=\"${officialFeed.id}\"")
            .doesNotContain("id=\"pin-feed\"")
        assertThat(otherHtml).contains("id=\"pin-feed\"", "data-current-pinned-id=\"${officialFeed.id}\"")
            .doesNotContain("id=\"edit-official-feed\"", "id=\"unpin-feed\"")
    }

    @Test
    @DisplayName("글 상세 - 본문은 서버에서 HTML로 만들지 않고 글자 그대로(이스케이프) 내보낸다")
    fun `글 상세 - 본문은 이스케이프된다`() {
        val content = "<a href=\"javascript:alert(1)\">x</a> https://example.com"
        val feed = saveFeed(board, saveMember("writer"), "제목", content)

        val html = renderScreen(sessionId, detailPath(feed))

        assertThat(html).contains("&lt;a href=&quot;javascript:alert(1)&quot;&gt;x&lt;/a&gt; https://example.com")
            .doesNotContain("<a href=\"javascript:alert(1)\">")
    }

    @Test
    @DisplayName("작성 화면 - 공식 계정 PK의 회원이 없거나 프로필이 미완성이면 이유와 설정한 PK·아이디로 폼을 잠그고, 준비되면 아이디·닉네임·PK와 빈 본문의 열린 폼이다")
    fun `작성 화면 - 회원 없음·미완성·준비`() {
        val path = "/admin/board/${board.id}/feeds/new"
        val missing = renderScreen(sessionId, path)
        assertLocked(missing, OfficialAccountProblem.MEMBER_NOT_FOUND)
        assertThat(missing).contains(configured("pk", OfficialAccountFixture.MEMBER_PK), configured("id", OFFICIAL_ID))

        saveOfficial(null)
        assertLocked(renderScreen(sessionId, path), OfficialAccountProblem.PROFILE_INCOMPLETE)

        jdbcTemplate.update("UPDATE member SET nickname = ? WHERE id = ?", "공식", OfficialAccountFixture.MEMBER_PK)
        val ready = renderScreen(sessionId, path)
        assertThat(ready).contains("id=\"official-member-id\">$OFFICIAL_ID<", "id=\"official-nickname\">공식<")
            .contains("(회원 PK ${OfficialAccountFixture.MEMBER_PK})")
        assertOpen(ready)
        assertThat(textareaOf(ready)).isEqualTo("\n")
    }

    @Test
    @DisplayName("작성 화면 - PK 회원의 지금 아이디가 설정과 다르면 이유와 그 회원의 지금 아이디를 보이고 폼을 잠근다")
    fun `작성 화면 - 아이디 다름`() {
        OfficialAccountFixture.insert(jdbcTemplate, memberId = "renamed")

        val html = renderScreen(sessionId, "/admin/board/${board.id}/feeds/new")

        assertLocked(html, OfficialAccountProblem.MEMBER_ID_MISMATCH)
        assertThat(html).contains("그 PK 회원의 지금 아이디: renamed", configured("id", OFFICIAL_ID))
    }

    @Test
    @DisplayName("작성 화면 - 공식 계정 PK 설정이 비어 있으면 이유와 member-pk·member-id를 둘 다 넣으라는 안내로 폼을 잠근다")
    fun `작성 화면 - 미설정`() {
        val configuredPk = officialAccountProperties.memberPk
        officialAccountProperties.memberPk = null
        try {
            val html = renderScreen(sessionId, "/admin/board/${board.id}/feeds/new")
            assertLocked(html, OfficialAccountProblem.NOT_CONFIGURED)
            assertThat(html).contains("admin.official-account.member-pk(공식 계정 회원의 PK, 숫자)", configured("pk", "없음"))
        } finally {
            officialAccountProperties.memberPk = configuredPk
        }
    }

    @Test
    @DisplayName("수정 화면 - 공식 글은 기존 제목·이미지 선택과 열린 폼이고 본문 앞 줄바꿈이 남으며, 다른 회원의 글은 안내와 잠긴 폼이다")
    fun `수정 화면 - 공식 글만 열린다`() {
        val feed = saveFeed(board, saveOfficial(OfficialAccountFixture.NICKNAME), "기존 공지", "\n첫 줄은 비었다 <b>")
        createAndSaveFeedImages(feed, "keep.jpg")
        val other = saveFeed(board, saveMember("writer"), "일반", "본문")

        val html = renderScreen(sessionId, "${detailPath(feed)}/edit")
        val otherHtml = renderScreen(sessionId, "${detailPath(other)}/edit")

        assertThat(html).contains("value=\"기존 공지\"", "id=\"existing-images\"", checkbox(imageIdOf(feed)))
            .doesNotContain("id=\"not-official-feed\"")
        assertThat(textareaOf(html)).isEqualTo("\n\n첫 줄은 비었다 &lt;b&gt;")
        assertOpen(html)
        assertThat(otherHtml).contains("id=\"not-official-feed\"")
        assertThat(FIELDSET.find(otherHtml)!!.value).contains("disabled=\"disabled\"", "data-blocked=\"true\"")
    }

    private fun assertLocked(html: String, problem: OfficialAccountProblem) {
        assertThat(html).contains("id=\"official-account-problem\"", problem.message)
            .doesNotContain("id=\"official-account\"")
        assertThat(FIELDSET.find(html)!!.value).contains("disabled=\"disabled\"", "data-blocked=\"true\"")
    }

    private fun assertOpen(html: String) {
        assertThat(FIELDSET.find(html)!!.value).contains("data-blocked=\"false\"").doesNotContain("disabled=")
    }

    private fun imageIdOf(feed: FeedJpaEntity): Long =
        jdbcTemplate.queryForObject("SELECT id FROM feed_image WHERE feed_id = ?", Long::class.java, feed.id)!!

    private fun checkbox(imageId: Long): String =
        "class=\"form-check-input delete-image\" type=\"checkbox\" value=\"$imageId\""

    private fun configured(kind: String, value: Any): String = "id=\"configured-member-$kind\">$value<"

    private fun saveOfficial(nickname: String?): MemberJpaEntity {
        OfficialAccountFixture.insert(jdbcTemplate, nickname = nickname)
        return memberJpaRepository.findById(OfficialAccountFixture.MEMBER_PK).orElseThrow()
    }

    private fun saveFeed(target: BoardJpaEntity, author: MemberJpaEntity, title: String, content: String) =
        feedRepository.save(FeedJpaEntity(title = title, content = content, board = target, member = author))

    private fun pin(feed: FeedJpaEntity) {
        jdbcTemplate.update("UPDATE board SET pinned_feed_id = ? WHERE id = ?", feed.id, board.id)
    }

    private fun rowOf(html: String, feed: FeedJpaEntity): String {
        val start = html.indexOf("data-feed-row=\"${feed.id}\"")
        return html.substring(start, html.indexOf("</tr>", start))
    }

    private fun detailPath(feed: FeedJpaEntity): String = "/admin/board/${board.id}/feeds/${feed.id}"

    private fun textareaOf(html: String): String = TEXTAREA.find(html.replace("\r\n", "\n"))!!.groupValues[1]

    private companion object {
        const val OFFICIAL_ID = OfficialAccountFixture.MEMBER_ID
        val ORDER_ID = Regex("data-order-id=\"(\\d+)\"")
        val PIN_BUTTON = Regex("(?<![a-z-])pin-feed\"")
        val FIELDSET = Regex("<fieldset id=\"feed-form-fields\"[^>]*>")
        val BANNER_LINK = Regex("id=\"pinned-feed-title\">([^<]*)</a>")
        val TEXTAREA = Regex("<textarea[^>]*id=\"feed-content-input\"[^>]*>([\\s\\S]*?)</textarea>")
    }
}
