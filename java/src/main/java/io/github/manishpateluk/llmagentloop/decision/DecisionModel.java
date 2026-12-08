package io.github.manishpateluk.llmagentloop.decision;

import io.github.manishpateluk.llmrouter.LlmRouter;
import io.github.manishpateluk.llmrouter.config.RouterConfig;

/**
 * Answers predefined questions about an input with calibrated probabilities instead of prose: is
 * this statement true, which of these options applies, where does this fall on a rubric. For
 * routing, triage, approvals and screening, where an agent needs a decision it can act on and a
 * confidence it can threshold.
 *
 * <p>One interface for any decision model. Implement it over a dedicated decision API (OpenAI's
 * Decisions API, TypeSafe's Jev), a local classifier or a rules engine; or use {@link #llm} to have
 * any chat model answer through {@code llm-router}. {@link DecisionRequest}, {@link Question} and
 * {@link Answer} follow the shape those APIs share, so an adapter is a direct mapping.
 *
 * <pre>{@code
 * DecisionModel model = DecisionModel.llm(router);
 * Decisions decisions = model.decide(DecisionRequest.builder()
 *         .input(ticketText)
 *         .choice("department", "Which team should handle this?", "billing", "shipping", "other")
 *         .predicate("urgent", "The customer needs a reply today.")
 *         .build());
 * Answer.Choice department = decisions.choice("department");
 * if (department.confidence() < 0.6) { escalateToHuman(); }
 * }</pre>
 *
 * <p>Implementations must be safe for concurrent use. Throw {@link DecisionException} when no
 * answers can be had; a single question the model declines is an {@link Answer.Refusal} instead.
 */
@FunctionalInterface
public interface DecisionModel {

    /** Answers every question in {@code request}, keyed by the same names, in the same order. */
    Decisions decide(DecisionRequest request);

    /**
     * Any chat model as a decision model, through {@code router}: the model states a probability
     * for each outcome as structured output. Works with whichever model the router picks, but a chat
     * model's stated probabilities are less well calibrated than a dedicated decision model's, so tune
     * thresholds against your own labelled examples.
     */
    static DecisionModel llm(LlmRouter router) {
        return new LlmDecisionModel(router, null, LlmDecisionModel.DEFAULT_MAX_OUTPUT_TOKENS);
    }

    /** As {@link #llm(LlmRouter)}, with {@code config} choosing the models, e.g. a small, fast one. */
    static DecisionModel llm(LlmRouter router, RouterConfig config) {
        return new LlmDecisionModel(router, config, LlmDecisionModel.DEFAULT_MAX_OUTPUT_TOKENS);
    }
}
