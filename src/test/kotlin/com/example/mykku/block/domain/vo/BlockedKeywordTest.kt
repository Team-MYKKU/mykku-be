package com.example.mykku.block.domain.vo

import com.example.mykku.block.exception.BlockErrorCode
import com.example.mykku.block.exception.BlockException
import com.example.mykku.block.policy.BlockLimits
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("BlockedKeyword 값 객체 테스트 (MAINT-09)")
class BlockedKeywordTest {

    @Nested
    @DisplayName("of 메서드")
    inner class Of {

        @Test
        @DisplayName("앞뒤 공백을 지우고 소문자로 바꾸며 가운데 공백은 남긴다")
        fun `키워드 생성 - 앞뒤 공백 제거와 소문자 변환`() {
            assertThat(BlockedKeyword.of("  Spoiler Alert\n").value).isEqualTo("spoiler alert")
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["\u00A0spoiler\u00A0", "\u3000spoiler\u3000", "\u00A0\u3000 spoiler \t"])
        @DisplayName("Kotlin trim이 지우는 NBSP·전각 공백도 앞뒤에서 지운다")
        fun `키워드 생성 - NBSP와 전각 공백 제거`(raw: String) {
            assertThat(BlockedKeyword.of(raw).value).isEqualTo("spoiler")
        }

        @Test
        @DisplayName("대문자는 소문자로 바꾼다")
        fun `키워드 생성 - 대문자 소문자 변환`() {
            assertThat(BlockedKeyword.of("SPOILER").value).isEqualTo("spoiler")
        }

        @Test
        @DisplayName("정규화 뒤 50자면 만들 수 있다")
        fun `키워드 생성 - 정규화 뒤 50자`() {
            val keyword = BlockedKeyword.of(" " + "k".repeat(BlockLimits.KEYWORD_MAX_LENGTH) + " ")

            assertThat(keyword.value).hasSize(BlockLimits.KEYWORD_MAX_LENGTH)
        }

        @Test
        @DisplayName("정규화 뒤 51자면 KEYWORD_TOO_LONG이다")
        fun `키워드 생성 - 정규화 뒤 51자`() {
            val tooLong = "k".repeat(BlockLimits.KEYWORD_MAX_LENGTH + 1)

            val exception = assertThrows<BlockException> { BlockedKeyword.of(tooLong) }

            assertThat(exception.errorCode).isEqualTo(BlockErrorCode.KEYWORD_TOO_LONG)
        }

        @Test
        @DisplayName("소문자로 바꾸면 길이가 늘어나는 '\u0130'는 바꾼 뒤 길이로 검사해 25개는 50자, 26개는 52자로 KEYWORD_TOO_LONG이다")
        fun `키워드 생성 - 소문자 변환으로 길어지는 문자는 변환 뒤 길이로 검사`() {
            assertThat(BlockedKeyword.of("\u0130".repeat(25)).value).isEqualTo("i\u0307".repeat(25))

            val exception = assertThrows<BlockException> { BlockedKeyword.of("\u0130".repeat(26)) }

            assertThat(exception.errorCode).isEqualTo(BlockErrorCode.KEYWORD_TOO_LONG)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["", "   ", "\u00A0\u3000\n"])
        @DisplayName("정규화 뒤 비면 KEYWORD_EMPTY이다")
        fun `키워드 생성 - 빈 값`(raw: String) {
            val exception = assertThrows<BlockException> { BlockedKeyword.of(raw) }

            assertThat(exception.errorCode).isEqualTo(BlockErrorCode.KEYWORD_EMPTY)
        }

        @Test
        @DisplayName("공백만 60자여도 길이보다 빈 값을 먼저 검사해 KEYWORD_EMPTY이다")
        fun `키워드 생성 - 긴 공백은 빈 값`() {
            val exception = assertThrows<BlockException> { BlockedKeyword.of(" ".repeat(60)) }

            assertThat(exception.errorCode).isEqualTo(BlockErrorCode.KEYWORD_EMPTY)
        }

        @Test
        @DisplayName("NFC·NFKC 정규화를 하지 않아 분해형 café(e + U+0301)는 5자 그대로, 전각 대문자는 전각 소문자로만 바뀐다")
        fun `키워드 생성 - NFC·NFKC로 바꾸지 않는다`() {
            assertThat(BlockedKeyword.of(DECOMPOSED_CAFE).value).isEqualTo(DECOMPOSED_CAFE).hasSize(5)
            assertThat(BlockedKeyword.of(FULL_WIDTH_SPOILER_UPPER).value).isEqualTo(FULL_WIDTH_SPOILER_LOWER)
        }

        @Test
        @DisplayName("분해형 é 26개는 NFC면 26자지만 NFC를 하지 않아 52자로 보고 KEYWORD_TOO_LONG이다")
        fun `키워드 생성 - 분해형 문자는 분해된 길이로 검사`() {
            val exception = assertThrows<BlockException> { BlockedKeyword.of(DECOMPOSED_E.repeat(26)) }

            assertThat(exception.errorCode).isEqualTo(BlockErrorCode.KEYWORD_TOO_LONG)
        }
    }

    @Nested
    @DisplayName("normalize 메서드")
    inner class Normalize {

        @Test
        @DisplayName("of와 같은 방식으로 앞뒤 공백을 지우고 소문자로 바꾸지만 검증하지 않는다")
        fun `정규화 - 검증 없이 정규화만 한다`() {
            assertThat(BlockedKeyword.normalize("\u00A0SPOILER\u3000")).isEqualTo("spoiler")
            assertThat(BlockedKeyword.normalize("   ")).isEmpty()
            assertThat(BlockedKeyword.normalize("K".repeat(51))).isEqualTo("k".repeat(51))
        }

        @Test
        @DisplayName("normalize도 NFC·NFKC로 바꾸지 않아 해제 비교에 분해형·전각 문자가 그대로 들어간다")
        fun `정규화 - NFC·NFKC로 바꾸지 않는다`() {
            assertThat(BlockedKeyword.normalize(DECOMPOSED_CAFE)).isEqualTo(DECOMPOSED_CAFE)
            assertThat(BlockedKeyword.normalize(FULL_WIDTH_SPOILER_UPPER)).isEqualTo(FULL_WIDTH_SPOILER_LOWER)
        }
    }

    private companion object {
        const val DECOMPOSED_E = "e\u0301"
        const val DECOMPOSED_CAFE = "caf$DECOMPOSED_E"
        const val FULL_WIDTH_SPOILER_UPPER = "\uFF33\uFF30\uFF2F\uFF29\uFF2C\uFF25\uFF32"
        const val FULL_WIDTH_SPOILER_LOWER = "\uFF53\uFF50\uFF4F\uFF49\uFF4C\uFF45\uFF52"
    }
}
