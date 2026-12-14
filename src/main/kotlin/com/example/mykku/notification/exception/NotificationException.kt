package com.example.mykku.notification.exception

import com.example.mykku.common.exception.BaseDomainException

class NotificationException(
    errorCode: NotificationErrorCode,
    additionalMessage: String? = null,
    cause: Throwable? = null
) : BaseDomainException(errorCode, additionalMessage, cause) {

    companion object {
        fun notificationNotFound(): NotificationException =
            NotificationException(NotificationErrorCode.NOTIFICATION_NOT_FOUND)

        fun notificationNotAuthorized(): NotificationException =
            NotificationException(NotificationErrorCode.NOTIFICATION_NOT_AUTHORIZED)
    }
}
