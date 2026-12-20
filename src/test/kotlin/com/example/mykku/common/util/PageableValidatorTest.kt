package com.example.mykku.common.util

import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.CommonException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort

@DisplayName("PageableValidator 단위 테스트")
class PageableValidatorTest {

    @Test
    fun `범위 안의 page와 size는 정렬 없는 PageRequest가 된다`() {
        val pageable = PageableValidator.validateAndCreate(3, 20)

        assertThat(pageable).isEqualTo(PageRequest.of(3, 20, Sort.unsorted()))
        assertThat(pageable.sort.isUnsorted).isTrue()
    }

    @ParameterizedTest(name = "size 경계값 {0}은 그대로 쓴다")
    @ValueSource(ints = [1, 1000])
    fun `size 경계값 1과 1000은 그대로 쓴다`(size: Int) {
        val pageable = PageableValidator.validateAndCreate(0, size)

        assertThat(pageable).isEqualTo(PageRequest.of(0, size))
    }

    @ParameterizedTest(name = "page={0}이면 INVALID_PAGE_NUMBER로 거부한다")
    @ValueSource(ints = [-1, Int.MIN_VALUE])
    fun `page가 음수면 INVALID_PAGE_NUMBER로 거부한다`(page: Int) {
        val exception = assertThrows<CommonException> { PageableValidator.validateAndCreate(page, 20) }

        assertThat(exception.errorCode).isEqualTo(CommonErrorCode.INVALID_PAGE_NUMBER)
    }

    @ParameterizedTest(name = "size={0}이면 INVALID_PAGE_SIZE로 거부한다")
    @ValueSource(ints = [0, -1, 1001, Int.MAX_VALUE])
    fun `size가 1 미만이거나 1000을 넘으면 INVALID_PAGE_SIZE로 거부한다`(size: Int) {
        val exception = assertThrows<CommonException> { PageableValidator.validateAndCreate(0, size) }

        assertThat(exception.errorCode).isEqualTo(CommonErrorCode.INVALID_PAGE_SIZE)
    }

    @Test
    fun `page와 size가 모두 범위 밖이면 page를 먼저 검사해 INVALID_PAGE_NUMBER로 거부한다`() {
        val exception = assertThrows<CommonException> { PageableValidator.validateAndCreate(-1, 0) }

        assertThat(exception.errorCode).isEqualTo(CommonErrorCode.INVALID_PAGE_NUMBER)
    }

    @Test
    fun `Sort를 넘기면 그 정렬을 그대로 담는다`() {
        val sort = Sort.by(Sort.Direction.ASC, "id")

        val pageable = PageableValidator.validateAndCreate(1, 10, sort)

        assertThat(pageable).isEqualTo(PageRequest.of(1, 10, sort))
    }

    @Test
    fun `정렬 속성만 넘기면 DESC 정렬을 기본으로 쓴다`() {
        val pageable = PageableValidator.validateAndCreate(1, 10, "createdAt")

        assertThat(pageable).isEqualTo(PageRequest.of(1, 10, Sort.by(Sort.Direction.DESC, "createdAt")))
    }

    @Test
    fun `정렬 속성과 방향을 넘기면 그 방향으로 정렬한다`() {
        val pageable = PageableValidator.validateAndCreate(0, 5, "id", Sort.Direction.ASC)

        assertThat(pageable).isEqualTo(PageRequest.of(0, 5, Sort.by(Sort.Direction.ASC, "id")))
    }

    @ParameterizedTest(name = "page={0}, size={1}")
    @CsvSource("2147483,1000", "2147483647,1", "1073741823,2")
    fun `page×size가 Int 최대값 이하면 그대로 만든다`(page: Int, size: Int) {
        val pageable = PageableValidator.validateAndCreate(page, size)
        val sorted = PageableValidator.validateAndCreate(page, size, "createdAt")

        assertThat(pageable).isEqualTo(PageRequest.of(page, size))
        assertThat(sorted.offset).isEqualTo(page.toLong() * size).isLessThanOrEqualTo(Int.MAX_VALUE.toLong())
    }

    @ParameterizedTest(name = "page={0}, size={1}")
    @CsvSource("2147484,1000", "1073741824,2", "2147483647,2", "8388608,256", "4294968,1000", "16777216,256")
    fun `page×size가 Int 최대값을 넘으면 두 오버로드 모두 INVALID_PAGE_NUMBER로 거부한다 (BUG-11)`(page: Int, size: Int) {
        val unsorted = assertThrows<CommonException> { PageableValidator.validateAndCreate(page, size) }
        val sorted = assertThrows<CommonException> { PageableValidator.validateAndCreate(page, size, "createdAt") }

        assertThat(listOf(unsorted, sorted).map { it.errorCode }).containsOnly(CommonErrorCode.INVALID_PAGE_NUMBER)
    }

    @ParameterizedTest(name = "page={0}, size={1}")
    @CsvSource("2147484,1001", "2147483647,0")
    fun `page×size가 넘어도 size가 범위 밖이면 두 오버로드 모두 INVALID_PAGE_SIZE가 먼저다`(page: Int, size: Int) {
        val unsorted = assertThrows<CommonException> { PageableValidator.validateAndCreate(page, size) }
        val sorted = assertThrows<CommonException> { PageableValidator.validateAndCreate(page, size, "createdAt") }

        assertThat(listOf(unsorted, sorted).map { it.errorCode }).containsOnly(CommonErrorCode.INVALID_PAGE_SIZE)
    }

    @Test
    fun `정렬 속성을 받는 오버로드도 같은 page와 size 규칙으로 거부한다`() {
        val pageError = assertThrows<CommonException> { PageableValidator.validateAndCreate(-1, 10, "createdAt") }
        val sizeError = assertThrows<CommonException> { PageableValidator.validateAndCreate(0, 1001, "createdAt") }

        assertThat(pageError.errorCode).isEqualTo(CommonErrorCode.INVALID_PAGE_NUMBER)
        assertThat(sizeError.errorCode).isEqualTo(CommonErrorCode.INVALID_PAGE_SIZE)
    }
}
