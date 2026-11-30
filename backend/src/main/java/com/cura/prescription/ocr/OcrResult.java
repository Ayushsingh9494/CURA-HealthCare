package com.cura.prescription.ocr;

import java.util.List;

/**
 * What an {@link OcrProvider} read from a prescription image.
 *
 * @param rawText full text as read from the image
 * @param items   proposed medicine lines
 */
public record OcrResult(String rawText, List<ExtractedItem> items) {

    public OcrResult {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * One proposed medicine line.
     *
     * @param confidence provider's confidence in this line, 0.0 – 1.0 (self-reported for LLM providers, not calibrated)
     */
    public record ExtractedItem(
            String medicineName,
            String dosage,
            String frequency,
            String duration,
            String instructions,
            double confidence
    ) {
        /** Human-readable snapshot of exactly what was extracted, stored immutably with the item. */
        public String snapshot() {
            return String.join(" | ",
                    "medicine=" + nz(medicineName), "dosage=" + nz(dosage), "frequency=" + nz(frequency),
                    "duration=" + nz(duration), "instructions=" + nz(instructions),
                    "confidence=" + String.format(java.util.Locale.ROOT, "%.2f", confidence));
        }

        private static String nz(String s) {
            return s == null ? "" : s;
        }
    }
}
