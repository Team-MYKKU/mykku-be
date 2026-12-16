package com.example.mykku.common.domain

/**
 * 콘테스트·이벤트 수정에서 상세 이미지를 통째로 바꾸는 규칙이다.
 *
 * - 유지 목록(keep)은 지금 이미지 안에서 중복 없이 골라야 한다.
 * - 유지 + 새 이미지는 [maxCount]장 이하여야 한다.
 * - 검사 순서는 유지 목록 → 장수다. 둘 다 어기면 유지 목록 예외가 난다.
 * - 교체 뒤 순서는 요청한 유지 순서 다음 새 이미지 순서이고, orderIndex는 0부터 다시 매긴다.
 *
 * 예외는 도메인별 팩토리로 받아 에러 코드(CN112·CN101, EV104·EV101)를 그대로 둔다.
 */
class OrderedImageReplacement private constructor(
    val orderedUrls: List<String>,
    val removedUrls: List<String>
) {
    companion object {
        fun of(
            existingUrls: List<String>,
            keepUrls: List<String>,
            newUrls: List<String>,
            maxCount: Int,
            invalidKeepUrls: () -> RuntimeException,
            limitExceeded: () -> RuntimeException
        ): OrderedImageReplacement {
            if (keepUrls.size != keepUrls.toSet().size || !existingUrls.containsAll(keepUrls)) {
                throw invalidKeepUrls()
            }
            if (keepUrls.size + newUrls.size > maxCount) {
                throw limitExceeded()
            }
            return OrderedImageReplacement(keepUrls + newUrls, existingUrls - keepUrls.toSet())
        }
    }
}
