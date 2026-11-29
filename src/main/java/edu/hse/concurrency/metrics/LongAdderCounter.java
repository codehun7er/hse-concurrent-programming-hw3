package edu.hse.concurrency.metrics;

import java.util.concurrent.atomic.LongAdder;

final class LongAdderCounter implements Counter, Metric {

    private final LongAdder events = new LongAdder();

    @Override
    public void increment() {
        events.increment();
    }

    @Override
    public long count() {
        return events.sum();
    }
}
