package com.example.mykku.contest.application.usecase

import ch.qos.logback.classic.Level
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.application.dto.UpdateContestCommand
import com.example.mykku.contest.application.port.output.ContestImageRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.application.port.output.ContestTagRepository
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.entity.ContestImage
import com.example.mykku.contest.domain.entity.ContestTag
import com.example.mykku.contest.domain.vo.ContestContent
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestImageId
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.domain.vo.ContestTagId
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.contest.exception.ContestException
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("콘테스트 수정 UseCase - 검증 순서와 저장·이미지·태그 교체의 포트 호출 순서 현재 동작 (READ-22 기준)")
class UpdateContestUseCaseImplTest {

    @Mock
    private lateinit var contestRepository: ContestRepository

    @Mock
    private lateinit var contestImageRepository: ContestImageRepository

    @Mock
    private lateinit var contestTagRepository: ContestTagRepository

    @InjectMocks
    private lateinit var useCase: UpdateContestUseCaseImpl

    @Test
    @DisplayName("성공 - 콘테스트·태그·이미지 조회 뒤 저장, 이미지 삭제·저장, 태그 삭제·저장 순서이고 이미지는 유지 다음 새 순서다")
    fun `성공 경로의 포트 호출 순서`() {
        stubContest(ContestStatusType.ACTIVE)
        stubCurrent(tags = listOf("기존"), urls = listOf(A, B))

        useCase.execute(command(keep = listOf(B), new = listOf(C), tags = listOf("새태그")))

        val (images, tags) = verifyFullReplacementOrder()
        verifyNoMoreInteractions(contestRepository, contestImageRepository, contestTagRepository)
        assertThat(images.map { "${it.orderIndex}:${it.url}" }).containsExactly("0:$B", "1:$C")
        assertThat(tags.map { it.title }).containsExactly("새태그")
    }

    @Test
    @DisplayName("성공 - 태그가 같으면 태그를 지우거나 저장하지 않고 이미지 교체만 한다")
    fun `태그가 같으면 태그 교체를 건너뛴다`() {
        stubContest(ContestStatusType.ACTIVE)
        stubCurrent(tags = listOf("기존"), urls = listOf(A))

        useCase.execute(command(keep = listOf(A), new = emptyList(), tags = listOf(" 기존 ")))

        inOrder(contestRepository, contestImageRepository, contestTagRepository) {
            verify(contestTagRepository).findByContestIds(listOf(CONTEST_ID))
            verify(contestImageRepository).findByContestIds(listOf(CONTEST_ID))
            verify(contestRepository).save(any())
            verify(contestImageRepository).deleteAllByContestId(CONTEST_ID)
            verify(contestImageRepository).saveAll(any())
        }
        verifyNoMoreInteractions(contestImageRepository, contestTagRepository)
    }

    @Test
    @DisplayName("성공 - 썸네일을 바꾸고 이미지를 빼면 INFO 한 줄에 바꾸기 전 썸네일과 뺀 이미지 URL을 남긴다")
    fun `교체 로그는 바꾸기 전 썸네일과 뺀 이미지를 남긴다`() {
        stubContest(ContestStatusType.ACTIVE)
        stubCurrent(tags = listOf("기존"), urls = listOf(A, B))

        val logs = LogCapture(UpdateContestUseCaseImpl::class.java).use { capture ->
            useCase.execute(command(keep = listOf(B), new = emptyList(), thumbnailUrl = NEW_THUMB))
            capture.messages(Level.INFO)
        }

        assertThat(logs).containsExactly("contest images replaced id=1, previousThumbnail=$THUMB, removedImages=[$A]")
    }

    @Test
    @DisplayName("CN113 - 태그가 비면 유지 이미지가 남의 URL이어도 CN113이고 태그·이미지를 읽지 않는다")
    fun `태그 검증이 이미지 검증보다 먼저다`() {
        stubContest(ContestStatusType.ACTIVE)

        val command = command(keep = listOf(FOREIGN), new = emptyList(), tags = listOf(" "))

        assertCode(command, ContestErrorCode.CONTEST_TAG_REQUIRED)

        verifyNoInteractions(contestTagRepository, contestImageRepository)
        verifyNoMoreInteractions(contestRepository)
    }

    @Test
    @DisplayName("CN112 - 유지 이미지가 남의 URL이면 기간이 역전돼도 CN112이고 저장하지 않는다")
    fun `유지 이미지 검증이 기간 검증보다 먼저다`() {
        stubContest(ContestStatusType.ACTIVE)
        stubCurrent(tags = listOf("기존"), urls = listOf(A))

        val command = command(keep = listOf(FOREIGN), new = emptyList(), reversed = true)

        assertCode(command, ContestErrorCode.INVALID_KEEP_IMAGE_URLS)

        verifyNoMoreInteractions(contestRepository, contestImageRepository, contestTagRepository)
    }

    @Test
    @DisplayName("CN101 - 이미지가 10장을 넘으면 수상자 선정 뒤 태그 변경(CN116 대상)이어도 CN101이고 저장하지 않는다")
    fun `이미지 장수 검증이 수정 잠금 검증보다 먼저다`() {
        stubContest(ContestStatusType.WINNER_SELECTED)
        stubCurrent(tags = listOf("기존"), urls = listOf(A))

        val command = command(keep = listOf(A), new = ELEVEN.drop(1), tags = listOf("새태그"))

        assertCode(command, ContestErrorCode.CONTEST_IMAGE_LIMIT_EXCEEDED)

        verifyNoMoreInteractions(contestRepository, contestImageRepository, contestTagRepository)
    }

    private fun verifyFullReplacementOrder(): Pair<List<ContestImage>, List<ContestTag>> {
        val images = argumentCaptor<List<ContestImage>>()
        val tags = argumentCaptor<List<ContestTag>>()
        inOrder(contestRepository, contestImageRepository, contestTagRepository) {
            verify(contestRepository).findByIdForUpdate(CONTEST_ID)
            verify(contestTagRepository).findByContestIds(listOf(CONTEST_ID))
            verify(contestImageRepository).findByContestIds(listOf(CONTEST_ID))
            verify(contestRepository).save(any())
            verify(contestImageRepository).deleteAllByContestId(CONTEST_ID)
            verify(contestImageRepository).saveAll(images.capture())
            verify(contestTagRepository).deleteAllByContestId(CONTEST_ID)
            verify(contestTagRepository).saveAll(tags.capture())
        }
        return images.firstValue to tags.firstValue
    }

    private fun assertCode(command: UpdateContestCommand, expected: ContestErrorCode) {
        val exception = assertThrows<ContestException> { useCase.execute(command) }
        assertThat(exception.errorCode).isEqualTo(expected)
    }

    private fun stubContest(status: ContestStatusType) {
        whenever(contestRepository.findByIdForUpdate(CONTEST_ID)).thenReturn(contest(status))
    }

    private fun stubCurrent(tags: List<String>, urls: List<String>) {
        whenever(contestTagRepository.findByContestIds(listOf(CONTEST_ID))).thenReturn(tags.mapIndexed(::tag))
        whenever(contestImageRepository.findByContestIds(listOf(CONTEST_ID))).thenReturn(urls.mapIndexed(::image))
    }

    private fun tag(index: Int, title: String): ContestTag =
        ContestTag.reconstitute(ContestTagId(index + 1L), title, CONTEST_ID, NOW, NOW)

    private fun image(index: Int, url: String): ContestImage =
        ContestImage.reconstitute(ContestImageId(index + 1L), url, index, CONTEST_ID, NOW, NOW)

    private fun command(
        keep: List<String>,
        new: List<String>,
        tags: List<String> = listOf("기존"),
        reversed: Boolean = false,
        thumbnailUrl: String? = null
    ) = UpdateContestCommand(
        contestId = CONTEST_ID.value,
        content = ContestContent("새 제목", null, null, if (reversed) END else START, if (reversed) START else END),
        thumbnailUrl = thumbnailUrl,
        keepImageUrls = keep,
        newImageUrls = new,
        tags = tags
    )

    private fun contest(status: ContestStatusType): Contest = Contest.reconstitute(
        id = CONTEST_ID,
        title = "제목",
        subTitle = null,
        description = null,
        startedAt = START,
        expiredAt = END,
        thumbnailUrl = THUMB,
        status = status,
        createdAt = NOW,
        updatedAt = NOW,
        visibility = ContentVisibility.PUBLIC
    )

    private companion object {
        val CONTEST_ID = ContestId(1L)
        const val A = "https://cdn.example.com/a.jpg"
        const val B = "https://cdn.example.com/b.jpg"
        const val C = "https://cdn.example.com/c.jpg"
        const val FOREIGN = "https://cdn.example.com/other-contest.jpg"
        const val THUMB = "https://cdn.example.com/thumb.jpg"
        const val NEW_THUMB = "https://cdn.example.com/new-thumb.jpg"
        val ELEVEN = (1..11).map { "https://cdn.example.com/new-$it.jpg" }
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 1, 10, 0)
        val START: LocalDateTime = LocalDateTime.of(2026, 12, 1, 0, 0)
        val END: LocalDateTime = LocalDateTime.of(2026, 12, 31, 0, 0)
    }
}
