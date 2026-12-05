package pt.finances.management.service;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

/**
 * Detects the type of an uploaded file from its first bytes (#15). The type the client declares and the filename are
 * untrusted and never decide anything: only PDF, JPEG, PNG and WebP are recognised, and the detected type is the one
 * every upload path stores and serves (INV-FILE-2, INV-CAP-1).
 */
public final class UploadedFileTypes {

    public static final String PDF = "application/pdf";
    public static final String JPEG = "image/jpeg";
    public static final String PNG = "image/png";
    public static final String WEBP = "image/webp";

    /** The longest signature checked (WebP: "RIFF" + size + "WEBP"). */
    private static final int HEADER_BYTES = 12;

    private static final byte[] PDF_SIGNATURE = {'%', 'P', 'D', 'F', '-'};
    private static final byte[] JPEG_SIGNATURE = {(byte) 0xff, (byte) 0xd8, (byte) 0xff};
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a};
    private static final byte[] RIFF_SIGNATURE = {'R', 'I', 'F', 'F'};
    private static final byte[] WEBP_SIGNATURE = {'W', 'E', 'B', 'P'};

    private UploadedFileTypes() {
    }

    /**
     * @return the MIME type of a supported file, or empty when the data is not a PDF, JPEG, PNG or WebP
     */
    public static Optional<String> detect(byte[] data) {
        if (data == null) {
            return Optional.empty();
        }
        if (startsWith(data, 0, PDF_SIGNATURE)) {
            return Optional.of(PDF);
        }
        if (startsWith(data, 0, JPEG_SIGNATURE)) {
            return Optional.of(JPEG);
        }
        if (startsWith(data, 0, PNG_SIGNATURE)) {
            return Optional.of(PNG);
        }
        if (startsWith(data, 0, RIFF_SIGNATURE) && startsWith(data, 8, WEBP_SIGNATURE)) {
            return Optional.of(WEBP);
        }
        return Optional.empty();
    }

    /**
     * Reads only the first bytes of the upload. An upload that can't be read has no type.
     */
    public static Optional<String> detect(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return Optional.empty();
        }
        try (InputStream input = file.getInputStream()) {
            return detect(input.readNBytes(HEADER_BYTES));
        } catch (IOException exception) {
            return Optional.empty();
        }
    }

    private static boolean startsWith(byte[] data, int offset, byte[] signature) {
        if (data.length < offset + signature.length) {
            return false;
        }
        for (int index = 0; index < signature.length; index++) {
            if (data[offset + index] != signature[index]) {
                return false;
            }
        }
        return true;
    }
}
