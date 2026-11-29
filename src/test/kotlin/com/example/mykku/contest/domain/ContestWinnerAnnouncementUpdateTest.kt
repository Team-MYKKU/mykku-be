package com.example.mykku.contest.domain

import com.example.mykku.contest.domain.entity.ContestWinnerAnnouncement
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestWinnerAnnouncementId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("ContestWinnerAnnouncement.update 규칙 테스트")
class ContestWinnerAnnouncementUpdateTest {

    @Test
    @DisplayName("공지를 수정하면 제목·내용·발표일을 바꾸고 id·콘테스트·생성 시각은 그대로 둔다")
    fun `공지 수정 - 제목·내용·발표일만 바뀐다`() {
        val updated = announcement().update(title = "수정한 발표", content = "수정한 내용", announcedAt = NEW_ANNOUNCED_AT)

        assertThat(updated.title).isEqualTo("수정한 발표")
        assertThat(updated.content).isEqualTo("수정한 내용")
        assertThat(updated.announcedAt).isEqualTo(NEW_ANNOUNCED_AT)
        assertThat(updated.id).isEqualTo(ANNOUNCEMENT_ID)
        assertThat(updated.contestId).isEqualTo(CONTEST_ID)
        assertThat(updated.createdAt).isEqualTo(CREATED_AT)
    }

    @Test
    @DisplayName("공지를 수정하면 수정 시각을 수정한 시점의 현재 시각으로 바꾼다")
    fun `공지 수정 - 수정 시각 갱신`() {
        val before = LocalDateTime.now()

        val updated = announcement().update(title = "수정한 발표", content = "수정한 내용", announcedAt = NEW_ANNOUNCED_AT)

        assertThat(updated.updatedAt).isBetween(before, LocalDateTime.now())
    }

    private fun announcement(): ContestWinnerAnnouncement {
        return ContestWinnerAnnouncement.reconstitute(
            id = ANNOUNCEMENT_ID,
            contestId = CONTEST_ID,
            title = "처음 발표",
            content = "처음 내용",
            announcedAt = LocalDate.of(2026, 5, 1),
            createdAt = CREATED_AT,
            updatedAt = LocalDateTime.of(2026, 4, 21, 9, 0)
        )
    }

    companion object {
        private val ANNOUNCEMENT_ID = ContestWinnerAnnouncementId(3L)
        private val CONTEST_ID = ContestId(9L)
        private val CREATED_AT = LocalDateTime.of(2026, 4, 20, 9, 0, 0, 654_321_000)
        private val NEW_ANNOUNCED_AT = LocalDate.of(2026, 5, 8)
    }
}
