package cn.edu.camera.auth;

import java.security.MessageDigest;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class PasswordHasher {
    private PasswordHasher() {}
    public static String hash(char[] password) {
        byte[] salt = new byte[16];
        new java.security.SecureRandom().nextBytes(salt);
        var spec = new PBEKeySpec(password, salt, 600000, 256);
        try {
            byte[] hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return "pbkdf2-sha256:600000:" + Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(hash);
        } catch (Exception ex) { throw new IllegalStateException("密码处理失败", ex); }
        finally { spec.clearPassword(); }
    }
    public static boolean verify(char[] password, String encoded) {
        if (encoded == null || encoded.isBlank()) return false;
        PBEKeySpec spec = null;
        try {
            String[] parts = encoded.split(":");
            if (parts.length != 4 || !parts[0].equals("pbkdf2-sha256")) return false;
            int iterations = Integer.parseInt(parts[1]);
            if (iterations < 100000 || iterations > 2000000) return false;
            byte[] salt = Base64.getDecoder().decode(parts[2]);
            byte[] expected = Base64.getDecoder().decode(parts[3]);
            if (expected.length != 32 || salt.length < 16) return false;
            spec = new PBEKeySpec(password, salt, iterations, 256);
            byte[] actual = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return MessageDigest.isEqual(expected, actual);
        } catch (Exception ex) { return false; }
        finally { if (spec != null) spec.clearPassword(); }
    }
}

