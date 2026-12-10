package com.kushan.core.util

import java.util.concurrent.atomic.AtomicLong

object Ids {
    private val counter = AtomicLong(0)

    fun next(prefix: String = "tab"): String =
        prefix + "-" + System.currentTimeMillis().toString(36) + "-" + counter.incrementAndGet()
}
