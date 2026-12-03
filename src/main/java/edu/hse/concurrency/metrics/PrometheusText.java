package edu.hse.concurrency.metrics;

import java.math.BigDecimal;
import java.util.Map;
import java.util.stream.Collectors;

final class PrometheusText {

    private final StringBuilder text = new StringBuilder();

    void append(String name, MetricFamily family) {
        text.append("# TYPE ").append(name).append(' ').append(typeName(family.type())).append('\n');
        family.series().forEach((id, metric) -> {
            String labels = labels(id.tags());
            switch (metric) {
                case LongAdderCounter counter -> sample(name, labels, Long.toString(counter.count()));
                case AtomicGauge gauge -> sample(name, labels, Long.toString(gauge.get()));
                case CopyOnWriteTimer timer -> histogram(name, labels, family.upperBoundsNanos(), timer.snapshot());
            }
        });
    }

    @Override
    public String toString() {
        return text.toString();
    }

    private void histogram(String name, String labels, long[] upperBoundsNanos, TimerSnapshot snapshot) {
        for (int bucket = 0; bucket < upperBoundsNanos.length; bucket++) {
            sample(name + "_bucket", withLe(labels, seconds(upperBoundsNanos[bucket])),
                    Long.toString(snapshot.cumulativeBuckets().get(bucket)));
        }
        sample(name + "_bucket", withLe(labels, "+Inf"), Long.toString(snapshot.cumulativeBuckets().getLast()));
        sample(name + "_count", labels, Long.toString(snapshot.count()));
        sample(name + "_sum", labels, seconds(snapshot.totalNanos()));
    }

    private void sample(String name, String labels, String value) {
        text.append(name);
        if (!labels.isEmpty()) {
            text.append('{').append(labels).append('}');
        }
        text.append(' ').append(value).append('\n');
    }

    private static String typeName(MetricType type) {
        return switch (type) {
            case COUNTER -> "counter";
            case GAUGE -> "gauge";
            case TIMER -> "histogram";
        };
    }

    private static String labels(Map<String, String> tags) {
        return tags.entrySet().stream()
                .map(tag -> label(tag.getKey(), tag.getValue()))
                .collect(Collectors.joining(","));
    }

    private static String withLe(String labels, String le) {
        String leLabel = label("le", le);
        return labels.isEmpty() ? leLabel : labels + "," + leLabel;
    }

    private static String label(String key, String value) {
        return key + "=\"" + escape(value) + "\"";
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    private static String seconds(long nanos) {
        return BigDecimal.valueOf(nanos, 9).stripTrailingZeros().toPlainString();
    }
}
