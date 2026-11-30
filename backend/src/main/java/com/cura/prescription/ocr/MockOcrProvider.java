package com.cura.prescription.ocr;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Deterministic OCR stand-in used by default ({@code cura.ai.provider=mock}) and in all tests.
 *
 * <p>Always returns the same synthetic prescription, with one deliberately low-confidence line so the
 * doctor-review path can be demonstrated without an API key or internet access.
 */
@Component
@ConditionalOnProperty(name = "cura.ai.provider", havingValue = "mock", matchIfMissing = true)
public class MockOcrProvider implements OcrProvider {

    static final String RAW_TEXT = """
            CURA SYNTHETIC CLINIC — SAMPLE PRESCRIPTION (not a real prescription)
            1. Dolo 650 — 650 mg — 1 tablet three times a day — 3 days — after food
            2. Pan 40 — 40 mg — once daily — 5 days — before breakfast
            3. Azithral 5OO — 500 mg — once daily — 3 days — (handwriting unclear)
            """;

    @Override
    public OcrResult extract(byte[] image, String contentType) {
        if (image == null || image.length == 0) {
            throw new OcrException("Image is empty");
        }
        return new OcrResult(RAW_TEXT, List.of(
                new OcrResult.ExtractedItem("Dolo 650", "650 mg", "Three times a day", "3 days", "After food", 0.96),
                new OcrResult.ExtractedItem("Pan 40", "40 mg", "Once daily", "5 days", "Before breakfast", 0.91),
                new OcrResult.ExtractedItem("Azithral 5OO", "500 mg", "Once daily", "3 days", null, 0.58)));
    }

    @Override
    public String name() {
        return "mock";
    }
}
