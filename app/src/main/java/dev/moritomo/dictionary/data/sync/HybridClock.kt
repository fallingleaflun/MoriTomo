package dev.moritomo.dictionary.data.sync

import java.util.concurrent.atomic.AtomicLong

class HybridClock(private val deviceId: String) {
    private val lastPhysical = AtomicLong(0)
    private val counter = AtomicLong(0)

    fun next(): String {
        val now = System.currentTimeMillis()
        val previous = lastPhysical.get()
        val physical = if (now > previous) {
            lastPhysical.set(now)
            counter.set(0)
            now
        } else {
            counter.incrementAndGet()
            previous
        }
        return "%016d:%08d:%s".format(physical, counter.get(), deviceId)
    }
}

