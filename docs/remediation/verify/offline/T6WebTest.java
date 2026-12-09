import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * T6.3 pagination on the real web.xml, JSPs and controllers (embedded Tomcat, H2): Explore, admin users, admin
 * transactions (stat cards over ALL rows), admin public documents, report list, dashboard counts.
 */
public class T6WebTest {

    static void check(String name, boolean ok, String detail) {
        Db.check(name + (ok ? "" : " [" + detail + "]"), ok);
    }

    static int count(String body, String needle) {
        int n = 0;
        for (int i = body.indexOf(needle); i >= 0; i = body.indexOf(needle, i + needle.length())) {
            n++;
        }
        return n;
    }

    static Set<String> ids(String body, String regex) {
        Set<String> out = new HashSet<>();
        Matcher m = Pattern.compile(regex).matcher(body);
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }

    public static void main(String[] a) throws Exception {
        Db.init();
        System.setProperty("STORAGE_DIR", java.nio.file.Files.createTempDirectory("t6-storage").toString());
        Web.start(System.getProperty("AISH_WEBROOT"), System.getProperty("AISH_CLASSES"));
        try {
            run();
        } finally {
            Web.stop();
        }
        Db.done();
    }

    static void run() throws Exception {
        String hash = Utils.PasswordUtil.hashPassword("Passw0rd!");
        int admin = Db.user("t6admin", "ADMIN");
        int explorer = Db.user("t6explorer", "STUDENT");
        int owner = Db.user("t6owner", "STUDENT");
        Db.exec("UPDATE users SET password_hash = ? WHERE user_id IN (?, ?)", hash, admin, explorer);
        int firstFiller = 0;
        for (int i = 0; i < 54; i++) {
            int id = Db.user("filler" + i, "STUDENT");
            if (i == 0) {
                firstFiller = id;
            }
        }
        // 1000 public documents; created_at / updated_at are all "now", so only the id tie-breaker keeps pages stable
        for (int i = 1; i <= 1000; i++) {
            String t = String.format("doc-%04d", i);
            Db.exec("INSERT INTO documents (user_id, title, file_extension, cloud_storage_url, file_size_mb, sharing_permission, share_link_token) VALUES (?,?,?,?,?,?,?)",
                    owner, t, "pdf", "k/" + t, 1, "PUBLIC", "tok-" + t);
        }
        long docWithReports = Db.count("SELECT MIN(document_id) FROM documents");
        for (int i = 0; i < 25; i++) {
            Db.exec("INSERT INTO document_reports (document_id, reporter_id, reason_code, additional_details) VALUES (?,?,?,?)", docWithReports, firstFiller + i, "SPAM", "detail " + i);
        }
        for (int i = 0; i < 30; i++) {
            Db.exec("INSERT INTO transactions (user_id, amount, type, status) VALUES (?,?,?,?)", explorer, 1000, "DEPOSIT", "SUCCESS");
        }
        for (int i = 0; i < 5; i++) {
            Db.exec("INSERT INTO transactions (user_id, amount, type, status) VALUES (?,?,?,?)", explorer, 500, "DEPOSIT", "PENDING");
        }
        for (int i = 0; i < 10; i++) {
            Db.exec("INSERT INTO transactions (user_id, amount, type, status) VALUES (?,?,?,?)", explorer, -99000, "WITHDRAW", "SUCCESS");
        }

        // ---------------------------------------------------------------- Page unit checks
        Utils.Page p = Utils.Page.of(null, 1000, 24);
        check("Page: no parameter is page 1 of 42", p.getPage() == 1 && p.getTotalPages() == 42 && p.offset() == 0, "");
        check("Page: 9999 clamps to the last page", Utils.Page.of("9999", 1000, 24).getPage() == 42 && Utils.Page.of("9999", 1000, 24).offset() == 41 * 24, "");
        check("Page: -3, 0, text and empty clamp to 1", Utils.Page.of("-3", 1000, 24).getPage() == 1 && Utils.Page.of("0", 1000, 24).getPage() == 1
                && Utils.Page.of("abc", 1000, 24).getPage() == 1 && Utils.Page.of("", 1000, 24).getPage() == 1 && Utils.Page.of("99999999999999", 1000, 24).getPage() == 42, "");
        check("Page: no rows is still one (empty) page", Utils.Page.of("5", 0, 24).getPage() == 1 && Utils.Page.of("5", 0, 24).getTotalPages() == 1, "");
        check("Page: size is capped by PAGE_SIZE_MAX", Utils.Page.size("NO_SUCH_KEY", 500) == 100, "" + Utils.Page.size("NO_SUCH_KEY", 500));

        // ---------------------------------------------------------------- Explore
        Web.forgetCookies();
        check("explorer logs in", Web.login("t6explorer@x.com", "Passw0rd!").status == 302, "");
        Web.Resp r1 = Web.get("/MainController?action=explore");
        check("Explore page 1 answers 200", r1.status == 200, "" + r1.status);
        Set<String> page1 = ids(r1.body, "\"id\":\"(\\d+)\"");
        check("Explore with 1000 documents returns one page of 24 (not 1000)", page1.size() == 24, "" + page1.size());
        check("Explore shows the pager: page 1 of 42", r1.body.contains("Trang 1 / 42") && r1.body.contains("1,000 mục"), "");
        check("the Next link keeps the sort and points at page 2", r1.body.contains("action=explore&amp;sort=date&amp;page=2"), "");

        Set<String> all = new HashSet<>(page1);
        int dup = 0;
        for (int pg = 2; pg <= 42; pg++) {
            Web.Resp r = Web.get("/MainController?action=explore&page=" + pg);
            Set<String> got = ids(r.body, "\"id\":\"(\\d+)\"");
            for (String id : got) {
                if (!all.add(id)) {
                    dup++;
                }
            }
            if (pg == 42) {
                check("the last page has the remaining 16 documents", got.size() == 16, "" + got.size());
                check("the last page has no Next link", !r.body.contains("rel=\"next\"") && r.body.contains("rel=\"prev\""), "");
            }
        }
        check("walking all 42 pages shows every document exactly once (stable order despite equal timestamps)", all.size() == 1000 && dup == 0, all.size() + " distinct, " + dup + " repeats");

        check("page=9999 shows the last page", Web.get("/MainController?action=explore&page=9999").body.contains("Trang 42 / 42"), "");
        check("page=-5 and page=abc show page 1", Web.get("/MainController?action=explore&page=-5").body.contains("Trang 1 / 42")
                && Web.get("/MainController?action=explore&page=abc").body.contains("Trang 1 / 42"), "");

        Web.Resp f2 = Web.get("/MainController?action=explore&query=doc-00&sort=downloads&page=2");
        check("a search keeps working across pages: 99 matches give 5 pages, page 2 has 24", f2.body.contains("Trang 2 / 5") && ids(f2.body, "\"id\":\"(\\d+)\"").size() == 24, "");
        check("pager links keep query and sort", f2.body.contains("action=explore&amp;query=doc-00&amp;sort=downloads&amp;page=3")
                && f2.body.contains("action=explore&amp;query=doc-00&amp;sort=downloads&amp;page=1"), "");
        Web.Resp pct = Web.get("/MainController?action=explore&query=%25");
        check("searching for % finds nothing and shows no pager", ids(pct.body, "\"id\":\"(\\d+)\"").isEmpty() && !pct.body.contains("data-pager"), "");
        Web.Resp hostile = Web.get("/MainController?action=explore&query=" + Web.enc("\"><img src=x onerror=alert(1)>doc-0001") + "&sort=" + Web.enc("x\"><script>alert(2)</script>"));
        check("a hostile query/sort never reaches the page raw", !hostile.body.contains("<img src=x onerror") && !hostile.body.contains("<script>alert(2)"), "");

        // ---------------------------------------------------------------- admin pages
        Web.forgetCookies();
        check("admin logs in", Web.login("t6admin@x.com", "Passw0rd!").status == 302, "");

        Web.Resp u1 = Web.get("/AdminController?action=listUsers");
        check("admin users: page 1 has 20 of 57 accounts", count(u1.body, "class=\"js-edit-user ") == 20 && u1.body.contains("Trang 1 / 3") && u1.body.contains("57 mục"), count(u1.body, "class=\"js-edit-user ") + "");
        Set<String> userIds = ids(u1.body, "class=\"js-edit-user [^>]*data-id=\"(\\d+)\"");
        userIds.addAll(ids(Web.get("/AdminController?action=listUsers&page=2").body, "class=\"js-edit-user [^>]*data-id=\"(\\d+)\""));
        Web.Resp u3 = Web.get("/AdminController?action=listUsers&page=3");
        userIds.addAll(ids(u3.body, "class=\"js-edit-user [^>]*data-id=\"(\\d+)\""));
        check("admin users: page 3 has the last 17 and the three pages cover all 57 once", count(u3.body, "class=\"js-edit-user ") == 17 && userIds.size() == 57, userIds.size() + "");
        check("admin users: the pager link goes through MainController", u1.body.contains("/MainController?action=listUsers&amp;page=2"), "");
        check("admin users: page=99 clamps to the last page", Web.get("/MainController?action=listUsers&page=99").body.contains("Trang 3 / 3"), "");

        Web.Resp t1 = Web.get("/MainController?action=adminListTransactions");
        check("admin transactions: page 1 has 20 rows of 45", t1.status == 200 && count(t1.body, "Nạp ví") + count(t1.body, "Gói nâng cấp") == 20 && t1.body.contains("Trang 1 / 3") && t1.body.contains("45 mục"), "");
        check("admin transactions: stat cards count ALL rows (45 total, 5 pending, 30,000 deposited), not the 20 on screen",
                t1.body.contains(">45</h3>") && t1.body.contains("5 <span") && t1.body.contains("+30,000 VNĐ"), "");
        Web.Resp t3 = Web.get("/MainController?action=adminListTransactions&page=3");
        check("admin transactions: page 3 has 5 rows and the same stat cards", count(t3.body, "Nạp ví") + count(t3.body, "Gói nâng cấp") == 5 && t3.body.contains("+30,000 VNĐ"), "");

        Web.Resp d1 = Web.get("/AdminController?action=listPublicDocs");
        check("admin documents: page 1 has 20 of 1000", count(d1.body, "ID: ") == 20 && d1.body.contains("Trang 1 / 50") && d1.body.contains("/AdminController?action=listPublicDocs&amp;page=2"), count(d1.body, "ID: ") + "");
        Set<String> adminDocs = new HashSet<>();
        for (int pg = 1; pg <= 50; pg++) {
            adminDocs.addAll(ids(Web.get("/AdminController?action=listPublicDocs&page=" + pg).body, "ID: (\\d+)"));
        }
        check("admin documents: 50 pages cover all 1000 once", adminDocs.size() == 1000, adminDocs.size() + "");

        Web.Resp rp1 = Web.get("/MainController?action=adminReportList&documentId=" + docWithReports);
        check("report list: page 1 has 20 of 25 reports", count(rp1.body, "text-indigo-600 dark:text-indigo-400\">#") == 20 && rp1.body.contains("Trang 1 / 2") && rp1.body.contains("documentId=" + docWithReports + "&amp;page=2"), count(rp1.body, "text-indigo-600 dark:text-indigo-400\">#") + "");
        Web.Resp rp2 = Web.get("/MainController?action=adminReportList&documentId=" + docWithReports + "&page=2");
        check("report list: page 2 has the other 5", count(rp2.body, "text-indigo-600 dark:text-indigo-400\">#") == 5, "");

        Web.Resp dash = Web.get("/MainController?action=listDashboard");
        check("dashboard shows the user count from COUNT(*) (57) and the transaction count (45)", dash.status == 200 && dash.body.contains(">57</h3>") && dash.body.contains(">45</h3>"), "");
        check("AdminController?action=listTransactions now goes to the real transactions page", Web.get("/AdminController?action=listTransactions").status == 302, "");
    }
}
