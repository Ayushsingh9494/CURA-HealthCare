package com.cura.triage.engine;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The team-trained triage model (see {@code ml/README.md}), loaded from the classpath at startup:
 * {@code ml/triage/triage-model.onnx} (logistic regression, run with ONNX Runtime), {@code triage-model.json}
 * (feature order, questions, conditions with urgency and specialty, complaint follow-ups, question likelihoods)
 * and {@code red-flags.json} (deterministic emergency rules).
 *
 * <p>Immutable after construction and thread-safe: ONNX Runtime sessions support concurrent {@code run} calls.
 */
@Component
public class TriageModel implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(TriageModel.class);
    static final String BASE = "ml/triage/";

    private final OrtEnvironment env;
    private final OrtSession session;
    private final String inputName;
    private final String outputName;

    private final String version;
    private final List<String> featureNames;
    private final Map<String, Integer> featureIndex = new HashMap<>();
    private final List<Integer> ageBuckets = new ArrayList<>();
    private final List<String> classes = new ArrayList<>();
    private final int[] classUrgencyRank;
    private final String[] classSpecialty;
    private final List<String> urgencyLevels = new ArrayList<>();
    private final double cautionThreshold;
    private final Map<String, String> questionText = new LinkedHashMap<>();
    private final Map<String, Integer> questionColumn = new HashMap<>();
    private final double[][] likelihood;               // [class][question column]
    private final Map<String, Complaint> complaints = new LinkedHashMap<>();
    private final List<String> screeningQuestions = new ArrayList<>();
    private final List<RedFlagRule> redFlagRules = new ArrayList<>();

    public TriageModel(ObjectMapper mapper) throws IOException, OrtException {
        JsonNode meta = read(mapper, BASE + "triage-model.json");
        JsonNode flags = read(mapper, BASE + "red-flags.json");

        version = meta.path("modelVersion").asText();
        inputName = meta.path("input").path("name").asText();
        outputName = meta.path("output").path("name").asText();
        List<String> names = new ArrayList<>();
        meta.path("input").path("features").forEach(n -> names.add(n.asText()));
        featureNames = Collections.unmodifiableList(names);
        for (int i = 0; i < featureNames.size(); i++) {
            featureIndex.put(featureNames.get(i), i);
        }
        meta.path("input").path("ageBuckets").forEach(n -> ageBuckets.add(n.asInt()));
        meta.path("urgencyLevels").forEach(n -> urgencyLevels.add(n.asText()));
        meta.path("output").path("classes").forEach(n -> classes.add(n.asText()));
        classUrgencyRank = new int[classes.size()];
        classSpecialty = new String[classes.size()];
        for (int k = 0; k < classes.size(); k++) {
            JsonNode c = meta.path("conditions").path(classes.get(k));
            classUrgencyRank[k] = urgencyLevels.indexOf(c.path("urgency").asText());
            classSpecialty[k] = c.path("specialty").asText("General Medicine");
        }
        cautionThreshold = meta.path("cautionThreshold").asDouble(0.10);

        int col = 0;
        for (String f : featureNames) {
            if (f.startsWith("ev_")) {
                String code = f.substring(3);
                questionColumn.put(code, col++);
                questionText.put(code, meta.path("questions").path(code).path("text").asText(code));
            }
        }
        JsonNode like = meta.path("questionLikelihood");
        likelihood = new double[classes.size()][questionColumn.size()];
        for (int k = 0; k < classes.size(); k++) {
            for (int j = 0; j < questionColumn.size(); j++) {
                likelihood[k][j] = like.path(k).path(j).asDouble();
            }
        }
        for (JsonNode c : meta.path("complaints")) {
            List<String> follow = new ArrayList<>();
            c.path("followUps").forEach(n -> follow.add(n.asText()));
            complaints.put(c.path("code").asText(), new Complaint(c.path("code").asText(),
                    c.path("question").asText(), c.path("share").asDouble(), List.copyOf(follow)));
        }
        flags.path("screeningQuestions").forEach(n -> screeningQuestions.add(n.asText()));
        for (JsonNode r : flags.path("rules")) {
            List<String> all = new ArrayList<>();
            r.path("allOf").forEach(n -> all.add(n.asText()));
            redFlagRules.add(new RedFlagRule(r.path("id").asText(), r.path("name").asText(),
                    Set.copyOf(all), r.path("message").asText()));
        }

        byte[] onnx;
        try (InputStream in = new ClassPathResource(BASE + "triage-model.onnx").getInputStream()) {
            onnx = in.readAllBytes();
        }
        env = OrtEnvironment.getEnvironment();
        session = env.createSession(onnx, new OrtSession.SessionOptions());
        log.info("Triage model {} loaded: {} features, {} conditions, {} complaints, {} red-flag rules",
                version, featureNames.size(), classes.size(), complaints.size(), redFlagRules.size());
    }

    private static JsonNode read(ObjectMapper mapper, String path) throws IOException {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return mapper.readTree(in);
        }
    }

    /**
     * Runs the model on a batch of feature rows.
     *
     * @param rows [n][featureCount] feature vectors
     * @return [n][classCount] condition probabilities
     */
    public float[][] predict(float[][] rows) {
        try (OnnxTensor input = OnnxTensor.createTensor(env, rows);
             OrtSession.Result result = session.run(Map.of(inputName, input), Set.of(outputName))) {
            return (float[][]) result.get(outputName).orElseThrow().getValue();
        } catch (OrtException e) {
            throw new IllegalStateException("Triage model inference failed", e);
        }
    }

    /** Feature vector with sex and age set; every question 0 (not asked). */
    public float[] baseFeatures(int age, String sex) {
        float[] x = new float[featureNames.size()];
        x[featureIndex.get("sex_" + sex)] = 1f;
        int bucket = ageBuckets.get(0);
        for (int b : ageBuckets) {
            if (age >= b) {
                bucket = b;
            }
        }
        x[featureIndex.get("age_" + bucket)] = 1f;
        return x;
    }

    /** Index of a question's feature, or -1 if the model does not know the question. */
    public int questionFeature(String code) {
        Integer i = featureIndex.get("ev_" + code);
        return i == null ? -1 : i;
    }

    public String version() { return version; }
    public int featureCount() { return featureNames.size(); }
    public int classCount() { return classes.size(); }
    public int urgencyRank(int classIndex) { return classUrgencyRank[classIndex]; }
    public String specialty(int classIndex) { return classSpecialty[classIndex]; }
    public List<String> urgencyLevels() { return Collections.unmodifiableList(urgencyLevels); }
    public double cautionThreshold() { return cautionThreshold; }
    public String questionText(String code) { return questionText.get(code); }
    public boolean knowsQuestion(String code) { return questionColumn.containsKey(code); }

    /** P(answer yes | condition) for one question, per condition. */
    public double likelihood(int classIndex, String code) {
        return likelihood[classIndex][questionColumn.get(code)];
    }

    public Map<String, Complaint> complaints() { return Collections.unmodifiableMap(complaints); }
    public List<String> screeningQuestions() { return Collections.unmodifiableList(screeningQuestions); }
    public List<RedFlagRule> redFlagRules() { return Collections.unmodifiableList(redFlagRules); }

    @PreDestroy
    @Override
    public void close() throws OrtException {
        session.close();
    }

    /** A main complaint the patient can start with, and the follow-up questions relevant to it. */
    public record Complaint(String code, String question, double share, List<String> followUps) {
    }

    /** A deterministic emergency rule: fires when every question in {@code allOf} is answered yes. */
    public record RedFlagRule(String id, String name, Set<String> allOf, String message) {
    }
}
