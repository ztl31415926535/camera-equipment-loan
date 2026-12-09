package cn.edu.camera.auth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordHasherTest {
    @Test
    void hashIsVerifiableAndUsesFreshSalt() {
        char[] password = "Camera2026".toCharArray();
        String first = PasswordHasher.hash(password);
        String second = PasswordHasher.hash(password);
        assertNotEquals(first, second, "随机盐应让相同密码得到不同哈希");
        assertTrue(first.startsWith("pbkdf2-sha256:600000:"));
        assertEquals(4, first.split(":").length);
        assertTrue(PasswordHasher.verify(password, first));
        assertTrue(PasswordHasher.verify(password, second));
    }

    @Test
    void wrongPasswordAndMalformedHashAreRejected() {
        String encoded = PasswordHasher.hash("Camera2026".toCharArray());
        assertFalse(PasswordHasher.verify("Camera2027".toCharArray(), encoded));
        assertFalse(PasswordHasher.verify(null, encoded));
        assertFalse(PasswordHasher.verify("Camera2026".toCharArray(), null));
        assertFalse(PasswordHasher.verify("Camera2026".toCharArray(), ""));
        assertFalse(PasswordHasher.verify("Camera2026".toCharArray(), "plain-text"));
        assertFalse(PasswordHasher.verify("Camera2026".toCharArray(), "pbkdf2-sha256:600000:only:three"));
        assertFalse(PasswordHasher.verify("Camera2026".toCharArray(),
                "pbkdf2-sha256:1000:AAAAAAAAAAAAAAAAAAAAAA==:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        assertThrows(IllegalArgumentException.class, () -> PasswordHasher.hash(new char[0]));
        assertThrows(IllegalArgumentException.class, () -> PasswordHasher.hash(null));
    }
}
