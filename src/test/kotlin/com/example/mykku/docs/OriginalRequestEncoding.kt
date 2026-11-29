package com.example.mykku.docs

import org.springframework.test.web.servlet.MvcResult
import org.springframework.test.web.servlet.ResultHandler
import org.springframework.test.web.servlet.request.RequestPostProcessor
import org.springframework.test.web.servlet.setup.ConfigurableMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcConfigurer
import org.springframework.web.context.WebApplicationContext

object OriginalRequestEncoding : MockMvcConfigurer, ResultHandler {

    private val ATTRIBUTE: String = OriginalRequestEncoding::class.java.name

    override fun beforeMockMvcCreated(
        builder: ConfigurableMockMvcBuilder<*>,
        context: WebApplicationContext
    ): RequestPostProcessor = RequestPostProcessor { request ->
        request.setAttribute(ATTRIBUTE, Captured(request.characterEncoding))
        request
    }

    override fun handle(result: MvcResult) {
        val captured = result.request.getAttribute(ATTRIBUTE) as? Captured ?: return
        result.request.characterEncoding = captured.encoding
    }

    private class Captured(val encoding: String?)
}
