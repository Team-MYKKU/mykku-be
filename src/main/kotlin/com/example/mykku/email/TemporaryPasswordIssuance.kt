package com.example.mykku.email

import com.example.mykku.common.redis.RedisCallBudget
import com.example.mykku.email.limit.TemporaryPasswordReservation

class TemporaryPasswordIssuance(val email: String, val budget: RedisCallBudget) {
    var reservation: TemporaryPasswordReservation? = null
    var issuedMemberPk: Long? = null
}
