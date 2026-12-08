package io.github.manishpateluk.llmagentloop.decision;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What to decide: one input, and named questions about it, all answered in one call. This is the
 * shape decision-model APIs share (OpenAI's Decisions API calls the input {@code input}; Jev calls
 * it {@code state}).
 *
 * <pre>{@code
 * DecisionRequest request = DecisionRequest.builder()
 *         .input("I was charged twice for my order.")
 *         .choice("department", "Which team should handle this?", "billing", "shipping", "other")
 *         .predicate("duplicate_charge", "The customer describes being charged twice.")
 *         .build();
 * }</pre>
 *
 * @param input     what every question is about: text, or a JSON-like value (a {@code Map}, {@code List}
 *                  or record) for structured data
 * @param questions by name, in order; at least one
 */
public record DecisionRequest(Object input, Map<String, Question> questions) {

    public DecisionRequest {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(questions, "questions");
        if (questions.isEmpty()) {
            throw new IllegalArgumentException("A decision request needs at least one question");
        }
        var copy = new LinkedHashMap<String, Question>();
        questions.forEach((name, question) -> {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Question names must be non-blank");
            }
            copy.put(name, Objects.requireNonNull(question, "question " + name));
        });
        questions = Collections.unmodifiableMap(copy);
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Builds a {@link DecisionRequest}; questions keep the order they're added in. */
    public static final class Builder {
        private Object input;
        private final Map<String, Question> questions = new LinkedHashMap<>();

        private Builder() {
        }

        public Builder input(Object input) {
            this.input = input;
            return this;
        }

        public Builder question(String name, Question question) {
            if (questions.containsKey(name)) {
                throw new IllegalArgumentException("Duplicate question name: " + name);
            }
            questions.put(name, question);
            return this;
        }

        public Builder predicate(String name, String instructions) {
            return question(name, new Question.Predicate(instructions));
        }

        public Builder choice(String name, String instructions, String... options) {
            return question(name, Question.Choice.of(instructions, options));
        }

        public Builder choice(String name, String instructions, Map<String, String> optionDescriptions) {
            return question(name, new Question.Choice(instructions, optionDescriptions));
        }

        public Builder score(String name, String instructions, String... levelLabels) {
            return question(name, Question.Score.of(instructions, levelLabels));
        }

        public Builder score(String name, String instructions, List<Question.Level> levels) {
            return question(name, new Question.Score(instructions, levels));
        }

        public DecisionRequest build() {
            return new DecisionRequest(input, questions);
        }
    }
}
