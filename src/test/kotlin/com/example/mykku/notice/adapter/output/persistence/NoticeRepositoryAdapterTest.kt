package com.example.mykku.notice.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.domain.entity.Notice
import com.example.mykku.notice.domain.vo.NoticeId
import com.example.mykku.notice.domain.vo.NoticeStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("NoticeRepositoryAdapter 통합 테스트")
class NoticeRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var noticeRepository: NoticeRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Nested
    @DisplayName("save·findById")
    inner class Save {

        @Test
        @DisplayName("비공개로 저장하면 id가 생기고, 다시 읽어도 제목·본문(줄바꿈 그대로)·고정·상태가 같고 게시 시각은 없다")
        fun `비공개 저장 - 다시 읽기`() {
            val saved = noticeRepository.save(draft(title = "점검 안내", content = "첫 줄\n둘째 줄", pinned = true))
            flushAndClear()

            val stored = noticeRepository.findById(saved.id)!!
            assertThat(saved.id.value).isPositive()
            assertThat(listOf(stored.title, stored.content)).containsExactly("점검 안내", "첫 줄\n둘째 줄")
            assertThat(stored.isPinned).isTrue()
            assertThat(stored.status).isEqualTo(NoticeStatus.DRAFT)
            assertThat(stored.publishedAt).isNull()
        }

        @Test
        @DisplayName("저장이 돌려주는 작성·수정 시각은 저장 직전 메모리 값이 아니라 DB에 저장된 값(마이크로초)이다")
        fun `저장 결과의 시각은 저장값`() {
            val saved = noticeRepository.save(draft())

            val row = stored(saved.id)
            assertThat(text(saved.createdAt)).isEqualTo(row["created_at"])
            assertThat(text(saved.updatedAt)).isEqualTo(row["updated_at"])
            assertThat(saved.createdAt.nano % 1_000).isZero()
        }

        @Test
        @DisplayName("작성·수정 시각은 JPA 감사(저장 순간의 LocalDateTime.now())가 아니라 공지가 정한 값(지난 시각 T1) 그대로 저장된다")
        fun `작성 시각은 공지 값 그대로`() {
            val saved = noticeRepository.save(draft())

            assertThat(stored(saved.id)).containsEntry("created_at", text(T1)).containsEntry("updated_at", text(T1))
            assertThat(listOf(saved.createdAt, saved.updatedAt)).containsOnly(T1)
        }

        @Test
        @DisplayName("게시로 저장하면 게시 시각이 마이크로초까지 그대로 저장된다")
        fun `게시 저장 - 게시 시각`() {
            val saved = noticeRepository.save(Notice.create("게시", "본문", false, NoticeStatus.PUBLISHED, T1))
            flushAndClear()

            assertThat(stored(saved.id)).containsEntry("status", "PUBLISHED").containsEntry("published_at", text(T1))
            assertThat(noticeRepository.findById(saved.id)!!.publishedAt).isEqualTo(T1)
        }

        @Test
        @DisplayName("한국어만(30,000바이트)·이모지 섞인 10,000자 본문과 100자 제목도 C302 없이 저장되고 그대로 읽힌다")
        fun `10000자 본문 저장`() {
            val title = "가".repeat(Notice.TITLE_MAX_LENGTH)
            val korean = "가".repeat(Notice.CONTENT_MAX_LENGTH)
            val mixed = "😀".repeat(2_500) + "가".repeat(Notice.CONTENT_MAX_LENGTH - 5_000)
            assertThat(listOf(korean, mixed)).allSatisfy { assertThat(it).hasSize(Notice.CONTENT_MAX_LENGTH) }

            val ids = listOf(korean, mixed).map { noticeRepository.save(draft(title = title, content = it)).id }
            flushAndClear()

            assertThat(ids.map { noticeRepository.findById(it)!!.content }).containsExactly(korean, mixed)
            assertThat(noticeRepository.findById(ids.first())!!.title).isEqualTo(title)
        }

        @Test
        @DisplayName("없는 id는 null이다")
        fun `없는 id`() {
            noticeRepository.save(draft())

            assertThat(noticeRepository.findById(NoticeId(MISSING_ID))).isNull()
        }
    }

    @Nested
    @DisplayName("publish·unpublish 전이표(명세 4.1 3~6행)")
    inner class Transition {

        @Test
        @DisplayName("게시 이력 없는 DRAFT를 게시하면 PUBLISHED가 되고 게시 시각·수정 시각이 지금 시각이다")
        fun `DRAFT에서 게시`() {
            val id = noticeRepository.save(draft()).id

            assertThat(noticeRepository.publish(id, T2)).isEqualTo(1)
            flushAndClear()

            assertThat(stored(id)).containsEntry("status", "PUBLISHED").containsEntry("published_at", text(T2))
                .containsEntry("updated_at", text(T2))
        }

        @Test
        @DisplayName("PUBLISHED를 비공개로 내리면 DRAFT가 되고 게시 시각은 그대로, 수정 시각은 지금 시각이다")
        fun `PUBLISHED에서 비공개`() {
            val id = savePublished(T1)

            assertThat(noticeRepository.unpublish(id, T2)).isEqualTo(1)
            flushAndClear()

            assertThat(stored(id)).containsEntry("status", "DRAFT").containsEntry("published_at", text(T1))
                .containsEntry("updated_at", text(T2))
        }

        @Test
        @DisplayName("한 번 게시했다 내린 공지를 다시 게시하면 게시 시각은 처음 값 그대로다(COALESCE)")
        fun `다시 게시 - 첫 게시 시각 유지`() {
            val id = savePublished(T1)
            noticeRepository.unpublish(id, T2)

            assertThat(noticeRepository.publish(id, T3)).isEqualTo(1)
            flushAndClear()

            assertThat(stored(id)).containsEntry("status", "PUBLISHED").containsEntry("published_at", text(T1))
                .containsEntry("updated_at", text(T3))
        }

        @Test
        @DisplayName("게시 이력 없는 DRAFT를 다시 비공개로 해도 DRAFT이고 게시 시각은 null 그대로다")
        fun `DRAFT에서 비공개 - null 유지`() {
            val id = noticeRepository.save(draft()).id

            assertThat(noticeRepository.unpublish(id, T2)).isEqualTo(1)
            flushAndClear()

            assertThat(stored(id)).containsEntry("status", "DRAFT").containsEntry("published_at", null)
                .containsEntry("updated_at", text(T2))
        }

        @Test
        @DisplayName("PUBLISHED를 다시 게시해도 PUBLISHED이고 게시 시각은 그대로다(수정 시각만 지금 시각)")
        fun `PUBLISHED에서 게시 - 그대로`() {
            val id = savePublished(T1)

            assertThat(noticeRepository.publish(id, T2)).isEqualTo(1)
            flushAndClear()

            assertThat(stored(id)).containsEntry("status", "PUBLISHED").containsEntry("published_at", text(T1))
                .containsEntry("updated_at", text(T2))
        }
    }

    @Nested
    @DisplayName("조작마다 자기 컬럼만 바꾼다")
    inner class Columns {

        @Test
        @DisplayName("수정은 제목·본문·고정·수정 시각만 바꾸고 상태·게시 시각·작성 시각은 건드리지 않는다")
        fun `수정은 상태와 게시 시각을 건드리지 않는다`() {
            val id = savePublished(T1)
            val before = stored(id)

            assertThat(noticeRepository.updateContent(id, "새 제목", "새 본문", true, T2)).isEqualTo(1)
            flushAndClear()

            val after = stored(id)
            assertThat(after).containsEntry("title", "새 제목").containsEntry("content", "새 본문")
                .containsEntry("is_pinned", true).containsEntry("updated_at", text(T2))
            assertThat(after).containsEntry("status", "PUBLISHED").containsEntry("published_at", text(T1))
                .containsEntry("created_at", before["created_at"])
        }

        @Test
        @DisplayName("게시·비공개는 제목·본문·고정을 건드리지 않는다")
        fun `게시 전환은 내용을 건드리지 않는다`() {
            val id = noticeRepository.save(draft(title = "그대로", content = "본문 그대로", pinned = true)).id

            noticeRepository.publish(id, T2)
            noticeRepository.unpublish(id, T3)
            flushAndClear()

            assertThat(stored(id)).containsEntry("title", "그대로").containsEntry("content", "본문 그대로")
                .containsEntry("is_pinned", true)
        }

        @Test
        @DisplayName("같은 값과 같은 시각으로 다시 수정해도 영향 행 수는 1이다(바뀐 행이 아니라 찾은 행을 센다)")
        fun `같은 값으로 수정해도 1`() {
            val id = noticeRepository.save(draft(title = "제목", content = "본문", pinned = false)).id
            noticeRepository.updateContent(id, "제목", "본문", false, T2)

            assertThat(noticeRepository.updateContent(id, "제목", "본문", false, T2)).isEqualTo(1)
            assertThat(noticeRepository.unpublish(id, T2)).isEqualTo(1)
        }
    }

    @Nested
    @DisplayName("수정 시각은 뒤로 가지 않는다(잠금 전에 잰 시각이 늦게 쓰여도)")
    inner class MonotonicUpdatedAt {

        @Test
        @DisplayName("지금 수정 시각보다 이른 시각으로 수정·게시·비공개를 해도 수정 시각은 그대로이고, 나머지 값은 바뀐다")
        fun `이른 시각은 수정 시각을 되돌리지 않는다`() {
            val id = noticeRepository.save(draft(title = "처음")).id
            noticeRepository.publish(id, T3)

            assertThat(noticeRepository.updateContent(id, "늦게 온 수정", "본문", true, T2)).isEqualTo(1)
            assertThat(stored(id)).containsEntry("title", "늦게 온 수정").containsEntry("updated_at", text(T3))
                .containsEntry("published_at", text(T3))

            noticeRepository.unpublish(id, T2)
            assertThat(stored(id)).containsEntry("status", "DRAFT").containsEntry("updated_at", text(T3))
            noticeRepository.publish(id, T2)
            assertThat(stored(id)).containsEntry("status", "PUBLISHED").containsEntry("updated_at", text(T3))
                .containsEntry("published_at", text(T3))
        }
    }

    @Nested
    @DisplayName("없는 id와 삭제")
    inner class Missing {

        @Test
        @DisplayName("없는 id의 수정·게시·비공개·삭제는 0을 돌려주고 다른 공지는 그대로다")
        fun `없는 id는 0`() {
            val other = noticeRepository.save(draft(title = "다른 공지")).id
            val missing = NoticeId(MISSING_ID)

            assertThat(noticeRepository.updateContent(missing, "제목", "본문", true, T2)).isZero()
            assertThat(noticeRepository.publish(missing, T2)).isZero()
            assertThat(noticeRepository.unpublish(missing, T2)).isZero()
            assertThat(noticeRepository.deleteById(missing)).isZero()
            flushAndClear()

            assertThat(stored(other)).containsEntry("title", "다른 공지").containsEntry("status", "DRAFT")
        }

        @Test
        @DisplayName("삭제하면 1을 돌려주고 행이 사라지며, 지운 id의 수정·게시·비공개·삭제는 0이다")
        fun `삭제 뒤에는 0`() {
            val id = savePublished(T1)

            assertThat(noticeRepository.deleteById(id)).isEqualTo(1)
            flushAndClear()

            assertThat(noticeRepository.findById(id)).isNull()
            assertThat(noticeRepository.updateContent(id, "제목", "본문", true, T2)).isZero()
            assertThat(noticeRepository.publish(id, T2)).isZero()
            assertThat(noticeRepository.unpublish(id, T2)).isZero()
            assertThat(noticeRepository.deleteById(id)).isZero()
        }
    }

    @Nested
    @DisplayName("findAllForAdmin")
    inner class FindAllForAdmin {

        @Test
        @DisplayName("상태와 상관없이 id 내림차순(만든 순 최신)으로 나눠 주고(본문 없는 요약), 전체 수·쪽 수·마지막 여부가 맞다")
        fun `id 내림차순 페이지`() {
            val notices = listOf(draft(title = "첫"), published("둘", T1), draft(title = "셋"))
            val ids = notices.map { noticeRepository.save(it).id }
            flushAndClear()

            val first = noticeRepository.findAllForAdmin(PageRequest.of(0, 2))
            val last = noticeRepository.findAllForAdmin(PageRequest.of(1, 2))

            assertThat(first.content.map { it.id }).containsExactly(ids[2].value, ids[1].value)
            assertThat(first.content.map { it.status }).containsExactly(NoticeStatus.DRAFT, NoticeStatus.PUBLISHED)
            assertThat(listOf(first.totalElements, first.totalPages.toLong())).containsExactly(3L, 2L)
            assertThat(first.isLast).isFalse()
            assertThat(last.content.map { it.id }).containsExactly(ids[0].value)
            assertThat(last.isLast).isTrue()
        }

        @Test
        @DisplayName("공지가 없으면 빈 쪽이고 전체 수 0이다")
        fun `빈 목록`() {
            val page = noticeRepository.findAllForAdmin(PageRequest.of(0, 20))

            assertThat(page.content).isEmpty()
            assertThat(page.totalElements).isZero()
        }
    }

    @Nested
    @DisplayName("countVisiblePinned")
    inner class CountVisiblePinned {

        @Test
        @DisplayName("게시 상태이고 게시 시각이 지금 이하(같은 순간 포함)인 고정 공지만 센다")
        fun `보이는 고정 공지만 센다`() {
            listOf(NOW, NOW.minusNanos(1_000)).forEach { noticeRepository.save(published("보임", it, pinned = true)) }
            noticeRepository.save(published("1µs 뒤", NOW.plusNanos(1_000), pinned = true))
            noticeRepository.save(published("고정 아님", NOW.minusDays(1), pinned = false))
            val unpublished = noticeRepository.save(published("내린 고정", NOW.minusDays(1), pinned = true)).id
            noticeRepository.unpublish(unpublished, NOW)
            noticeRepository.save(draft(title = "비공개 고정", pinned = true))
            flushAndClear()

            assertThat(noticeRepository.countVisiblePinned(NOW)).isEqualTo(2)
            assertThat(noticeRepository.countVisiblePinned(NOW.plusNanos(1_000))).isEqualTo(3)
            assertThat(noticeRepository.countVisiblePinned(NOW.minusNanos(1_000))).isEqualTo(1)
        }
    }

    private fun draft(title: String = "공지", content: String = "본문", pinned: Boolean = false): Notice {
        return Notice.create(title, content, pinned, NoticeStatus.DRAFT, T1)
    }

    private fun published(title: String, publishedAt: LocalDateTime, pinned: Boolean = false): Notice {
        return Notice.create(title, "본문", pinned, NoticeStatus.PUBLISHED, publishedAt)
    }

    private fun savePublished(publishedAt: LocalDateTime): NoticeId {
        return noticeRepository.save(Notice.create("게시 공지", "본문", false, NoticeStatus.PUBLISHED, publishedAt)).id
    }

    private fun stored(id: NoticeId): Map<String, Any?> {
        return jdbcTemplate.queryForMap(
            "SELECT title, content, status, is_pinned, DATE_FORMAT(published_at, '$MICROS') AS published_at, " +
                "DATE_FORMAT(created_at, '$MICROS') AS created_at, DATE_FORMAT(updated_at, '$MICROS') AS updated_at " +
                "FROM notice WHERE id = ?",
            id.value
        )
    }

    private fun text(time: LocalDateTime): String {
        val iso = time.toString()
        return if (iso.length == SECONDS_TEXT_LENGTH) "$iso.000000" else iso.padEnd(MICROS_TEXT_LENGTH, '0')
    }

    private companion object {
        const val MISSING_ID = 999_999L
        const val MICROS = "%Y-%m-%dT%H:%i:%s.%f"
        const val SECONDS_TEXT_LENGTH = 19
        const val MICROS_TEXT_LENGTH = 26
        val T1: LocalDateTime = LocalDateTime.of(2026, 12, 1, 10, 0, 0, 123_456_000)
        val T2: LocalDateTime = LocalDateTime.of(2026, 12, 2, 11, 30, 0, 654_321_000)
        val T3: LocalDateTime = LocalDateTime.of(2026, 12, 3, 9, 15, 0, 5_000)
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 13, 21, 0, 0, 500_000)
    }
}
