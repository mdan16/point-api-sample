package com.example.point.service.domain;

/** ポイントの量。0 以上の整数（設計資料 1章「前提」）。符号は量ではなく明細（{@link Entry}）が持つ。 */
public record Points(long value) implements Comparable<Points> {

    public static final Points ZERO = new Points(0);

    public Points {
        if (value < 0) {
            throw new IllegalArgumentException("ポイントは 0 以上です: " + value);
        }
    }

    public Points plus(Points other) {
        return new Points(Math.addExact(value, other.value));
    }

    public Points minus(Points other) {
        return new Points(value - other.value);
    }

    public Points min(Points other) {
        return value <= other.value ? this : other;
    }

    public boolean isZero() {
        return value == 0;
    }

    public boolean isGreaterThan(Points other) {
        return value > other.value;
    }

    @Override
    public int compareTo(Points other) {
        return Long.compare(value, other.value);
    }
}
