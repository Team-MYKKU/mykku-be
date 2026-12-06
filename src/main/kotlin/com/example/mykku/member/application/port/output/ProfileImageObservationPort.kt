package com.example.mykku.member.application.port.output

interface ProfileImageObservationPort {
    fun profileImageSaved(memberPk: Long, previous: String?, saved: String)

    fun memberWithdrawn(memberPk: Long, profileImage: String?)
}
