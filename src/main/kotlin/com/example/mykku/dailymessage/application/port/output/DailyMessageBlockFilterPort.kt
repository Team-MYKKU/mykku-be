package com.example.mykku.dailymessage.application.port.output

interface DailyMessageBlockFilterPort {
    fun getHiddenMemberIds(viewerId: Long?): Set<Long>
}
