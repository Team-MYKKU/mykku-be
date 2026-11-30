package com.example.mykku.auth.adapter.output.observation

object SessionObservationKeys {

    const val PREFIX = "auth:session-observe:"
    const val RECORDS = PREFIX + "records"
    const val FAMILY_PREFIX = PREFIX + "family:"
    const val NO_TOKEN = PREFIX + "token:-"
    const val AMBIGUOUS_FAMILY = "?ambiguous"

    fun token(hash: String): String = PREFIX + "token:" + hash

    fun family(id: String): String = FAMILY_PREFIX + id

    fun member(memberPk: Long): String = PREFIX + "member:" + memberPk
}
