package com.example.mykku.docs

import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.TestWatcher
import org.springframework.test.web.servlet.ResultHandler
import org.springframework.test.web.servlet.result.MockMvcResultHandlers
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.jvm.optionals.getOrNull

class RequestResponseLogBuffer {

    private val buffer = ByteArrayOutputStream()

    fun resultHandler(): ResultHandler = MockMvcResultHandlers.print(buffer.writer(Charsets.UTF_8))

    fun content(): String = buffer.toString(Charsets.UTF_8)

    fun reset() = buffer.reset()
}

interface RequestResponseLogSource {
    fun requestResponseLog(): String
}

class RequestResponseLogOnFailureExtension(
    private val out: () -> PrintStream = { System.out }
) : TestWatcher {

    override fun testFailed(context: ExtensionContext, cause: Throwable?) {
        context.testInstances.getOrNull()?.allInstances.orEmpty()
            .filterIsInstance<RequestResponseLogSource>()
            .forEach { out().print(it.requestResponseLog()) }
    }
}
