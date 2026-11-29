package com.example.mykku.common.logging

import org.slf4j.MDC

class MdcPropagatingRunnable(
    val delegate: Runnable,
    private val submittedContext: Map<String, String>?
) : Runnable {

    override fun run() {
        val previousContext: Map<String, String>? = MDC.getCopyOfContextMap()
        replaceContext(submittedContext)
        try {
            delegate.run()
        } finally {
            replaceContext(previousContext)
        }
    }

    private fun replaceContext(context: Map<String, String>?) {
        if (context.isNullOrEmpty()) {
            MDC.clear()
            return
        }
        MDC.setContextMap(context)
    }
}
