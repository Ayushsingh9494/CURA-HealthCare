package com.cura.triage;

import com.cura.triage.engine.TriageEngine;
import com.cura.triage.engine.TriageModel;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Runs the real exported model (no mocks): parity with Python, red flags, and interview behaviour. */
class TriageEngineTest {

    private static TriageModel model;
    private static TriageEngine engine;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @BeforeAll
    static void load() throws Exception {
        model = new TriageModel(MAPPER);
        engine = new TriageEngine(model);
    }

    @AfterAll
    static void close() throws Exception {
        model.close();
    }

    @Test
    void javaPredictionsMatchPythonOnnxRuntime() throws Exception {
        JsonNode fixture;
        try (InputStream in = new ClassPathResource("ml/triage-parity.json").getInputStream()) {
            fixture = MAPPER.readTree(in);
        }
        assertEquals(model.version(), fixture.path("modelVersion").asText(), "fixture belongs to this model");
        for (JsonNode c : fixture.path("cases")) {
            LinkedHashMap<String, Boolean> answers = new LinkedHashMap<>();
            c.path("answers").fields().forEachRemaining(e -> answers.put(e.getKey(), e.getValue().asBoolean()));
            float[] x = model.baseFeatures(c.path("age").asInt(), c.path("sex").asText());
            x[model.questionFeature(c.path("complaint").asText())] = 1f;
            answers.forEach((q, a) -> x[model.questionFeature(q)] = a ? 1f : -1f);
            float[] p = model.predict(new float[][]{x})[0];
            for (int k = 0; k < p.length; k++) {
                assertEquals(c.path("probabilities").path(k).asDouble(), p[k], 1e-5, "class " + k);
            }
        }
    }

    @Test
    void modelLoadsWithExpectedShape() {
        assertEquals(217, model.featureCount());
        assertEquals(49, model.classCount());
        assertEquals(List.of("EMERGENCY", "URGENT", "SEE_DOCTOR", "SELF_CARE"), model.urgencyLevels());
        assertFalse(model.complaints().isEmpty());
        assertEquals(7, model.redFlagRules().size());
    }

    @Test
    void screeningQuestionsComeFirstInFixedOrder() {
        LinkedHashMap<String, Boolean> answers = new LinkedHashMap<>();
        List<String> screening = model.screeningQuestions();
        for (int i = 0; i < screening.size(); i++) {
            TriageEngine.Step step = engine.next(40, "F", "E_201", answers);
            TriageEngine.Question q = assertInstanceOf(TriageEngine.Question.class, step);
            assertTrue(q.screening());
            assertEquals(screening.get(i), q.code());
            assertEquals(i + 1, q.number());
            answers.put(q.code(), false);
        }
        TriageEngine.Question next = assertInstanceOf(TriageEngine.Question.class, engine.next(40, "F", "E_201", answers));
        assertFalse(next.screening(), "after screening the model chooses the questions");
    }

    @Test
    void redFlagForcesEmergencyWithoutTheModel() {
        LinkedHashMap<String, Boolean> answers = new LinkedHashMap<>();
        for (String q : model.screeningQuestions()) {
            answers.put(q, q.equals("E_159")); // lost consciousness
        }
        TriageEngine.Result r = assertInstanceOf(TriageEngine.Result.class, engine.next(30, "M", "E_201", answers));
        assertEquals("EMERGENCY", r.urgency());
        assertEquals("R1", r.redFlagRule().id());
    }

    @Test
    void ruleNeedingTwoAnswersOnlyFiresWithBoth() {
        LinkedHashMap<String, Boolean> answers = new LinkedHashMap<>();
        for (String q : model.screeningQuestions()) {
            answers.put(q, q.equals("E_151")); // swelling, but no allergen contact
        }
        assertInstanceOf(TriageEngine.Question.class, engine.next(30, "F", "E_201", answers));
        answers.put("E_42", true);
        TriageEngine.Result r = assertInstanceOf(TriageEngine.Result.class, engine.next(30, "F", "E_201", answers));
        assertEquals("R3", r.redFlagRule().id());
    }

    @Test
    void interviewAlwaysEndsWithinTheLimitAndNeverSaysSelfCare() {
        for (String complaint : List.of("E_53", "E_66", "E_201", "E_181", "E_91")) {
            LinkedHashMap<String, Boolean> answers = new LinkedHashMap<>();
            TriageEngine.Step step = engine.next(25, "M", complaint, answers);
            int guard = 0;
            while (step instanceof TriageEngine.Question q) {
                answers.put(q.code(), false);
                step = engine.next(25, "M", complaint, answers);
                assertTrue(++guard <= 40, "interview did not end");
            }
            TriageEngine.Result r = (TriageEngine.Result) step;
            assertTrue(answers.size() <= 25, complaint + " asked " + answers.size());
            assertNotEquals("SELF_CARE", r.urgency());
            assertNull(r.redFlagRule());
            assertTrue(List.of("Cardiology", "Neurology", "General Medicine").contains(r.specialty()));
        }
    }

    @Test
    void unknownComplaint_isRejected() {
        assertThrows(IllegalArgumentException.class, () -> engine.next(30, "F", "E_9999", new LinkedHashMap<>(Map.of())));
    }
}
