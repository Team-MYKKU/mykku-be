package com.example.mykku.preference.application.port.input

import com.example.mykku.preference.application.dto.UpdatePreferenceCommand

interface UpdatePreferenceUseCase {
    fun <T : Enum<T>> updatePreferences(command: UpdatePreferenceCommand<T>)
}
