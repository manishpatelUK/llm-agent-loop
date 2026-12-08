package io.github.manishpateluk.llmagentloop.decision;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One question for a {@link DecisionModel} about a request's input. The three kinds are the ones
 * decision-model APIs share: OpenAI's Decisions API calls them {@code predicate}, {@code choice}
 * and {@code score}; TypeSafe's Jev calls them {@code noul}, {@code choice} and {@code score}.
 */
public sealed interface Question {

    /** What to evaluate, in natural language. */
    String instructions();

    /** A yes/no question or a true/false statement; answered with the probability that it holds. */
    record Predicate(String instructions) implements Question {
        public Predicate {
            Objects.requireNonNull(instructions, "instructions");
        }
    }

    /**
     * Pick one of the options.
     *
     * @param options each option's value mapped to an optional description (null for none), in order; 2 to 255
     */
    record Choice(String instructions, Map<String, String> options) implements Question {
        /** The most options a choice may have, as on both OpenAI's Decisions API and Jev. */
        public static final int MAX_OPTIONS = 255;

        public Choice {
            Objects.requireNonNull(instructions, "instructions");
            Objects.requireNonNull(options, "options");
            if (options.size() < 2 || options.size() > MAX_OPTIONS) {
                throw new IllegalArgumentException("A choice needs 2 to " + MAX_OPTIONS + " options, not " + options.size());
            }
            var copy = new LinkedHashMap<String, String>();
            options.forEach((value, description) -> {
                if (value == null || value.isBlank()) {
                    throw new IllegalArgumentException("A choice's options need non-blank values");
                }
                copy.put(value, description);
            });
            options = java.util.Collections.unmodifiableMap(copy);
        }

        /** A choice between options without descriptions. */
        public static Choice of(String instructions, String... options) {
            var map = new LinkedHashMap<String, String>();
            for (String option : options) {
                if (map.containsKey(option)) {
                    throw new IllegalArgumentException("Duplicate option: " + option);
                }
                map.put(option, null);
            }
            return new Choice(instructions, map);
        }
    }

    /**
     * Rate on an ordered rubric. The answer's score is a probability-weighted level index, from 0 (the
     * first level) to {@code levels.size() - 1}, and can fall between levels.
     *
     * @param levels lowest first; 2 to 10
     */
    record Score(String instructions, List<Level> levels) implements Question {
        /** The most levels a score may have, as on both OpenAI's Decisions API and Jev. */
        public static final int MAX_LEVELS = 10;

        public Score {
            Objects.requireNonNull(instructions, "instructions");
            levels = List.copyOf(Objects.requireNonNull(levels, "levels"));
            if (levels.size() < 2 || levels.size() > MAX_LEVELS) {
                throw new IllegalArgumentException("A score needs 2 to " + MAX_LEVELS + " levels, not " + levels.size());
            }
        }

        /** A score whose levels have labels only. */
        public static Score of(String instructions, String... labels) {
            return new Score(instructions, java.util.Arrays.stream(labels).map(label -> new Level(label, null)).toList());
        }
    }

    /**
     * One level of a {@link Score}.
     *
     * @param description what the level means; may be null
     */
    record Level(String label, String description) {
        public Level {
            Objects.requireNonNull(label, "label");
        }
    }
}
