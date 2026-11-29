package com.example.mykku.contest.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestWinnerAnnouncementJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestWinnerAnnouncementJpaRepository
import com.example.mykku.contest.application.port.output.ContestWinnerAnnouncementRepository
import com.example.mykku.contest.domain.entity.ContestWinnerAnnouncement
import com.example.mykku.contest.domain.vo.ContestId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("ContestWinnerAnnouncementRepositoryAdapter 통합 테스트")
class ContestWinnerAnnouncementRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var contestWinnerAnnouncementRepository: ContestWinnerAnnouncementRepository

    @Autowired
    private lateinit var contestWinnerAnnouncementJpaRepository: ContestWinnerAnnouncementJpaRepository

    @Nested
    @DisplayName("save 메서드")
    inner class SaveTest {

        @Test
        @DisplayName("공지가 없는 콘테스트에 저장하면 그 콘테스트의 공지 행을 하나 만든다")
        fun `공지 저장 - 처음 저장하면 새 행을 만든다`() {
            val contest = createAndSaveContest()

            val saved = contestWinnerAnnouncementRepository.save(announcementOf(contest, "수상자 발표", "축하합니다", MARCH_1))
            flushAndClear()

            val stored = storedOf(contest)
            assertThat(stored.map { it.id }).containsExactly(saved.id.value)
            assertThat(stored.single().title).isEqualTo("수상자 발표")
            assertThat(stored.single().content).isEqualTo("축하합니다")
            assertThat(stored.single().announcedAt).isEqualTo(MARCH_1)
        }

        @Test
        @DisplayName("같은 콘테스트에 새 공지로 다시 저장하면 행을 더 만들지 않고 같은 id 행의 제목·내용·발표일을 바꾼다")
        fun `공지 저장 - 다시 저장하면 같은 행을 갱신한다`() {
            val contest = createAndSaveContest()
            val first = contestWinnerAnnouncementRepository.save(announcementOf(contest, "수상자 발표", "축하합니다", MARCH_1))
            flushAndClear()

            val second = contestWinnerAnnouncementRepository.save(announcementOf(contest, "발표 정정", "다시 축하합니다", MARCH_2))
            flushAndClear()

            val stored = storedOf(contest)
            assertThat(second.id).isEqualTo(first.id)
            assertThat(stored.map { it.id }).containsExactly(first.id.value)
            assertThat(stored.single().title).isEqualTo("발표 정정")
            assertThat(stored.single().content).isEqualTo("다시 축하합니다")
            assertThat(stored.single().announcedAt).isEqualTo(MARCH_2)
        }

        @Test
        @DisplayName("다른 콘테스트에 저장하면 그 콘테스트의 행을 따로 만들고 먼저 있던 콘테스트의 공지는 그대로 둔다")
        fun `공지 저장 - 다른 콘테스트의 공지는 바꾸지 않는다`() {
            val contest = createAndSaveContest(title = "먼저 발표한 콘테스트")
            val other = createAndSaveContest(title = "나중에 발표한 콘테스트")
            val first = contestWinnerAnnouncementRepository.save(announcementOf(contest, "수상자 발표", "축하합니다", MARCH_1))
            flushAndClear()

            val second = contestWinnerAnnouncementRepository.save(announcementOf(other, "다른 발표", "다른 내용", MARCH_2))
            flushAndClear()

            assertThat(second.id).isNotEqualTo(first.id)
            assertThat(storedOf(contest).map { it.id }).containsExactly(first.id.value)
            assertThat(storedOf(contest).single().content).isEqualTo("축하합니다")
            assertThat(storedOf(other).map { it.id }).containsExactly(second.id.value)
        }
    }

    private fun announcementOf(
        contest: ContestJpaEntity,
        title: String,
        content: String,
        announcedAt: LocalDate
    ): ContestWinnerAnnouncement {
        return ContestWinnerAnnouncement.create(ContestId(contest.id!!), title, content, announcedAt)
    }

    private fun storedOf(contest: ContestJpaEntity): List<ContestWinnerAnnouncementJpaEntity> {
        return contestWinnerAnnouncementJpaRepository.findAll().filter { it.contest.id == contest.id }
    }

    private companion object {
        val MARCH_1: LocalDate = LocalDate.of(2026, 3, 1)
        val MARCH_2: LocalDate = LocalDate.of(2026, 3, 2)
    }
}
