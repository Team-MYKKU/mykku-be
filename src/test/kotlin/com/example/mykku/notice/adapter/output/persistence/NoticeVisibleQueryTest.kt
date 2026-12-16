package com.example.mykku.notice.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.notice.application.dto.NoticeSummaryResult
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.domain.entity.Notice
import com.example.mykku.notice.domain.vo.NoticeId
import com.example.mykku.notice.domain.vo.NoticeStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import java.time.LocalDateTime

@DisplayName("앱 공지 조회 쿼리(목록 본문·count·상세)의 가시성 경계와 정렬")
class NoticeVisibleQueryTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var noticeRepository: NoticeRepository

    private lateinit var fixture: Fixture

    @BeforeEach
    fun saveFixture() {
        fixture = Fixture(
            pinnedOld = save(published("고정 오래된 공지", NOW.minusDays(2), pinned = true)),
            atNow = save(published("지금 게시", NOW)),
            justBefore = save(published("1µs 전 게시", NOW.minusNanos(MICRO))),
            justAfter = save(published("1µs 뒤 게시", NOW.plusNanos(MICRO), pinned = true)),
            draft = save(Notice.create("비공개 초안", "본문", true, NoticeStatus.DRAFT, NOW.minusDays(3))),
            unpublished = unpublish(save(published("내린 공지", NOW.minusDays(1), pinned = true)))
        )
        flushAndClear()
    }

    @Nested
    @DisplayName("findVisible 목록 본문")
    inner class FindVisible {

        @Test
        @DisplayName("지금 보이는 공지만 고정 먼저, 그다음 게시 시각 최신순이다(비공개 초안·내린 공지·1µs 뒤 공지 제외)")
        fun `보이는 공지만 고정 먼저`() {
            assertThat(visibleIds(NOW)).containsExactly(fixture.pinnedOld, fixture.atNow, fixture.justBefore)
        }

        @Test
        @DisplayName("게시 시각이 기준 시각과 같으면 보이고 1µs 뒤면 안 보인다. 기준 시각을 1µs 옮기면 경계도 함께 옮겨진다")
        fun `가시성 경계`() {
            assertThat(visibleIds(NOW.minusNanos(MICRO))).containsExactly(fixture.pinnedOld, fixture.justBefore)
            assertThat(visibleIds(NOW.plusNanos(MICRO)))
                .containsExactly(fixture.justAfter, fixture.pinnedOld, fixture.atNow, fixture.justBefore)
        }

        @Test
        @DisplayName("게시 시각이 같으면 id가 큰 공지가 먼저다(동률 키 id 내림차순)")
        fun `동률은 id 내림차순`() {
            val ties = listOf("동률 1", "동률 2", "동률 3").map { save(published(it, NOW.minusHours(1))) }
            flushAndClear()

            assertThat(visibleIds(NOW))
                .containsExactly(fixture.pinnedOld, fixture.atNow, fixture.justBefore, ties[2], ties[1], ties[0])
        }

        @Test
        @DisplayName("고정 공지가 쪽 크기보다 많아도 고정 먼저 순서가 다음 쪽으로 이어진다")
        fun `고정 공지가 쪽을 넘어 이어진다`() {
            val pages = (0..3).map { page -> ids(noticeRepository.findVisible(AFTER, PageRequest.of(page, 1)).content) }

            assertThat(pages).containsExactly(
                listOf(fixture.justAfter), listOf(fixture.pinnedOld), listOf(fixture.atNow), listOf(fixture.justBefore)
            )
        }

        @Test
        @DisplayName("항목은 id·제목·고정 여부·게시 시각(마이크로초 그대로)만 담는다")
        fun `항목 값`() {
            val first = noticeRepository.findVisible(NOW, PageRequest.of(0, 1)).content.single()

            assertThat(first)
                .isEqualTo(NoticeSummaryResult(fixture.pinnedOld.value, "고정 오래된 공지", true, NOW.minusDays(2)))
        }
    }

    @Nested
    @DisplayName("findVisible count")
    inner class CountVisible {

        @ParameterizedTest(name = "{displayName} [기준 시각 {0}µs]")
        @ValueSource(longs = [-1, 0, 1])
        @DisplayName("쪽이 꽉 차 count 쿼리를 따로 부를 때 전체 수는 본문 쿼리로 읽은 보이는 공지 수와 같다")
        fun `count는 본문과 같은 행을 센다`(offsetMicros: Long) {
            val now = NOW.plusNanos(offsetMicros * MICRO)
            val all = noticeRepository.findVisible(now, PageRequest.of(0, 100))
            val firstOfOne = noticeRepository.findVisible(now, PageRequest.of(0, 1))

            assertThat(firstOfOne.content).hasSize(1)
            assertThat(firstOfOne.totalElements).isEqualTo(all.content.size.toLong())
        }

        @Test
        @DisplayName("마지막 쪽을 넘으면 빈 쪽이고 전체 수·쪽 수는 보이는 공지 기준 그대로이며 마지막 쪽이다")
        fun `마지막 쪽을 넘은 쪽`() {
            val page = noticeRepository.findVisible(NOW, PageRequest.of(5, 2))

            assertThat(page.content).isEmpty()
            assertThat(listOf(page.totalElements, page.totalPages.toLong())).containsExactly(3L, 2L)
            assertThat(page.isLast).isTrue()
        }

        @Test
        @DisplayName("둘째 쪽에서도 전체 수·쪽 수·마지막 여부는 보이는 공지 기준이다")
        fun `둘째 쪽`() {
            val first = noticeRepository.findVisible(NOW, PageRequest.of(0, 2))
            val second = noticeRepository.findVisible(NOW, PageRequest.of(1, 2))

            assertThat(listOf(first.totalElements, second.totalElements)).containsOnly(3L)
            assertThat(listOf(first.isLast, second.isLast)).containsExactly(false, true)
            assertThat(ids(second.content)).containsExactly(fixture.justBefore)
        }
    }

    @Nested
    @DisplayName("findVisibleById 상세")
    inner class FindVisibleById {

        @Test
        @DisplayName("보이는 공지는 본문까지 담아 돌려준다")
        fun `보이는 공지 상세`() {
            val notice = noticeRepository.findVisibleById(fixture.atNow, NOW)!!

            assertThat(listOf(notice.title, notice.content)).containsExactly("지금 게시", "본문")
            assertThat(notice.isPinned).isFalse()
            assertThat(notice.publishedAt).isEqualTo(NOW)
            assertThat(noticeRepository.findVisibleById(fixture.pinnedOld, NOW)?.isPinned).isTrue()
            assertThat(noticeRepository.findVisibleById(fixture.justBefore, NOW)).isNotNull()
        }

        @Test
        @DisplayName("비공개 초안·내린 공지·1µs 뒤 공지는 있어도 null이다")
        fun `보이지 않는 공지는 null`() {
            listOf(fixture.draft, fixture.unpublished, fixture.justAfter).forEach {
                assertThat(noticeRepository.findVisibleById(it, NOW)).`as`(it.toString()).isNull()
            }
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(longs = [999_999, 0, -1])
        @DisplayName("없는 id·0·음수 id는 null이다")
        fun `없는 id는 null`(id: Long) {
            assertThat(noticeRepository.findVisibleById(NoticeId(id), AFTER)).isNull()
        }

        @Test
        @DisplayName("기준 시각이 1µs 이르면 같은 순간 공지도 안 보이고, 1µs 늦으면 1µs 뒤 공지가 보인다")
        fun `상세 가시성 경계`() {
            assertThat(noticeRepository.findVisibleById(fixture.atNow, NOW.minusNanos(MICRO))).isNull()
            assertThat(noticeRepository.findVisibleById(fixture.justAfter, AFTER)?.title).isEqualTo("1µs 뒤 게시")
        }
    }

    private fun visibleIds(now: LocalDateTime): List<NoticeId> =
        ids(noticeRepository.findVisible(now, PageRequest.of(0, 100)).content)

    private fun ids(content: List<NoticeSummaryResult>): List<NoticeId> = content.map { NoticeId(it.id) }

    private fun save(notice: Notice): NoticeId = noticeRepository.save(notice).id

    private fun unpublish(id: NoticeId): NoticeId {
        assertThat(noticeRepository.unpublish(id, NOW)).isEqualTo(1)
        return id
    }

    private fun published(title: String, publishedAt: LocalDateTime, pinned: Boolean = false): Notice {
        return Notice.create(title, "본문", pinned, NoticeStatus.PUBLISHED, publishedAt)
    }

    private data class Fixture(
        val pinnedOld: NoticeId,
        val atNow: NoticeId,
        val justBefore: NoticeId,
        val justAfter: NoticeId,
        val draft: NoticeId,
        val unpublished: NoticeId
    )

    private companion object {
        const val MICRO = 1_000L
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 16, 21, 0, 0, 500_000)
        val AFTER: LocalDateTime = NOW.plusNanos(MICRO)
    }
}
