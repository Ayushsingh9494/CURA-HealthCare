package com.cura.prescription.service;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class GenericNameLookupTest {

    private final GenericNameLookup lookup = new GenericNameLookup();

    @Test
    void mapsBrandsIgnoringCaseStrengthAndFormPrefix() {
        assertEquals(Optional.of("Paracetamol"), lookup.genericFor("Dolo 650"));
        assertEquals(Optional.of("Paracetamol"), lookup.genericFor("tab. CROCIN 500 mg"));
        assertEquals(Optional.of("Pantoprazole"), lookup.genericFor("Pan-40"));
        assertEquals(Optional.of("Levothyroxine"), lookup.genericFor("Thyronorm 50 mcg"));
    }

    @Test
    void handlesOcrLetterOForZero() {
        assertEquals(Optional.of("Azithromycin"), lookup.genericFor("Azithral 5OO"));
    }

    @Test
    void genericNamesMapToThemselves() {
        assertEquals(Optional.of("Metformin"), lookup.genericFor("Metformin 500"));
    }

    @Test
    void doesNotStripLettersFromTheNameItself() {
        assertEquals("dolo650", GenericNameLookup.normalise("Dolo650"));
        assertEquals(Optional.empty(), lookup.genericFor("Dolo650"));
    }

    @Test
    void unknownOrBlankNames_returnEmpty() {
        assertEquals(Optional.empty(), lookup.genericFor("Imaginarycillin"));
        assertEquals(Optional.empty(), lookup.genericFor("  "));
        assertEquals(Optional.empty(), lookup.genericFor(null));
    }
}
