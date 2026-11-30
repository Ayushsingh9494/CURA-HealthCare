package com.cura.prescription.service;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Maps brand names to generic (INN) names using a small, synthetic, hard-coded dictionary of common
 * Indian brands. Educational only — not a drug database and not for clinical use.
 *
 * <p>Matching is case-insensitive and ignores strength suffixes ("Dolo 650" → "dolo") and a common OCR confusion
 * (letter O for zero in "5OO").
 */
@Component
public class GenericNameLookup {

    private static final Map<String, String> BRAND_TO_GENERIC = Map.ofEntries(
            Map.entry("dolo", "Paracetamol"),
            Map.entry("crocin", "Paracetamol"),
            Map.entry("calpol", "Paracetamol"),
            Map.entry("pan", "Pantoprazole"),
            Map.entry("pantocid", "Pantoprazole"),
            Map.entry("omez", "Omeprazole"),
            Map.entry("azithral", "Azithromycin"),
            Map.entry("azee", "Azithromycin"),
            Map.entry("augmentin", "Amoxicillin + Clavulanic acid"),
            Map.entry("mox", "Amoxicillin"),
            Map.entry("glycomet", "Metformin"),
            Map.entry("telma", "Telmisartan"),
            Map.entry("amlong", "Amlodipine"),
            Map.entry("ecosprin", "Aspirin"),
            Map.entry("atorva", "Atorvastatin"),
            Map.entry("montair", "Montelukast"),
            Map.entry("allegra", "Fexofenadine"),
            Map.entry("cetzine", "Cetirizine"),
            Map.entry("thyronorm", "Levothyroxine"),
            Map.entry("shelcal", "Calcium + Vitamin D3"));

    /** Generic names that are already generic map to themselves (e.g. "Paracetamol 500"). */
    private static final Map<String, String> GENERICS = Map.ofEntries(
            Map.entry("paracetamol", "Paracetamol"),
            Map.entry("pantoprazole", "Pantoprazole"),
            Map.entry("omeprazole", "Omeprazole"),
            Map.entry("azithromycin", "Azithromycin"),
            Map.entry("amoxicillin", "Amoxicillin"),
            Map.entry("metformin", "Metformin"),
            Map.entry("telmisartan", "Telmisartan"),
            Map.entry("amlodipine", "Amlodipine"),
            Map.entry("aspirin", "Aspirin"),
            Map.entry("atorvastatin", "Atorvastatin"),
            Map.entry("montelukast", "Montelukast"),
            Map.entry("fexofenadine", "Fexofenadine"),
            Map.entry("cetirizine", "Cetirizine"),
            Map.entry("levothyroxine", "Levothyroxine"));

    private static final Pattern STRENGTH = Pattern.compile("[\\s-]+[0-9oO]*[0-9][0-9oO]*\\s*(mg|mcg|g|ml)?$");

    /**
     * Returns the generic name for a brand or generic medicine name, if known.
     *
     * @param medicineName name as written / extracted, e.g. "Dolo 650"
     */
    public Optional<String> genericFor(String medicineName) {
        if (medicineName == null || medicineName.isBlank()) {
            return Optional.empty();
        }
        String key = normalise(medicineName);
        String hit = BRAND_TO_GENERIC.get(key);
        if (hit == null) {
            hit = GENERICS.get(key);
        }
        return Optional.ofNullable(hit);
    }

    static String normalise(String name) {
        String s = name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        s = s.replaceAll("\\b(tab|tablet|cap|capsule|syp|syrup|inj)\\.?\\s+", "");
        String previous;
        do {
            previous = s;
            s = STRENGTH.matcher(s).replaceAll("").trim();
        } while (!s.equals(previous));
        return s;
    }
}
