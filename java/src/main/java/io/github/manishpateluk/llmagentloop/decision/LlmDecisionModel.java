package io.github.manishpateluk.llmagentloop.decision;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.manishpateluk.llmrouter.LlmRouter;
import io.github.manishpateluk.llmrouter.config.RouterConfig;
import io.github.manishpateluk.llmrouter.model.Request;
import io.github.manishpateluk.llmrouter.model.Response;
import io.github.manishpateluk.llmrouter.model.Usage;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * {@link DecisionModel#llm}: one structured-output call that asks a chat model for a probability per
 * outcome of every question, then derives choices, scores and confidences with {@link DecisionMath}.
 */
final class LlmDecisionModel implements DecisionModel {

    static final int DEFAULT_MAX_OUTPUT_TOKENS = 4_000;

    private static final ObjectMapper JSON = new ObjectMapper();

    private final LlmRouter router;
    private final RouterConfig config;
    private final int maxOutputTokens;

    LlmDecisionModel(LlmRouter router, RouterConfig config, int maxOutputTokens) {
        this.router = Objects.requireNonNull(router, "router");
        this.config = config;
        this.maxOutputTokens = maxOutputTokens;
    }

    @Override
    public Decisions decide(DecisionRequest request) {
        Objects.requireNonNull(request, "request");
        List<String> names = List.copyOf(request.questions().keySet());
        Request.RequestBuilder call = Request.builder()
                .prompt(prompt(request, names))
                .responseSchema(schema(request, names))
                .maxOutputTokens(maxOutputTokens);
        if (config != null) {
            call.config(config);
        }
        Response response;
        try {
            response = router.complete(call.build());
        } catch (RuntimeException e) {
            throw new DecisionException("The decision call failed: " + e.getMessage(), e);
        }
        Map<String, Object> output = response.getStructuredOutput();
        if (output == null) {
            throw new DecisionException("The model gave no usable structured output for the decision");
        }
        var answers = new LinkedHashMap<String, Answer>();
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            answers.put(name, answer(name, request.questions().get(name), output.get(key(i))));
        }
        Usage usage = response.getUsage();
        return new Decisions(answers, response.getProviderUsed() + "/" + response.getModelUsed(),
                response.getProviderUsed(), usage == null ? 0 : usage.getInputTokens(),
                usage == null ? 0 : usage.getOutputTokens(), usage == null ? 0 : usage.getEstimatedCostUsdMicros());
    }

    /** Question {@code i}'s property in the schema: names are the caller's, so they're kept out of it. */
    private static String key(int i) {
        return "q" + (i + 1);
    }

    private static String prompt(DecisionRequest request, List<String> names) {
        var text = new StringBuilder("""
                Answer each question below about the input. For each one, give a probability for every \
                outcome, as calibrated as you can: use values near 1 or 0 only when the input clearly \
                settles it, and spread probability when it doesn't. Base every answer on the input alone.

                Input:
                """);
        text.append(render(request.input())).append("\n\nQuestions:\n");
        for (int i = 0; i < names.size(); i++) {
            Question question = request.questions().get(names.get(i));
            text.append('\n').append(key(i)).append(": ").append(question.instructions()).append('\n');
            switch (question) {
                case Question.Predicate p ->
                        text.append("   Give the probability that this is true (0 to 1).\n");
                case Question.Choice c -> {
                    text.append("   Options, in order; give one probability per option, in this order, summing to 1:\n");
                    int n = 1;
                    for (var option : c.options().entrySet()) {
                        text.append("   ").append(n++).append(". ").append(option.getKey());
                        if (option.getValue() != null && !option.getValue().isBlank()) {
                            text.append(" - ").append(option.getValue());
                        }
                        text.append('\n');
                    }
                }
                case Question.Score s -> {
                    text.append("   Levels, lowest first; give one probability per level, in this order, summing to 1:\n");
                    for (int level = 0; level < s.levels().size(); level++) {
                        Question.Level l = s.levels().get(level);
                        text.append("   ").append(level).append(". ").append(l.label());
                        if (l.description() != null && !l.description().isBlank()) {
                            text.append(" - ").append(l.description());
                        }
                        text.append('\n');
                    }
                }
            }
        }
        return text.toString();
    }

    private static String render(Object input) {
        if (input instanceof CharSequence text) {
            return text.toString();
        }
        try {
            return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(input);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("The decision input can't be written as JSON: " + e.getMessage(), e);
        }
    }

    private static Map<String, Object> schema(DecisionRequest request, List<String> names) {
        var properties = new LinkedHashMap<String, Object>();
        for (int i = 0; i < names.size(); i++) {
            properties.put(key(i), switch (request.questions().get(names.get(i))) {
                case Question.Predicate p -> Map.of(
                        "type", "object",
                        "properties", Map.of("probability", Map.of("type", "number",
                                "description", "The probability that the statement is true, 0 to 1.")),
                        "required", List.of("probability"));
                case Question.Choice c -> probabilities(c.options().size(), "option");
                case Question.Score s -> probabilities(s.levels().size(), "level");
            });
        }
        return Map.of("type", "object", "properties", properties, "required", List.copyOf(properties.keySet()));
    }

    private static Map<String, Object> probabilities(int count, String what) {
        return Map.of(
                "type", "object",
                "properties", Map.of("probabilities", Map.of(
                        "type", "array",
                        "minItems", count,
                        "maxItems", count,
                        "description", "Exactly " + count + " probabilities, one per " + what + " in the order listed.",
                        "items", Map.of("type", "number"))),
                "required", List.of("probabilities"));
    }

    private static Answer answer(String name, Question question, Object output) {
        if (!(output instanceof Map<?, ?> fields)) {
            throw new DecisionException("The model didn't answer question '" + name + "'");
        }
        return switch (question) {
            case Question.Predicate p -> {
                if (!(fields.get("probability") instanceof Number probability)) {
                    throw new DecisionException("The model gave no probability for question '" + name + "'");
                }
                yield new Answer.Predicate(Math.max(0, Math.min(1, probability.doubleValue())));
            }
            case Question.Choice c -> {
                List<Double> probabilities = distribution(name, fields, c.options().size());
                var byOption = new LinkedHashMap<String, Double>();
                List<String> options = new ArrayList<>(c.options().keySet());
                for (int i = 0; i < options.size(); i++) {
                    byOption.put(options.get(i), probabilities.get(i));
                }
                yield new Answer.Choice(options.get(DecisionMath.argmax(probabilities)),
                        DecisionMath.choiceConfidence(probabilities), byOption);
            }
            case Question.Score s -> {
                List<Double> probabilities = distribution(name, fields, s.levels().size());
                yield new Answer.Score(DecisionMath.expectedLevel(probabilities),
                        DecisionMath.scoreConfidence(probabilities), probabilities);
            }
        };
    }

    private static List<Double> distribution(String name, Map<?, ?> fields, int expected) {
        if (!(fields.get("probabilities") instanceof List<?> values) || values.size() != expected) {
            throw new DecisionException("The model didn't give " + expected + " probabilities for question '" + name + "'");
        }
        var numbers = new ArrayList<Number>(values.size());
        for (Object value : values) {
            if (!(value instanceof Number number)) {
                throw new DecisionException("The model gave a non-numeric probability for question '" + name + "'");
            }
            numbers.add(number);
        }
        return DecisionMath.normalize(numbers);
    }
}
