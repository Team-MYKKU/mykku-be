package com.example.mykku.notification.adapter.output.event

import org.springframework.boot.context.properties.bind.Bindable
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.bind.UnboundConfigurationPropertiesException
import org.springframework.core.env.Environment

internal data class ReceiverAllowlistBindingFailure(val unboundKeys: List<String>) {

    companion object {
        const val KEY = "notification.community.receiver-allowlist"

        fun detect(environment: Environment): ReceiverAllowlistBindingFailure? = try {
            Binder.get(environment).bind(KEY, Bindable.listOf(String::class.java))
            null
        } catch (exception: RuntimeException) {
            ReceiverAllowlistBindingFailure(unboundKeys(exception))
        }

        private fun unboundKeys(exception: RuntimeException): List<String> =
            (exception.cause as? UnboundConfigurationPropertiesException)?.unboundProperties.orEmpty()
                .map { it.name.toString() }
                .sorted()
    }
}
