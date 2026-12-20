package com.example.mykku.common.web

import com.example.mykku.config.Jackson2CompatibleDefaults
import com.fasterxml.jackson.annotation.JsonFormat
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import tools.jackson.databind.annotation.JsonDeserialize
import tools.jackson.databind.exc.MismatchedInputException
import java.time.LocalDate

@DisplayName("NonEmptyLocalDateDeserializer - 그 속성의 기본 LocalDate 해석을 쓰고, null이 아닌 값이 null로 풀리면 거절한다")
class NonEmptyLocalDateDeserializerTest {

    private val mapper = Jackson2CompatibleDefaults.jsonMapper()

    data class DateRequest(
        @JsonDeserialize(using = NonEmptyLocalDateDeserializer::class)
        val date: LocalDate?
    )

    data class PlainDateRequest(val date: LocalDate?)

    data class PatternDateRequest(
        @JsonFormat(pattern = "yyyy/MM/dd")
        @JsonDeserialize(using = NonEmptyLocalDateDeserializer::class)
        val date: LocalDate?
    )

    @Test
    fun `값이 없거나 null이면 역직렬화기를 부르지 않아 null이다`() {
        assertThat(read("{}").date).isNull()
        assertThat(read("""{"date":null}""").date).isNull()
    }

    @ParameterizedTest(name = "date={0}")
    @ValueSource(strings = ["[]", "\"\"", "\" \"", "\"\\t\"", "\"\\u0000\""])
    fun `기본 해석이 null로 푸는 빈 배열·빈 문자열은 형식 오류로 거절한다`(json: String) {
        assertThat(mapper.readValue("""{"date":$json}""", PlainDateRequest::class.java).date).isNull()

        assertThrows<MismatchedInputException> { read("""{"date":$json}""") }
    }

    @ParameterizedTest(name = "date={0}")
    @CsvSource(delimiter = '|', value = ["\"2026-02-01\"|2026-02-01", "[2026,2,1]|2026-02-01", "0|1970-01-01"])
    fun `기본 해석이 받는 값은 그대로 받는다`(json: String, expected: LocalDate) {
        assertThat(read("""{"date":$json}""").date).isEqualTo(expected)
    }

    @Test
    fun `속성에 단 날짜 형식(JsonFormat)을 기본 해석처럼 따른다`() {
        val request = mapper.readValue("""{"date":"2026/02/01"}""", PatternDateRequest::class.java)

        assertThat(request.date).isEqualTo(LocalDate.of(2026, 2, 1))
    }

    private fun read(json: String): DateRequest = mapper.readValue(json, DateRequest::class.java)
}
