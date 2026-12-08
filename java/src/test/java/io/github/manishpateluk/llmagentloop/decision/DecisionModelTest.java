package io.github.manishpateluk.llmagentloop.decision;

import io.github.manishpateluk.llmagentloop.testing.MockDecisionModel;
import io.github.manishpateluk.llmagentloop.testing.MockModel;
import io.github.manishpateluk.llmrouter.model.Response;
import io.github.manishpateluk.llmrouter.model.Usage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class DecisionModelTest {

    private static final DecisionRequest TICKET = DecisionRequest.builder()
            .input("I was charged twice for my order.")
            .choice("department", "Which team should handle this?", "billing", "shipping", "other")
            .predicate("duplicate_charge", "The customer describes being charged twice.")
            .score("severity", "How severe is the problem?", "low", "medium", "high")
            .build();

    @Test
    void anLlmAnswersEveryQuestionWithDerivedChoicesScoresAndConfidences() {
        MockModel model = new MockModel().respond(request -> Response.builder()
                .content("""
                        {"q1": {"probabilities": [0.8, 0.1, 0.1]},
                         "q2": {"probability": 0.95},
                         "q3": {"probabilities": [0.2, 0.6, 0.2]}}""")
                .usage(Usage.builder().inputTokens(120).outputTokens(40).build())
                .build());

        Decisions decisions = DecisionModel.llm(model.router()).decide(TICKET);

        assertThat(decisions.answers()).containsOnlyKeys("department", "duplicate_charge", "severity");
        assertThat(List.copyOf(decisions.answers().keySet()))
                .containsExactly("department", "duplicate_charge", "severity");

        Answer.Choice department = decisions.choice("department");
        assertThat(department.choice()).isEqualTo("billing");
        assertThat(department.probabilities()).containsEntry("billing", 0.8).containsKeys("shipping", "other");
        assertThat(department.confidence()).isCloseTo((0.8 - 1.0 / 3) / (1 - 1.0 / 3), within(1e-9));

        assertThat(decisions.probability("duplicate_charge")).isEqualTo(0.95);

        Answer.Score severity = decisions.score("severity");
        assertThat(severity.score()).isCloseTo(1.0, within(1e-9));
        assertThat(severity.mostLikelyLevel()).isEqualTo(1);
        assertThat(severity.confidence()).isBetween(0.0, 1.0);

        assertThat(decisions.inputTokens()).isEqualTo(120);
        assertThat(decisions.outputTokens()).isEqualTo(40);
        assertThat(decisions.model()).startsWith(decisions.provider() + "/");
        assertThat(decisions.provider()).isNotNull();
    }

    @Test
    void theModelSeesTheInputAndEveryOptionButNotTheCallersQuestionNames() {
        MockModel model = new MockModel().respond(request -> Response.builder()
                .content("{\"q1\":{\"probabilities\":[1,0,0]},\"q2\":{\"probability\":1},\"q3\":{\"probabilities\":[1,0,0]}}")
                .build());

        DecisionModel.llm(model.router()).decide(TICKET);

        var request = model.requests().getFirst();
        assertThat(request.getPrompt())
                .contains("I was charged twice for my order.")
                .contains("billing", "shipping", "other", "low", "medium", "high")
                .doesNotContain("duplicate_charge");
        @SuppressWarnings("unchecked")
        var properties = (Map<String, Object>) request.getResponseSchema().get("properties");
        assertThat(properties).containsOnlyKeys("q1", "q2", "q3");
    }

    @Test
    void structuredInputIsSentAsJson() {
        MockModel model = new MockModel().respond(request -> Response.builder()
                .content("{\"q1\":{\"probability\":0.3}}").build());

        DecisionModel.llm(model.router()).decide(DecisionRequest.builder()
                .input(Map.of("amount", 120, "currency", "EUR"))
                .predicate("large", "The amount is large.")
                .build());

        assertThat(model.requests().getFirst().getPrompt()).contains("\"amount\" : 120");
    }

    @Test
    void probabilitiesThatDontSumToOneAreNormalized() {
        MockModel model = new MockModel().respond(request -> Response.builder()
                .content("{\"q1\":{\"probabilities\":[3, 1]}}").build());

        Answer.Choice answer = DecisionModel.llm(model.router()).decide(DecisionRequest.builder()
                .input("x").choice("c", "Pick one", "a", "b").build()).choice("c");

        assertThat(answer.probabilities()).containsEntry("a", 0.75).containsEntry("b", 0.25);
    }

    @Test
    void aWrongNumberOfProbabilitiesFailsClearly() {
        MockModel model = new MockModel().respond(request -> Response.builder()
                .content("{\"q1\":{\"probabilities\":[1]}}").build());

        assertThatThrownBy(() -> DecisionModel.llm(model.router()).decide(DecisionRequest.builder()
                .input("x").choice("c", "Pick one", "a", "b").build()))
                .isInstanceOf(DecisionException.class)
                .hasMessageContaining("2 probabilities for question 'c'");
    }

    @Test
    void anUnusableReplyFailsClearly() {
        MockModel model = new MockModel().reply("I think it's billing.");

        assertThatThrownBy(() -> DecisionModel.llm(model.router()).decide(TICKET))
                .isInstanceOf(DecisionException.class);
    }

    @Test
    void confidenceFollowsTheDistribution() {
        assertThat(DecisionMath.choiceConfidence(List.of(0.5, 0.5))).isZero();
        assertThat(DecisionMath.choiceConfidence(List.of(1.0, 0.0, 0.0))).isEqualTo(1.0);
        assertThat(DecisionMath.scoreConfidence(List.of(0.0, 1.0, 0.0))).isEqualTo(1.0);
        // Mass on a distant level costs more confidence than mass on a neighbouring one.
        assertThat(DecisionMath.scoreConfidence(List.of(0.6, 0.0, 0.4)))
                .isLessThan(DecisionMath.scoreConfidence(List.of(0.6, 0.4, 0.0)));
        assertThat(DecisionMath.normalize(List.of(0, 0))).containsExactly(0.5, 0.5);
    }

    @Test
    void requestsAreValidated() {
        assertThatThrownBy(() -> DecisionRequest.builder().input("x").build())
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DecisionRequest.builder().input("x").choice("c", "Pick", "only"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DecisionRequest.builder().input("x").choice("c", "Pick", "a", "a"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DecisionRequest.builder().input("x").predicate("p", "a").predicate("p", "b"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusalsAndWrongTypesAreReportedByName() {
        Decisions decisions = new MockDecisionModel()
                .answer(Map.of("p", new Answer.Refusal("unsafe"), "q", new Answer.Predicate(0.4)))
                .decide(DecisionRequest.builder().input("x").predicate("p", "?").predicate("q", "?").build());

        assertThat(decisions.refused("p")).isTrue();
        assertThatThrownBy(() -> decisions.probability("p")).hasMessageContaining("declined").hasMessageContaining("unsafe");
        assertThatThrownBy(() -> decisions.choice("q")).hasMessageContaining("Predicate");
        assertThat(decisions.probability("q")).isEqualTo(0.4);
    }

    @Test
    void theMockRecordsRequestsAndFailsWhenUnscripted() {
        MockDecisionModel mock = new MockDecisionModel();
        assertThatThrownBy(() -> mock.decide(TICKET)).hasMessageContaining("ran out of scripted replies");
        assertThat(mock.requests()).containsExactly(TICKET);
    }
}
