package Model.Service;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import Model.DAO.FriendshipDAO;
import Model.DTO.Document;
import org.junit.Test;

public class DocumentAccessTest {

    private static final int OWNER = 1;
    private static final int FRIEND = 2;
    private static final int STRANGER = 3;

    /** No database: OWNER and FRIEND are friends, nobody else is. */
    private final DocumentAccess access = new DocumentAccess(new FriendshipDAO() {
        @Override
        public boolean areFriends(int userA, int userB) {
            return (userA == FRIEND && userB == OWNER) || (userA == OWNER && userB == FRIEND);
        }
    });

    private static Document doc(String permission, boolean flagged) {
        Document d = new Document();
        d.setUserId(OWNER);
        d.setSharingPermission(permission);
        d.setFlagged(flagged);
        return d;
    }

    @Test
    public void publicIsVisibleToEveryone() {
        assertTrue(access.canView(doc("PUBLIC", false), null));
        assertTrue(access.canView(doc("public", false), STRANGER));
    }

    @Test
    public void friendsOnlyNeedsAFriendship() {
        assertTrue(access.canView(doc("FRIENDS_ONLY", false), FRIEND));
        assertFalse(access.canView(doc("FRIENDS_ONLY", false), STRANGER));
        assertFalse(access.canView(doc("FRIENDS_ONLY", false), null));
    }

    @Test
    public void privateAndUnknownPermissionsAreOwnerOnly() {
        for (String permission : new String[]{"PRIVATE", null, "SOMETHING_NEW"}) {
            assertTrue(access.canView(doc(permission, false), OWNER));
            assertFalse(access.canView(doc(permission, false), FRIEND));
            assertFalse(access.canView(doc(permission, false), null));
        }
    }

    @Test
    public void flaggedIsHiddenFromEveryoneButOwnerAndAdmin() {
        Document flagged = doc("PUBLIC", true);
        assertTrue(access.canView(flagged, OWNER));
        assertTrue(access.canView(flagged, STRANGER, true));
        assertFalse(access.canView(flagged, STRANGER));
        assertFalse(access.canView(flagged, FRIEND));
        assertFalse(access.canView(flagged, null));
    }

    @Test
    public void adminSeesPrivateDocuments() {
        assertTrue(access.canView(doc("PRIVATE", false), STRANGER, true));
    }

    @Test
    public void missingDocumentIsNeverVisible() {
        assertFalse(access.canView(null, OWNER, true));
    }

    @Test
    public void onlyTheOwnerCanEdit() {
        Document d = doc("PUBLIC", false);
        assertTrue(access.canEdit(d, OWNER));
        assertFalse(access.canEdit(d, FRIEND));
        assertFalse(access.canEdit(d, null));
        assertFalse(access.canEdit(null, OWNER));
    }
}
