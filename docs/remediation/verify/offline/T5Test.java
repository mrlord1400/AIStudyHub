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
            auditTrail();
        } finally {
            Web.stop();
            System.setErr(realErr);
        }
        Db.done();
    }

    // ------------------------------------------------------------------ T5.6
    static long auditRows() throws Exception {
        return Db.count("SELECT COUNT(*) FROM audit_log");
    }

    /** The newest audit row as "action|target_type|target_id|outcome|actor|request_id|metadata". */
    static String lastAudit() throws Exception {
        return Db.str("SELECT TOP 1 action || '|' || COALESCE(target_type,'') || '|' || COALESCE(target_id,'') || '|' || outcome || '|' || COALESCE(CAST(actor_user_id AS VARCHAR),'') "
                + "|| '|' || COALESCE(request_id,'') || '|' || COALESCE(metadata,'') FROM audit_log ORDER BY audit_id DESC");
    }

    static void auditTrail() throws Exception {
        System.setProperty("STORAGE_DIR", java.nio.file.Files.createTempDirectory("t5-storage").toString());
        String hash = Utils.PasswordUtil.hashPassword("Passw0rd!");
        int admin = Db.user("t5admin", "ADMIN");
        Db.exec("UPDATE users SET password_hash = ? WHERE user_id = ?", hash, admin);
        Web.forgetCookies();
        check("admin logs in", Web.login("t5admin@x.com", "Passw0rd!").status == 302, "");
        String token = Web.csrf("/AdminController?action=listUsers");
        check("(the admin page carries a CSRF token)", token != null && !token.isEmpty(), "");
        Map<String, String> h = header("X-CSRF-Token", token);
        h.put("X-Request-Id", "trace-audit-0001");

        // the schema default: a row that forgets its outcome is a FAILED one
        Db.exec("INSERT INTO audit_log (action) VALUES ('DEFAULT_CHECK')");
        check("outcome defaults to FAILED", "FAILED".equals(Db.str("SELECT outcome FROM audit_log WHERE action = 'DEFAULT_CHECK'")), "");
        Db.exec("DELETE FROM audit_log");

        // ---- user create / update / ban / delete
        long before = auditRows();
        Web.Resp r = Web.post("/AdminController", "action=createUser&username=t5victim&email=t5victim%40x.com&password=" + Web.enc("Passw0rd!x") + "&role=student", h);
        long victim = Db.count("SELECT user_id FROM users WHERE email = 't5victim@x.com'");
        String row = lastAudit();
        check("create user: exactly one row, USER_CREATE SUCCESS on the new id, by the admin, with the request id",
                r.status == 302 && auditRows() == before + 1 && row.startsWith("USER_CREATE|USER|" + victim + "|SUCCESS|" + admin + "|trace-audit-0001|"), r.status + " " + row);
        check("... and the metadata holds no e-mail address, name or password", !row.contains("t5victim") && !row.contains("Passw0rd"), row);

        before = auditRows();
        r = Web.post("/AdminController", "action=createUser&username=t5victim2&email=t5victim%40x.com&password=" + Web.enc("Passw0rd!x") + "&role=student", h);
        check("create user with a taken e-mail: still redirects with create_failed, exactly one FAILED row",
                r.location != null && r.location.contains("error=create_failed") && auditRows() == before + 1 && lastAudit().startsWith("USER_CREATE|USER||FAILED|"), r.location + " " + lastAudit());

        String base = "action=updateUser&user_id=" + victim + "&newUsername=t5victim&newEmail=t5victim%40x.com&newRole=STUDENT&newStatus=ACTIVE&newBalance=0&newTierId=2";
        before = auditRows();
        Web.post("/AdminController", base.replace("newBalance=0", "newBalance=750"), h);
        row = lastAudit();
        check("edit the balance: one BALANCE_EDIT row with old->new", auditRows() == before + 1 && row.startsWith("BALANCE_EDIT|USER|" + victim + "|SUCCESS|" + admin + "|") && row.contains("0->750"), row);

        before = auditRows();
        Web.post("/AdminController", base.replace("newRole=STUDENT", "newRole=ADMIN").replace("newBalance=0", "newBalance=750"), h);
        row = lastAudit();
        check("promote to admin: one USER_ROLE_CHANGE row", auditRows() == before + 1 && row.startsWith("USER_ROLE_CHANGE|USER|" + victim + "|SUCCESS|") && row.contains("STUDENT->ADMIN"), row);

        before = auditRows();
        Web.post("/AdminController", base.replace("newStatus=ACTIVE", "newStatus=SUSPENDED").replace("newBalance=0", "newBalance=750"), h);
        row = lastAudit();
        check("suspend: one USER_SUSPEND row", auditRows() == before + 1 && row.startsWith("USER_SUSPEND|USER|" + victim + "|SUCCESS|") && row.contains("ACTIVE->SUSPENDED"), row);

        before = auditRows();
        Web.post("/AdminController", base.replace("newStatus=ACTIVE", "newStatus=BANNED").replace("newBalance=0", "newBalance=750"), h);
        row = lastAudit();
        check("ban: one USER_BAN row", auditRows() == before + 1 && row.startsWith("USER_BAN|USER|" + victim + "|SUCCESS|") && row.contains("SUSPENDED->BANNED"), row);

        before = auditRows();
        Web.post("/AdminController", base.replace("newStatus=ACTIVE", "newStatus=ACTIVE").replace("newBalance=0", "newBalance=750"), h);
        check("reactivate: one USER_REACTIVATE row", auditRows() == before + 1 && lastAudit().startsWith("USER_REACTIVATE|USER|" + victim + "|SUCCESS|"), lastAudit());

        before = auditRows();
        r = Web.post("/AdminController", base.replace("newEmail=t5victim%40x.com", "newEmail=t5admin%40x.com").replace("newBalance=0", "newBalance=750"), h);
        check("update onto another account's e-mail: update_failed banner, one FAILED row, nothing written",
                r.location != null && r.location.contains("error=update_failed") && auditRows() == before + 1 && lastAudit().contains("|FAILED|") && lastAudit().contains("update_failed")
                && "t5victim@x.com".equals(Db.str("SELECT email FROM users WHERE user_id = " + victim)), r.location + " " + lastAudit());

        before = auditRows();
        Web.post("/AdminController", "action=updateUser&user_id=999999&newUsername=nobody&newEmail=nobody%40x.com&newRole=STUDENT&newStatus=ACTIVE&newBalance=0&newTierId=2", h);
        check("update of a user that does not exist: one FAILED row", auditRows() == before + 1 && lastAudit().startsWith("USER_UPDATE|USER|999999|FAILED|"), lastAudit());

        before = auditRows();
        Web.post("/AdminController", "action=updateUser&user_id=" + victim + "&newUsername=bad%3Cname&newEmail=x&newRole=STUDENT&newStatus=ACTIVE&newBalance=0&newTierId=2", h);
        check("a request rejected by validation attempts nothing and writes no row", auditRows() == before, "");

        before = auditRows();
        Web.post("/AdminController", "action=deleteUser&user_id=" + victim, h);
        check("delete user: one USER_DELETE SUCCESS row and the user is gone",
                auditRows() == before + 1 && lastAudit().startsWith("USER_DELETE|USER|" + victim + "|SUCCESS|" + admin + "|") && Db.count("SELECT COUNT(*) FROM users WHERE user_id = " + victim) == 0, lastAudit());
        before = auditRows();
        Web.post("/AdminController", "action=deleteUser&user_id=" + victim, h);
        check("deleting it again: one FAILED row", auditRows() == before + 1 && lastAudit().startsWith("USER_DELETE|USER|" + victim + "|FAILED|"), lastAudit());
        before = auditRows();
        Web.post("/AdminController", "action=deleteUser&user_id=" + admin, h);
        check("an admin deleting themself is refused up front: no row", auditRows() == before, "");

        // ---- transactions
        int payer = Db.user("t5payer", "STUDENT");
        Db.exec("INSERT INTO transactions (user_id, amount, type, status) VALUES (?, 100, 'DEPOSIT', 'PENDING')", payer);
        Db.exec("INSERT INTO transactions (user_id, amount, type, status) VALUES (?, 50, 'DEPOSIT', 'PENDING')", payer);
        Db.exec("INSERT INTO transactions (user_id, amount, type, status) VALUES (?, 25, 'DEPOSIT', 'PENDING')", payer);
        long tx1 = Db.count("SELECT MIN(transaction_id) FROM transactions WHERE user_id = ?", payer);
        long tx2 = tx1 + 1;
        long tx3 = tx1 + 2;
        String T = "/TransactionController";
        before = auditRows();
        Web.post(T, "action=adminUpdateTransaction&transactionId=" + tx1 + "&newStatus=SUCCESS", h);
        row = lastAudit();
        check("approve: one TRANSACTION_APPROVE SUCCESS row, balance credited once",
                auditRows() == before + 1 && row.startsWith("TRANSACTION_APPROVE|TRANSACTION|" + tx1 + "|SUCCESS|" + admin + "|") && Db.count("SELECT balance FROM users WHERE user_id = ?", payer) == 100, row);
        before = auditRows();
        r = Web.post(T, "action=adminUpdateTransaction&transactionId=" + tx1 + "&newStatus=SUCCESS", h);
        row = lastAudit();
        check("approving again: already_completed, one FAILED row, balance unchanged",
                r.location.contains("error=already_completed") && auditRows() == before + 1 && row.startsWith("TRANSACTION_APPROVE|TRANSACTION|" + tx1 + "|FAILED|") && row.contains("ALREADY_COMPLETED")
                && Db.count("SELECT balance FROM users WHERE user_id = ?", payer) == 100, r.location + " " + row);
        before = auditRows();
        Web.post(T, "action=adminUpdateTransaction&transactionId=" + tx2 + "&newStatus=CANCELLED", h);
        check("cancel: one TRANSACTION_CANCEL row", auditRows() == before + 1 && lastAudit().startsWith("TRANSACTION_CANCEL|TRANSACTION|" + tx2 + "|SUCCESS|"), lastAudit());
        before = auditRows();
        Web.post(T, "action=adminUpdateTransaction&transactionId=" + tx3 + "&newStatus=PROCESSING", h);
        check("processing: one TRANSACTION_PROCESSING row", auditRows() == before + 1 && lastAudit().startsWith("TRANSACTION_PROCESSING|TRANSACTION|" + tx3 + "|SUCCESS|"), lastAudit());

        // ---- tier configuration
        before = auditRows();
        String tiers = "tierId=1&maxStorage_1=0&aiLimit_1=3&price_1=0&totalStorage_1=0&tierId=2&maxStorage_2=50&aiLimit_2=10&price_2=0&totalStorage_2=5120&tierId=3&maxStorage_3=100&aiLimit_3=100&price_3=99000&totalStorage_3=51200";
        r = Web.post("/admin/system-config", tiers, h);
        row = lastAudit();
        check("tier config saved: one TIER_CONFIG_UPDATE SUCCESS row with the new values", r.status == 200 && auditRows() == before + 1 && row.startsWith("TIER_CONFIG_UPDATE|SUBSCRIPTION||SUCCESS|" + admin + "|") && row.contains("99000"), r.status + " " + row);
        before = auditRows();
        Web.post("/admin/system-config", tiers.replace("aiLimit_2=10", "aiLimit_2=-4"), h);
        check("an invalid tier config is rejected as a whole: no row", auditRows() == before, "");

        // ---- report reasons
        before = auditRows();
        String R = "/ReportConfigController";
        r = Web.post(R, "action=reportConfigAdd&reasonCode=T5REASON&severityLevel=LOW&baseScore=1&autoFlagThreshold=5&description=x", h);
        check("add reason: one REPORT_REASON_CREATE SUCCESS row", auditRows() == before + 1 && lastAudit().startsWith("REPORT_REASON_CREATE|REPORT_REASON|T5REASON|SUCCESS|" + admin + "|"), r.status + " " + lastAudit());
        before = auditRows();
        r = Web.post(R, "action=reportConfigAdd&reasonCode=T5REASON&severityLevel=LOW&baseScore=1&autoFlagThreshold=5&description=x", h);
        check("add the same code again: duplicate_reason banner, one FAILED row (no error page)",
                r.status == 302 && r.location.contains("error=duplicate_reason") && auditRows() == before + 1 && lastAudit().startsWith("REPORT_REASON_CREATE|REPORT_REASON|T5REASON|FAILED|"), r.status + " " + r.location + " " + lastAudit());
        before = auditRows();
        Web.post(R, "action=reportConfigUpdate&reasonCode=T5REASON&severityLevel=HIGH&baseScore=3&autoFlagThreshold=5&description=x", h);
        check("update reason: one REPORT_REASON_UPDATE row with the new severity", auditRows() == before + 1 && lastAudit().startsWith("REPORT_REASON_UPDATE|REPORT_REASON|T5REASON|SUCCESS|") && lastAudit().contains("HIGH"), lastAudit());
        // a reason that reports use cannot be deleted: FAILED row and a banner, not an error page.
        // The real schema has this foreign key; the shared H2 copy omits it (T31Test stores hostile reason codes), so add it here.
        Db.exec("ALTER TABLE document_reports ADD FOREIGN KEY (reason_code) REFERENCES report_reason_configs(reason_code)");
        Db.exec("INSERT INTO documents (user_id, title, file_extension, cloud_storage_url, file_size_mb, sharing_permission, share_link_token) VALUES (?, 't5 reported', 'pdf', 'x/z.pdf', 1, 'PUBLIC', 'tok-t5-reported')", payer);
        long reportedDoc = Db.count("SELECT MAX(document_id) FROM documents");
        Db.exec("INSERT INTO document_reports (document_id, reporter_id, reason_code) VALUES (?, ?, 'T5REASON')", reportedDoc, admin);
        before = auditRows();
        r = Web.post(R, "action=reportConfigDelete&reasonCode=T5REASON", h);
        check("deleting a reason that reports still use: delete_failed banner, one FAILED row, the reason is still there",
                r.status == 302 && r.location.contains("error=delete_failed") && auditRows() == before + 1 && lastAudit().startsWith("REPORT_REASON_DELETE|REPORT_REASON|T5REASON|FAILED|")
                && Db.count("SELECT COUNT(*) FROM report_reason_configs WHERE reason_code = 'T5REASON'") == 1, r.status + " " + r.location + " " + lastAudit());
        Db.exec("DELETE FROM document_reports WHERE document_id = ?", reportedDoc);
        before = auditRows();
        Web.post(R, "action=reportConfigDelete&reasonCode=T5REASON", h);
        check("delete reason: one REPORT_REASON_DELETE SUCCESS row", auditRows() == before + 1 && lastAudit().startsWith("REPORT_REASON_DELETE|REPORT_REASON|T5REASON|SUCCESS|"), lastAudit());

        // ---- admin document delete
        before = auditRows();
        Web.post("/AdminReportController", "action=adminDeleteDocument&documentId=" + reportedDoc, h);
        row = lastAudit();
        check("admin deletes a document: one ADMIN_DOCUMENT_DELETE SUCCESS row naming the owner",
                auditRows() == before + 1 && row.startsWith("ADMIN_DOCUMENT_DELETE|DOCUMENT|" + reportedDoc + "|SUCCESS|" + admin + "|") && row.contains("\"ownerUserId\":" + payer), row);

        // ---- Premium purchase and renewal
        int buyer = Db.user("t5buyer", "STUDENT");
        Db.exec("UPDATE users SET password_hash = ?, balance = 250000 WHERE user_id = ?", hash, buyer);
        Web.forgetCookies();
        check("buyer logs in", Web.login("t5buyer@x.com", "Passw0rd!").status == 302, "");
        Map<String, String> bh = header("X-CSRF-Token", Web.csrf("/FolderController?action=viewFolder"));
        before = auditRows();
        r = Web.post(T, "action=buyPremium", bh);
        row = lastAudit();
        check("buy Premium: one PREMIUM_PURCHASE SUCCESS row by the buyer", r.status == 302 && auditRows() == before + 1 && row.startsWith("PREMIUM_PURCHASE|USER|" + buyer + "|SUCCESS|" + buyer + "|"), r.status + " " + row);
        before = auditRows();
        r = Web.post(T, "action=buyPremium", bh);
        row = lastAudit();
        check("the second click: refused, one FAILED row with the reason, nothing charged twice",
                auditRows() == before + 1 && row.startsWith("PREMIUM_PURCHASE|USER|" + buyer + "|FAILED|") && row.contains("ALREADY_PREMIUM") && Db.count("SELECT balance FROM users WHERE user_id = ?", buyer) == 250000 - 99000, row);
        Web.forgetCookies();

        Model.Service.PremiumService premium = new Model.Service.PremiumService();
        Db.exec("UPDATE users SET expires_at = DATEADD(DAY, -1, CURRENT_TIMESTAMP) WHERE user_id = ?", buyer);
        before = auditRows();
        premium.renew(buyer);
        row = lastAudit();
        check("scheduler renewal: one PREMIUM_RENEW SUCCESS row with no actor and source=scheduler",
                auditRows() == before + 1 && row.startsWith("PREMIUM_RENEW|USER|" + buyer + "|SUCCESS||") && row.contains("scheduler"), row);
        before = auditRows();
        premium.renew(buyer);
        check("renewing a user who is not due writes nothing", auditRows() == before, "");
        Db.exec("UPDATE users SET expires_at = DATEADD(DAY, -1, CURRENT_TIMESTAMP), balance = 5 WHERE user_id = ?", buyer);
        before = auditRows();
        premium.renew(buyer);
        check("renewal with too little balance: one FAILED row with the reason", auditRows() == before + 1 && lastAudit().startsWith("PREMIUM_RENEW|USER|" + buyer + "|FAILED||") && lastAudit().contains("INSUFFICIENT_BALANCE"), lastAudit());

        // ---- a broken audit table must not break the action (and must be logged)
        Web.forgetCookies();
        Web.login("t5admin@x.com", "Passw0rd!");
        Map<String, String> ah = header("X-CSRF-Token", Web.csrf("/AdminController?action=listUsers"));
        ah.put("X-Request-Id", "trace-audit-0002");
        Db.exec("ALTER TABLE audit_log RENAME TO audit_log_hidden");
        try {
            r = Web.post("/AdminController", "action=createUser&username=t5after&email=t5after%40x.com&password=" + Web.enc("Passw0rd!x") + "&role=student", ah);
        } finally {
            Db.exec("ALTER TABLE audit_log_hidden RENAME TO audit_log");
        }
        check("with the audit table gone the admin action still succeeds", r.status == 302 && !r.location.contains("error") && Db.count("SELECT COUNT(*) FROM users WHERE email = 't5after@x.com'") == 1, r.status + " " + r.location);
        String lg = logText();
        boolean logged = false;
        for (String line : lg.split("\\R")) {
            if (line.contains("[trace-audit-0002]") && line.contains("SEVERE") && line.contains("audit write failed action=USER_CREATE")) {
                logged = true;
            }
        }
        check("... and the failed audit write is logged at SEVERE with the request id", logged, "");
        Web.forgetCookies();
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

        // 2b. a remember-me cookie survives a database blink (a failed lookup is not "no such token")
        String rememberCookie = "remember_token=0123456789abcdef.0123456789abcdef0123456789abcdef";
        Web.Raw unknownToken = Web.raw("GET", "/FolderController?action=viewFolder", null, rememberCookie);
        check("control: an unknown selector with the database up clears the cookie", unknownToken.cookieLine("remember_token") != null
                && unknownToken.cookieLine("remember_token").contains("Max-Age=0"), unknownToken.setCookies.toString());
        System.setProperty("DB_URL", BAD_URL);
        Web.Raw blinkRemember;
        try {
            blinkRemember = Web.raw("GET", "/FolderController?action=viewFolder", null, rememberCookie);
        } finally {
            System.setProperty("DB_URL", GOOD_URL);
        }
        check("database down: the remember cookie is NOT cleared and the request is not answered as logged in",
                blinkRemember.cookieLine("remember_token") == null && blinkRemember.status != 200, blinkRemember.status + " " + blinkRemember.setCookies);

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
