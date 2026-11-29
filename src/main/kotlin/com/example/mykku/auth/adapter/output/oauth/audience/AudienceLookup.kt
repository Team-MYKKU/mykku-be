package com.example.mykku.auth.adapter.output.oauth.audience

sealed interface AudienceLookup {

    data class Issued(val claims: Map<String, String?>) : AudienceLookup

    data class TokenRejected(val status: Int) : AudienceLookup

    data class Unavailable(val reason: String) : AudienceLookup
}
