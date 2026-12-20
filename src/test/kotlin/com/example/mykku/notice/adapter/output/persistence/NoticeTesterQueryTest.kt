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
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import java.time.LocalDateTime

@DisplayName("테스터만 공지 - 일반 쿼리는 읽지 않고, 테스터 쿼리는 게시 시각(없으면 작성 시각)으로 정렬하며, 상태 전이는 게시 시각을 지킨다")
class NoticeTesterQueryTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var noticeRepository: NoticeRepository

    private lateinit var fixture: Fixture

    @BeforeEach
    fun saveFixture() {
        fixture = Fixture(
            published = save(Notice.create("공개", "본문", false, NoticeStatus.PUBLISHED, NOW.minusDays(2))),
            testerNew = save(tester("테스터 새 공지", NOW.minusDays(1))),
            testerWasPublished = share(save(Notice.create("공개했던 공지", "본문", false, PUBLISHED, NOW.minusDays(3)))),
            testerPinned = save(tester("테스터 고정", NOW.minusDays(5), pinned = true)),
            draft = save(Notice.create("초안", "본문", true, NoticeStatus.DRAFT, NOW.minusDays(4))),
            testerFuture = share(save(Notice.create("1µs 뒤 공개분", "본문", false, PUBLISHED, NOW.plusNanos(MICRO))))
        )
        flushAndClear()
    }

    @Nested
    @DisplayName("일반 쿼리")
    inner class General {

        @Test
        @DisplayName("일반 목록·상세·고정 수는 테스터만 공지를 읽지 않는다(지금 쿼리 그대로)")
        fun `일반 쿼리는 테스터만을 읽지 않는다`() {
            assertThat(ids(noticeRepository.findVisible(AFTER, PAGE).content)).containsExactly(fixture.published)
            assertThat(noticeRepository.findVisibleById(fixture.testerNew, AFTER)).isNull()
            assertThat(noticeRepository.countVisiblePinned(AFTER)).isZero()
        }
    }

    @Nested
    @DisplayName("테스터 쿼리")
    inner class Tester {

        @Test
        @DisplayName("공개와 테스터만을 고정 먼저, 게시 시각(없으면 작성 시각) 최신순, id 내림차순으로 읽고 비공개는 빠진다")
        fun `정렬과 범위`() {
            val content = noticeRepository.findVisibleToTesters(NOW, PAGE).content

            assertThat(ids(content)).containsExactly(
                fixture.testerPinned, fixture.testerNew, fixture.published, fixture.testerWasPublished
            )
            assertThat(content.map { it.publishedAt }).containsExactly(
                NOW.minusDays(5), NOW.minusDays(1), NOW.minusDays(2), NOW.minusDays(3)
            )
        }

        @Test
        @DisplayName("게시 시각이 있는 테스터만 공지는 그 시각이 되어야 보인다(기준 시각 1µs 전후)")
        fun `게시 시각 경계`() {
            val atNow = ids(noticeRepository.findVisibleToTesters(NOW, PAGE).content)
            assertThat(atNow).doesNotContain(fixture.testerFuture)
            assertThat(ids(noticeRepository.findVisibleToTesters(AFTER, PAGE).content)).contains(fixture.testerFuture)
            assertThat(noticeRepository.findVisibleToTestersById(fixture.testerFuture, NOW)).isNull()
            assertThat(noticeRepository.findVisibleToTestersById(fixture.testerFuture, AFTER)).isNotNull()
        }

        @Test
        @DisplayName("꽉 찬 첫 쪽(size=1)의 개수는 본문 쿼리로 읽는 행 수와 같다")
        fun `개수는 본문과 같다`() {
            val page = noticeRepository.findVisibleToTesters(NOW, PageRequest.of(0, 1))

            assertThat(page.totalElements).isEqualTo(4)
            assertThat(page.totalPages).isEqualTo(4)
        }

        @Test
        @DisplayName("상세는 공개와 테스터만 공지를 엔티티 그대로(게시 시각 그대로) 돌려주고 비공개는 null이다")
        fun `테스터 상세`() {
            assertThat(noticeRepository.findVisibleToTestersById(fixture.testerNew, NOW)?.publishedAt).isNull()
            assertThat(noticeRepository.findVisibleToTestersById(fixture.published, NOW)?.title).isEqualTo("공개")
            assertThat(noticeRepository.findVisibleToTestersById(fixture.draft, NOW)).isNull()
        }
    }

    @Nested
    @DisplayName("상태 전이와 게시 시각")
    inner class Transitions {

        @Test
        @DisplayName("비공개·공개에서 테스터만으로 바꾸면 게시 시각은 그대로이고, 같은 상태로 다시 바꿔도 한 행이다")
        fun `테스터만으로 바꾸기`() {
            assertThat(noticeRepository.shareWithTesters(fixture.draft, NOW)).isEqualTo(1)
            assertThat(noticeRepository.shareWithTesters(fixture.published, NOW)).isEqualTo(1)
            assertThat(noticeRepository.shareWithTesters(fixture.testerNew, NOW)).isEqualTo(1)
            flushAndClear()

            assertThat(stored(fixture.draft)).isEqualTo(NoticeStatus.TESTER_ONLY to null)
            assertThat(stored(fixture.published)).isEqualTo(NoticeStatus.TESTER_ONLY to NOW.minusDays(2))
            assertThat(stored(fixture.testerNew)).isEqualTo(NoticeStatus.TESTER_ONLY to null)
        }

        @Test
        @DisplayName("테스터만에서 공개로 바꾸면 처음이면 지금 시각, 공개했던 적이 있으면 그 시각이고, 비공개로 바꾸면 그대로다")
        fun `테스터만에서 바꾸기`() {
            noticeRepository.publish(fixture.testerNew, NOW)
            noticeRepository.publish(fixture.testerWasPublished, NOW)
            noticeRepository.unpublish(fixture.testerPinned, NOW)
            flushAndClear()

            assertThat(stored(fixture.testerNew)).isEqualTo(NoticeStatus.PUBLISHED to NOW)
            assertThat(stored(fixture.testerWasPublished)).isEqualTo(NoticeStatus.PUBLISHED to NOW.minusDays(3))
            assertThat(stored(fixture.testerPinned)).isEqualTo(NoticeStatus.DRAFT to null)
        }

        @Test
        @DisplayName("없는 공지를 테스터만으로 바꾸면 0행이다")
        fun `없는 공지`() {
            assertThat(noticeRepository.shareWithTesters(NoticeId(999_999), NOW)).isZero()
        }
    }

    private fun stored(id: NoticeId): Pair<NoticeStatus, LocalDateTime?> =
        noticeRepository.findById(id)!!.let { it.status to it.publishedAt }

    private fun ids(content: List<NoticeSummaryResult>): List<NoticeId> = content.map { NoticeId(it.id) }

    private fun save(notice: Notice): NoticeId = noticeRepository.save(notice).id

    private fun share(id: NoticeId): NoticeId {
        assertThat(noticeRepository.shareWithTesters(id, NOW)).isEqualTo(1)
        return id
    }

    private fun tester(title: String, createdAt: LocalDateTime, pinned: Boolean = false): Notice =
        Notice.create(title, "본문", pinned, NoticeStatus.TESTER_ONLY, createdAt)

    private data class Fixture(
        val published: NoticeId,
        val testerNew: NoticeId,
        val testerWasPublished: NoticeId,
        val testerPinned: NoticeId,
        val draft: NoticeId,
        val testerFuture: NoticeId
    )

    private companion object {
        const val MICRO = 1_000L
        val PUBLISHED = NoticeStatus.PUBLISHED
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 20, 9, 0, 0, 500_000)
        val AFTER: LocalDateTime = NOW.plusNanos(MICRO)
        val PAGE: PageRequest = PageRequest.of(0, 100)
    }
}
