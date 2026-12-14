package com.domaincare.persistence;

import java.io.Serializable;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Stores a salted password verifier for a local staff account. */
public final class StaffPassword implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final int ITERATIONS = 600_000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final byte[] salt;
    private final byte[] verifier;
    private final int iterations;

    private StaffPassword(char[] password) {
        salt = new byte[16];
        RANDOM.nextBytes(salt);
        iterations = ITERATIONS;
        verifier = derive(password, salt, iterations);
    }

    public static StaffPassword create(char[] password) {
        return new StaffPassword(password);
    }

    public boolean matches(char[] password) {
        return MessageDigest.isEqual(verifier, derive(password, salt, iterations));
    }

    private static byte[] derive(char[] password, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Could not verify the staff password.", error);
        } finally {
            spec.clearPassword();
        }
    }
}
