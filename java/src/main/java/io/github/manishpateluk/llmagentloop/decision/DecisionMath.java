package io.github.manishpateluk.llmagentloop.decision;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns probability distributions into answers, for implementations whose model returns only
 * probabilities. Confidence follows Jev's published definitions, so answers read the same whichever
 * model gave them.
 */
public final class DecisionMath {

    private DecisionMath() {
    }

    /**
     * Clamps each value to at least 0 and scales them to sum to 1. All zeros (or non-finite values)
     * become a uniform distribution.
     */
    public static List<Double> normalize(List<? extends Number> values) {
        if (values.isEmpty()) {
            return List.of();
        }
        var clamped = new ArrayList<Double>(values.size());
        double sum = 0;
        for (Number value : values) {
            double v = value == null ? 0 : value.doubleValue();
            v = Double.isFinite(v) && v > 0 ? v : 0;
            clamped.add(v);
            sum += v;
        }
        if (sum <= 0) {
            double uniform = 1.0 / values.size();
            return clamped.stream().map(v -> uniform).toList();
        }
        double total = sum;
        return clamped.stream().map(v -> v / total).toList();
    }

    /** The index of the largest value; the first one on a tie. */
    public static int argmax(List<Double> probabilities) {
        int best = 0;
        for (int i = 1; i < probabilities.size(); i++) {
            if (probabilities.get(i) > probabilities.get(best)) {
                best = i;
            }
        }
        return best;
    }

    /**
     * A choice's confidence: how far the top option's probability is above a uniform guess,
     * {@code (pmax - 1/n) / (1 - 1/n)}. 0 for a uniform distribution, 1 for a certain one.
     */
    public static double choiceConfidence(List<Double> probabilities) {
        int n = probabilities.size();
        if (n < 2) {
            return 1;
        }
        double pmax = probabilities.get(argmax(probabilities));
        return clamp((pmax - 1.0 / n) / (1 - 1.0 / n));
    }

    /** A score's value: the probability-weighted level index. */
    public static double expectedLevel(List<Double> probabilities) {
        double score = 0;
        for (int i = 0; i < probabilities.size(); i++) {
            score += i * probabilities.get(i);
        }
        return score;
    }

    /**
     * A score's confidence: 1 minus the mean distance from the most likely level, relative to that of
     * a uniform distribution, so mass on distant levels lowers it more than mass on neighbours.
     */
    public static double scoreConfidence(List<Double> probabilities) {
        int n = probabilities.size();
        if (n < 2) {
            return 1;
        }
        int m = argmax(probabilities);
        double spread = 0;
        for (int i = 0; i < n; i++) {
            spread += probabilities.get(i) * Math.abs(i - m);
        }
        double uniformSpread = 0;
        for (int i = 0; i < n; i++) {
            uniformSpread += Math.abs(i - (n - 1) / 2.0);
        }
        uniformSpread /= n;
        return clamp(1 - spread / uniformSpread);
    }

    private static double clamp(double value) {
        return Math.max(0, Math.min(1, value));
    }
}
