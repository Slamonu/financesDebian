package pt.finances.management.service;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * What identifies a purchase invoice that was already saved (#17): the SHA-256 of its file (INV-PUR-8) and its
 * ATCUD (INV-PUR-9), the unique code Portuguese invoices carry: {@code <validation code>-<sequential number>}.
 */
public final class PurchaseInvoiceFingerprints {

    static final int MAX_ATCUD_LENGTH = 100;
    private static final Pattern ATCUD = Pattern.compile("[A-Z0-9]{8,}-[0-9]+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final String INVALID_ATCUD = "ATCUD must look like ABCD1234-123";

    private PurchaseInvoiceFingerprints() {
    }

    /** The lower-case hex SHA-256 of the content (64 characters). */
    public static String sha256Hex(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    /** The SHA-256 of an upload's content, or null when there is no upload or it can't be read. */
    public static String sha256Hex(MultipartFile file) {
        if (file == null) {
            return null;
        }
        try {
            return sha256Hex(file.getBytes());
        } catch (IOException exception) {
            return null;
        }
    }

    /**
     * An ATCUD the user gave: trimmed, upper case, without spaces; null when empty or {@code 0} (printed on invoices
     * that have none).
     *
     * @throws IllegalArgumentException when it doesn't look like an ATCUD
     */
    public static String normalizeAtcud(String value) {
        String atcud = compact(value);
        if (atcud == null) {
            return null;
        }
        if (atcud.length() > MAX_ATCUD_LENGTH || !ATCUD.matcher(atcud).matches()) {
            throw new IllegalArgumentException(INVALID_ATCUD);
        }
        return atcud;
    }

    /** An ATCUD read from an invoice: normalised like {@link #normalizeAtcud}, or null when it doesn't look like one. */
    public static String atcudOrNull(String value) {
        try {
            return normalizeAtcud(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static String compact(String value) {
        if (value == null) {
            return null;
        }
        String compacted = WHITESPACE.matcher(value).replaceAll("").toUpperCase(Locale.ROOT);
        return compacted.isEmpty() || compacted.equals("0") ? null : compacted;
    }
}
