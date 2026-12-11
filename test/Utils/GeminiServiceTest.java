package Utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import Model.DTO.ChatMessage;
import Utils.GeminiException.Kind;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** The response parser and history limit. No network and no configuration. */
public class GeminiServiceTest {

    private static void expect(Kind kind, String body) {
        try {
            GeminiService.parse(body);
            fail("parsed " + body);
        } catch (GeminiException e) {
            assertEquals(body, kind, e.getKind());
        }
    }

    @Test
    public void normalAnswerJoinsThePartsAndKeepsTokenCounts() throws GeminiException {
        GeminiService.Parsed p = GeminiService.parse("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Xin \"},"
                + "{\"text\":\"chào\"}]},\"finishReason\":\"STOP\"}],\"usageMetadata\":{\"promptTokenCount\":3,"
                + "\"candidatesTokenCount\":2,\"totalTokenCount\":5}}");
        assertEquals("Xin chào", p.text);
        assertEquals("3", p.promptTokens);
        assertEquals("2", p.outputTokens);
        assertEquals("5", p.totalTokens);
    }

    @Test
    public void blockedPromptAndBlockedAnswer() {
        expect(Kind.BLOCKED, "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}");
        expect(Kind.BLOCKED, "{\"candidates\":[{\"finishReason\":\"SAFETY\"}]}");
    }

    @Test
    public void answerWithoutText() {
        expect(Kind.EMPTY, "{}");
        expect(Kind.EMPTY, "{\"candidates\":[]}");
        expect(Kind.EMPTY, "{\"candidates\":[{\"content\":{\"parts\":[]},\"finishReason\":\"STOP\"}]}");
        expect(Kind.EMPTY, "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"  \"}]}}]}");
    }

    @Test
    public void malformedBodies() {
        expect(Kind.UPSTREAM_ERROR, "<html>502 Bad Gateway</html>");
        expect(Kind.UPSTREAM_ERROR, "[1,2]");
        expect(Kind.UPSTREAM_ERROR, "{\"candidates\":[\"x\"]}");
    }

    @Test
    public void clientDeadlineCoversEveryCallOfOneChatTurn() {
        assertEquals(225, GeminiService.deadlineSeconds(6, 5_000, 30_000));
        assertEquals(16, GeminiService.deadlineSeconds(1, 1, 1));
    }

    private static ChatMessage msg(String sender, String text) {
        return new ChatMessage(1, sender, text);
    }

    @Test
    public void historyKeepsTheNewestMessagesWithinBothLimits() {
        List<ChatMessage> history = Arrays.asList(msg("USER", "aaaa"), msg("BOT", "bbbb"),
                msg("USER", "cccc"), msg("BOT", "dddd"), msg("USER", "eeee"));
        assertEquals(history, GeminiService.limitHistory(history, 40, 1000));
        assertEquals(history.subList(2, 5), GeminiService.limitHistory(history, 3, 1000));
        // 9 characters fit two messages, but the conversation may not open with the bot
        assertEquals(history.subList(4, 5), GeminiService.limitHistory(history, 40, 9));
        // the newest message is kept even when it alone is too long
        assertEquals(history.subList(4, 5), GeminiService.limitHistory(history, 40, 1));
    }
}
