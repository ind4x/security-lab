package com.mundiapolis.taches.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Gestion securisee des mots de passe avec BCrypt (facteur de cout 12, sel unique automatique).
 * Les anciens hash MD5 sont explicitement rejetes afin d'imposer la migration des comptes historiques.
 */
public final class PasswordUtil {

    private static final Logger log = LoggerFactory.getLogger(PasswordUtil.class);
    private static final int BCRYPT_STRENGTH = 12;
    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder(BCRYPT_STRENGTH);

    private PasswordUtil() {
    }

    public static String hash(String password) {
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Le mot de passe ne peut pas etre vide");
        }
        return ENCODER.encode(password);
    }

    public static boolean isBcryptHash(String storedHash) {
        return storedHash != null
                && (storedHash.startsWith("$2a$") || storedHash.startsWith("$2b$") || storedHash.startsWith("$2y$"));
    }

    public static boolean check(String rawPassword, String storedHash) {
        if (rawPassword == null || storedHash == null) {
            return false;
        }
        if (!isBcryptHash(storedHash)) {
            log.warn("Rejet d'une tentative d'authentification sur un hash non migre (format non BCrypt)");
            return false;
        }
        return ENCODER.matches(rawPassword, storedHash);
    }
}
