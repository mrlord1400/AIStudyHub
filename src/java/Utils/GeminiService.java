package Utils;

import Model.DTO.ChatMessage;
import Utils.GeminiException.Kind;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Calls the Gemini {@code generateContent} API (T6.2).
 *
 * Every failure is a {@link GeminiException} with a {@link Kind}; nothing here returns null or throws a raw
 * NullPointerException. Settings, read per call from {@link AppConfig} (all optional):
 * <pre>
 * AI_ENABLED                  true       kill switch; false makes every call fail with DISABLED
 * GEMINI_API_KEY              (secret)   sent in a header, never in the URL
 * GEMINI_MODEL                gemini-3.1-flash-lite
 * GEMINI_BASE_URL             https://generativelanguage.googleapis.com/v1beta/models/   (proxy or test double)
 * GEMINI_CONNECT_TIMEOUT_MS   5000
 * GEMINI_READ_TIMEOUT_MS      30000
 * GEMINI_MAX_HISTORY_MESSAGES 40         newest messages sent
 * GEMINI_MAX_HISTORY_CHARS    60000      characters sent, newest first
 * GEMINI_MAX_RESPONSE_BYTES   1048576    larger answers are refused
 * </pre>
 * Each call logs its duration and the token counts Gemini reports ({@code usageMetadata}) with the user id;
 * never the message text or the key.
 */
public class GeminiService {

    private static final Logger LOG = Logger.getLogger(GeminiService.class.getName());

    static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/";
    static final String DEFAULT_MODEL = "gemini-3.1-flash-lite";

    private static final int ERROR_BODY_LOG_BYTES = 1000;

    /** finishReason values that mean "refused", not "finished with nothing to say". */
    private static final Set<String> BLOCKING_FINISH = new HashSet<>(Arrays.asList(
            "SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "RECITATION", "IMAGE_SAFETY"));

    /** Same as {@link #getGeminiResponse(List, int)} for callers with no user (id 0 in the log). */
    public String getGeminiResponse(List<ChatMessage> messageHistory) throws GeminiException {
        return getGeminiResponse(messageHistory, 0);
    }

    public String getGeminiResponse(List<ChatMessage> messageHistory, int userId) throws GeminiException {
        long started = System.nanoTime();
        String model = AppConfig.get("GEMINI_MODEL", DEFAULT_MODEL);
        int httpStatus = -1;
        try {
            if (!isEnabled()) {
                throw new GeminiException(Kind.DISABLED, "AI_ENABLED is false");
            }
            String apiKey = AppConfig.get("GEMINI_API_KEY");
            if (apiKey == null) {
                throw new GeminiException(Kind.UPSTREAM_ERROR, "GEMINI_API_KEY is not configured");
            }
            if (!model.matches("[A-Za-z0-9._-]{1,100}")) {
                throw new GeminiException(Kind.UPSTREAM_ERROR, "GEMINI_MODEL has characters that are not allowed");
            }

            List<ChatMessage> sent = limitHistory(messageHistory,
                    AppConfig.getIntInRange("GEMINI_MAX_HISTORY_MESSAGES", 40, 1, 500),
                    AppConfig.getIntInRange("GEMINI_MAX_HISTORY_CHARS", 60_000, 100, 2_000_000));
            byte[] payload = buildPayload(sent, AppConfig.getIntInRange("GEMINI_MAX_HISTORY_CHARS", 60_000, 100, 2_000_000))
                    .getBytes(StandardCharsets.UTF_8);

            String base = AppConfig.get("GEMINI_BASE_URL", DEFAULT_BASE_URL);
            if (!base.endsWith("/")) {
                base = base + "/";
            }
            HttpURLConnection conn = (HttpURLConnection) new URL(base + model + ":generateContent").openConnection();
            try {
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                // The key goes in a header, not the URL, so it can't leak through logs or exception messages.
                conn.setRequestProperty("x-goog-api-key", apiKey);
                conn.setConnectTimeout(AppConfig.getIntInRange("GEMINI_CONNECT_TIMEOUT_MS", 5_000, 1, 60_000));
                conn.setReadTimeout(AppConfig.getIntInRange("GEMINI_READ_TIMEOUT_MS", 30_000, 1, 300_000));
                // A redirect would re-send the key header to wherever it points.
                conn.setInstanceFollowRedirects(false);
                conn.setDoOutput(true);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload);
                }

                httpStatus = conn.getResponseCode();
                if (httpStatus < 200 || httpStatus > 299) {
                    String body = readErrorBody(conn);
                    throw new GeminiException(Kind.UPSTREAM_ERROR, "Gemini answered HTTP " + httpStatus + ": " + body);
                }
                String body;
                try (InputStream in = conn.getInputStream()) {
                    body = readCapped(in, AppConfig.getIntInRange("GEMINI_MAX_RESPONSE_BYTES", 1_048_576, 1024, 16_777_216));
                }
                Parsed parsed = parse(body);
                logCall(userId, model, started, httpStatus, "OK", sent.size(), parsed);
                return parsed.text;
            } finally {
                conn.disconnect();
            }
        } catch (GeminiException e) {
            logCall(userId, model, started, httpStatus, e.getKind().name(), -1, null);
            throw e;
        } catch (SocketTimeoutException e) {
            logCall(userId, model, started, httpStatus, Kind.TIMEOUT.name(), -1, null);
            throw new GeminiException(Kind.TIMEOUT, "Gemini timed out", e);
        } catch (IOException | RuntimeException e) {
            logCall(userId, model, started, httpStatus, Kind.UPSTREAM_ERROR.name(), -1, null);
            throw new GeminiException(Kind.UPSTREAM_ERROR, "Gemini call failed: " + e.getClass().getSimpleName(), e);
        }
    }

    // ------------------------------------------------------------------ request

    public static boolean isEnabled() {
        try {
            return AppConfig.getBoolean("AI_ENABLED", true);
        } catch (IllegalStateException e) {
            // A typo in the kill switch must not switch the feature off silently or crash: stay on, say so.
            LOG.log(Level.SEVERE, "{0}; treating AI as enabled", e.getMessage());
            return true;
        }
    }

    /**
     * The newest messages that fit both limits. The newest message is always kept. The result never starts
     * with a bot message (Gemini wants the conversation to open with the user).
     */
    /** Thời gian trình duyệt nên chờ một lượt chat: mọi lần gọi Gemini đều hết hạn, cộng 15 giây xử lý. */
    public static int clientDeadlineSeconds(int calls) {
        return deadlineSeconds(calls,
                AppConfig.getIntInRange("GEMINI_CONNECT_TIMEOUT_MS", 5_000, 1, 60_000),
                AppConfig.getIntInRange("GEMINI_READ_TIMEOUT_MS", 30_000, 1, 300_000));
    }

    static int deadlineSeconds(int calls, int connectMs, int readMs) {
        return (int) (((long) calls * (connectMs + readMs) + 999) / 1000) + 15;
    }

    static List<ChatMessage> limitHistory(List<ChatMessage> history, int maxMessages, int maxChars) {
        int size = history.size();
        int lowest = Math.max(0, size - maxMessages);
        int start = size;
        long chars = 0;
        for (int i = size - 1; i >= lowest; i--) {
            int len = textOf(history.get(i)).length();
            if (start < size && chars + len > maxChars) {
                break;
            }
            chars += len;
            start = i;
        }
        while (start < size - 1 && "BOT".equalsIgnoreCase(history.get(start).getSender())) {
            start++;
        }
        return history.subList(start, size);
    }

    private static String buildPayload(List<ChatMessage> messages, int maxCharsPerMessage) {
        JsonArray contents = new JsonArray();
        for (ChatMessage msg : messages) {
            JsonObject content = new JsonObject();
            // Gemini only knows "user" and "model"; the app's BOT sender is "model", everything else is "user".
            content.addProperty("role", "BOT".equalsIgnoreCase(msg.getSender()) ? "model" : "user");

            String text = textOf(msg);
            if (text.length() > maxCharsPerMessage) {
                text = text.substring(0, maxCharsPerMessage);
            }
            JsonObject textPart = new JsonObject();
            textPart.addProperty("text", text); // Gson escapes quotes and newlines
            JsonArray parts = new JsonArray();
            parts.add(textPart);
            content.add("parts", parts);
            contents.add(content);
        }
        JsonObject root = new JsonObject();
        root.add("contents", contents);
        return root.toString();
    }

    private static String textOf(ChatMessage m) {
        String t = m.getMessageContent();
        return t == null ? "" : t;
    }

    // ------------------------------------------------------------------ response

    static final class Parsed {

        String text;
        String promptTokens = "-";
        String outputTokens = "-";
        String totalTokens = "-";
    }

    static Parsed parse(String body) throws GeminiException {
        try {
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();

            JsonObject feedback = obj(root, "promptFeedback");
            if (feedback != null && feedback.has("blockReason")) {
                throw new GeminiException(Kind.BLOCKED, "prompt blocked: " + str(feedback, "blockReason"));
            }

            JsonArray candidates = root.has("candidates") && root.get("candidates").isJsonArray()
                    ? root.getAsJsonArray("candidates") : null;
            if (candidates == null || candidates.size() == 0) {
                throw new GeminiException(Kind.EMPTY, "no candidates in the answer");
            }
            JsonObject candidate = candidates.get(0).getAsJsonObject();

            StringBuilder text = new StringBuilder();
            JsonObject content = obj(candidate, "content");
            if (content != null && content.has("parts") && content.get("parts").isJsonArray()) {
                for (JsonElement part : content.getAsJsonArray("parts")) {
                    if (part.isJsonObject() && part.getAsJsonObject().has("text")
                            && part.getAsJsonObject().get("text").isJsonPrimitive()) {
                        text.append(part.getAsJsonObject().get("text").getAsString());
                    }
                }
            }
            String finish = str(candidate, "finishReason");
            if (text.toString().trim().isEmpty()) {
                if (finish != null && BLOCKING_FINISH.contains(finish)) {
                    throw new GeminiException(Kind.BLOCKED, "answer blocked: " + finish);
                }
                throw new GeminiException(Kind.EMPTY, "answer has no text (finishReason=" + finish + ")");
            }

            Parsed p = new Parsed();
            p.text = text.toString();
            JsonObject usage = obj(root, "usageMetadata");
            if (usage != null) {
                p.promptTokens = str(usage, "promptTokenCount") == null ? "-" : str(usage, "promptTokenCount");
                p.outputTokens = str(usage, "candidatesTokenCount") == null ? "-" : str(usage, "candidatesTokenCount");
                p.totalTokens = str(usage, "totalTokenCount") == null ? "-" : str(usage, "totalTokenCount");
            }
            return p;
        } catch (JsonParseException | IllegalStateException | ClassCastException | UnsupportedOperationException e) {
            throw new GeminiException(Kind.UPSTREAM_ERROR, "answer is not the expected JSON", e);
        }
    }

    private static JsonObject obj(JsonObject parent, String key) {
        return parent.has(key) && parent.get(key).isJsonObject() ? parent.getAsJsonObject(key) : null;
    }

    private static String str(JsonObject parent, String key) {
        return parent.has(key) && parent.get(key).isJsonPrimitive() ? parent.get(key).getAsString() : null;
    }

    /** The whole body, or an UPSTREAM_ERROR as soon as it grows past {@code max} bytes. */
    private static String readCapped(InputStream in, int max) throws IOException, GeminiException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(max, 16 * 1024));
        byte[] buf = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > max) {
                throw new GeminiException(Kind.UPSTREAM_ERROR, "answer is larger than " + max + " bytes");
            }
            out.write(buf, 0, n);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /** First bytes of the error body, for the log only. Never throws. */
    private static String readErrorBody(HttpURLConnection conn) {
        InputStream err = conn.getErrorStream();
        if (err == null) {
            return "(no body)";
        }
        try (InputStream in = err) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while (out.size() < ERROR_BODY_LOG_BYTES && (n = in.read(buf)) != -1) {
                out.write(buf, 0, Math.min(n, ERROR_BODY_LOG_BYTES - out.size()));
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8).replaceAll("\\s+", " ");
        } catch (IOException e) {
            return "(body unreadable)";
        }
    }

    // ------------------------------------------------------------------ logging and settings

    /** One line per call: who, which model, how long, and Gemini's own token counts. No message text. */
    private static void logCall(int userId, String model, long startedNanos, int httpStatus, String outcome,
            int messagesSent, Parsed parsed) {
        long ms = (System.nanoTime() - startedNanos) / 1_000_000L;
        boolean ok = parsed != null;
        LOG.log(ok ? Level.INFO : Level.WARNING,
                "gemini call userId={0} model={1} outcome={2} http={3} ms={4} promptTokens={5} outputTokens={6} totalTokens={7} messagesSent={8}",
                new Object[]{String.valueOf(userId), model, outcome, String.valueOf(httpStatus), String.valueOf(ms),
                    ok ? parsed.promptTokens : "-", ok ? parsed.outputTokens : "-", ok ? parsed.totalTokens : "-",
                    messagesSent < 0 ? "-" : String.valueOf(messagesSent)});
    }
}
