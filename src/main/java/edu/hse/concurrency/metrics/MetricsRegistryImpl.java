package edu.hse.concurrency.metrics;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class MetricsRegistryImpl implements MetricsRegistry {

    private static final long[] NO_BOUNDS = {};
    private static final int MAX_BOUNDS = 20;
    private static final List<String> GAUGE_FORBIDDEN_SUFFIXES =
            List.of("_total", "_seconds", "_bucket", "_count", "_sum");

    private final ConcurrentMap<String, MetricFamily> families = new ConcurrentHashMap<>();
    private final List<Subscription> subscriptions = new CopyOnWriteArrayList<>();

    @Override
    public Counter counter(String name, Map<String, String> tags) {
        MetricId id = new MetricId(name, tags);
        requireSuffix(name, "_total");
        return (Counter) register(id, MetricType.COUNTER, NO_BOUNDS);
    }

    @Override
    public Gauge gauge(String name, Map<String, String> tags) {
        MetricId id = new MetricId(name, tags);
        if (GAUGE_FORBIDDEN_SUFFIXES.stream().anyMatch(name::endsWith)) {
            throw new IllegalArgumentException("Invalid gauge name: " + name);
        }
        return (Gauge) register(id, MetricType.GAUGE, NO_BOUNDS);
    }

    @Override
    public Timer timer(String name, Map<String, String> tags, long... upperBoundsNanos) {
        Objects.requireNonNull(upperBoundsNanos, "upperBoundsNanos");
        MetricId id = new MetricId(name, tags);
        requireSuffix(name, "_seconds");
        return (Timer) register(id, MetricType.TIMER, validBounds(upperBoundsNanos.clone()));
    }

    @Override
    public String scrape() {
        var text = new PrometheusText();
        families.forEach(text::append);
        return text.toString();
    }

    @Override
    public Registration onRegistration(RegistrationListener listener) {
        var subscription = new Subscription(Objects.requireNonNull(listener, "listener"));
        subscriptions.add(subscription);
        return subscription;
    }

    private Metric register(MetricId id, MetricType type, long[] upperBoundsNanos) {
        MetricFamily family = families.get(id.name());
        if (family == null) {
            Metric created = create(type, upperBoundsNanos);
            family = families.putIfAbsent(id.name(),
                    new MetricFamily(type, upperBoundsNanos, new ConcurrentHashMap<>(Map.of(id, created))));
            if (family == null) {
                notifySubscribers(id, type);
                return created;
            }
        }
        if (!Arrays.equals(family.upperBoundsNanos(), upperBoundsNanos)) {
            throw new IllegalArgumentException("Conflicting bounds for " + id.name());
        }
        Metric existing = family.series().get(id);
        if (existing != null) {
            return existing;
        }
        Metric created = create(type, family.upperBoundsNanos());
        existing = family.series().putIfAbsent(id, created);
        if (existing != null) {
            return existing;
        }
        notifySubscribers(id, type);
        return created;
    }

    private void notifySubscribers(MetricId id, MetricType type) {
        for (Subscription subscription : subscriptions) {
            try {
                subscription.listener.onRegistration(id, type);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static Metric create(MetricType type, long[] upperBoundsNanos) {
        return switch (type) {
            case COUNTER -> new LongAdderCounter();
            case GAUGE -> new AtomicGauge();
            case TIMER -> new CopyOnWriteTimer(upperBoundsNanos);
        };
    }

    private static void requireSuffix(String name, String suffix) {
        if (!name.endsWith(suffix)) {
            throw new IllegalArgumentException("Metric name must end with " + suffix + ": " + name);
        }
    }

    private static long[] validBounds(long[] bounds) {
        if (bounds.length == 0 || bounds.length > MAX_BOUNDS || bounds[0] < 0) {
            throw new IllegalArgumentException("Invalid timer bounds: " + Arrays.toString(bounds));
        }
        for (int i = 1; i < bounds.length; i++) {
            if (bounds[i] <= bounds[i - 1]) {
                throw new IllegalArgumentException("Invalid timer bounds: " + Arrays.toString(bounds));
            }
        }
        return bounds;
    }

    private final class Subscription implements Registration {

        private final RegistrationListener listener;

        private Subscription(RegistrationListener listener) {
            this.listener = listener;
        }

        @Override
        public void close() {
            subscriptions.remove(this);
        }
    }
}
