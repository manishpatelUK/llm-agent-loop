package io.github.manishpateluk.llmagentloop.decision;

import io.github.manishpateluk.llmrouter.provider.Provider;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * A {@link DecisionModel}'s answers to a {@link DecisionRequest}.
 *
 * @param answers       by question name, in the request's order
 * @param model         which model answered, e.g. {@code openai/gpt-6-luna}
 * @param provider      who served it, if known; may be null
 * @param inputTokens   tokens consumed, for metering
 * @param outputTokens  tokens generated (decision APIs typically report 0 and don't charge for them)
 * @param costUsdMicros what the call cost in micro-dollars (millionths of a dollar); 0 if unknown
 */
public record Decisions(Map<String, Answer> answers, String model, Provider provider, long inputTokens,
                        long outputTokens, long costUsdMicros) {

    public Decisions {
        answers = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(answers, "answers")));
        Objects.requireNonNull(model, "model");
    }

    /** The answer to the named question. */
    public Answer answer(String name) {
        Answer answer = answers.get(name);
        if (answer == null) {
            throw new NoSuchElementException("No answer to question '" + name + "'");
        }
        return answer;
    }

    /** The named predicate's probability. Throws if it was refused or isn't a predicate. */
    public double probability(String name) {
        return as(name, Answer.Predicate.class).probability();
    }

    /** The named choice's answer. Throws if it was refused or isn't a choice. */
    public Answer.Choice choice(String name) {
        return as(name, Answer.Choice.class);
    }

    /** The named score's answer. Throws if it was refused or isn't a score. */
    public Answer.Score score(String name) {
        return as(name, Answer.Score.class);
    }

    /** Whether the model declined to answer the named question. */
    public boolean refused(String name) {
        return answer(name) instanceof Answer.Refusal;
    }

    private <T extends Answer> T as(String name, Class<T> type) {
        Answer answer = answer(name);
        if (answer instanceof Answer.Refusal refusal) {
            throw new IllegalStateException("The model declined to answer '" + name + "'"
                    + (refusal.reason() == null ? "" : ": " + refusal.reason()));
        }
        if (!type.isInstance(answer)) {
            throw new IllegalStateException("'" + name + "' was answered as " + answer.getClass().getSimpleName()
                    + ", not " + type.getSimpleName());
        }
        return type.cast(answer);
    }
}
