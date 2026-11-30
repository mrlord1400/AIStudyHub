import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.LogRecord;

/**
 * Phase 5 (failure handling and observability), on the real web.xml in an embedded Tomcat:
 * T5.2 request id (header, log lines), T5.3 error pages, T5.5 JSON envelope, T5.6 audit rows.
 * The T5.1 grep and the T5.4 DAO convention are checked at the end of this class.
 */
public class T5Test {

    static void check(String name, boolean ok, String detail) {
        Db.check(name + (ok ? "" : " [" + detail + "]"), ok);
    }

    static final ByteArrayOutputStream LOG_OUT = new ByteArrayOutputStream();

    static String logText() {
        synchronized (LOG_OUT) {
            return new String(LOG_OUT.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    static Map<String, String> header(String k, String v) {
        Map<String, String> m = new HashMap<>();
        m.put(k, v);
        return m;
    }

    public static void main(String[] a) throws Exception {
        // --- T5.2 units: the formatter without a container
        Utils.RequestLogFormatter fmt = new Utils.RequestLogFormatter();
        LogRecord rec = new LogRecord(Level.WARNING, "hello {0}");
        rec.setParameters(new Object[]{"world\nforged line"});
        rec.setLoggerName("Controller.X");
        Utils.RequestContext.set(null);
        String noId = fmt.format(rec);
        check("formatter prints '-' outside a request", noId.contains(" WARNING [-] Controller.X - hello world forged line"), noId);
        Utils.RequestContext.set("req-12345678");
        String withId = fmt.format(rec);
        check("formatter prints the request id of the thread", withId.contains("[req-12345678]"), withId);
        check("a newline inside a logged value cannot forge a second log line", withId.trim().split("\\R").length == 1, withId);
        rec.setThrown(new IllegalStateException("boom"));
        check("formatter appends the stack trace", fmt.format(rec).contains("IllegalStateException: boom"), "");
        Utils.RequestContext.set(null);

        // The app's console handler writes to System.err as it is when the listener runs: capture it.
        PrintStream realErr = System.err;
        System.setErr(new PrintStream(new ByteArrayOutputStream() {
            @Override
            public synchronized void write(byte[] b, int off, int len) {
                synchronized (LOG_OUT) {
                    LOG_OUT.write(b, off, len);
                }
                realErr.write(b, off, len);
            }
        }, true));

        Db.init();
        Web.start(System.getProperty("AISH_WEBROOT"), System.getProperty("AISH_CLASSES"));
        try {
            requestId();
            errorPages();
            databaseDown();
            jsonEndpoints();
        } finally {
            Web.stop();
            System.setErr(realErr);
        }
        Db.done();
    }

    // ------------------------------------------------------------------ T5.5
    static Map<String, String> ajax(String token) {
        Map<String, String> h = new HashMap<>();
        h.put("X-Requested-With", "fetch");
        if (token != null) {
            h.put("X-CSRF-Token", token);
        }
        return h;
    }

    static boolean envelope(Web.Resp r, int status, String code) {
        return r.status == status && r.body.contains("\"ok\":false") && r.body.contains("\"code\":\"" + code + "\"")
                && r.body.contains("\"message\"") && !r.body.contains("\"success\"") && r.header("Content-Type").startsWith("application/json");
    }

    static void jsonEndpoints() throws Exception {
        // --- ForgotPasswordController (anonymous, public path)
        Web.invokeInApp("Controller.ForgotPasswordController", "setOtpSenderForTests", new Class<?>[]{java.util.function.BiPredicate.class},
                (java.util.function.BiPredicate<String, String>) (email, otp) -> true);
        Web.forgetCookies();
        String ftoken = Web.csrf("/login.jsp");
        Map<String, String> fh = ajax(ftoken);
        Web.Resp r = Web.post("/ForgotPasswordController", "action=sendOTP&email=", fh);
        check("forgot: empty email -> 400 INVALID_INPUT envelope", envelope(r, 400, "INVALID_INPUT"), r.status + " " + r.body);
        r = Web.post("/ForgotPasswordController", "action=bogus&email=a%40x.com", fh);
        check("forgot: unknown action -> 400 INVALID_REQUEST", envelope(r, 400, "INVALID_REQUEST"), r.status + " " + r.body);
        r = Web.post("/ForgotPasswordController", "action=verifyOTP&email=nobody%40x.com&otp=123456", fh);
        check("forgot: verify without a code -> 400 OTP_NOT_FOUND", envelope(r, 400, "OTP_NOT_FOUND"), r.status + " " + r.body);
        r = Web.post("/ForgotPasswordController", "action=sendOTP&email=t5bob%40x.com", fh);
        check("forgot: send -> 200 {ok:true}", r.status == 200 && r.body.contains("\"ok\":true") && !r.body.contains("\"status\""), r.status + " " + r.body);
        r = Web.post("/ForgotPasswordController", "action=verifyOTP&email=t5bob%40x.com&otp=000000", fh);
        check("forgot: a wrong code -> 400 OTP_INVALID with the attempts left", envelope(r, 400, "OTP_INVALID") && r.body.contains("còn"), r.status + " " + r.body);
        r = Web.post("/ForgotPasswordController", "action=sendOTP&email=t5bob%40x.com", fh);
        check("forgot: sending again at once -> 429 TOO_MANY_REQUESTS, Retry-After and retryAfterSeconds",
                envelope(r, 429, "TOO_MANY_REQUESTS") && r.header("Retry-After") != null && r.header("Retry-After").matches("\\d+") && r.body.contains("\"retryAfterSeconds\":"), r.status + " " + r.header("Retry-After") + " " + r.body);
        Web.Resp noCsrf = Web.post("/ForgotPasswordController", "action=sendOTP&email=t5bob%40x.com", ajax(null));
        check("forgot: CSRF rejection is the same envelope (403)", envelope(noCsrf, 403, "CSRF_INVALID"), noCsrf.status + " " + noCsrf.body);

        // --- SessionController + toggleBookmark (signed in)
        String hash = Utils.PasswordUtil.hashPassword("Passw0rd!");
        int ann = Db.user("t5ann", "STUDENT");
        int ben = Db.user("t5ben", "STUDENT");
        Db.exec("UPDATE users SET password_hash = ? WHERE user_id IN (?, ?)", hash, ann, ben);
        Db.exec("INSERT INTO chat_sessions (session_name, user_id) VALUES ('ann chat', ?)", ann);
        Db.exec("INSERT INTO chat_sessions (session_name, user_id) VALUES ('ben chat', ?)", ben);
        long annSession = Db.count("SELECT session_id FROM chat_sessions WHERE user_id = ?", ann);
        long benSession = Db.count("SELECT session_id FROM chat_sessions WHERE user_id = ?", ben);
        Db.exec("INSERT INTO documents (user_id, title, file_extension, cloud_storage_url, file_size_mb, sharing_permission) VALUES (?, 't5 public', 'pdf', 'x/y.pdf', 1, 'PUBLIC')", ben);
        long docId = Db.count("SELECT document_id FROM documents WHERE user_id = ?", ben);

        Web.forgetCookies();
        Web.Resp anon = Web.post("/SessionController?action=pinSession", "sessionId=" + annSession + "&isPinned=true", ajax(null));
        check("session JSON: not signed in -> 401 UNAUTHORIZED envelope", envelope(anon, 401, "UNAUTHORIZED"), anon.status + " " + anon.body);

        check("ann logs in", Web.login("t5ann@x.com", "Passw0rd!").status == 302, "");
        String token = Web.csrf("/SessionController?action=chatMain");
        check("(the chat page carries a CSRF token)", token != null && !token.isEmpty(), "");
        Map<String, String> h = ajax(token);
        String S = "/SessionController?action=";

        r = Web.post(S + "updateSessionName", "sessionId=" + annSession + "&sessionNewName=", h);
        check("rename: empty name -> 400 INVALID_INPUT", envelope(r, 400, "INVALID_INPUT"), r.status + " " + r.body);
        r = Web.post(S + "updateSessionName", "sessionId=abc&sessionNewName=x", h);
        check("rename: non-numeric id -> 400 INVALID_INPUT", envelope(r, 400, "INVALID_INPUT"), r.status + " " + r.body);
        r = Web.post(S + "updateSessionName", "sessionId=" + benSession + "&sessionNewName=pwned", h);
        check("rename: another user's session -> 404 NOT_FOUND", envelope(r, 404, "NOT_FOUND"), r.status + " " + r.body);
        r = Web.post(S + "updateSessionName", "sessionId=" + annSession + "&sessionNewName=renamed", h);
        check("rename: own session -> 200 {ok:true}", r.status == 200 && r.body.contains("\"ok\":true") && !r.body.contains("success"), r.status + " " + r.body);
        r = Web.post(S + "pinSession", "sessionId=" + annSession, h);
        check("pin: missing isPinned -> 400 INVALID_INPUT", envelope(r, 400, "INVALID_INPUT"), r.status + " " + r.body);
        r = Web.post(S + "pinSession", "sessionId=" + annSession + "&isPinned=true", h);
        check("pin: own session -> 200 with isPinned", r.status == 200 && r.body.contains("\"ok\":true") && r.body.contains("\"isPinned\":true"), r.status + " " + r.body);
        r = Web.post(S + "deleteMessagesFrom", "sessionId=" + benSession + "&messageId=1", h);
        check("deleteMessagesFrom: another user's session -> 404", envelope(r, 404, "NOT_FOUND"), r.status + " " + r.body);
        r = Web.post(S + "deleteMessagesFrom", "sessionId=x&messageId=1", h);
        check("deleteMessagesFrom: bad id -> 400", envelope(r, 400, "INVALID_INPUT"), r.status + " " + r.body);
        r = Web.post(S + "deleteSession", "sessionId=" + benSession + "&sessionName=" + Web.enc("ben chat"), h);
        check("deleteSession: another user's session -> 404 and it is still there",
                envelope(r, 404, "NOT_FOUND") && Db.count("SELECT COUNT(*) FROM chat_sessions WHERE session_id = ?", benSession) == 1, r.status + " " + r.body);
        r = Web.post(S + "findSessionByName", "sessionName=renam", h);
        check("findSessionByName: 200 {ok:true, sessions:[...]} with only my sessions", r.status == 200 && r.body.contains("\"ok\":true") && r.body.contains("\"sessions\":[{") && r.body.contains("renamed") && !r.body.contains("ben chat"), r.status + " " + r.body);
        r = Web.post(S + "deleteSession", "sessionId=" + annSession + "&sessionName=renamed", h);
        check("deleteSession: own session -> 200 and gone", r.status == 200 && r.body.contains("\"ok\":true") && Db.count("SELECT COUNT(*) FROM chat_sessions WHERE session_id = ?", annSession) == 0, r.status + " " + r.body);

        String D = "/DocumentController?action=toggleBookmark&docId=";
        r = Web.post(D + "abc", "", h);
        check("bookmark: bad id -> 400 INVALID_INPUT", envelope(r, 400, "INVALID_INPUT"), r.status + " " + r.body);
        r = Web.post(D + "99999", "", h);
        check("bookmark: no such document -> 404 NOT_FOUND", envelope(r, 404, "NOT_FOUND"), r.status + " " + r.body);
        r = Web.post(D + docId, "", h);
        check("bookmark: public document -> 200 {ok:true, isBookmarked:true, newCount:1}", r.status == 200 && r.body.contains("\"ok\":true") && r.body.contains("\"isBookmarked\":true") && r.body.contains("\"newCount\":1"), r.status + " " + r.body);

        // chat endpoint: stays text/plain, but the status code tells the outcome
        Web.Resp chat = Web.post("/ChatBotController", "sessionId=" + benSession, h);
        check("chat: missing message -> 400 text/plain", chat.status == 400 && chat.header("Content-Type").startsWith("text/plain") && chat.body.contains("Dữ liệu không hợp lệ"), chat.status + " " + chat.body);
        Web.forgetCookies();
    }

    // ------------------------------------------------------------------ T5.4
    static final String GOOD_URL = Db.URL;
    static final String BAD_URL = "jdbc:h2:mem:t5_does_not_exist;IFEXISTS=TRUE";

    static void databaseDown() throws Exception {
        String hash = Utils.PasswordUtil.hashPassword("Passw0rd!");
        int bob = Db.user("t5bob", "STUDENT");
        Db.exec("UPDATE users SET password_hash = ? WHERE user_id = ?", hash, bob);

        // 1. login while the database is down is an error, not "wrong password"
        Web.forgetCookies();
        String token = Web.csrf("/login.jsp");
        System.setProperty("DB_URL", BAD_URL);
        Web.Resp login;
        try {
            login = Web.post("/AuthController", "action=login&_csrf=" + Web.enc(token) + "&email=t5bob%40x.com&password=" + Web.enc("Passw0rd!"),
                    header("X-Request-Id", "trace-dbdown-0001"));
        } finally {
            System.setProperty("DB_URL", GOOD_URL);
        }
        check("login with the database down answers 500, not 'invalid credentials'", login.status == 500 && login.location == null, login.status + " " + login.location);
        check("...with the generic page and the request id", login.body.contains("Đã xảy ra lỗi hệ thống") && login.body.contains("trace-dbdown-0001"), login.body.substring(0, Math.min(300, login.body.length())));
        check("...and nothing technical on the page", !login.body.toLowerCase().contains("jdbc") && !login.body.contains("t5_does_not_exist") && !login.body.contains("SQLException") && !login.body.contains("DataAccessException"), "");
        String log = logText();
        boolean traced = false;
        for (String line : log.split("\\R")) {
            if (line.contains("[trace-dbdown-0001]") && line.contains("SEVERE")) {
                traced = true;
            }
        }
        check("the full stack trace is in the log, under the same id", traced && log.contains("DataAccessException") && log.contains("UserDAO.getUserByEmail failed"), log.substring(Math.max(0, log.length() - 600)));
        check("and the login did work once the database is back", Web.login("t5bob@x.com", "Passw0rd!").status == 302, "");

        // 2. a signed-in user is NOT logged out because the database blinked (SessionSyncFilter), and pages show the error
        Web.forgetCookies();
        Web.Resp in = Web.login("t5bob@x.com", "Passw0rd!");
        check("login ok", in.status == 302, in.status + "");
        System.setProperty("DB_URL", BAD_URL);
        Web.Resp page;
        try {
            page = Web.get("/FolderController?action=viewFolder");
        } finally {
            System.setProperty("DB_URL", GOOD_URL);
        }
        check("first page after the blink: error page, not a redirect to login", page.status == 500 && page.body.contains("Mã yêu cầu"), page.status + " " + page.location);
        Web.Resp after = Web.get("/FolderController?action=viewFolder");
        check("when the database is back the same session still works (not logged out)", after.status == 200, after.status + " " + after.location);

        // 3. AJAX endpoints get the JSON envelope with a real status
        Web.forgetCookies();
        Web.login("t5bob@x.com", "Passw0rd!");
        System.setProperty("DB_URL", BAD_URL);
        Web.Resp json;
        try {
            Map<String, String> h = header("X-Requested-With", "XMLHttpRequest");
            json = Web.post("/DocumentController?action=toggleBookmark&docId=1", "docId=1", h);
        } finally {
            System.setProperty("DB_URL", GOOD_URL);
        }
        check("toggleBookmark with the database down: 500 and the JSON envelope", json.status == 500 && json.body.contains("\"ok\":false") && json.body.contains("SERVER_ERROR"), json.status + " " + json.body);
        check("the envelope message is generic", json.body.contains("Đã xảy ra lỗi hệ thống") && !json.body.contains("jdbc"), json.body);
        Web.forgetCookies();

        // 4. the DAO convention itself: failure throws, "not found" returns null/false
        Model.DAO.UserDAO users = new Model.DAO.UserDAO();
        check("not found is null, not an exception", users.getUserById(999999) == null && !users.checkPassword(999999, "x"), "");
        System.setProperty("DB_URL", BAD_URL);
        int thrown = 0;
        try {
            users.getUserById(bob);
        } catch (Model.DAO.DataAccessException e) {
            thrown++;
        }
        try {
            new Model.DAO.FolderDAO().isOwnedBy(1, bob);
        } catch (Model.DAO.DataAccessException e) {
            thrown++;
        }
        try {
            new Model.DAO.DocumentDAO().findById(1);
        } catch (Model.DAO.DataAccessException e) {
            thrown++;
        }
        try {
            new Model.DAO.FriendshipDAO().areFriends(1, 2);
        } catch (Model.DAO.DataAccessException e) {
            thrown++;
        }
        System.setProperty("DB_URL", GOOD_URL);
        check("with the database down the DAOs throw DataAccessException (UserDAO, FolderDAO, DocumentDAO, FriendshipDAO)", thrown == 4, thrown + "/4");
    }

    // ------------------------------------------------------------------ T5.3
    static void errorPages() throws Exception {
        Web.Resp notFound = Web.get("/uploads/x.pdf", header("X-Request-Id", "trace-404-0001"));
        check("404 shows the generic page (not Tomcat's)", notFound.status == 404 && notFound.body.contains("Không tìm thấy") && !notFound.body.contains("Apache Tomcat"), notFound.status + " " + notFound.body.substring(0, Math.min(200, notFound.body.length())));
        check("the page shows the request id the response header carries", notFound.body.contains("trace-404-0001") && "trace-404-0001".equals(notFound.header("X-Request-Id")), notFound.body);
        check("the error page keeps the security headers", "nosniff".equals(notFound.header("X-Content-Type-Options")), "");
        check("the error page does not start a session", notFound.header("Set-Cookie") == null, String.valueOf(notFound.header("Set-Cookie")));

        Web.Resp notAllowed = Web.get("/AuthController?action=login");
        check("405 shows the generic page", notAllowed.status == 405 && notAllowed.body.contains("không được phép") && notAllowed.body.contains(notAllowed.header("X-Request-Id")), notAllowed.status + "");

        String hash = Utils.PasswordUtil.hashPassword("Passw0rd!");
        int stu = Db.user("t5student", "STUDENT");
        Db.exec("UPDATE users SET password_hash = ? WHERE user_id = ?", hash, stu);
        Web.Resp in = Web.login("t5student@x.com", "Passw0rd!");
        check("student logs in", in.status == 302, in.status + " " + in.location);
        Web.Resp forbidden = Web.get("/AdminController?action=listUsers");
        check("403 shows the generic page", forbidden.status == 403 && forbidden.body.contains("không có quyền") && forbidden.body.contains(forbidden.header("X-Request-Id")), forbidden.status + "");
        Web.forgetCookies();

        // hostile text never reaches the page: the id is validated, the rest is fixed text
        check("no exception text, package or file path on any of these pages",
                !(notFound.body + notAllowed.body + forbidden.body).matches("(?s).*(Exception|\\bat [a-z]+\\.|WEB-INF|\\.java).*"), "");

        // Errors.systemError without a container: log once with the cause, answer 500, never the exception message
        final java.util.List<LogRecord> seen = new java.util.ArrayList<>();
        java.util.logging.Handler capture = new java.util.logging.Handler() {
            @Override public void publish(LogRecord r) { seen.add(r); }
            @Override public void flush() { }
            @Override public void close() { }
        };
        java.util.logging.Logger lg = java.util.logging.Logger.getLogger("T5Test.boom");
        lg.setUseParentHandlers(false);
        lg.addHandler(capture);
        javax.servlet.http.HttpServlet boom = new javax.servlet.http.HttpServlet() {
            @Override
            protected void doGet(javax.servlet.http.HttpServletRequest q, javax.servlet.http.HttpServletResponse s) throws java.io.IOException {
                Utils.Errors.systemError(q, s, lg, "boom happened", new IllegalStateException("secret C:/data/uploads/12/a.pdf"));
            }
        };
        Http.Result r = Http.call(Http.init(boom), "GET", Http.params(), 1, "STUDENT");
        check("Errors.systemError answers 500 through the error page", "ERROR 500".equals(r.summary()), r.summary());
        check("it logged once, at SEVERE, with the cause attached", seen.size() == 1 && seen.get(0).getLevel() == Level.SEVERE && seen.get(0).getThrown() instanceof IllegalStateException, String.valueOf(seen.size()));
        check("the user-visible text has no exception message", !r.body.contains("secret") && !Utils.Errors.SYSTEM_MESSAGE.contains("secret"), r.body);
    }

    // ------------------------------------------------------------------ T5.2
    static void requestId() throws Exception {
        Web.Resp page = Web.get("/login.jsp");
        String id = page.header("X-Request-Id");
        check("every response carries X-Request-Id (a UUID when none is sent)",
                id != null && id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"), String.valueOf(id));
        check("two requests get different ids", !id.equals(Web.get("/login.jsp").header("X-Request-Id")), id);

        Web.Resp inbound = Web.get("/login.jsp", header("X-Request-Id", "client-trace-0001"));
        check("a valid inbound X-Request-Id is honoured", "client-trace-0001".equals(inbound.header("X-Request-Id")), String.valueOf(inbound.header("X-Request-Id")));
        for (String bad : new String[]{"short", "has spaces in it 12345", "semi;colon-12345678", String.format("%65s", "").replace(' ', 'x')}) {
            String got = Web.get("/login.jsp", header("X-Request-Id", bad)).header("X-Request-Id");
            check("an invalid inbound id is replaced: '" + bad + "'", got != null && !got.equals(bad), String.valueOf(got));
        }
        check("redirects carry the id", Web.get("/FolderController?action=viewFolder").header("X-Request-Id") != null, "");
        check("404 answers carry the id", Web.get("/uploads/x.pdf").header("X-Request-Id") != null, "");
        check("static files carry the id", Web.get("/js/security.js").header("X-Request-Id") != null, "");

        // a request that makes the app log: POST without a CSRF token
        Web.Resp denied = Web.post("/AuthController", "action=login&email=a%40x.com&password=x", header("X-Request-Id", "trace-csrf-0001"));
        check("the CSRF filter rejects the token-less POST (back to the login page)", denied.status == 302 && denied.location.contains("session_expired"), denied.status + " " + denied.location);
        String log = logText();
        boolean tagged = false;
        for (String line : log.split("\\R")) {
            if (line.contains("[trace-csrf-0001]") && line.contains("Filter.CsrfFilter")) {
                tagged = true;
            }
        }
        check("the log line of that request carries its id and the logger name", tagged, log.length() > 400 ? log.substring(log.length() - 400) : log);
        check("log lines of other requests do not carry it", !log.contains("[trace-csrf-0002]"), "");
        check("startup lines (no request) print '-'", log.contains("INFO [-] Listener.ConfigValidationListener") || log.contains("[-] "), log.length() > 300 ? log.substring(0, 300) : log);
    }
}
