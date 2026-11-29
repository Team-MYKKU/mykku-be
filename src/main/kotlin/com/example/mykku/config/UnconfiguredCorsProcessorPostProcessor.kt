package com.example.mykku.config

import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.stereotype.Component
import org.springframework.web.servlet.handler.AbstractHandlerMapping

@Component
class UnconfiguredCorsProcessorPostProcessor : BeanPostProcessor {

    override fun postProcessBeforeInitialization(bean: Any, beanName: String): Any {
        if (bean is AbstractHandlerMapping) {
            bean.corsProcessor = PROCESSOR
        }
        return bean
    }

    private companion object {
        val PROCESSOR = UnconfiguredCorsProcessor()
    }
}
