package io.github.manishpateluk.llmagentloop.decision;

/** A {@link DecisionModel} couldn't answer a request at all. */
public class DecisionException extends RuntimeException {

    public DecisionException(String message) {
        super(message);
    }

    public DecisionException(String message, Throwable cause) {
        super(message, cause);
    }
}
