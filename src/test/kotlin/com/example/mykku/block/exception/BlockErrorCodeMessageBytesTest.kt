package com.example.mykku.block.exception

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("키워드 길이·개수 에러 메시지 바이트 현재 동작 고정 (MAINT-09)")
class BlockErrorCodeMessageBytesTest {

    @Test
    @DisplayName("현재 동작 - BL102 메시지는 '키워드는 50자 이하여야 합니다'와 바이트가 같다")
    fun `현재 동작 - BL102 메시지 바이트`() {
        assertThat(BlockErrorCode.KEYWORD_TOO_LONG.message.toByteArray(UTF_8))
            .isEqualTo("키워드는 50자 이하여야 합니다".toByteArray(UTF_8))
    }

    @Test
    @DisplayName("현재 동작 - BL104 메시지는 '키워드는 최대 100개까지 등록할 수 있습니다'와 바이트가 같다")
    fun `현재 동작 - BL104 메시지 바이트`() {
        assertThat(BlockErrorCode.KEYWORD_LIMIT_EXCEEDED.message.toByteArray(UTF_8))
            .isEqualTo("키워드는 최대 100개까지 등록할 수 있습니다".toByteArray(UTF_8))
    }
}
