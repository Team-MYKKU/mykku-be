package com.example.mykku.block.application.usecase

import com.example.mykku.block.application.dto.UnblockKeywordCommand
import com.example.mykku.block.application.port.output.KeywordBlockRepository
import com.example.mykku.block.exception.BlockErrorCode
import com.example.mykku.block.exception.BlockException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@DisplayName("키워드 차단 해제 서비스 단위 테스트")
class UnblockKeywordUseCaseImplTest {

    @Mock
    private lateinit var keywordBlockRepository: KeywordBlockRepository

    @InjectMocks
    private lateinit var unblockKeywordService: UnblockKeywordUseCaseImpl

    @Test
    @DisplayName("앞뒤 공백을 지우고 소문자로 바꾼 키워드가 내 차단 목록에 없으면 KEYWORD_BLOCK_NOT_FOUND이고 지우지 않는다")
    fun `unblockKeyword - 차단하지 않은 키워드면 KEYWORD_BLOCK_NOT_FOUND다`() {
        whenever(keywordBlockRepository.existsByMemberIdAndKeyword(MEMBER_PK, "spoiler")).thenReturn(false)

        val exception = assertThrows<BlockException> { unblock(" SPOILER ") }

        assertThat(exception.errorCode).isEqualTo(BlockErrorCode.KEYWORD_BLOCK_NOT_FOUND)
        verify(keywordBlockRepository, never()).deleteByMemberIdAndKeyword(any(), any())
    }

    @Test
    @DisplayName("내가 차단한 키워드면 내 회원 PK와 앞뒤 공백을 지우고 소문자로 바꾼 키워드로 지운다")
    fun `unblockKeyword - 회원 PK와 정규화한 키워드로 지운다`() {
        whenever(keywordBlockRepository.existsByMemberIdAndKeyword(MEMBER_PK, "spoiler")).thenReturn(true)

        unblock(" SPOILER ")

        verify(keywordBlockRepository).deleteByMemberIdAndKeyword(MEMBER_PK, "spoiler")
    }

    private fun unblock(keyword: String) =
        unblockKeywordService.unblockKeyword(UnblockKeywordCommand(memberId = MEMBER_PK, keyword = keyword))

    companion object {
        private const val MEMBER_PK = 5L
    }
}
