package Utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import javax.servlet.http.HttpSession;
import org.junit.Test;

public class CsrfTest {

    /** HttpSession that only keeps attributes; Csrf uses nothing else. */
    private static HttpSession session() {
        final Map<String, Object> attributes = new HashMap<>();
        return (HttpSession) Proxy.newProxyInstance(CsrfTest.class.getClassLoader(),
                new Class<?>[]{HttpSession.class}, new InvocationHandler() {
            @Override
            public Object invoke(Object proxy, Method method, Object[] args) {
                switch (method.getName()) {
                    case "getAttribute":
                        return attributes.get((String) args[0]);
                    case "setAttribute":
                        attributes.put((String) args[0], args[1]);
                        return null;
                    case "removeAttribute":
                        attributes.remove((String) args[0]);
                        return null;
                    default:
                        throw new UnsupportedOperationException(method.getName());
                }
            }
        });
    }

    @Test
    public void tokenIsStablePerSessionAndDiffersBetweenSessions() {
        HttpSession a = session();
        String token = Csrf.token(a);
        assertEquals(43, token.length());   // 32 random bytes, base64url without padding
        assertEquals(token, Csrf.token(a));
        assertNotEquals(token, Csrf.token(session()));
    }

    @Test
    public void onlyTheSessionsOwnTokenMatches() {
        HttpSession a = session();
        String token = Csrf.token(a);
        assertTrue(Csrf.matches(a, token));
        assertFalse(Csrf.matches(a, token.substring(1)));
        assertFalse(Csrf.matches(a, token + "x"));
        assertFalse(Csrf.matches(a, Csrf.token(session())));
        assertFalse(Csrf.matches(a, ""));
        assertFalse(Csrf.matches(a, null));
        assertFalse(Csrf.matches(null, token));
    }

    @Test
    public void sessionWithoutATokenMatchesNothing() {
        assertFalse(Csrf.matches(session(), "anything"));
    }

    @Test
    public void rotateKillsTheOldToken() {
        HttpSession a = session();
        String old = Csrf.token(a);
        Csrf.rotate(a);
        assertFalse(Csrf.matches(a, old));
        assertNotEquals(old, Csrf.token(a));
    }

    @Test
    public void mutatingActionsIgnoreCaseAndSpaces() {
        assertTrue(Csrf.isMutatingAction("deleteDoc"));
        assertTrue(Csrf.isMutatingAction(" DELETEDOC "));
        assertTrue(Csrf.isMutatingAction("logout"));
        assertFalse(Csrf.isMutatingAction("viewDoc"));
        assertFalse(Csrf.isMutatingAction(null));
    }

    @Test
    public void safeMethods() {
        assertTrue(Csrf.isSafeMethod("GET"));
        assertTrue(Csrf.isSafeMethod("head"));
        assertFalse(Csrf.isSafeMethod("POST"));
        assertFalse(Csrf.isSafeMethod("DELETE"));
    }
}
