package com.cura.triage.engine;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The triage interview, stateless: given what is known so far, decide the next question or the result.
 * This is a Java port of {@code ml/scripts/simulate_interview.py}, whose measured results are in
 * {@code ml/reports/triage-evaluation.md}.
 *
 * <ol>
 *   <li><b>Red-flag screening</b> (deterministic, no AI): the fixed screening questions are asked first; if any
 *       red-flag rule fires, the result is EMERGENCY and the model is never consulted.</li>
 *   <li><b>Adaptive questions</b>: among the complaint's follow-up questions, ask the one with the lowest expected
 *       entropy of the urgency distribution after the answer (condition entropy breaks ties).</li>
 *   <li><b>Stop</b> after at least {@link #MIN_QUESTIONS} answers once the probability of anything more urgent than
 *       the current decision is below {@link #STOP_RISK}, or at {@link #MAX_QUESTIONS}, or when no questions remain.</li>
 *   <li><b>Result</b>: the most urgent level among conditions with probability &ge; the caution threshold, but never
 *       below SEE_DOCTOR: the chatbot never tells a patient that self-care is enough.</li>
 * </ol>
 * The predicted condition itself is never returned.
 */
@Component
public class TriageEngine {

    static final int MIN_QUESTIONS = 12;
    static final int MAX_QUESTIONS = 25;
    static final double STOP_RISK = 0.01;
    /** Index of SEE_DOCTOR in the urgency levels: the least urgent result the chatbot gives. */
    static final int FLOOR_RANK = 2;

    private final TriageModel model;

    public TriageEngine(TriageModel model) {
        this.model = model;
    }

    /** What happens next in an interview: another question, or the result. */
    public sealed interface Step permits Question, Result {
    }

    /** The next yes/no question to ask. {@code number} counts from 1. */
    public record Question(String code, String text, int number, boolean screening) implements Step {
    }

    /** The outcome. {@code redFlagRule} is set when a deterministic rule forced EMERGENCY. */
    public record Result(String urgency, String specialty, TriageModel.RedFlagRule redFlagRule) implements Step {
    }

    /**
     * Decides the next step.
     *
     * @param answers questions answered so far, in order (code -> yes/no); the complaint itself is implicit (yes)
     */
    public Step next(int age, String sex, String complaintCode, LinkedHashMap<String, Boolean> answers) {
        TriageModel.Complaint complaint = model.complaints().get(complaintCode);
        if (complaint == null) {
            throw new IllegalArgumentException("Unknown complaint " + complaintCode);
        }
        // 1. Deterministic red-flag screening
        for (String q : model.screeningQuestions()) {
            if (!q.equals(complaintCode) && !answers.containsKey(q)) {
                return new Question(q, model.questionText(q), answers.size() + 1, true);
            }
        }
        Set<String> yes = new HashSet<>();
        yes.add(complaintCode);
        answers.forEach((q, a) -> {
            if (Boolean.TRUE.equals(a)) {
                yes.add(q);
            }
        });
        for (TriageModel.RedFlagRule rule : model.redFlagRules()) {
            if (yes.containsAll(rule.allOf())) {
                return new Result(model.urgencyLevels().get(0), "Emergency", rule);
            }
        }

        // 2. Model
        float[] x = features(age, sex, complaintCode, answers);
        double[] p = toDouble(model.predict(new float[][]{x})[0]);
        List<String> candidates = new ArrayList<>();
        for (String q : complaint.followUps()) {
            if (!answers.containsKey(q) && !model.screeningQuestions().contains(q) && model.knowsQuestion(q)) {
                candidates.add(q);
            }
        }
        int asked = answers.size();
        boolean stop = candidates.isEmpty() || asked >= MAX_QUESTIONS
                || (asked >= MIN_QUESTIONS && settled(p));
        if (stop) {
            return result(p);
        }
        String best = bestQuestion(x, p, candidates);
        return new Question(best, model.questionText(best), asked + 1, false);
    }

    /** Feature vector: sex, age, complaint = +1, each answer +1 (yes) / -1 (no), everything else 0 (not asked). */
    float[] features(int age, String sex, String complaintCode, Map<String, Boolean> answers) {
        float[] x = model.baseFeatures(age, sex);
        x[model.questionFeature(complaintCode)] = 1f;
        answers.forEach((q, a) -> {
            int i = model.questionFeature(q);
            if (i >= 0) {
                x[i] = Boolean.TRUE.equals(a) ? 1f : -1f;
            }
        });
        return x;
    }

    Result result(double[] p) {
        int rank = Math.min(cautiousRank(p), FLOOR_RANK);
        return new Result(model.urgencyLevels().get(rank), model.specialty(argmax(p)), null);
    }

    /** Most urgent level among conditions with probability >= threshold (always including the most likely one). */
    int cautiousRank(double[] p) {
        int top = argmax(p);
        int rank = model.urgencyRank(top);
        for (int k = 0; k < p.length; k++) {
            if (p[k] >= model.cautionThreshold()) {
                rank = Math.min(rank, model.urgencyRank(k));
            }
        }
        return rank;
    }

    /** Safe to stop: the decision is the most urgent level, or anything more urgent is very unlikely. */
    boolean settled(double[] p) {
        int u = cautiousRank(p);
        if (u == 0) {
            return true;
        }
        double moreUrgent = 0;
        for (int k = 0; k < p.length; k++) {
            if (model.urgencyRank(k) < u) {
                moreUrgent += p[k];
            }
        }
        return moreUrgent < STOP_RISK;
    }

    /** Candidate with the lowest expected entropy after its answer (one batched model call for all candidates). */
    String bestQuestion(float[] x, double[] p, List<String> candidates) {
        int n = candidates.size();
        float[][] rows = new float[2 * n][];
        for (int r = 0; r < n; r++) {
            int col = model.questionFeature(candidates.get(r));
            rows[r] = x.clone();
            rows[r][col] = 1f;
            rows[n + r] = x.clone();
            rows[n + r][col] = -1f;
        }
        float[][] post = model.predict(rows);
        String best = candidates.get(0);
        double bestScore = Double.MAX_VALUE;
        for (int r = 0; r < n; r++) {
            String q = candidates.get(r);
            double pYes = 0;
            for (int k = 0; k < p.length; k++) {
                pYes += p[k] * model.likelihood(k, q);
            }
            pYes = Math.max(0, Math.min(1, pYes));
            double[] yesPost = toDouble(post[r]);
            double[] noPost = toDouble(post[n + r]);
            double score = pYes * entropy(urgencyMass(yesPost)) + (1 - pYes) * entropy(urgencyMass(noPost))
                    + 0.1 * (pYes * entropy(yesPost) + (1 - pYes) * entropy(noPost));
            if (score < bestScore) {
                bestScore = score;
                best = q;
            }
        }
        return best;
    }

    double[] urgencyMass(double[] p) {
        double[] m = new double[model.urgencyLevels().size()];
        for (int k = 0; k < p.length; k++) {
            m[model.urgencyRank(k)] += p[k];
        }
        return m;
    }

    static double entropy(double[] p) {
        double h = 0;
        for (double v : p) {
            double c = Math.max(v, 1e-12);
            h -= c * Math.log(c);
        }
        return h;
    }

    static int argmax(double[] p) {
        int best = 0;
        for (int k = 1; k < p.length; k++) {
            if (p[k] > p[best]) {
                best = k;
            }
        }
        return best;
    }

    static double[] toDouble(float[] f) {
        double[] d = new double[f.length];
        for (int i = 0; i < f.length; i++) {
            d[i] = f[i];
        }
        return d;
    }
}
