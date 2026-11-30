package com.example.mykku.email.signup

sealed interface SignupMarker {

    data class Present(val original: String) : SignupMarker

    data object Absent : SignupMarker

    data object Unknown : SignupMarker
}
