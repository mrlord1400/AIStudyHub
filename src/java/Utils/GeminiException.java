package Utils;

/**
 * Why a Gemini call produced no answer (T6.2). The {@link Kind} decides what the user is told; the message
 * and cause go to the log only (they can hold upstream error bodies and URLs).
 */
public class GeminiException extends Exception {

    public enum Kind {
        /** Connect or read timeout: the upstream is slow or hung. */
        TIMEOUT,
        /** Network failure, non-2xx answer, unreadable or oversized body, missing API key. */
        UPSTREAM_ERROR,
        /** Gemini refused the prompt or the answer (safety / policy). */
        BLOCKED,
        /** A well-formed answer with no text in it. */
        EMPTY,
        /** Switched off with AI_ENABLED=false. */
        DISABLED
    }

    private final Kind kind;

    public GeminiException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public GeminiException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind getKind() {
        return kind;
    }
}
