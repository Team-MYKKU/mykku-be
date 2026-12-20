package com.example.mykku.common.util

import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.CommonException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("requireNoNullElements - 원소 타입이 non-null인 목록에 역직렬화로 들어온 null 원소를 400 C101로 막는다")
class NullElementsTest {

    @Test
    fun `null 원소가 없으면 같은 목록을 그대로 돌려준다`() {
        val values = listOf("a", "b")

        assertThat(values.requireNoNullElements()).isSameAs(values)
        assertThat(emptyList<String>().requireNoNullElements()).isEmpty()
    }

    @Test
    fun `원소 타입이 non-null이어도 null 원소가 하나라도 있으면 C101이다`() {
        listOf(listOf(null, "a"), listOf("a", null), listOf(null)).forEach { raw ->
            val exception = assertThrows<CommonException> { asNonNullElements(raw).requireNoNullElements() }

            assertThat(exception.errorCode).isEqualTo(CommonErrorCode.INVALID_INPUT)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun asNonNullElements(raw: List<String?>): List<String> = raw as List<String>
}
