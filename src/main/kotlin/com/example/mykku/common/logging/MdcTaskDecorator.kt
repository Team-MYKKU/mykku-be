package com.example.mykku.common.logging

import org.slf4j.MDC
import org.springframework.core.task.TaskDecorator

object MdcTaskDecorator : TaskDecorator {

    override fun decorate(runnable: Runnable): Runnable {
        return MdcPropagatingRunnable(runnable, MDC.getCopyOfContextMap())
    }
}
