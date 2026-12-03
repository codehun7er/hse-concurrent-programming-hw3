package edu.hse.concurrency.metrics;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

final class CopyOnWriteTimer implements Timer, Metric {

    private final long[] upperBoundsNanos;
    private final AtomicReference<State> state;

    CopyOnWriteTimer(long[] upperBoundsNanos) {
        this.upperBoundsNanos = upperBoundsNanos;
        this.state = new AtomicReference<>(new State(0, 0, 0, new long[upperBoundsNanos.length + 1]));
    }

    @Override
    public void record(long nanos) {
        if (nanos < 0) {
            throw new IllegalArgumentException("Negative duration: " + nanos);
        }
        int firstBucket = firstBucketContaining(nanos);
        State current;
        State next;
        do {
            current = state.get();
            next = current.plus(nanos, firstBucket);
        } while (!state.compareAndSet(current, next));
    }

    @Override
    public TimerSnapshot snapshot() {
        State current = state.get();
        return new TimerSnapshot(current.count, current.totalNanos, current.maxNanos,
                Arrays.stream(current.cumulativeBuckets).boxed().toList());
    }

    private int firstBucketContaining(long nanos) {
        int bucket = 0;
        while (bucket < upperBoundsNanos.length && nanos > upperBoundsNanos[bucket]) {
            bucket++;
        }
        return bucket;
    }

    private record State(long count, long totalNanos, long maxNanos, long[] cumulativeBuckets) {

        State plus(long nanos, int firstBucket) {
            long[] buckets = cumulativeBuckets.clone();
            for (int bucket = firstBucket; bucket < buckets.length; bucket++) {
                buckets[bucket]++;
            }
            return new State(count + 1, totalNanos + nanos, Math.max(maxNanos, nanos), buckets);
        }
    }
}
