package Utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PasswordUtilTest {

    @Test
    public void acceptsAPasswordThatMeetsEveryRule() {
        assertTrue(PasswordUtil.isValidPassword("Abcdef1!"));
    }

    @Test
    public void rejectsEachMissingRule() {
        assertFalse("7 characters", PasswordUtil.isValidPassword("Abcde1!"));
        assertFalse("no upper case", PasswordUtil.isValidPassword("abcdef1!"));
        assertFalse("no digit", PasswordUtil.isValidPassword("Abcdefg!"));
        assertFalse("no special character", PasswordUtil.isValidPassword("Abcdefg1"));
        assertFalse(PasswordUtil.isValidPassword(""));
        assertFalse(PasswordUtil.isValidPassword(null));
    }
}
