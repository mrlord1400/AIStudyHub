import Controller.AdminReportController;
import Controller.ChatBotController;
import Controller.ReportController;
import Controller.TransactionController;
import Model.DAO.DataAccessException;
import Model.DAO.UserDAO;
import Model.Service.PremiumService;
import Model.Service.ReportService;
import Model.Service.SubscriptionRenewalService;
import Model.Service.WalletService;
import Model.DTO.Report;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** T4.1-T4.5, T4.7: atomic balance, deposit approval, Premium purchase/renewal, money parsing, AI quota, report scores. */
public class T4Test {

    /** Runs the same job on n threads released together; returns every result. */
    static <T> List<T> parallel(int n, Callable<T> job) throws Exception {
        ExecutorService ex = Executors.newFixedThreadPool(n);
        CyclicBarrier go = new CyclicBarrier(n);
        List<Future<T>> fs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            fs.add(ex.submit(() -> {
                go.await();
                return job.call();
            }));
        }
        List<T> out = new ArrayList<>();
        for (Future<T> f : fs) {
            out.add(f.get());
        }
        ex.shutdown();
        return out;
    }

    static <T> long countOf(List<T> l, T v) {
        long c = 0;
        for (T x : l) {
            if (x.equals(v)) {
                c++;
            }
        }
        return c;
    }

    static long balance(int u) throws Exception {
        return Db.count("SELECT balance FROM users WHERE user_id=?", u);
    }

    static int deposit(int user, String status, double amount) throws Exception {
        Db.exec("INSERT INTO transactions (user_id, amount, type, status) VALUES (?, ?, 'DEPOSIT', ?)", user, amount, status);
        return (int) Db.count("SELECT MAX(transaction_id) FROM transactions");
    }

    public static void main(String[] a) throws Exception {
        Db.init();
        UserDAO users = new UserDAO();
        WalletService wallet = new WalletService();
        PremiumService premium = new PremiumService();
        int admin = Db.user("root", "ADMIN");
        int price = 99000;

        // ================= T4.1 atomic balance =================
        int u1 = Db.user("coin1", "STUDENT");
        List<Boolean> adj = parallel(20, () -> users.adjustBalance(u1, 1));
        Db.check("T4.1 20 concurrent +1 adjustments -> balance exactly 20 (all report success)", balance(u1) == 20 && countOf(adj, true) == 20);
        List<Boolean> take = parallel(30, () -> users.adjustBalance(u1, -1));
        Db.check("T4.1 30 concurrent -1 on a balance of 20 -> exactly 20 succeed and the balance stops at 0, never negative", balance(u1) == 0 && countOf(take, true) == 20);
        Db.check("T4.1 a debit larger than the balance is refused and changes nothing", !users.adjustBalance(u1, -1) && balance(u1) == 0);
        Db.exec("UPDATE users SET balance = 5 WHERE user_id=?", u1);
        Db.check("T4.1 debit of exactly the balance works", users.adjustBalance(u1, -5) && balance(u1) == 0);
        Db.check("T4.1 unknown user -> false", !users.adjustBalance(987654, 10));

        // ================= T4.2 conditional approval =================
        int u2 = Db.user("depositor", "STUDENT");
        int tx = deposit(u2, "PENDING", 1000);
        List<WalletService.Outcome> approvals = parallel(8, () -> wallet.updateStatus(tx, "SUCCESS"));
        Db.check("T4.2 8 simultaneous approvals -> exactly one OK, the others ALREADY_COMPLETED",
                countOf(approvals, WalletService.Outcome.OK) == 1 && countOf(approvals, WalletService.Outcome.ALREADY_COMPLETED) == 7);
        Db.check("T4.2 ... and the balance was credited exactly once", balance(u2) == 1000);
        Db.check("T4.2 completed_at is set", Db.count("SELECT COUNT(*) FROM transactions WHERE transaction_id=? AND status='SUCCESS' AND completed_at IS NOT NULL", tx) == 1);
        Db.check("T4.2 approving again later -> ALREADY_COMPLETED, no second credit", wallet.updateStatus(tx, "SUCCESS") == WalletService.Outcome.ALREADY_COMPLETED && balance(u2) == 1000);
        int txCancel = deposit(u2, "PENDING", 500);
        Db.check("T4.2 cancel does not touch the balance", wallet.updateStatus(txCancel, "CANCELLED") == WalletService.Outcome.OK && balance(u2) == 1000);
        Db.check("T4.2 a cancelled deposit can no longer be approved", wallet.updateStatus(txCancel, "SUCCESS") == WalletService.Outcome.ALREADY_COMPLETED && balance(u2) == 1000);
        int txProc = deposit(u2, "PENDING", 200);
        Db.check("T4.2 PENDING -> PROCESSING (D-12) leaves the balance and completed_at alone", wallet.updateStatus(txProc, "PROCESSING") == WalletService.Outcome.OK
                && balance(u2) == 1000 && Db.count("SELECT COUNT(*) FROM transactions WHERE transaction_id=? AND completed_at IS NULL", txProc) == 1);
        Db.check("T4.2 PROCESSING -> SUCCESS credits", wallet.updateStatus(txProc, "SUCCESS") == WalletService.Outcome.OK && balance(u2) == 1200);
        Db.check("T4.2 unknown transaction -> NOT_FOUND", wallet.updateStatus(424242, "SUCCESS") == WalletService.Outcome.NOT_FOUND);
        // a failing credit rolls the status change back: make the user's balance overflow INT
        int u2b = Db.user("rich", "STUDENT");
        Db.exec("UPDATE users SET balance = 2147483000 WHERE user_id=?", u2b);
        int txBig = deposit(u2b, "PENDING", 1000);
        boolean threw = false;
        try {
            wallet.updateStatus(txBig, "SUCCESS");
        } catch (RuntimeException e) {
            threw = true;
        }
        Db.check("T4.2 a credit that fails (INT overflow) rolls back the status change: the deposit stays PENDING and the balance is unchanged",
                threw && Db.count("SELECT COUNT(*) FROM transactions WHERE transaction_id=? AND status='PENDING' AND completed_at IS NULL", txBig) == 1 && balance(u2b) == 2147483000L);
        TransactionController tc = new TransactionController();
        int txCtl = deposit(u2, "PENDING", 300);
        Http.Result r = Http.call(tc, "POST", Http.params("action", "adminUpdateTransaction", "transactionId", "" + txCtl, "newStatus", "SUCCESS"), admin, "ADMIN");
        Db.check("T4.2 controller: approve -> updateSuccess, balance +300", r.summary().contains("updateSuccess=1") && balance(u2) == 1500);
        r = Http.call(tc, "POST", Http.params("action", "adminUpdateTransaction", "transactionId", "" + txCtl, "newStatus", "SUCCESS"), admin, "ADMIN");
        Db.check("T4.2 controller: second approval -> error=already_completed, no credit", r.summary().contains("error=already_completed") && balance(u2) == 1500);
        r = Http.call(tc, "POST", Http.params("action", "adminUpdateTransaction", "transactionId", "31337", "newStatus", "SUCCESS"), admin, "ADMIN");
        Db.check("T4.2 controller: unknown id -> error=not_found", r.summary().contains("error=not_found"));
        // a WITHDRAW row is never credited
        Db.exec("INSERT INTO transactions (user_id, amount, type, status) VALUES (?, -77, 'WITHDRAW', 'PENDING')", u2);
        int txW = (int) Db.count("SELECT MAX(transaction_id) FROM transactions");
        Db.check("T4.2 approving a WITHDRAW row moves no money", wallet.updateStatus(txW, "SUCCESS") == WalletService.Outcome.OK && balance(u2) == 1500);

        // ================= T4.3 Premium =================
        int p1 = Db.user("buyer", "STUDENT");
        Db.exec("UPDATE users SET balance = ? WHERE user_id=?", 3 * price, p1);
        List<PremiumService.Result> buys = parallel(6, () -> premium.purchase(p1));
        Db.check("T4.3 6 simultaneous Buy clicks -> exactly one purchase, the others ALREADY_PREMIUM",
                countOf(buys, PremiumService.Result.OK) == 1 && countOf(buys, PremiumService.Result.ALREADY_PREMIUM) == 5);
        Db.check("T4.3 ... one deduction, tier 3, expiry ~30 days ahead, one WITHDRAW SUCCESS row",
                balance(p1) == 2L * price && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND tier_id=3 AND expires_at > DATEADD(DAY, 29, CURRENT_TIMESTAMP) AND expires_at < DATEADD(DAY, 31, CURRENT_TIMESTAMP)", p1) == 1
                && Db.count("SELECT COUNT(*) FROM transactions WHERE user_id=? AND type='WITHDRAW' AND status='SUCCESS' AND amount=?", p1, -price) == 1
                && Db.count("SELECT COUNT(*) FROM transactions WHERE user_id=?", p1) == 1);
        Db.check("T4.3 buying again while Premium is refused without charging (D-23)", premium.purchase(p1) == PremiumService.Result.ALREADY_PREMIUM && balance(p1) == 2L * price);

        int p2 = Db.user("poor", "STUDENT");
        Db.exec("UPDATE users SET balance = ? WHERE user_id=?", price - 1, p2);
        Db.check("T4.3 not enough coins -> INSUFFICIENT_BALANCE and NOTHING changed (the tier claim was rolled back)",
                premium.purchase(p2) == PremiumService.Result.INSUFFICIENT_BALANCE && balance(p2) == price - 1
                && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND tier_id=2 AND expires_at IS NULL", p2) == 1
                && Db.count("SELECT COUNT(*) FROM transactions WHERE user_id=?", p2) == 0);

        // forced failure AFTER the deduction: the WITHDRAW insert is rejected -> everything rolls back
        int p3 = Db.user("unlucky", "STUDENT");
        Db.exec("UPDATE users SET balance = ? WHERE user_id=?", 2 * price, p3);
        Db.exec("ALTER TABLE transactions ADD CONSTRAINT zz_fail CHECK (user_id <> " + p3 + ")");
        boolean failed = false;
        try {
            premium.purchase(p3);
        } catch (RuntimeException e) {
            failed = true;
        }
        Db.exec("ALTER TABLE transactions DROP CONSTRAINT zz_fail");
        Db.check("T4.3 a failure after the deduction rolls everything back: balance, tier and expiry unchanged",
                failed && balance(p3) == 2L * price && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND tier_id=2 AND expires_at IS NULL", p3) == 1
                && Db.count("SELECT COUNT(*) FROM transactions WHERE user_id=?", p3) == 0);
        Db.check("T4.3 ... and the same user can buy afterwards", premium.purchase(p3) == PremiumService.Result.OK && balance(p3) == price);

        // price lookup failure is fail-closed (no 99000 fallback)
        int p4 = Db.user("nopriced", "STUDENT");
        Db.exec("UPDATE users SET balance = 500000 WHERE user_id=?", p4);
        Db.exec("UPDATE subscriptions SET price = 150000 WHERE tier_id=3");
        Db.check("T4.3 the configured price (not 99000) is what is charged", premium.purchase(p4) == PremiumService.Result.OK && balance(p4) == 350000);
        int p5 = Db.user("noprice2", "STUDENT");
        Db.exec("UPDATE users SET balance = 500000 WHERE user_id=?", p5);
        Db.exec("UPDATE subscriptions SET tier_name = 'PremiumX', price = 1 WHERE tier_id=3");
        Db.exec("UPDATE subscriptions SET tier_id = 33 WHERE tier_id=3");
        boolean noPrice = false;
        try {
            premium.purchase(p5);
        } catch (DataAccessException e) {
            noPrice = true;
        }
        Db.check("T4.3 a missing Premium tier -> DataAccessException, balance and tier untouched (fail closed)",
                noPrice && balance(p5) == 500000 && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND tier_id=2", p5) == 1);
        Db.exec("UPDATE subscriptions SET tier_id = 3, tier_name = 'Premium', price = ? WHERE tier_id=33", price);

        // renewal (scheduler path)
        int e1 = Db.user("expired_rich", "STUDENT");
        Db.exec("UPDATE users SET tier_id = 3, balance = ?, expires_at = DATEADD(HOUR, -1, CURRENT_TIMESTAMP) WHERE user_id=?", 2 * price, e1);
        List<PremiumService.Result> renewals = parallel(5, () -> premium.renew(e1));
        Db.check("T4.3 5 overlapping scheduler renewals -> exactly one charge, the others NOT_DUE",
                countOf(renewals, PremiumService.Result.OK) == 1 && countOf(renewals, PremiumService.Result.NOT_DUE) == 4 && balance(e1) == price
                && Db.count("SELECT COUNT(*) FROM transactions WHERE user_id=? AND type='WITHDRAW'", e1) == 1
                && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND tier_id=3 AND expires_at > DATEADD(DAY, 29, CURRENT_TIMESTAMP)", e1) == 1);
        int e2 = Db.user("expired_poor", "STUDENT");
        Db.exec("UPDATE users SET tier_id = 3, balance = 10, expires_at = DATEADD(HOUR, -1, CURRENT_TIMESTAMP) WHERE user_id=?", e2);
        Db.check("T4.3 renew with too little balance -> INSUFFICIENT_BALANCE and the expiry is NOT extended",
                premium.renew(e2) == PremiumService.Result.INSUFFICIENT_BALANCE && balance(e2) == 10
                && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND expires_at < CURRENT_TIMESTAMP", e2) == 1);
        int e3 = Db.user("not_yet_due", "STUDENT");
        Db.exec("UPDATE users SET tier_id = 3, balance = ?, expires_at = DATEADD(DAY, 5, CURRENT_TIMESTAMP) WHERE user_id=?", 2 * price, e3);
        Db.check("T4.3 renew before the expiry is NOT_DUE and charges nothing", premium.renew(e3) == PremiumService.Result.NOT_DUE && balance(e3) == 2L * price);
        new SubscriptionRenewalService().processExpiredSubscriptions();
        Db.check("T4.3 scheduler pass: the poor expired user is downgraded to Free with the notice flag; the not-yet-due one is untouched",
                Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND tier_id=2 AND expires_at IS NULL AND downgrade_notice_pending=TRUE", e2) == 1
                && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND tier_id=3", e3) == 1 && balance(e1) == price);
        Db.check("T4.3 downgrade is conditional: a user who is Premium and not expired is not downgraded", !users.downgradeToFree(e3) && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND tier_id=3", e3) == 1);

        // controller
        int c1 = Db.user("ctl_buyer", "STUDENT");
        Db.exec("UPDATE users SET balance = ? WHERE user_id=?", 2 * price, c1);
        r = Http.call(tc, "POST", Http.params("action", "buyPremium"), c1, "STUDENT");
        Db.check("T4.3 controller: buyPremium -> premiumSuccess, one deduction", r.summary().contains("premiumSuccess=1") && balance(c1) == price);
        r = Http.call(tc, "POST", Http.params("action", "buyPremium"), c1, "STUDENT");
        Db.check("T4.3 controller: second click -> error=already_premium, no second deduction", r.summary().contains("error=already_premium") && balance(c1) == price);
        int c2 = Db.user("ctl_poor", "STUDENT");
        r = Http.call(tc, "POST", Http.params("action", "buyPremium"), c2, "STUDENT");
        Db.check("T4.3 controller: no coins -> error=insufficient_balance", r.summary().contains("error=insufficient_balance"));

        // ================= T4.4 money parsing =================
        int m1 = Db.user("wallet", "STUDENT");
        String[] badAmounts = {"1.5", "-5", "0", "1e12", "abc", "", "  ", "10000001", "99999999999999999999", "1,5", "0x10", "5 0"};
        for (String amt : badAmounts) {
            r = Http.call(tc, "POST", Http.params("action", "createTransaction", "amount", amt, "type", "DEPOSIT"), m1, "STUDENT");
            Db.check("T4.4 amount '" + amt + "' rejected", (r.summary().contains("error=invalid_amount") || r.summary().contains("error=invalid_input"))
                    && Db.count("SELECT COUNT(*) FROM transactions WHERE user_id=?", m1) == 0);
        }
        for (String type : new String[]{"WITHDRAW", "deposit", "", "SUCCESS", null}) {
            r = Http.call(tc, "POST", type == null ? Http.params("action", "createTransaction", "amount", "5000") : Http.params("action", "createTransaction", "amount", "5000", "type", type), m1, "STUDENT");
            Db.check("T4.4 type '" + type + "' rejected, only DEPOSIT is allowed", r.summary().contains("error=invalid_input") && Db.count("SELECT COUNT(*) FROM transactions WHERE user_id=?", m1) == 0);
        }
        r = Http.call(tc, "POST", Http.params("action", "createTransaction", "amount", "50000", "type", "DEPOSIT"), m1, "STUDENT");
        Db.check("T4.4 a valid 50000 deposit -> PENDING row with that exact amount", r.summary().contains("transactionSuccess=1")
                && Db.count("SELECT COUNT(*) FROM transactions WHERE user_id=? AND type='DEPOSIT' AND status='PENDING' AND amount=50000", m1) == 1);
        r = Http.call(tc, "POST", Http.params("action", "createTransaction", "amount", "10000000", "type", "DEPOSIT"), m1, "STUDENT");
        Db.check("T4.4 the maximum (default MAX_DEPOSIT 10,000,000) is accepted", r.summary().contains("transactionSuccess=1"));
        System.setProperty("MAX_DEPOSIT", "1000");
        r = Http.call(tc, "POST", Http.params("action", "createTransaction", "amount", "1001", "type", "DEPOSIT"), m1, "STUDENT");
        Db.check("T4.4 MAX_DEPOSIT from config is honoured", r.summary().contains("error=invalid_amount"));
        System.clearProperty("MAX_DEPOSIT");
        // price lookup failure through the controller: error redirect, nothing moves
        int c3 = Db.user("ctl_noprice", "STUDENT");
        Db.exec("UPDATE users SET balance = 500000 WHERE user_id=?", c3);
        Db.exec("UPDATE subscriptions SET tier_id = 33 WHERE tier_id=3");
        r = Http.call(tc, "POST", Http.params("action", "buyPremium"), c3, "STUDENT");
        Db.check("T4.4 controller: price lookup fails -> generic error page (500), NOT the 99000 fallback (nothing charged, still Free)",
                r.summary().equals("ERROR 500") && balance(c3) == 500000 && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND tier_id=2", c3) == 1);
        Db.exec("UPDATE subscriptions SET tier_id = 3 WHERE tier_id=33");

        // ================= T4.5 AI quota =================
        int q1 = Db.user("asker", "STUDENT");
        Db.exec("UPDATE users SET ai_prompts_today = 0, last_prompt_reset = CURRENT_TIMESTAMP WHERE user_id=?", q1);
        List<Boolean> prompts = parallel(10, () -> users.tryConsumeAiPrompt(q1, 3));
        Db.check("T4.5 limit 3, 10 parallel requests -> exactly 3 are let through", countOf(prompts, true) == 3 && Db.count("SELECT ai_prompts_today FROM users WHERE user_id=?", q1) == 3);
        users.refundAiPrompt(q1);
        Db.check("T4.5 refund gives one back; and never goes below zero", Db.count("SELECT ai_prompts_today FROM users WHERE user_id=?", q1) == 2);
        users.refundAiPrompt(q1);
        users.refundAiPrompt(q1);
        users.refundAiPrompt(q1);
        Db.check("T4.5 refund stops at 0", Db.count("SELECT ai_prompts_today FROM users WHERE user_id=?", q1) == 0);
        Db.exec("UPDATE users SET ai_prompts_today = 3, last_prompt_reset = DATEADD(HOUR, -25, CURRENT_TIMESTAMP) WHERE user_id=?", q1);
        List<Boolean> after = parallel(10, () -> users.tryConsumeAiPrompt(q1, 3));
        Db.check("T4.5 25 h after the last reset the counter restarts: again exactly 3 of 10 parallel requests pass (the reset happens once)",
                countOf(after, true) == 3 && Db.count("SELECT ai_prompts_today FROM users WHERE user_id=?", q1) == 3
                && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND last_prompt_reset > DATEADD(MINUTE, -5, CURRENT_TIMESTAMP)", q1) == 1);
        Db.exec("UPDATE users SET ai_prompts_today = 3, last_prompt_reset = DATEADD(HOUR, -23, CURRENT_TIMESTAMP) WHERE user_id=?", q1);
        Db.check("T4.5 23 h after the reset the quota still holds", !users.tryConsumeAiPrompt(q1, 3));
        Db.exec("UPDATE users SET ai_prompts_today = 0, last_prompt_reset = NULL WHERE user_id=?", q1);
        Db.check("T4.5 a user with no reset timestamp gets a fresh window", users.tryConsumeAiPrompt(q1, 3) && Db.count("SELECT ai_prompts_today FROM users WHERE user_id=?", q1) == 1);
        Db.check("T4.5 limit 0 lets nobody in", !users.tryConsumeAiPrompt(q1, 0));

        // through the controller: the chat bot answers 429 at the limit, and refunds when Gemini fails (no key in the harness)
        int q2 = Db.user("chatter", "STUDENT");
        Db.exec("INSERT INTO chat_sessions (session_name, user_id) VALUES ('s', ?)", q2);
        int sess = (int) Db.count("SELECT MAX(session_id) FROM chat_sessions");
        Db.exec("UPDATE subscriptions SET ai_prompt_limit_per_day = 3 WHERE tier_id=2");
        Db.exec("UPDATE users SET ai_prompts_today = 3, last_prompt_reset = CURRENT_TIMESTAMP WHERE user_id=?", q2);
        ChatBotController cb = Http.init(new ChatBotController());
        r = Http.call(cb, "POST", Http.params("message", "hi", "sessionId", "" + sess), q2, "STUDENT");
        Db.check("T4.5 controller: at the limit -> 429 and nothing stored", r.status != null && r.status == 429 && r.body.contains("Hết lượt")
                && Db.count("SELECT COUNT(*) FROM chat_messages WHERE session_id=?", sess) == 0 && Db.count("SELECT ai_prompts_today FROM users WHERE user_id=?", q2) == 3);
        Db.exec("UPDATE users SET ai_prompts_today = 1 WHERE user_id=?", q2);
        r = Http.call(cb, "POST", Http.params("message", "hi", "sessionId", "" + sess), q2, "STUDENT");
        Db.check("T4.5 controller: Gemini fails (no API key) -> 500 and the prompt is refunded (Q-3)", r.status != null && r.status == 500
                && Db.count("SELECT ai_prompts_today FROM users WHERE user_id=?", q2) == 1);

        // ================= T4.7 report scores =================
        ReportService reports = new ReportService();
        int owner = Db.user("author", "STUDENT");
        Db.exec("INSERT INTO documents (user_id, title, file_extension, cloud_storage_url, file_size_mb, sharing_permission, share_link_token) VALUES (?, 'doc', 'pdf', 'k', 1, 'PUBLIC', 't1')", owner);
        int doc = (int) Db.count("SELECT MAX(document_id) FROM documents");
        Db.exec("UPDATE report_reason_configs SET base_score = 1.5, auto_flag_threshold = 20 WHERE reason_code='SPAM'"); // 10 x 1.5 = 15 < 20
        List<Integer> reporters = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            reporters.add(Db.user("rep" + i, "STUDENT"));
        }
        List<ReportService.Result> created = parallelFor(reporters, id -> {
            Report rep = new Report();
            rep.setDocumentId(doc);
            rep.setReporterId(id);
            rep.setReasonCode("SPAM");
            rep.setDetails("d");
            return reports.createReport(rep);
        });
        double score = Double.parseDouble(Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc));
        Db.check("T4.7 10 users report concurrently -> all OK and the score is exactly 10 x 1.5 = 15", countOf(created, ReportService.Result.OK) == 10 && score == 15.0
                && Db.count("SELECT COUNT(*) FROM document_reports WHERE document_id=?", doc) == 10);
        Db.check("T4.7 ... below the threshold so the document is not flagged", Db.count("SELECT COUNT(*) FROM documents WHERE document_id=? AND is_flagged=FALSE", doc) == 1);
        int extra = Db.user("rep_extra", "STUDENT");
        Report heavy = new Report();
        heavy.setDocumentId(doc);
        heavy.setReporterId(extra);
        heavy.setReasonCode("MALWARE"); // base 5, threshold 5
        Db.check("T4.7 a report with a heavy reason adds its score and flags (20 >= 5)", reports.createReport(heavy) == ReportService.Result.OK && heavy.getReportId() > 0
                && Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc).startsWith("20") && Db.count("SELECT COUNT(*) FROM documents WHERE document_id=? AND is_flagged=TRUE", doc) == 1);
        Report dup = new Report();
        dup.setDocumentId(doc);
        dup.setReporterId(extra);
        dup.setReasonCode("SPAM");
        Db.check("T4.7 a second PENDING report by the same user is refused and its score is NOT added", reports.createReport(dup) == ReportService.Result.DUPLICATE_PENDING
                && Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc).startsWith("20"));
        // same user, 6 parallel creates on a fresh document: exactly one
        Db.exec("INSERT INTO documents (user_id, title, file_extension, cloud_storage_url, file_size_mb, sharing_permission, share_link_token) VALUES (?, 'doc2', 'pdf', 'k2', 1, 'PUBLIC', 't2')", owner);
        int doc2 = (int) Db.count("SELECT MAX(document_id) FROM documents");
        int spammer = Db.user("spammer", "STUDENT");
        List<ReportService.Result> spam = parallel(6, () -> {
            Report rep = new Report();
            rep.setDocumentId(doc2);
            rep.setReporterId(spammer);
            rep.setReasonCode("SPAM");
            return reports.createReport(rep);
        });
        Db.check("T4.7 the same user firing 6 reports at once -> exactly one is created and scored",
                countOf(spam, ReportService.Result.OK) == 1 && countOf(spam, ReportService.Result.DUPLICATE_PENDING) == 5
                && Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc2).startsWith("1.5") && Db.count("SELECT COUNT(*) FROM document_reports WHERE document_id=?", doc2) == 1);
        Report bad = new Report();
        bad.setDocumentId(doc2);
        bad.setReporterId(owner);
        bad.setReasonCode("NOPE");
        Db.check("T4.7 an unknown reason is refused before anything is written", reports.createReport(bad) == ReportService.Result.INVALID_REASON
                && Db.count("SELECT COUNT(*) FROM document_reports WHERE document_id=?", doc2) == 1);
        Report ghost = new Report();
        ghost.setDocumentId(777777);
        ghost.setReporterId(owner);
        ghost.setReasonCode("SPAM");
        Db.check("T4.7 a missing document -> NOT_FOUND, no report row", reports.createReport(ghost) == ReportService.Result.NOT_FOUND
                && Db.count("SELECT COUNT(*) FROM document_reports WHERE document_id=777777") == 0);

        // change reason: score moves by the difference, atomically
        int spamReport = (int) Db.count("SELECT report_id FROM document_reports WHERE document_id=? AND reporter_id=?", doc2, spammer);
        Db.check("T4.7 changing SPAM (1.5) to MALWARE (5) adds the difference 3.5 and flags", reports.changeReason(spamReport, spammer, doc2, "MALWARE", "x") == ReportService.Result.OK
                && Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc2).startsWith("5") && Db.count("SELECT COUNT(*) FROM documents WHERE document_id=? AND is_flagged=TRUE", doc2) == 1
                && Db.count("SELECT COUNT(*) FROM document_reports WHERE report_id=? AND reason_code='MALWARE'", spamReport) == 1);
        Db.check("T4.7 changing back lowers the score and removes the flag", reports.changeReason(spamReport, spammer, doc2, "SPAM", "x") == ReportService.Result.OK
                && Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc2).startsWith("1.5") && Db.count("SELECT COUNT(*) FROM documents WHERE document_id=? AND is_flagged=FALSE", doc2) == 1);
        Db.check("T4.7 another user cannot change someone else's report", reports.changeReason(spamReport, owner, doc2, "MALWARE", "x") == ReportService.Result.NOT_FOUND
                && Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc2).startsWith("1.5"));
        Db.check("T4.7 an unknown new reason changes nothing", reports.changeReason(spamReport, spammer, doc2, "NOPE", "x") == ReportService.Result.INVALID_REASON
                && Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc2).startsWith("1.5"));
        List<ReportService.Result> flips = parallel(6, () -> reports.changeReason(spamReport, spammer, doc2, "MALWARE", "x"));
        Db.check("T4.7 six parallel identical changes SPAM->MALWARE: the score moves exactly once (+3.5)", countOf(flips, ReportService.Result.OK) == 1
                && Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc2).startsWith("5."));

        // admin delete: subtracts exactly once, clamps at 0
        Db.check("T4.7 admin delete of a MALWARE report subtracts 5 -> 0 and unflags", reports.adminDeleteReport(spamReport, doc2) == ReportService.Result.OK
                && Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc2).startsWith("0") && Db.count("SELECT COUNT(*) FROM documents WHERE document_id=? AND is_flagged=FALSE", doc2) == 1
                && Db.count("SELECT COUNT(*) FROM document_reports WHERE report_id=?", spamReport) == 0);
        Db.check("T4.7 deleting it again is NOT_FOUND and subtracts nothing", reports.adminDeleteReport(spamReport, doc2) == ReportService.Result.NOT_FOUND);
        List<Integer> toDelete = new ArrayList<>();
        for (int rid = 0; rid < 4; rid++) {
            int rp = reporters.get(rid);
            toDelete.add((int) Db.count("SELECT report_id FROM document_reports WHERE document_id=? AND reporter_id=?", doc, rp));
        }
        double before = Double.parseDouble(Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc));
        List<ReportService.Result> dels = parallelFor(toDelete, id -> reports.adminDeleteReport(id, doc));
        double afterDel = Double.parseDouble(Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc));
        Db.check("T4.7 4 reports deleted concurrently subtract exactly 4 x 1.5", countOf(dels, ReportService.Result.OK) == 4 && Math.abs((before - afterDel) - 6.0) < 1e-9);
        List<ReportService.Result> twice = parallel(5, () -> reports.adminDeleteReport(heavy.getReportId(), doc));
        double afterHeavy = Double.parseDouble(Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc));
        Db.check("T4.7 five admins deleting the same report -> one subtraction (5)", countOf(twice, ReportService.Result.OK) == 1 && Math.abs((afterDel - afterHeavy) - 5.0) < 1e-9);
        Db.exec("UPDATE documents SET total_report_score = 2 WHERE document_id=?", doc2);
        Db.exec("INSERT INTO document_reports (document_id, reporter_id, reason_code, status) VALUES (?, ?, 'MALWARE', 'PENDING')", doc2, owner);
        int big = (int) Db.count("SELECT MAX(report_id) FROM document_reports");
        Db.check("T4.7 the score never goes below zero (2 - 5 -> 0)", reports.adminDeleteReport(big, doc2) == ReportService.Result.OK && Db.count("SELECT COUNT(*) FROM documents WHERE document_id=? AND total_report_score=0", doc2) == 1);

        // controller paths
        ReportController rc = new ReportController();
        Db.exec("UPDATE documents SET total_report_score = 0, is_flagged = FALSE WHERE document_id=?", doc2);
        int viewer = Db.user("viewer", "STUDENT");
        r = Http.call(rc, "POST", Http.params("action", "createReport", "documentId", "" + doc2, "reasonCode", "SPAM", "details", "x"), viewer, "STUDENT");
        Db.check("T4.7 controller: createReport stores the report and 1.5 points", r.forward != null && Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc2).startsWith("1.5"));
        r = Http.call(rc, "POST", Http.params("action", "createReport", "documentId", "" + doc2, "reasonCode", "SPAM", "details", "again"), viewer, "STUDENT");
        Db.check("T4.7 controller: repeating it -> create_report_failed, score unchanged", r.summary().contains("error=create_report_failed") && Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc2).startsWith("1.5"));
        int myRep = (int) Db.count("SELECT report_id FROM document_reports WHERE document_id=? AND reporter_id=?", doc2, viewer);
        r = Http.call(rc, "POST", Http.params("action", "updateReport", "reportId", "" + myRep, "documentId", "" + doc2, "reasonCode", "MALWARE", "details", "worse"), viewer, "STUDENT");
        Db.check("T4.7 controller: updateReport re-scores (1.5 -> 5)", r.forward != null && Db.str("SELECT total_report_score FROM documents WHERE document_id=" + doc2).startsWith("5"));
        AdminReportController ar = Http.init(new AdminReportController());
        r = Http.call(ar, "POST", Http.params("action", "adminDeleteReport", "reportId", "" + myRep, "documentId", "" + doc2), admin, "ADMIN");
        Db.check("T4.7 controller: adminDeleteReport removes the report and its 5 points", r.summary().contains("adminReportList")
                && Db.count("SELECT COUNT(*) FROM documents WHERE document_id=? AND total_report_score=0 AND is_flagged=FALSE", doc2) == 1 && Db.count("SELECT COUNT(*) FROM document_reports WHERE report_id=?", myRep) == 0);

        // ================= T4.6 uniqueness constraints =================
        int n1 = Db.user("namer", "STUDENT");
        int n2 = Db.user("other_namer", "STUDENT");
        Controller.FolderController fcn = Http.init(new Controller.FolderController());
        List<String> creates = parallel(6, () -> Http.call(fcn, "POST", Http.params("action", "createFolder", "folderName", "Math"), n1, "STUDENT").summary());
        long okFolders = 0;
        long dupFolders = 0;
        for (String s : creates) {
            okFolders += s.contains("folderSuccess=created") ? 1 : 0;
            dupFolders += s.contains("error=folder_exists") ? 1 : 0;
        }
        Db.check("T4.6 the same root folder name created 6 times at once -> one wins, five get the friendly folder_exists message",
                okFolders == 1 && dupFolders == 5 && Db.count("SELECT COUNT(*) FROM folders WHERE user_id=? AND folder_name='Math'", n1) == 1);
        int math = (int) Db.count("SELECT folder_id FROM folders WHERE user_id=? AND folder_name='Math'", n1);
        List<String> sub = parallel(6, () -> Http.call(fcn, "POST", Http.params("action", "createFolder", "folderName", "Algebra", "currentFolderId", "" + math), n1, "STUDENT").summary());
        Db.check("T4.6 same for a nested folder", Db.count("SELECT COUNT(*) FROM folders WHERE user_id=? AND parent_folder_id=? AND folder_name='Algebra'", n1, math) == 1);
        r = Http.call(fcn, "POST", Http.params("action", "createFolder", "folderName", "Algebra"), n1, "STUDENT");
        Db.check("T4.6 the same name under a different parent is allowed", r.summary().contains("folderSuccess=created"));
        r = Http.call(fcn, "POST", Http.params("action", "createFolder", "folderName", "Math"), n2, "STUDENT");
        Db.check("T4.6 another user may use the same name", r.summary().contains("folderSuccess=created"));
        // rename / move into a clash: the constraint answers where there used to be no check at all
        r = Http.call(fcn, "POST", Http.params("action", "createFolder", "folderName", "Physics"), n1, "STUDENT");
        int phys = (int) Db.count("SELECT folder_id FROM folders WHERE user_id=? AND folder_name='Physics'", n1);
        r = Http.call(fcn, "POST", Http.params("action", "updateFolder", "folderId", "" + phys, "folderName", "Math", "sharingPermission", "PRIVATE"), n1, "STUDENT");
        Db.check("T4.6 renaming a folder onto an existing sibling name is refused with a clear message and changes nothing",
                r.requestAttrs.get("errorMessage") != null && String.valueOf(r.requestAttrs.get("errorMessage")).contains("cùng tên")
                && Db.count("SELECT COUNT(*) FROM folders WHERE folder_id=? AND folder_name='Physics'", phys) == 1);

        // documents
        Controller.DocumentController dcn = Http.init(new Controller.DocumentController());
        int d1 = insertDocRow(n1, null, "Notes");
        int d2 = insertDocRow(n1, null, "Notes 2");
        r = Http.call(dcn, "POST", Http.params("action", "updateDoc", "docId", "" + d2, "title", "Notes", "sharingPermission", "PRIVATE"), n1, "STUDENT");
        Db.check("T4.6 renaming a document onto a title that exists in the same folder is refused (message), nothing changes",
                r.requestAttrs.get("errorMessage") != null && String.valueOf(r.requestAttrs.get("errorMessage")).contains("cùng tên")
                && Db.count("SELECT COUNT(*) FROM documents WHERE document_id=? AND title='Notes 2'", d2) == 1);
        boolean dupThrown = false;
        try {
            new Model.DAO.DocumentDAO().updateDocumentInfoForOwner(d2, n1, "Notes", null, "PRIVATE", "k");
        } catch (Model.DAO.DuplicateNameException e) {
            dupThrown = true;
        }
        Db.check("T4.6 the DAO reports the clash as DuplicateNameException", dupThrown);
        r = Http.call(dcn, "POST", Http.params("action", "updateDoc", "docId", "" + d2, "title", "Notes", "folderId", "" + math, "sharingPermission", "PRIVATE"), n1, "STUDENT");
        Db.check("T4.6 the same title in another folder is fine", r.redirect != null && r.redirect.contains("updateSuccess=1"));
        boolean rawDup = false;
        try {
            Db.exec("INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb) VALUES (?, NULL, 'Notes', 'pdf', 'x', 1)", n1);
        } catch (java.sql.SQLException e) {
            rawDup = Utils.DbErrors.isDuplicateKey(e);
        }
        Db.check("T4.6 the database itself refuses a second ROOT document with the same title (NULL folder counts as equal)", rawDup && Db.count("SELECT COUNT(*) FROM documents WHERE user_id=? AND folder_id IS NULL AND title='Notes'", n1) == 1);
        Db.check("T4.6 DbErrors recognises SQL Server 2601 / 2627 and SQLState 23505, not other errors",
                Utils.DbErrors.isDuplicateKey(new java.sql.SQLException("x", "S0001", 2601)) && Utils.DbErrors.isDuplicateKey(new java.sql.SQLException("x", "23000", 2627))
                && Utils.DbErrors.isDuplicateKey(new java.sql.SQLException("x", "23505", 0)) && !Utils.DbErrors.isDuplicateKey(new java.sql.SQLException("x", "22003", 8115)));

        // friendships: A->B and B->A cannot both exist, also under a race
        Model.DAO.FriendshipDAO fdao = new Model.DAO.FriendshipDAO();
        int f1 = Db.user("fa", "STUDENT");
        int f2 = Db.user("fb", "STUDENT");
        Db.check("T4.6 A->B is created", fdao.createFriendship(new Model.DTO.Friendship(f1, f2, "PENDING")));
        Db.check("T4.6 the reverse B->A is refused by the pre-check", !fdao.createFriendship(new Model.DTO.Friendship(f2, f1, "PENDING")));
        boolean rawRev = false;
        try {
            Db.exec("INSERT INTO friendships (requester_id, addressee_id, status) VALUES (?, ?, 'PENDING')", f2, f1);
        } catch (java.sql.SQLException e) {
            rawRev = Utils.DbErrors.isDuplicateKey(e);
        }
        Db.check("T4.6 ... and, bypassing the pre-check, by the database constraint", rawRev && Db.count("SELECT COUNT(*) FROM friendships WHERE (requester_id=? AND addressee_id=?) OR (requester_id=? AND addressee_id=?)", f1, f2, f2, f1) == 1);
        int f3 = Db.user("fc", "STUDENT");
        int f4 = Db.user("fd", "STUDENT");
        List<Boolean> both = parallelFor(java.util.Arrays.asList(0, 1, 2, 3, 4, 5, 6, 7), i -> fdao.createFriendship(i % 2 == 0 ? new Model.DTO.Friendship(f3, f4, "PENDING") : new Model.DTO.Friendship(f4, f3, "PENDING")));
        Db.check("T4.6 eight crossing requests between two users -> exactly one row", countOf(both, true) == 1 && Db.count("SELECT COUNT(*) FROM friendships WHERE (requester_id=? AND addressee_id=?) OR (requester_id=? AND addressee_id=?)", f3, f4, f4, f3) == 1);

        // ================= review fixes =================
        // (1) account deletion with same-named sub-folders under different parents (used to break on UQ_folders_user_parent_name)
        int del = Db.user("leaver", "STUDENT");
        Controller.FolderController fcd = Http.init(new Controller.FolderController());
        for (String top : new String[]{"Week1", "Week2"}) {
            Http.call(fcd, "POST", Http.params("action", "createFolder", "folderName", top), del, "STUDENT");
            int topId = (int) Db.count("SELECT folder_id FROM folders WHERE user_id=? AND folder_name=? AND parent_folder_id IS NULL", del, top);
            Http.call(fcd, "POST", Http.params("action", "createFolder", "folderName", "Notes", "currentFolderId", "" + topId), del, "STUDENT");
            Http.call(fcd, "POST", Http.params("action", "createFolder", "folderName", "Deep", "currentFolderId", "" + (int) Db.count("SELECT folder_id FROM folders WHERE user_id=? AND folder_name='Notes' AND parent_folder_id=?", del, topId)), del, "STUDENT");
        }
        Db.check("review: the leaver has 6 folders with two same-named 'Notes' and two 'Deep' under different parents", Db.count("SELECT COUNT(*) FROM folders WHERE user_id=?", del) == 6);
        Db.check("review: deleting the account succeeds and removes every folder and the user",
                users.deleteUserAndAssociatedData(del) && Db.count("SELECT COUNT(*) FROM folders WHERE user_id=?", del) == 0 && Db.count("SELECT COUNT(*) FROM users WHERE user_id=?", del) == 0);
        int cyc = Db.user("cycler", "STUDENT");
        Db.exec("INSERT INTO folders (user_id, folder_name) VALUES (?, 'A')", cyc);
        int ca = (int) Db.count("SELECT MAX(folder_id) FROM folders");
        Db.exec("INSERT INTO folders (user_id, parent_folder_id, folder_name) VALUES (?, ?, 'B')", cyc, ca);
        int cyB = (int) Db.count("SELECT MAX(folder_id) FROM folders");
        Db.exec("UPDATE folders SET parent_folder_id = ? WHERE folder_id = ?", cyB, ca); // a cycle A -> B -> A (not prevented elsewhere)
        Db.check("review: an account whose folders form a cycle can still be deleted", users.deleteUserAndAssociatedData(cyc) && Db.count("SELECT COUNT(*) FROM folders WHERE user_id=?", cyc) == 0);

        // (2) saving a profile / admin edit must not write back stale money, tier, role or status
        int pr = Db.user("profiler", "STUDENT");
        Db.exec("UPDATE users SET balance = 700, tier_id = 3, status = 'BANNED' WHERE user_id=?", pr);
        Db.check("review: updateProfile changes only username and email (balance, tier, role, status untouched)",
                users.updateProfile(pr, "profiler2", "p2@x.com") && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND username='profiler2' AND email='p2@x.com' AND balance=700 AND tier_id=3 AND status='BANNED' AND role='STUDENT'", pr) == 1);
        Model.DTO.User stale = users.getUserById(pr);
        users.adjustBalance(pr, 300); // a deposit lands after the page was read
        stale.setUsername("profiler3");
        users.updateUser(stale);
        Db.check("review: updateUser (admin) no longer writes the stale balance back: the deposit survives", balance(pr) == 1000 && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND username='profiler3'", pr) == 1);
        Db.check("review: setBalanceIfUnchanged applies when the balance is as read and refuses when it moved",
                !users.setBalanceIfUnchanged(pr, 700, 5) && balance(pr) == 1000 && users.setBalanceIfUnchanged(pr, 1000, 5) && balance(pr) == 5);
        Controller.AdminController adc = Http.init(new Controller.AdminController());
        r = Http.call(adc, "POST", Http.params("action", "updateUser", "user_id", "" + pr, "newUsername", "profiler3", "newEmail", "p2@x.com", "newRole", "STUDENT", "newStatus", "ACTIVE", "newBalance", "42", "newTierId", "2"), admin, "ADMIN");
        Db.check("review: admin edit sets the typed balance and tier", balance(pr) == 42 && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND tier_id=2 AND status='ACTIVE'", pr) == 1);
        r = Http.call(adc, "POST", Http.params("action", "updateUser", "user_id", "" + pr, "newUsername", "profiler4", "newEmail", "p2@x.com", "newRole", "STUDENT", "newStatus", "ACTIVE", "newBalance", "42", "newTierId", "2"), admin, "ADMIN");
        Db.check("review: an admin edit that leaves the balance as it is does not touch it", balance(pr) == 42 && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND username='profiler4'", pr) == 1);

        // (3) deleting a light report must not clear a flag that a heavier remaining report justifies
        Db.exec("UPDATE report_reason_configs SET base_score = 1.5, auto_flag_threshold = 6 WHERE reason_code='SPAM'");
        Db.exec("UPDATE report_reason_configs SET base_score = 5, auto_flag_threshold = 5 WHERE reason_code='MALWARE'");
        Db.exec("INSERT INTO documents (user_id, title, file_extension, cloud_storage_url, file_size_mb, sharing_permission, share_link_token) VALUES (?, 'flagdoc', 'pdf', 'kf', 1, 'PUBLIC', 't3')", owner);
        int fdoc = (int) Db.count("SELECT MAX(document_id) FROM documents");
        int ra = Db.user("flag_a", "STUDENT");
        int rb = Db.user("flag_b", "STUDENT");
        Report heavy2 = new Report();
        heavy2.setDocumentId(fdoc);
        heavy2.setReporterId(ra);
        heavy2.setReasonCode("MALWARE");
        Report light2 = new Report();
        light2.setDocumentId(fdoc);
        light2.setReporterId(rb);
        light2.setReasonCode("SPAM");
        Db.check("review: MALWARE (5 >= 5) flags the document, a SPAM report on top makes it 6.5",
                reports.createReport(heavy2) == ReportService.Result.OK && reports.createReport(light2) == ReportService.Result.OK
                && Db.count("SELECT COUNT(*) FROM documents WHERE document_id=? AND is_flagged=TRUE AND total_report_score=6.5", fdoc) == 1);
        Db.check("review: deleting the SPAM report (score 5) leaves the document flagged because the MALWARE report still justifies it",
                reports.adminDeleteReport(light2.getReportId(), fdoc) == ReportService.Result.OK && Db.count("SELECT COUNT(*) FROM documents WHERE document_id=? AND is_flagged=TRUE AND total_report_score=5", fdoc) == 1);
        Db.check("review: deleting the MALWARE report too clears the flag", reports.adminDeleteReport(heavy2.getReportId(), fdoc) == ReportService.Result.OK
                && Db.count("SELECT COUNT(*) FROM documents WHERE document_id=? AND is_flagged=FALSE AND total_report_score=0", fdoc) == 1);

        // (4) the cooldown text uses the database clock
        Db.exec("UPDATE users SET last_prompt_reset = DATEADD(HOUR, -23, CURRENT_TIMESTAMP) WHERE user_id=?", q1);
        long left = users.minutesUntilAiReset(q1);
        Db.check("review: minutesUntilAiReset = about 60 minutes when the window started 23 h ago", left >= 58 && left <= 61);
        Db.exec("UPDATE users SET last_prompt_reset = DATEADD(HOUR, -30, CURRENT_TIMESTAMP) WHERE user_id=?", q1);
        Db.check("review: ... and 0 once the window is over", users.minutesUntilAiReset(q1) == 0);

        // (5) a legacy NULL score still accumulates; a NULL tier can buy Premium
        Db.exec("INSERT INTO documents (user_id, title, file_extension, cloud_storage_url, file_size_mb, sharing_permission, share_link_token, total_report_score) VALUES (?, 'nullscore', 'pdf', 'kn', 1, 'PUBLIC', 't4', NULL)", owner);
        int ndoc = (int) Db.count("SELECT MAX(document_id) FROM documents");
        Report nr = new Report();
        nr.setDocumentId(ndoc);
        nr.setReporterId(ra);
        nr.setReasonCode("MALWARE");
        Db.check("review: a document whose score is NULL (legacy row) is scored and flagged", reports.createReport(nr) == ReportService.Result.OK
                && Db.count("SELECT COUNT(*) FROM documents WHERE document_id=? AND total_report_score=5 AND is_flagged=TRUE", ndoc) == 1);
        int nt = Db.user("no_tier", "STUDENT");
        Db.exec("ALTER TABLE users ALTER COLUMN tier_id INT NULL");
        Db.exec("UPDATE users SET tier_id = NULL, balance = ? WHERE user_id=?", price, nt);
        Db.check("review: a user whose tier_id is NULL can buy Premium", premium.purchase(nt) == PremiumService.Result.OK && Db.count("SELECT COUNT(*) FROM users WHERE user_id=? AND tier_id=3", nt) == 1);

        Db.done();
    }

    static int insertDocRow(int owner, Integer folder, String title) throws Exception {
        Db.exec("INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, share_link_token) VALUES (?, ?, ?, 'pdf', ?, 1, ?)",
                owner, folder, title, "k/" + java.util.UUID.randomUUID(), java.util.UUID.randomUUID().toString());
        return (int) Db.count("SELECT MAX(document_id) FROM documents");
    }

    interface Fn<A, B> {

        B apply(A a) throws Exception;
    }

    /** One thread per element, all released together. */
    static <A, B> List<B> parallelFor(List<A> inputs, Fn<A, B> fn) throws Exception {
        ExecutorService ex = Executors.newFixedThreadPool(inputs.size());
        CyclicBarrier go = new CyclicBarrier(inputs.size());
        List<Future<B>> fs = new ArrayList<>();
        for (A in : inputs) {
            fs.add(ex.submit(() -> {
                go.await();
                return fn.apply(in);
            }));
        }
        List<B> out = new ArrayList<>();
        for (Future<B> f : fs) {
            out.add(f.get());
        }
        ex.shutdown();
        return out;
    }
}
