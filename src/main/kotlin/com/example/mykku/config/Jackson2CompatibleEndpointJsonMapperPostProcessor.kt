package com.example.mykku.config

import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.boot.actuate.endpoint.jackson.EndpointJsonMapper

class Jackson2CompatibleEndpointJsonMapperPostProcessor : BeanPostProcessor {

    private val endpointMapper by lazy { Jackson2CompatibleDefaults.endpointJsonMapper() }

    override fun postProcessAfterInitialization(bean: Any, beanName: String): Any {
        if (bean !is EndpointJsonMapper) {
            return bean
        }
        return EndpointJsonMapper { endpointMapper }
    }
}
