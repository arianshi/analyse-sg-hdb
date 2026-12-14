package io.github.arianshi.hdb.analytics;

import java.util.Arrays;

/** Small statistics helpers. Each one says what it returns for input it cannot measure: null, not NaN. */
public final class Stats {

    /** Scales a median absolute deviation to a standard deviation for normal data. */
    private static final double MAD_TO_SIGMA = 1.4826;
    /** Scales a mean absolute deviation to a standard deviation for normal data. */
    private static final double MEAN_ABS_TO_SIGMA = 1.2533;

    private Stats() {}

    /** Percentage change from {@code from} to {@code to}; null when {@code from} is zero, as there is no percentage of nothing. */
    public static Double pctChange(double from, double to) {
        return from == 0 ? null : (to - from) / from * 100;
    }

    /**
     * Compound annual growth rate in percent. Null when a value is not positive or the period is not positive, since the
     * growth of a non-positive value has no meaning.
     */
    public static Double cagr(double from, double to, double years) {
        if (from <= 0 || to <= 0 || years <= 0) {
            return null;
        }
        return (Math.pow(to / from, 1 / years) - 1) * 100;
    }

    /**
     * Robust z-scores: how far each value is from the median, in units of the typical spread. The spread is the median
     * absolute deviation; when that is zero (most values equal) it falls back to the mean absolute deviation; when that
     * is zero too, every score is zero.
     */
    public static double[] robustZ(double[] xs) {
        double[] z = new double[xs.length];
        if (xs.length == 0) {
            return z;
        }
        double center = median(xs);
        double[] deviations = new double[xs.length];
        for (int i = 0; i < xs.length; i++) {
            deviations[i] = Math.abs(xs[i] - center);
        }
        double scale = median(deviations) * MAD_TO_SIGMA;
        if (scale == 0) {
            scale = Arrays.stream(deviations).average().orElse(0) * MEAN_ABS_TO_SIGMA;
        }
        if (scale == 0) {
            return z;
        }
        for (int i = 0; i < xs.length; i++) {
            z[i] = (xs[i] - center) / scale;
        }
        return z;
    }

    /** Pearson correlation of two series of the same length; null for fewer than two points or a constant series. */
    public static Double pearson(double[] x, double[] y) {
        if (x.length != y.length) {
            throw new IllegalArgumentException("the series differ in length: " + x.length + " and " + y.length);
        }
        int n = x.length;
        if (n < 2) {
            return null;
        }
        double mx = Arrays.stream(x).average().orElse(0);
        double my = Arrays.stream(y).average().orElse(0);
        double sxy = 0;
        double sxx = 0;
        double syy = 0;
        for (int i = 0; i < n; i++) {
            sxy += (x[i] - mx) * (y[i] - my);
            sxx += (x[i] - mx) * (x[i] - mx);
            syy += (y[i] - my) * (y[i] - my);
        }
        if (sxx == 0 || syy == 0) {
            return null;
        }
        return sxy / Math.sqrt(sxx * syy);
    }

    /** The middle value (the mean of the two middle values for an even count); null for no values. */
    public static Double median(double[] xs) {
        if (xs.length == 0) {
            return null;
        }
        double[] sorted = xs.clone();
        Arrays.sort(sorted);
        int mid = sorted.length / 2;
        return sorted.length % 2 == 1 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
    }
}
