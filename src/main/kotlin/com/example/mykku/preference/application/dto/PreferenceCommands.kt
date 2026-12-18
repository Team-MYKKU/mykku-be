package com.example.mykku.preference.application.dto

import com.example.mykku.preference.domain.vo.PreferenceCategory

data class UpdatePreferenceCommand<T : Enum<T>>(
    val category: PreferenceCategory<T>,
    val memberPk: Long,
    val types: List<T>
)

data class PreferenceResult<T : Enum<T>>(
    val types: List<T>
)
