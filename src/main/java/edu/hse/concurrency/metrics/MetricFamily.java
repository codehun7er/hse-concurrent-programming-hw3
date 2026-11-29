package edu.hse.concurrency.metrics;

import java.util.concurrent.ConcurrentMap;

record MetricFamily(MetricType type, long[] upperBoundsNanos, ConcurrentMap<MetricId, Metric> series) {
}
