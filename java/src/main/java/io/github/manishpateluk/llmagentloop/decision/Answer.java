package io.github.manishpateluk.llmagentloop.decision;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** A {@link DecisionModel}'s answer to one {@link Question}. */
public sealed interface Answer {

    /**
     * The answer to a {@link Question.Predicate}.
     *
     * @param probability how likely the statement holds, 0 to 1. Near 0.5 means the model can't tell.
     */
    record Predicate(double probability) implements Answer {
    }

    /**
     * The answer to a {@link Question.Choice}.
     *
     * @param choice        the most likely option
     * @param confidence    0 (no better than a guess) to 1 (certain)
     * @param probabilities each option's probability, in the question's order
     */
    record Choice(String choice, double confidence, Map<String, Double> probabilities) implements Answer {
        public Choice {
            Objects.requireNonNull(choice, "choice");
            probabilities = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(probabilities, "probabilities")));
        }
    }

    /**
     * The answer to a {@link Question.Score}.
     *
     * @param score         the probability-weighted level index, from 0 to the top level's index
     * @param confidence    0 (spread over distant levels) to 1 (certain of one level)
     * @param probabilities each level's probability, lowest level first
     */
    record Score(double score, double confidence, List<Double> probabilities) implements Answer {
        public Score {
            probabilities = List.copyOf(Objects.requireNonNull(probabilities, "probabilities"));
        }

        /** The index of the most likely level. */
        public int mostLikelyLevel() {
            return DecisionMath.argmax(probabilities);
        }
    }

    /**
     * The model declined to answer this question; other questions may still have answers.
     *
     * @param reason why, if the model said; may be null
     */
    record Refusal(String reason) implements Answer {
    }
}
