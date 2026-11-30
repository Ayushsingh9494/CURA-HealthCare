package com.cura.prescription.ocr;

/**
 * OCR could not produce a result (provider unavailable, misconfigured, or unreadable image).
 * The message is stored on the prescription and shown to the doctor, so it must never contain PHI or secrets.
 */
public class OcrException extends RuntimeException {

    public OcrException(String message) {
        super(message);
    }

    public OcrException(String message, Throwable cause) {
        super(message, cause);
    }
}
