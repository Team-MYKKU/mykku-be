package com.example.mykku.notification.application.dto

data class PushMessage(
    val receiverPk: Long,
    val title: String,
    val body: String,
    val data: Map<String, String>
) {
    companion object {
        fun from(command: CreateNotificationCommand): PushMessage =
            PushMessage(
                receiverPk = command.receiverPk,
                title = command.type.description,
                body = command.pushBody ?: command.content,
                data = mapOf(
                    "type" to command.type.name,
                    "relatedResourceId" to (command.relatedResourceId?.toString() ?: ""),
                    "relatedResourceType" to (command.relatedResourceType ?: "")
                )
            )
    }
}
