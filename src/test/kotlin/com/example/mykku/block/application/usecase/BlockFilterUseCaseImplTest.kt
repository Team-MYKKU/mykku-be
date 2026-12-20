package com.example.mykku.block.application.usecase

import com.example.mykku.block.application.port.output.KeywordBlockRepository
import com.example.mykku.block.application.port.output.MemberBlockRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@DisplayName("차단 필터 서비스 filterContent 단위 테스트")
class BlockFilterUseCaseImplTest {

    @Mock
    private lateinit var memberBlockRepository: MemberBlockRepository

    @Mock
    private lateinit var keywordBlockRepository: KeywordBlockRepository

    @InjectMocks
    private lateinit var blockFilterService: BlockFilterUseCaseImpl

    @Test
    @DisplayName("내가 차단한 회원과 나를 차단한 회원의 항목을 모두 빼고 나머지는 원래 순서대로 돌려준다")
    fun `filterContent - 양방향 차단 회원의 항목을 뺀다`() {
        stubBlocks(blockedByViewer = listOf(BLOCKED_BY_VIEWER), blockingViewer = listOf(BLOCKING_VIEWER))
        val first = Item(OTHER_AUTHOR, "첫 글", "내용")
        val second = Item(OTHER_AUTHOR + 1, "둘째 글", "내용")
        val items = listOf(
            Item(BLOCKED_BY_VIEWER, "차단한 회원 글", "내용"),
            first,
            Item(BLOCKING_VIEWER, "나를 차단한 회원 글", "내용"),
            second
        )

        assertThat(filter(items)).containsExactly(first, second)
    }

    @Test
    @DisplayName("저장된 소문자 키워드가 제목이나 본문을 소문자로 바꾼 값에 일부로 들어 있으면 그 항목을 뺀다")
    fun `filterContent - 제목과 본문의 키워드를 대소문자 무시 부분 일치로 뺀다`() {
        stubBlocks(keywords = listOf("spoiler", "스포"))
        val kept = Item(OTHER_AUTHOR, "평범한 제목", "평범한 본문")
        val items = listOf(
            Item(OTHER_AUTHOR, "BIG SPOILER 주의", "본문"),
            kept,
            Item(OTHER_AUTHOR, "제목", "SpOiLeRs ahead"),
            Item(OTHER_AUTHOR, null, "스포일러 있음"),
            Item(OTHER_AUTHOR, "스포츠 소식", null)
        )

        assertThat(filter(items)).containsExactly(kept)
    }

    @Test
    @DisplayName("작성자가 null인 항목은 회원 차단으로 빠지지 않고 키워드가 들어 있을 때만 빠진다")
    fun `filterContent - 작성자 null 항목은 키워드로만 거른다`() {
        stubBlocks(blockedByViewer = listOf(BLOCKED_BY_VIEWER), keywords = listOf("spoiler"))
        val withoutAuthor = Item(null, "탈퇴한 작성자 글", "내용")
        val items = listOf(withoutAuthor, Item(null, "탈퇴한 작성자 spoiler 글", "내용"))

        assertThat(filter(items)).containsExactly(withoutAuthor)
    }

    @Test
    @DisplayName("조회 회원 id가 null이면 차단 저장소를 조회하지 않고 목록을 그대로 돌려준다")
    fun `filterContent - 비로그인이면 거르지 않는다`() {
        val items = listOf(Item(BLOCKED_BY_VIEWER, "spoiler", "spoiler"), Item(null, "제목", "내용"))

        val result = blockFilterService.filterContent(items, null, { it.authorId }, EXTRACTORS)

        assertThat(result).isSameAs(items)
        verifyNoInteractions(memberBlockRepository, keywordBlockRepository)
    }

    @Test
    @DisplayName("목록이 비어 있으면 차단 저장소를 조회하지 않고 빈 목록을 돌려준다")
    fun `filterContent - 빈 목록은 그대로 돌려준다`() {
        val result = filter(emptyList())

        assertThat(result).isEmpty()
        verifyNoInteractions(memberBlockRepository, keywordBlockRepository)
    }

    @Test
    @DisplayName("숨김 회원 ID를 받으면 회원 차단을 다시 조회하지 않고 받은 집합으로 작성자를 거르며 키워드는 조회해 거른다")
    fun `filterContent - 받은 숨김 회원 ID로 작성자를 거르고 키워드는 조회해 거른다`() {
        whenever(keywordBlockRepository.findKeywordsByMemberId(VIEWER)).thenReturn(listOf("spoiler"))
        val kept = Item(OTHER_AUTHOR, "평범한 제목", "평범한 본문")
        val items = listOf(Item(BLOCKED_BY_VIEWER, "제목", "내용"), kept, Item(OTHER_AUTHOR, "SPOILER", "내용"))

        val result = filterHiding(items, VIEWER)

        assertThat(result).containsExactly(kept)
        verifyNoInteractions(memberBlockRepository)
    }

    @Test
    @DisplayName("숨김 회원 ID를 받아도 비로그인이거나 목록이 비면 차단 저장소를 조회하지 않고 그대로 돌려준다")
    fun `filterContent - 숨김 회원 ID를 받아도 비로그인과 빈 목록은 조회하지 않는다`() {
        val items = listOf(Item(BLOCKED_BY_VIEWER, "spoiler", "내용"))

        assertThat(filterHiding(items, null)).isSameAs(items)
        assertThat(filterHiding(emptyList(), VIEWER)).isEmpty()
        verifyNoInteractions(memberBlockRepository, keywordBlockRepository)
    }

    private fun filterHiding(items: List<Item>, viewer: Long?): List<Item> =
        blockFilterService.filterContent(items, viewer, setOf(BLOCKED_BY_VIEWER), { it.authorId }, EXTRACTORS)

    private fun stubBlocks(
        blockedByViewer: List<Long> = emptyList(),
        blockingViewer: List<Long> = emptyList(),
        keywords: List<String> = emptyList()
    ) {
        whenever(memberBlockRepository.findBlockedIdsByBlockerId(VIEWER)).thenReturn(blockedByViewer)
        whenever(memberBlockRepository.findBlockerIdsByBlockedId(VIEWER)).thenReturn(blockingViewer)
        whenever(keywordBlockRepository.findKeywordsByMemberId(VIEWER)).thenReturn(keywords)
    }

    private fun filter(items: List<Item>): List<Item> =
        blockFilterService.filterContent(items, VIEWER, { it.authorId }, EXTRACTORS)

    private data class Item(val authorId: Long?, val title: String?, val content: String?)

    companion object {
        private const val VIEWER = 7L
        private const val BLOCKED_BY_VIEWER = 21L
        private const val BLOCKING_VIEWER = 34L
        private const val OTHER_AUTHOR = 50L
        private val EXTRACTORS: List<(Item) -> String?> = listOf({ it.title }, { it.content })
    }
}
