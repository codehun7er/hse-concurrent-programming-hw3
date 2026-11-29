package edu.hse.concurrency.metrics;

sealed interface Metric permits LongAdderCounter, AtomicGauge, CopyOnWriteTimer {
}
