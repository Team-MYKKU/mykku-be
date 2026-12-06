package com.example.mykku.member.domain

import com.example.mykku.member.adapter.input.web.dto.SetupProfileRequest
import com.example.mykku.member.domain.entity.Member
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("닉네임 정규식 상수 - 도메인 Regex와 프로필 설정 @Pattern이 상수 추출 전 리터럴과 바이트가 같다 (BUG-29)")
class MemberNicknamePatternTest {

    @Test
    fun `닉네임 정규식 상수와 도메인 Regex는 상수 추출 전 리터럴과 같고 플래그가 없다`() {
        assertThat(Member.VALID_NICKNAME_REGEX).isEqualTo(NICKNAME_REGEX_LITERAL)
        assertThat(Member.VALID_NICKNAME_REGEX.toByteArray()).isEqualTo(NICKNAME_REGEX_LITERAL.toByteArray())
        assertThat(Member.VALID_NICKNAME_PATTERN.pattern).isEqualTo(NICKNAME_REGEX_LITERAL)
        assertThat(Member.VALID_NICKNAME_PATTERN.options).isEmpty()
    }

    @Test
    fun `프로필 설정 nickname의 제약 구성과 정규식·플래그·메시지는 상수 추출 전과 같다`() {
        val annotations = SetupProfileRequest::class.java.getDeclaredField("nickname").annotations

        assertThat(annotations.map { it.annotationClass })
            .containsExactlyInAnyOrder(NotBlank::class, Size::class, Pattern::class)
        assertThat(annotations.filterIsInstance<NotBlank>().single().message).isEqualTo("닉네임은 필수입니다")
        val size = annotations.filterIsInstance<Size>().single()
        assertThat(listOf(size.min, size.max, size.message)).containsExactly(0, 10, "닉네임은 최대 10자까지 가능합니다")
        val pattern = annotations.filterIsInstance<Pattern>().single()
        assertThat(pattern.regexp).isEqualTo(NICKNAME_REGEX_LITERAL)
        assertThat(pattern.flags).isEmpty()
        assertThat(pattern.message).isEqualTo("닉네임은 한글, 영문, 숫자만 사용 가능합니다")
    }

    private companion object {
        const val NICKNAME_REGEX_LITERAL = "^[가-힣a-zA-Z0-9\\s]+$"
    }
}
