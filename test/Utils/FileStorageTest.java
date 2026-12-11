package Utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;

import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.Test;

/** Path rules only: nothing is read from or written to disk, and no configuration is loaded. */
public class FileStorageTest {

    private static final Path ROOT = Paths.get("storage-root").toAbsolutePath();
    private static final String UUID = "123e4567-e89b-12d3-a456-426614174000";

    @Test
    public void validKeyResolvesInsideTheRoot() {
        assertEquals(ROOT.resolve("7").resolve(UUID + ".pdf"), FileStorage.resolve(ROOT, "7/" + UUID + ".pdf"));
    }

    @Test
    public void traversalAndForeignShapesAreRefused() {
        String[] bad = {
            "../" + UUID + ".pdf",
            "7/../../etc/passwd",
            "7/..",
            "/7/" + UUID + ".pdf",
            "C:/7/" + UUID + ".pdf",
            "7\\" + UUID + ".pdf",
            "7/" + UUID + ".pdf/../x",
            "7/" + UUID,
            "7/report.pdf",
            "/AIStudyHub/uploads/report.pdf",
            "",
            null
        };
        for (String key : bad) {
            assertFalse(String.valueOf(key), FileStorage.isValidKey(key));
            try {
                FileStorage.resolve(ROOT, key);
                fail("accepted " + key);
            } catch (IllegalArgumentException expected) {
                // refused
            }
        }
    }
}
