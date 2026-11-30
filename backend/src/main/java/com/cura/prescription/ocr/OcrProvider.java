package com.cura.prescription.ocr;

/**
 * Reads a prescription image and proposes structured medicine lines.
 *
 * <p>Implementations are swappable via {@code cura.ai.provider} ({@code mock} or {@code gemini}); callers never depend
 * on a specific vendor. Results are proposals only: a doctor must verify them before they become part of a
 * verified prescription.
 */
public interface OcrProvider {

    /**
     * Extracts medicine lines from an image.
     *
     * @param image       raw image bytes (PNG, JPEG or PDF)
     * @param contentType MIME type of {@code image}
     * @return extracted text and items with per-item confidence in [0, 1]
     * @throws OcrException if the provider is unavailable or the image cannot be read
     */
    OcrResult extract(byte[] image, String contentType);

    /** Short identifier stored with the result, e.g. {@code mock} or {@code gemini:gemini-2.5-flash}. */
    String name();
}
