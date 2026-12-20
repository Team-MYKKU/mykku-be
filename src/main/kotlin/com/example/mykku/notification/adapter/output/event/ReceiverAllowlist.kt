package com.example.mykku.notification.adapter.output.event

internal class ReceiverAllowlist private constructor(
    private val receiverPks: Set<Long>,
    val invalidEntries: List<String>
) {

    fun permits(receiverPk: Long?): Boolean = when {
        invalidEntries.isNotEmpty() -> false
        receiverPks.isEmpty() -> true
        else -> receiverPk != null && receiverPk in receiverPks
    }

    companion object {
        fun parse(entries: List<String>): ReceiverAllowlist {
            val values = entries.map(String::trim).filter(String::isNotEmpty)
            val (ids, invalid) = values.partition { it.toLongOrNull() != null }
            return ReceiverAllowlist(ids.map(String::toLong).toSet(), invalid)
        }
    }
}
