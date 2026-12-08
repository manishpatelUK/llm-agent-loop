package io.github.manishpateluk.llmagentloop.testing;

import io.github.manishpateluk.llmagentloop.decision.Answer;
import io.github.manishpateluk.llmagentloop.decision.DecisionModel;
import io.github.manishpateluk.llmagentloop.decision.DecisionRequest;
import io.github.manishpateluk.llmagentloop.decision.Decisions;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * A scripted {@link DecisionModel} for tests: each call takes the next scripted reply and records
 * the request. Running out of replies throws, so a test never passes on an unscripted call.
 *
 * <pre>{@code
 * MockDecisionModel decider = new MockDecisionModel()
 *         .answer(Map.of("urgent", new Answer.Predicate(0.9)));
 * }</pre>
 */
public final class MockDecisionModel implements DecisionModel {

    private final Deque<Function<DecisionRequest, Decisions>> script = new ArrayDeque<>();
    private final List<DecisionRequest> requests = new CopyOnWriteArrayList<>();

    /** The next call returns these answers, by question name. */
    public MockDecisionModel answer(Map<String, Answer> answers) {
        Map<String, Answer> copy = new java.util.LinkedHashMap<>(answers);
        return respond(request -> new Decisions(copy, "mock/decision-model", null, 0, 0, 0));
    }

    /** The next call is answered by {@code responder}, e.g. to throw or to depend on the request. */
    public synchronized MockDecisionModel respond(Function<DecisionRequest, Decisions> responder) {
        script.addLast(Objects.requireNonNull(responder, "responder"));
        return this;
    }

    /** Every request received, in order. */
    public List<DecisionRequest> requests() {
        return List.copyOf(requests);
    }

    @Override
    public Decisions decide(DecisionRequest request) {
        Function<DecisionRequest, Decisions> responder;
        synchronized (this) {
            requests.add(request);
            responder = script.pollFirst();
        }
        if (responder == null) {
            throw new IllegalStateException("MockDecisionModel ran out of scripted replies at call " + requests.size());
        }
        return responder.apply(request);
    }
}
