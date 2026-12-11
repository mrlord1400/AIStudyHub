import Controller.ChatBotController;
import Controller.UploadController;
import Model.DAO.ChatSessionDAO;
import Model.DAO.DocumentDAO;
import Model.DAO.FolderDAO;
import Model.DTO.ChatMessage;
import Utils.DBUtils;
import Utils.GeminiException;
import Utils.GeminiService;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.io.OutputStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/** Phase 6: T6.1 pool, T6.2 Gemini, T6.3 pagination, T6.4 quotas/tiers, T6.5 LIKE escaping, T6.6 scheduler. */
public class T6Test {

    public static void main(String[] args) throws Exception {
        // Pool settings are read when the pool is first built, so set them before anything touches DBUtils.
        System.setProperty("DB_POOL_MAX", "5");
        System.setProperty("DB_POOL_MAX_WAIT_MS", "500");
        Db.init();

        t61Pool();
        t65Like();
        t62Gemini();
        t63Pagination();
        t64Quota();
        t66Scheduler();

        Db.done();
    }

    // ---------------------------------------------------------------- T6.1
    static void t61Pool() throws Exception {
        // 200 borrowers on 16 threads against a pool of 5: nobody fails, never more than 5 open
        AtomicInteger peak = new AtomicInteger();
        AtomicInteger errors = new AtomicInteger();
        ExecutorService ex = Executors.newFixedThreadPool(16);
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            fs.add(ex.submit((Callable<Void>) () -> {
                try (Connection c = DBUtils.getConnection()) {
                    peak.accumulateAndGet(DBUtils.poolStats()[0], Math::max);
                    Thread.sleep(2);
                    c.createStatement().execute("SELECT 1");
                } catch (Exception e) {
                    errors.incrementAndGet();
                    e.printStackTrace();
                }
                return null;
            }));
        }
        for (Future<?> f : fs) {
            f.get();
        }
        ex.shutdown();
        Db.check("T6.1 200 requests through a pool of 5: no connection errors", errors.get() == 0);
        Db.check("T6.1 never more than DB_POOL_MAX connections active (peak " + peak.get() + ")", peak.get() >= 1 && peak.get() <= 5);
        Db.check("T6.1 every connection is back in the pool afterwards", DBUtils.poolStats()[0] == 0);

        // Exhausted pool: the sixth caller waits DB_POOL_MAX_WAIT_MS and gets an SQLException, not a hang
        List<Connection> held = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            held.add(DBUtils.getConnection());
        }
        long t0 = System.nanoTime();
        boolean threw = false;
        try (Connection c = DBUtils.getConnection()) {
            // must not get here
        } catch (SQLException e) {
            threw = true;
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        Db.check("T6.1 an exhausted pool answers with SQLException after the wait (" + ms + " ms)", threw && ms < 5000);
        for (Connection c : held) {
            c.close();
        }
        try (Connection c = DBUtils.getConnection()) {
            Db.check("T6.1 the pool serves again once connections are returned", c.isValid(2));
        }

        // Changed settings give a new pool (the offline tests rely on this, and so does AppConfig.reload())
        String old = System.getProperty("DB_URL");
        System.setProperty("DB_URL", "jdbc:h2:mem:other;MODE=MSSQLServer;DB_CLOSE_DELAY=-1");
        try (Connection c = DBUtils.getConnection()) {
            Db.check("T6.1 changing DB_URL switches the pool to the new database", c.getMetaData().getURL().contains("other"));
        } finally {
            System.setProperty("DB_URL", old);
        }
        try (Connection c = DBUtils.getConnection()) {
            Db.check("T6.1 and back again", c.getMetaData().getURL().contains(":ash"));
        }

        // A bad URL fails fast and does not poison the next good call
        System.setProperty("DB_URL", "jdbc:h2:tcp://127.0.0.1:1/nope");
        boolean bad = false;
        try (Connection c = DBUtils.getConnection()) {
            // must not get here
        } catch (SQLException e) {
            bad = true;
        } finally {
            System.setProperty("DB_URL", old);
        }
        Db.check("T6.1 an unreachable database is an SQLException", bad);
        try (Connection c = DBUtils.getConnection()) {
            Db.check("T6.1 the good database still works after a bad one", c.isValid(2));
        }

        DBUtils.shutdown();
        Db.check("T6.1 shutdown closes the pool", DBUtils.poolStats()[0] == 0 && DBUtils.poolStats()[1] == 0);
        try (Connection c = DBUtils.getConnection()) {
            Db.check("T6.1 a new pool is built after shutdown", c.isValid(2));
        }
    }

    // ---------------------------------------------------------------- T6.5
    static void t65Like() throws Exception {
        int u = Db.user("liker", "STUDENT");
        String[] names = {"100% done", "100 done", "a_b", "axb", "[draft]", "back\\slash", "plain"};
        for (String n : names) {
            Db.exec("INSERT INTO folders (user_id, folder_name) VALUES (?,?)", u, n);
            Db.exec("INSERT INTO chat_sessions (session_name, user_id) VALUES (?,?)", n, u);
            Db.exec("INSERT INTO documents (user_id, title, file_extension, cloud_storage_url, file_size_mb, sharing_permission, share_link_token) VALUES (?,?,?,?,?,?,?)", u, n, "pdf", "k/" + n, 1, "PUBLIC", "tok-" + n);
        }
        FolderDAO fd = new FolderDAO();
        DocumentDAO dd = new DocumentDAO();
        ChatSessionDAO cd = new ChatSessionDAO();

        Db.check("T6.5 folder search for % returns only names containing a percent sign", fd.searchFoldersByUserId(u, "%").size() == 1);
        Db.check("T6.5 folder search for _ returns only names containing an underscore", fd.searchFoldersByUserId(u, "_").size() == 1);
        Db.check("T6.5 folder search for [ returns only names containing a bracket", fd.searchFoldersByUserId(u, "[").size() == 1);
        Db.check("T6.5 folder search for a backslash matches the literal backslash", fd.searchFoldersByUserId(u, "\\").size() == 1);
        Db.check("T6.5 folder search for a_b does not match axb", fd.searchFoldersByUserId(u, "a_b").size() == 1);
        Db.check("T6.5 folder search still finds plain substrings", fd.searchFoldersByUserId(u, "lai").size() == 1);
        Db.check("T6.5 document search for % returns only titles containing a percent sign", dd.searchDocumentsByUserId(u, "%").size() == 1);
        Db.check("T6.5 document search for _ is literal", dd.searchDocumentsByUserId(u, "_").size() == 1);
        Db.check("T6.5 chat session search for % is literal", cd.findSessionByName(u, "%").size() == 1);
        Db.check("T6.5 chat session search for _ is literal", cd.findSessionByName(u, "_").size() == 1);
        Db.check("T6.5 explore search for % returns only titles containing a percent sign", dd.getExploreDocuments(0, false, "%", "date", 0, 50).size() == 1);
        Db.check("T6.5 explore search for _ is literal (title and author)", dd.getExploreDocuments(0, false, "_", "date", 0, 50).size() == 1);
        Db.check("T6.5 findByTitleAndUserId fallback does not treat _ as a wildcard", dd.findByTitleAndUserId(u, "ax_") == null);

        // Length cap: a 500-character search is cut to 100, and a 100-character name still matches
        String longTitle = new String(new char[100]).replace('\0', 'q');
        Db.exec("INSERT INTO folders (user_id, folder_name) VALUES (?,?)", u, longTitle);
        String typed = new String(new char[500]).replace('\0', 'q');
        Db.check("T6.5 search text is capped at 100 characters (a 500-character search finds a 100-character name)", fd.searchFoldersByUserId(u, typed).size() == 1);
        Db.check("T6.5 a null search does not throw", fd.searchFoldersByUserId(u, null).size() == names.length + 1);
    }

    // ---------------------------------------------------------------- T6.2
    static volatile String mode = "ok";
    static final AtomicInteger hits = new AtomicInteger();
    static volatile String lastBody = "";
    static volatile String lastKeyHeader = null;
    static volatile String lastPath = "";

    static String okJson(String text) {
        return "{\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[{\"text\":" + quote(text) + "}]},\"finishReason\":\"STOP\"}],"
                + "\"usageMetadata\":{\"promptTokenCount\":11,\"candidatesTokenCount\":7,\"totalTokenCount\":18}}";
    }

    static String quote(String s) {
        return new com.google.gson.JsonPrimitive(s).toString();
    }

    static ChatMessage msg(String sender, String text) {
        ChatMessage m = new ChatMessage();
        m.setSender(sender);
        m.setMessageContent(text);
        return m;
    }

    static GeminiException.Kind kindOf(GeminiService svc, List<ChatMessage> h) {
        try {
            svc.getGeminiResponse(h, 42);
            return null;
        } catch (GeminiException e) {
            return e.getKind();
        }
    }

    static void t62Gemini() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            hits.incrementAndGet();
            lastPath = ex.getRequestURI().toString();
            lastKeyHeader = ex.getRequestHeaders().getFirst("x-goog-api-key");
            java.io.ByteArrayOutputStream in = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = ex.getRequestBody().read(buf)) != -1) {
                in.write(buf, 0, n);
            }
            lastBody = new String(in.toByteArray(), "UTF-8");
            int status = 200;
            String body;
            switch (mode) {
                case "slow":
                    try {
                        Thread.sleep(1500);
                    } catch (InterruptedException ignored) {
                    }
                    body = okJson("late");
                    break;
                case "http500":
                    status = 500;
                    body = "{\"error\":{\"message\":\"SECRET-UPSTREAM-DETAIL key=abc\"}}";
                    break;
                case "http400":
                    status = 400;
                    body = "{\"error\":{\"code\":400,\"message\":\"API key not valid\"}}";
                    break;
                case "promptBlocked":
                    body = "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}";
                    break;
                case "answerBlocked":
                    body = "{\"candidates\":[{\"finishReason\":\"SAFETY\"}]}";
                    break;
                case "noCandidates":
                    body = "{\"candidates\":[]}";
                    break;
                case "emptyParts":
                    body = "{\"candidates\":[{\"content\":{\"parts\":[]},\"finishReason\":\"STOP\"}]}";
                    break;
                case "emptyObject":
                    body = "{}";
                    break;
                case "notJson":
                    body = "<html>gateway</html>";
                    break;
                case "jsonArray":
                    body = "[]";
                    break;
                case "huge":
                    body = okJson(new String(new char[5000]).replace('\0', 'z'));
                    break;
                case "toolAnswer":
                    body = okJson("RESPONSE: xin chao");
                    break;
                default:
                    body = okJson("hello");
            }
            byte[] out = body.getBytes("UTF-8");
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, out.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(out);
            } catch (java.io.IOException ignored) {
                // the client gave up (timeout test)
            }
        });
        // several handler threads: a deliberately slow answer must not queue the next request behind it
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/models/";

        System.setProperty("GEMINI_BASE_URL", base);
        System.setProperty("GEMINI_API_KEY", "test-key-123");
        System.setProperty("GEMINI_READ_TIMEOUT_MS", "300");

        final List<String> logs = new CopyOnWriteArrayList<>();
        Handler capture = new Handler() {
            @Override
            public void publish(LogRecord r) {
                String m = r.getMessage();
                if (r.getParameters() != null) {
                    m = java.text.MessageFormat.format(m, r.getParameters());
                }
                logs.add(r.getLevel() + " " + m);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger geminiLog = Logger.getLogger("Utils.GeminiService");
        geminiLog.addHandler(capture);
        geminiLog.setLevel(Level.ALL);

        GeminiService svc = new GeminiService();
        List<ChatMessage> hist = new ArrayList<>();
        hist.add(msg("USER", "xin chao"));

        mode = "ok";
        Db.check("T6.2 normal answer is returned", "hello".equals(svc.getGeminiResponse(hist, 42)));
        Db.check("T6.2 the key travels in a header, not in the URL", "test-key-123".equals(lastKeyHeader) && !lastPath.contains("test-key-123") && lastPath.contains("gemini-3.1-flash-lite:generateContent"));
        boolean logged = false;
        for (String l : logs) {
            if (l.startsWith("INFO") && l.contains("userId=42") && l.contains("promptTokens=11") && l.contains("outputTokens=7") && l.contains("totalTokens=18") && l.contains(" ms=")) {
                logged = true;
            }
        }
        Db.check("T6.2 each call logs duration and token counts with the user id", logged);
        boolean leak = false;
        for (String l : logs) {
            if (l.contains("test-key-123") || l.contains("xin chao")) {
                leak = true;
            }
        }
        Db.check("T6.2 the log never holds the key or the message text", !leak);

        System.setProperty("GEMINI_MODEL", "gemini-test-9");
        svc.getGeminiResponse(hist, 42);
        Db.check("T6.2 model name comes from GEMINI_MODEL", lastPath.contains("gemini-test-9:generateContent"));
        System.setProperty("GEMINI_MODEL", "../evil");
        Db.check("T6.2 a model name with a slash is refused", kindOf(svc, hist) == GeminiException.Kind.UPSTREAM_ERROR);
        System.clearProperty("GEMINI_MODEL");

        // history limits
        List<ChatMessage> longHist = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            longHist.add(msg(i % 2 == 0 ? "USER" : "BOT", "m" + i));
        }
        System.setProperty("GEMINI_MAX_HISTORY_MESSAGES", "10");
        svc.getGeminiResponse(longHist, 42);
        com.google.gson.JsonArray sent = com.google.gson.JsonParser.parseString(lastBody).getAsJsonObject().getAsJsonArray("contents");
        Db.check("T6.2 only the newest messages are sent (" + sent.size() + " of 100)", sent.size() <= 10 && sent.size() >= 9
                && sent.get(sent.size() - 1).getAsJsonObject().getAsJsonArray("parts").get(0).getAsJsonObject().get("text").getAsString().equals("m99"));
        Db.check("T6.2 the conversation sent never starts with a model message", "user".equals(sent.get(0).getAsJsonObject().get("role").getAsString()));
        System.clearProperty("GEMINI_MAX_HISTORY_MESSAGES");
        List<ChatMessage> fat = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            fat.add(msg("USER", new String(new char[1000]).replace('\0', 'a')));
        }
        System.setProperty("GEMINI_MAX_HISTORY_CHARS", "2500");
        svc.getGeminiResponse(fat, 42);
        sent = com.google.gson.JsonParser.parseString(lastBody).getAsJsonObject().getAsJsonArray("contents");
        Db.check("T6.2 the character cap keeps the newest 2 of 10 messages of 1000 characters", sent.size() == 2);
        List<ChatMessage> one = new ArrayList<>();
        one.add(msg("USER", new String(new char[5000]).replace('\0', 'b')));
        svc.getGeminiResponse(one, 42);
        sent = com.google.gson.JsonParser.parseString(lastBody).getAsJsonObject().getAsJsonArray("contents");
        Db.check("T6.2 a single message longer than the cap is cut, not dropped", sent.size() == 1
                && sent.get(0).getAsJsonObject().getAsJsonArray("parts").get(0).getAsJsonObject().get("text").getAsString().length() == 2500);
        System.clearProperty("GEMINI_MAX_HISTORY_CHARS");

        // typed outcomes
        mode = "slow";
        long t0 = System.nanoTime();
        GeminiException.Kind k = kindOf(svc, hist);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        Db.check("T6.2 a slow upstream is TIMEOUT and returns near the read timeout (" + ms + " ms)", k == GeminiException.Kind.TIMEOUT && ms < 1400);
        System.setProperty("GEMINI_READ_TIMEOUT_MS", "1");
        t0 = System.nanoTime();
        k = kindOf(svc, hist);
        ms = (System.nanoTime() - t0) / 1_000_000;
        Db.check("T6.2 a 1 ms read timeout is TIMEOUT and the thread comes back at once (" + ms + " ms)", k == GeminiException.Kind.TIMEOUT && ms < 1000);
        mode = "ok";
        System.setProperty("GEMINI_READ_TIMEOUT_MS", "300");

        mode = "http500";
        String detail = null;
        try {
            svc.getGeminiResponse(hist, 42);
        } catch (GeminiException e) {
            detail = e.getMessage();
            k = e.getKind();
        }
        Db.check("T6.2 HTTP 500 is UPSTREAM_ERROR and the error body is read into the exception (for the log)", k == GeminiException.Kind.UPSTREAM_ERROR && detail != null && detail.contains("500") && detail.contains("SECRET-UPSTREAM-DETAIL"));
        mode = "http400";
        Db.check("T6.2 a bad key (HTTP 400) is UPSTREAM_ERROR", kindOf(svc, hist) == GeminiException.Kind.UPSTREAM_ERROR);
        mode = "promptBlocked";
        Db.check("T6.2 promptFeedback.blockReason is BLOCKED", kindOf(svc, hist) == GeminiException.Kind.BLOCKED);
        mode = "answerBlocked";
        Db.check("T6.2 finishReason SAFETY with no text is BLOCKED", kindOf(svc, hist) == GeminiException.Kind.BLOCKED);
        mode = "noCandidates";
        Db.check("T6.2 an empty candidates list is EMPTY, not an exception from get(0)", kindOf(svc, hist) == GeminiException.Kind.EMPTY);
        mode = "emptyParts";
        Db.check("T6.2 a candidate with no text parts is EMPTY", kindOf(svc, hist) == GeminiException.Kind.EMPTY);
        mode = "emptyObject";
        Db.check("T6.2 an answer without candidates is EMPTY", kindOf(svc, hist) == GeminiException.Kind.EMPTY);
        mode = "notJson";
        Db.check("T6.2 an HTML answer is UPSTREAM_ERROR", kindOf(svc, hist) == GeminiException.Kind.UPSTREAM_ERROR);
        mode = "jsonArray";
        Db.check("T6.2 a JSON array instead of an object is UPSTREAM_ERROR", kindOf(svc, hist) == GeminiException.Kind.UPSTREAM_ERROR);
        mode = "huge";
        System.setProperty("GEMINI_MAX_RESPONSE_BYTES", "2048");
        Db.check("T6.2 an answer over GEMINI_MAX_RESPONSE_BYTES is refused", kindOf(svc, hist) == GeminiException.Kind.UPSTREAM_ERROR);
        System.clearProperty("GEMINI_MAX_RESPONSE_BYTES");
        mode = "ok";

        int before = hits.get();
        System.setProperty("AI_ENABLED", "false");
        Db.check("T6.2 AI_ENABLED=false is DISABLED and the upstream is not called", kindOf(svc, hist) == GeminiException.Kind.DISABLED && hits.get() == before);
        System.clearProperty("AI_ENABLED");
        System.clearProperty("GEMINI_API_KEY");
        Db.check("T6.2 no API key is UPSTREAM_ERROR and the upstream is not called", kindOf(svc, hist) == GeminiException.Kind.UPSTREAM_ERROR && hits.get() == before);
        System.setProperty("GEMINI_API_KEY", "test-key-123");
        System.setProperty("GEMINI_BASE_URL", "http://127.0.0.1:1/models/");
        Db.check("T6.2 a refused connection is UPSTREAM_ERROR", kindOf(svc, hist) == GeminiException.Kind.UPSTREAM_ERROR);
        System.setProperty("GEMINI_BASE_URL", base);

        // through the controller
        int u = Db.user("asker", "STUDENT");
        Db.exec("INSERT INTO chat_sessions (session_name, user_id) VALUES ('s', ?)", u);
        int sess = (int) Db.count("SELECT MAX(session_id) FROM chat_sessions");
        Db.exec("UPDATE subscriptions SET ai_prompt_limit_per_day = 50 WHERE tier_id=2");
        ChatBotController cb = Http.init(new ChatBotController());
        java.util.Map<String, String[]> form = Http.params("message", "hi", "sessionId", "" + sess);

        mode = "slow";
        Http.Result r = Http.call(cb, "POST", form, u, "STUDENT");
        Db.check("T6.2 controller: timeout -> 504 with the busy message and the prompt refunded", r.status != null && r.status == 504 && r.body.contains("quá chậm") && r.body.contains("không bị trừ")
                && Db.count("SELECT ai_prompts_today FROM users WHERE user_id=?", u) == 0);
        Db.check("T8.1 a failed answer still returns the stored message id", r.headers.get("X-Message-Id") != null);
        mode = "promptBlocked";
        r = Http.call(cb, "POST", form, u, "STUDENT");
        Db.check("T6.2 controller: blocked -> 422, own message, prompt refunded", r.status != null && r.status == 422 && r.body.contains("không thể trả lời") && Db.count("SELECT ai_prompts_today FROM users WHERE user_id=?", u) == 0);
        mode = "noCandidates";
        r = Http.call(cb, "POST", form, u, "STUDENT");
        Db.check("T6.2 controller: empty answer -> 502, prompt refunded", r.status != null && r.status == 502 && Db.count("SELECT ai_prompts_today FROM users WHERE user_id=?", u) == 0);
        mode = "http500";
        r = Http.call(cb, "POST", form, u, "STUDENT");
        Db.check("T6.2 controller: upstream error -> 500 generic text with none of the upstream detail, prompt refunded", r.status != null && r.status == 500
                && !r.body.contains("SECRET") && !r.body.contains("500:") && r.body.contains("Đã xảy ra lỗi hệ thống") && Db.count("SELECT ai_prompts_today FROM users WHERE user_id=?", u) == 0);
        mode = "toolAnswer";
        r = Http.call(cb, "POST", form, u, "STUDENT");
        Db.check("T6.2 controller: a normal answer -> 200, the text, one prompt used", (r.status == null || r.status == 200) && r.body.equals("xin chao") && Db.count("SELECT ai_prompts_today FROM users WHERE user_id=?", u) == 1);
        int stored = (int) Db.count("SELECT COUNT(*) FROM chat_messages WHERE session_id=?", sess);
        before = hits.get();
        System.setProperty("AI_ENABLED", "false");
        r = Http.call(cb, "POST", form, u, "STUDENT");
        Db.check("T6.2 controller: AI_ENABLED=false -> 503, nothing used, nothing stored, upstream not called", r.status != null && r.status == 503 && r.body.contains("tạm thời tắt")
                && Db.count("SELECT ai_prompts_today FROM users WHERE user_id=?", u) == 1 && Db.count("SELECT COUNT(*) FROM chat_messages WHERE session_id=?", sess) == stored && hits.get() == before);
        System.clearProperty("AI_ENABLED");

        geminiLog.removeHandler(capture);
        for (String key : new String[]{"GEMINI_BASE_URL", "GEMINI_API_KEY", "GEMINI_READ_TIMEOUT_MS"}) {
            System.clearProperty(key);
        }
        server.stop(0);
    }

    // ---------------------------------------------------------------- T6.3 (DAO level; the pages themselves are in T6WebTest)
    static void t63Pagination() throws Exception {
        DocumentDAO dd = new DocumentDAO();
        int a = Db.user("pa", "STUDENT");
        int b = Db.user("pb", "STUDENT");
        int c = Db.user("pc", "STUDENT");
        Db.exec("INSERT INTO friendships (requester_id, addressee_id, status) VALUES (?,?,'ACCEPTED')", a, b);
        for (int i = 1; i <= 5; i++) {
            Db.exec("INSERT INTO documents (user_id, title, file_extension, cloud_storage_url, file_size_mb, sharing_permission, share_link_token) VALUES (?,?,?,?,?,?,?)",
                    b, "fr-" + i, "pdf", "k/fr" + i, 1, "FRIENDS_ONLY", "tok-fr" + i);
        }
        Db.exec("UPDATE documents SET is_flagged = TRUE WHERE title = 'fr-5'");
        Db.exec("INSERT INTO documents (user_id, title, file_extension, cloud_storage_url, file_size_mb, sharing_permission, share_link_token) VALUES (?,?,?,?,?,?,?)",
                c, "stranger", "pdf", "k/s", 1, "FRIENDS_ONLY", "tok-s");

        long total = dd.countExploreDocuments(a, true, null);
        Db.check("T6.3 friends view count matches the visible documents (5 shared, 1 flagged and hidden, stranger excluded) = 4", total == 4);
        List<Model.DTO.Document> p1 = dd.getExploreDocuments(a, true, null, "date", 0, 3);
        List<Model.DTO.Document> p2 = dd.getExploreDocuments(a, true, null, "date", 3, 3);
        Db.check("T6.3 friends view pages: 3 + 1 rows, no overlap", p1.size() == 3 && p2.size() == 1 && p1.stream().noneMatch(d -> d.getDocumentId() == p2.get(0).getDocumentId()));
        Db.check("T6.3 the flagged document is hidden from the friend",
                dd.getExploreDocuments(a, true, null, "date", 0, 50).stream().noneMatch(d -> "fr-5".equals(d.getTitle())));
        Db.check("T6.3 count with a search term matches the searched list", dd.countExploreDocuments(a, true, "fr-1") == dd.getExploreDocuments(a, true, "fr-1", "date", 0, 50).size()
                && dd.countExploreDocuments(a, true, "fr-1") == 1);
        Db.check("T6.3 an offset past the end is an empty list, not an error", dd.getExploreDocuments(a, true, null, "date", 100, 10).isEmpty());

        // admin lists: count and page agree, and the order is total (ids never repeat across pages)
        Model.DAO.AdminDAO admin = new Model.DAO.AdminDAO();
        long users = admin.countUsers();
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int off = 0; off < users; off += 2) {
            for (Model.DTO.User u : admin.getUsersPage(off, 2)) {
                seen.add(u.getUserId());
            }
        }
        Db.check("T6.3 users in pages of 2 cover all " + users + " accounts once", seen.size() == users);
    }

    // ---------------------------------------------------------------- T6.4
    static Http.Result uploadTo(UploadController uc, int uid, String name, byte[] data, java.util.Map<String, Object> sess) throws Exception {
        Http.sharedSession = sess;
        Http.part = new Http.UploadPart(name, data);
        try {
            return Http.call(uc, "POST", Http.params("action", "upload"), uid, "STUDENT");
        } finally {
            Http.part = null;
            Http.sharedSession = null;
        }
    }

    static void t64Quota() throws Exception {
        System.setProperty("STORAGE_DIR", java.nio.file.Files.createTempDirectory("t6-storage").toString());
        Db.check("T6.4 tier constants match the seed rows (FREE 2, PREMIUM 3)", Model.DTO.Tier.FREE == 2 && Model.DTO.Tier.PREMIUM == 3
                && "Free".equals(Db.str("SELECT tier_name FROM subscriptions WHERE tier_id = " + Model.DTO.Tier.FREE))
                && "Premium".equals(Db.str("SELECT tier_name FROM subscriptions WHERE tier_id = " + Model.DTO.Tier.PREMIUM)));
        Model.DTO.Subscription free = new Model.DAO.SubscriptionDAO().getByTier(Model.DTO.Tier.FREE);
        Db.check("T6.4 SubscriptionDAO.getByTier reads one tier (and null for an unknown one)", free != null && free.getTotalStorageMb() == 5120 && new Model.DAO.SubscriptionDAO().getByTier(99) == null);

        UploadController uc = Http.init(new UploadController());
        int u = Db.user("quota", "STUDENT");
        java.util.Map<String, Object> sess = new java.util.HashMap<>();
        byte[] pdf = "%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n".getBytes("UTF-8");
        byte[] twoMb = new byte[2 * 1024 * 1024 + pdf.length];
        System.arraycopy(pdf, 0, twoMb, 0, pdf.length);

        Db.exec("UPDATE subscriptions SET total_storage_mb = 1 WHERE tier_id = 2");
        Http.Result r = uploadTo(uc, u, "a.pdf", twoMb, sess);
        Db.check("T6.4 a 2 MB upload is refused when the Free tier's total_storage_mb is 1 (from the DB, no 5 GB literal)",
                "/document_upload.jsp".equals(r.forward) && String.valueOf(r.requestAttrs.get("errorMessage")).contains("vượt quá giới hạn 1 MB"));
        Db.exec("UPDATE subscriptions SET total_storage_mb = 5 WHERE tier_id = 2");
        r = uploadTo(uc, u, "b.pdf", twoMb, sess);
        Db.check("T6.4 raising total_storage_mb takes effect on the next upload, no restart, no new session", r.redirect != null && r.redirect.contains("step=edit"));
        Http.sharedSession = sess;
        Http.call(uc, "POST", Http.params("action", "cancel"), u, "STUDENT");
        Http.sharedSession = null;
        Db.exec("UPDATE subscriptions SET total_storage_mb = 0 WHERE tier_id = 2");
        r = uploadTo(uc, u, "c.pdf", pdf, sess);
        Db.check("T6.4 total_storage_mb = 0 means no storage at all", "/document_upload.jsp".equals(r.forward));
        Db.exec("UPDATE subscriptions SET total_storage_mb = 5120 WHERE tier_id = 2");

        // the tier is the one in users.tier_id, not a stale session value; and Premium is limited by its own row, not unlimited
        Db.exec("UPDATE users SET tier_id = 3 WHERE user_id = ?", u);
        sess.put("tierId", 2);
        Db.exec("UPDATE subscriptions SET total_storage_mb = 1 WHERE tier_id = 3");
        r = uploadTo(uc, u, "d.pdf", twoMb, sess);
        Db.check("T6.4 the quota follows users.tier_id (Premium row), whatever the session says", "/document_upload.jsp".equals(r.forward));
        Db.exec("UPDATE subscriptions SET total_storage_mb = 51200 WHERE tier_id = 3");
        Db.exec("UPDATE users SET tier_id = 2 WHERE user_id = ?", u);

        // config instead of literals
        Db.check("T6.4 session timeout defaults to 30 minutes", Listener.SessionTimeoutListener.timeoutSeconds() == 1800);
        System.setProperty("SESSION_TIMEOUT_MINUTES", "5");
        Db.check("T6.4 SESSION_TIMEOUT_MINUTES=5 gives 300 seconds", Listener.SessionTimeoutListener.timeoutSeconds() == 300);
        System.setProperty("SESSION_TIMEOUT_MINUTES", "abc");
        Db.check("T6.4 a bad value falls back to the default", Listener.SessionTimeoutListener.timeoutSeconds() == 1800);
        System.setProperty("SESSION_TIMEOUT_MINUTES", "99999");
        Db.check("T6.4 an absurd value is capped at 24 hours", Listener.SessionTimeoutListener.timeoutSeconds() == 86400);
        System.clearProperty("SESSION_TIMEOUT_MINUTES");

        Db.check("T6.4 the Premium period defaults to 30 days", Model.Service.PremiumService.periodDays() == 30);
        System.setProperty("PREMIUM_PERIOD_DAYS", "7");
        int buyer = Db.user("buyer7", "STUDENT");
        Db.exec("UPDATE users SET balance = 500000 WHERE user_id = ?", buyer);
        Model.Service.PremiumService.Result pr = new Model.Service.PremiumService().purchase(buyer);
        long days = Db.count("SELECT DATEDIFF(DAY, CURRENT_TIMESTAMP, expires_at) FROM users WHERE user_id = ?", buyer);
        Db.check("T6.4 PREMIUM_PERIOD_DAYS=7: a purchase runs 7 days, not a literal 30", pr == Model.Service.PremiumService.Result.OK && days >= 6 && days <= 7 && Db.count("SELECT tier_id FROM users WHERE user_id = ?", buyer) == 3);
        System.clearProperty("PREMIUM_PERIOD_DAYS");
    }

    // ---------------------------------------------------------------- T6.6
    static int expiredPremiumUser(String name, int balance) throws Exception {
        int id = Db.user(name, "STUDENT");
        Db.exec("UPDATE users SET tier_id = 3, expires_at = DATEADD(DAY, -1, CURRENT_TIMESTAMP), balance = ?, expiry_notified = TRUE WHERE user_id = ?", balance, id);
        return id;
    }

    static void t66Scheduler() throws Exception {
        final List<String> logs = new CopyOnWriteArrayList<>();
        Handler capture = new Handler() {
            @Override
            public void publish(LogRecord r) {
                String m = r.getMessage();
                if (r.getParameters() != null) {
                    m = java.text.MessageFormat.format(m, r.getParameters());
                }
                logs.add(r.getLevel() + " " + m + (r.getThrown() != null ? " | " + r.getThrown() : ""));
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger schedLog = Logger.getLogger("Utils.SubscriptionScheduler");
        schedLog.addHandler(capture);
        schedLog.setLevel(Level.ALL);

        Model.Service.SubscriptionRenewalService service = new Model.Service.SubscriptionRenewalService();
        Db.exec("UPDATE subscriptions SET price = 99000 WHERE tier_id = 3");

        Db.check("T6.6 the period defaults to 3600 s", Utils.SubscriptionScheduler.periodSeconds() == 3600);
        System.setProperty("SCHEDULER_PERIOD_SECONDS", "5");
        Db.check("T6.6 a period below 10 s is raised to 10 (no busy loop)", Utils.SubscriptionScheduler.periodSeconds() == 10);
        System.setProperty("SCHEDULER_PERIOD_SECONDS", "abc");
        Db.check("T6.6 a bad period falls back to 3600", Utils.SubscriptionScheduler.periodSeconds() == 3600);
        System.setProperty("SCHEDULER_PERIOD_SECONDS", "120");
        Db.check("T6.6 SCHEDULER_PERIOD_SECONDS=120 is honoured", Utils.SubscriptionScheduler.periodSeconds() == 120);
        System.clearProperty("SCHEDULER_PERIOD_SECONDS");

        // renewal is charged once however many passes (or instances) run
        int a = expiredPremiumUser("sched_a", 500000);
        logs.clear();
        Utils.SubscriptionScheduler.runOnce(service);
        Utils.SubscriptionScheduler.runOnce(service);
        Db.check("T6.6 two passes in a row renew once: balance 500000 - 99000, one WITHDRAW row",
                Db.count("SELECT balance FROM users WHERE user_id = ?", a) == 401000 && Db.count("SELECT COUNT(*) FROM transactions WHERE user_id = ? AND type = 'WITHDRAW'", a) == 1);
        String first = null;
        String second = null;
        for (String l : logs) {
            if (l.contains("finished in")) {
                if (first == null) {
                    first = l;
                } else {
                    second = l;
                }
            }
        }
        Db.check("T6.6 each pass logs start, duration and counts (first: 1 considered, 1 renewed) " + first, first != null && first.contains(" ms: ") && first.contains("renewals[considered=1 ") && first.contains("renewed=1 ")
                && logs.stream().filter(l -> l.contains("subscription pass started")).count() == 2);
        Db.check("T6.6 the second pass finds nothing due " + second, second != null && second.contains("renewals[considered=0 ") && second.contains("renewed=0 "));

        int b = expiredPremiumUser("sched_b", 500000);
        List<Future<?>> fs = new ArrayList<>();
        ExecutorService ex = Executors.newFixedThreadPool(4);
        java.util.concurrent.CyclicBarrier go = new java.util.concurrent.CyclicBarrier(4);
        for (int i = 0; i < 4; i++) {
            fs.add(ex.submit((Callable<Void>) () -> {
                go.await();
                Utils.SubscriptionScheduler.runOnce(service);
                return null;
            }));
        }
        for (Future<?> f : fs) {
            f.get();
        }
        ex.shutdown();
        Db.check("T6.6 four passes at the same moment (two instances' worth) still charge once", Db.count("SELECT balance FROM users WHERE user_id = ?", b) == 401000
                && Db.count("SELECT COUNT(*) FROM transactions WHERE user_id = ? AND type = 'WITHDRAW'", b) == 1);

        int c = expiredPremiumUser("sched_c", 0);
        logs.clear();
        Utils.SubscriptionScheduler.runOnce(service);
        Db.check("T6.6 too little balance: downgraded to Free and counted", Db.count("SELECT tier_id FROM users WHERE user_id = ?", c) == 2
                && logs.stream().anyMatch(l -> l.contains("downgraded=1")));

        // a failing warnings pass is logged with its stack and does not stop the renewals pass
        int d = expiredPremiumUser("sched_d", 500000);
        Db.exec("UPDATE subscriptions SET price = -5 WHERE tier_id = 3");
        logs.clear();
        Utils.SubscriptionScheduler.runOnce(service);
        Db.check("T6.6 a broken Premium price: warnings pass FAILED with the exception in the log, renewals pass still ran and logged",
                logs.stream().anyMatch(l -> l.startsWith("SEVERE") && l.contains("expiry warnings pass failed") && l.contains("DataAccessException"))
                && logs.stream().anyMatch(l -> l.contains("finished in") && l.contains("warnings[FAILED]") && l.contains("renewals[")));
        Db.check("T6.6 ... and the user was not charged on a broken price", Db.count("SELECT balance FROM users WHERE user_id = ?", d) == 500000);
        Db.exec("UPDATE subscriptions SET price = 99000 WHERE tier_id = 3");

        // lifecycle: starts a named daemon thread, stops cleanly
        System.setProperty("SCHEDULER_PERIOD_SECONDS", "3600");
        Utils.SubscriptionScheduler sched = new Utils.SubscriptionScheduler();
        logs.clear();
        sched.contextInitialized(null);
        Thread.sleep(200);
        boolean running = Thread.getAllStackTraces().keySet().stream().anyMatch(t -> "aistudyhub-subscription-scheduler".equals(t.getName()) && t.isDaemon());
        sched.contextDestroyed(null);
        Thread.sleep(200);
        boolean stopped = Thread.getAllStackTraces().keySet().stream().noneMatch(t -> "aistudyhub-subscription-scheduler".equals(t.getName()) && t.isAlive());
        Db.check("T6.6 the scheduler thread is a named daemon and is gone after contextDestroyed", running && stopped && logs.stream().anyMatch(l -> l.contains("scheduler stopped")));
        System.clearProperty("SCHEDULER_PERIOD_SECONDS");
        schedLog.removeHandler(capture);
    }
}
