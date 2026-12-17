package com.example.mykku.preference.application.port.input

import com.example.mykku.preference.application.dto.PreferenceResult
import com.example.mykku.preference.domain.vo.PreferenceCategory

interface GetPreferenceUseCase {
    fun <T : Enum<T>> getPreferences(category: PreferenceCategory<T>, memberId: Long): PreferenceResult<T>
}
