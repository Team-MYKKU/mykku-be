package com.example.mykku.notification.adapter.output.event

internal class ReceiverAllowlist private constructor(
    private val receiverIds: Set<Long>,
    val invalidEntries: List<String>
) {

    fun permits(receiverId: Long?): Boolean = when {
        invalidEntries.isNotEmpty() -> false
        receiverIds.isEmpty() -> true
        else -> receiverId != null && receiverId in receiverIds
    }

    companion object {
        fun parse(entries: List<String>): ReceiverAllowlist {
            val values = entries.map(String::trim).filter(String::isNotEmpty)
            val (ids, invalid) = values.partition { it.toLongOrNull() != null }
            return ReceiverAllowlist(ids.map(String::toLong).toSet(), invalid)
        }
    }
}
