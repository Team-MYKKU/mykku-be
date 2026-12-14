package com.example.mykku.preference.exception

import com.example.mykku.common.exception.BaseDomainException

/**
 * 지금은 던지는 곳이 없다. PR101~PR104는 코드 목록(/api/error-codes)에 남아 있고,
 * 에러 응답 계약 테스트가 이 예외로 그 응답 형식을 고정하므로 예외와 핸들러를 남긴다.
 */
class PreferenceException(
    errorCode: PreferenceErrorCode
) : BaseDomainException(errorCode)
