package com.example.mykku.config

import com.example.mykku.notification.adapter.output.push.FcmPushNotificationAdapter
import com.example.mykku.notification.adapter.output.push.NoOpPushNotificationAdapter
import com.example.mykku.notification.application.port.output.FcmTokenRepository
import com.example.mykku.notification.application.port.output.PushNotificationPort
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import org.springframework.beans.factory.ObjectProvider
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class PushNotificationConfig {

    @Bean
    fun pushNotificationPort(
        firebaseConfig: ObjectProvider<FirebaseConfig>,
        fcmTokenRepository: FcmTokenRepository
    ): PushNotificationPort {
        val firebaseApp = firebaseConfig.ifAvailable?.let { initializedDefaultApp() }
            ?: return NoOpPushNotificationAdapter()
        return FcmPushNotificationAdapter(fcmTokenRepository, FirebaseMessaging.getInstance(firebaseApp))
    }

    private fun initializedDefaultApp(): FirebaseApp? =
        FirebaseApp.getApps().firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
}
