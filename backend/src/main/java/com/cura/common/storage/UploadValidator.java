package com.cura.common.storage;

import com.cura.common.exception.CuraException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/**
 * Shared checks for uploaded clinical documents (record attachments, prescription images).
 *
 * <p>Only PDF, PNG and JPEG are accepted, identified by their leading "magic" bytes rather than the
 * client-supplied content type or extension.
 */
public final class UploadValidator {

    /** Allowed content type -> stored file extension. */
    private static final Map<String, String> EXTENSIONS = Map.of(
            "application/pdf", "pdf",
            "image/png", "png",
            "image/jpeg", "jpg");

    private UploadValidator() {
    }

    /**
     * Returns the verified content type, or throws a 422 explaining why the file was rejected.
     *
     * @param maxBytes size limit in bytes
     */
    public static String validate(MultipartFile file, long maxBytes) {
        if (file == null || file.isEmpty()) {
            throw new CuraException("File is empty");
        }
        if (file.getSize() > maxBytes) {
            throw new CuraException("File is larger than " + (maxBytes / (1024 * 1024)) + " MB");
        }
        byte[] head;
        try (InputStream in = file.getInputStream()) {
            head = in.readNBytes(8);
        } catch (IOException e) {
            throw new CuraException("Could not read uploaded file", e);
        }
        String detected = detectType(head);
        if (detected == null) {
            throw new CuraException("Only PDF, PNG and JPEG files are allowed");
        }
        String declared = file.getContentType();
        if (declared != null && !declared.equalsIgnoreCase(detected)
                && !(detected.equals("image/jpeg") && declared.equalsIgnoreCase("image/jpg"))) {
            throw new CuraException("File content does not match its declared type");
        }
        return detected;
    }

    /** File extension to store a verified content type under. */
    public static String extensionFor(String contentType) {
        return EXTENSIONS.get(contentType);
    }

    /** Identifies PDF / PNG / JPEG from their signatures; null for anything else. */
    public static String detectType(byte[] head) {
        if (startsWith(head, 0x25, 0x50, 0x44, 0x46, 0x2D)) {                    // %PDF-
            return "application/pdf";
        }
        if (startsWith(head, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) { // \x89PNG\r\n\x1a\n
            return "image/png";
        }
        if (startsWith(head, 0xFF, 0xD8, 0xFF)) {                                 // JPEG SOI
            return "image/jpeg";
        }
        return null;
    }

    /** Keeps only the last path segment, strips control characters and caps the length at 255. */
    public static String sanitizeFilename(String name) {
        if (name == null || name.isBlank()) {
            return "file";
        }
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        StringBuilder sb = new StringBuilder();
        base.codePoints().filter(cp -> !Character.isISOControl(cp)).forEach(sb::appendCodePoint);
        String cleaned = sb.toString().trim();
        if (cleaned.isEmpty() || cleaned.equals(".") || cleaned.equals("..")) {
            return "file";
        }
        return cleaned.length() > 255 ? cleaned.substring(cleaned.length() - 255) : cleaned;
    }

    private static boolean startsWith(byte[] data, int... sig) {
        if (data.length < sig.length) {
            return false;
        }
        for (int i = 0; i < sig.length; i++) {
            if ((data[i] & 0xFF) != sig[i]) {
                return false;
            }
        }
        return true;
    }
}
