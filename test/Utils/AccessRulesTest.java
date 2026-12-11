package Utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import Utils.AccessRules.Level;
import org.junit.Test;

public class AccessRulesTest {

    private static void expect(Level level, String path, String action) {
        assertEquals(path + " action=" + action, level, AccessRules.classify(path, action));
    }

    @Test
    public void publicPages() {
        for (String path : new String[]{"", "/", "/index.jsp", "/login.jsp", "/register.jsp", "/forgot_password.jsp",
            "/guest_dashboard.jsp", "/js/security.js", "/js/csrf.js", "/js/dialog.js", "/js/ui.js",
            "/AuthController", "/MainController"}) {
            expect(Level.PUBLIC, path, null);
        }
    }

    @Test
    public void guestsGetOnlyTheViewActionsOfDocumentController() {
        expect(Level.PUBLIC, "/DocumentController", "viewPublicPage");
        expect(Level.PUBLIC, "/DocumentController", "viewDoc");
        expect(Level.AUTHENTICATED, "/DocumentController", "downloadDoc");
        expect(Level.AUTHENTICATED, "/DocumentController", "deleteDoc");
        expect(Level.AUTHENTICATED, "/DocumentController", null);
    }

    @Test
    public void adminPathsInAnyLetterCase() {
        for (String path : new String[]{"/AdminController", "/admincontroller", "/ADMINCONTROLLER/x",
            "/AdminReportController", "/ReportConfigController", "/admin", "/admin/system-config",
            "/admin_manageUser.jsp", "/Admin_dashboard.JSP"}) {
            expect(Level.ADMIN, path, null);
        }
    }

    @Test
    public void transactionControllerIsAdminOnlyForAdminActions() {
        expect(Level.ADMIN, "/TransactionController", "adminListTransactions");
        expect(Level.ADMIN, "/TransactionController", " AdminUpdateTransaction");
        expect(Level.AUTHENTICATED, "/TransactionController", "createTransaction");
        expect(Level.AUTHENTICATED, "/TransactionController", null);
    }

    @Test
    public void everythingElseNeedsALogin() {
        expect(Level.AUTHENTICATED, "/user_dashboard.jsp", null);
        expect(Level.AUTHENTICATED, "/SomeNewController", "anything");
        expect(Level.AUTHENTICATED, "/Login.jsp", null);
        expect(Level.AUTHENTICATED, null, null);
    }

    @Test
    public void oldUploadsFolderIsRetired() {
        assertTrue(AccessRules.isRetiredUploadsPath("/uploads"));
        assertTrue(AccessRules.isRetiredUploadsPath("/Uploads/1/a.jsp"));
        assertFalse(AccessRules.isRetiredUploadsPath("/uploadsX"));
        assertFalse(AccessRules.isRetiredUploadsPath(null));
    }
}
