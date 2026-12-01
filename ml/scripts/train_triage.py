"""Trains, evaluates and exports the CURA triage model.

Usage:  ml/.venv/Scripts/python -I ml/scripts/train_triage.py <raw_dir> <out_dir> <report_md>

Model: multinomial logistic regression. Features: sex and age bucket (0/1), and one feature per yes/no question with
three states: +1 = answered yes, -1 = answered no, 0 = not asked. The model is trained on simulated *partial*
interviews (each patient answers their main complaint plus a random share of its follow-up questions), so "not asked"
is never mistaken for "no" when the backend stops after a few questions.

It predicts one of 49 conditions; the app never shows the condition to the patient. Instead:
  urgency   = the most urgent level among conditions with probability >= CAUTION_THRESHOLD (cautious rule)
  specialty = the specialty of the most likely condition
Outputs (into out_dir, which the Spring Boot backend loads from its classpath):
  triage-model.onnx   input "features" float[N, F] -> output "probabilities" float[N, 49]
  triage-model.json   feature order, questions, classes, urgency, specialty, complaint -> follow-up questions,
                      question likelihoods (for choosing the next question), threshold, metrics, dataset licence
"""
import json
import sys
import time
from collections import Counter
from datetime import date
from pathlib import Path

import numpy as np
import onnxruntime as ort
from skl2onnx import convert_sklearn
from skl2onnx.common.data_types import FloatTensorType
from sklearn.linear_model import LogisticRegression

sys.path.insert(0, str(Path(__file__).parent))
from ddxplus_common import (URGENCY, SEVERITY_TO_URGENCY, base_code,  # noqa: E402
                            load_conditions, load_evidences, load_split)

CAUTION_THRESHOLD = 0.10
DROPOUT = 0.30
MODEL_VERSION = "triage-lr-2.0"
TRAIN_PATIENTS = 300_000
AGE_BINS = [0, 5, 16, 31, 46, 61, 76]

# CURA's directory has Cardiology, Dermatology, Neurology and General Medicine. Conditions map to one of them.
CARDIOLOGY = {"Possible NSTEMI / STEMI", "Unstable angina", "Stable angina", "Atrial fibrillation", "PSVT",
              "Myocarditis", "Pericarditis", "Acute pulmonary edema"}
NEUROLOGY = {"Cluster headache", "Myasthenia gravis", "Guillain-Barré syndrome", "Acute dystonic reactions"}


def specialty_of(name: str) -> str:
    if name in CARDIOLOGY:
        return "Cardiology"
    if name in NEUROLOGY:
        return "Neurology"
    return "General Medicine"


class Features:
    """Fixed feature order shared by training and the Java backend (written to triage-model.json)."""

    def __init__(self, evidences: dict):
        self.questions = sorted(c for c, e in evidences.items() if e["data_type"] == "B")
        self.names = ["sex_F", "sex_M"] + [f"age_{lo}" for lo in AGE_BINS] + [f"ev_{c}" for c in self.questions]
        self.index = {n: i for i, n in enumerate(self.names)}

    def matrix(self, df, asked: list) -> np.ndarray:
        """asked[i] = questions patient i answered: yes -> +1, no -> -1; others stay 0 (not asked)."""
        X = np.zeros((len(df), len(self.names)), dtype=np.float32)
        for i, (age, sex, toks) in enumerate(zip(df["AGE"], df["SEX"], df["EVIDENCES"])):
            X[i, self.index[f"sex_{sex}"]] = 1
            X[i, self.index[f"age_{max(lo for lo in AGE_BINS if age >= lo)}"]] = 1
            yes = {base_code(t) for t in toks}
            for q in asked[i]:
                j = self.index.get(f"ev_{q}")
                if j is not None:
                    X[i, j] = 1.0 if q in yes else -1.0
        return X


def evaluate(proba, classes, true_names, urgency_of):
    ranks = np.array([URGENCY.index(urgency_of[c]) for c in classes])
    pred_rank = []
    for row in proba:
        cand = row >= CAUTION_THRESHOLD
        cand[row.argmax()] = True
        pred_rank.append(ranks[cand].min())
    p = np.array(pred_rank)
    t = np.array([URGENCY.index(urgency_of[n]) for n in true_names])
    top = np.argsort(-proba, axis=1)
    y = np.asarray(true_names)
    confusion = {tu: {pu: int(((t == ti) & (p == pi)).sum()) for pi, pu in enumerate(URGENCY)}
                 for ti, tu in enumerate(URGENCY)}
    return {
        "patients": int(len(y)),
        "condition_top1": float((classes[top[:, 0]] == y).mean()),
        "condition_top3": float(np.mean([y[i] in classes[top[i, :3]] for i in range(len(y))])),
        "urgency_accuracy": float((p == t).mean()),
        "emergency_recall": float((p[t == 0] == 0).mean()),
        "under_triage_rate": float((p > t).mean()),
        "over_triage_rate": float((p < t).mean()),
        "urgency_confusion": confusion,
    }


def evidence_code_map(raw: Path, evidences: dict, conditions: dict) -> dict:
    """The current release_conditions.json (Figshare v15) lists symptoms by the older French evidence names
    ('fievre', 'douleurxx') while release_evidences.json uses codes (E_91). The v14 evidences file is keyed by those
    names; both files carry the same English question, which maps each name to exactly one code."""
    old = json.loads((raw / "release_evidences_v14.json").read_text(encoding="utf-8"))
    by_question = {}
    for code, e in evidences.items():
        by_question.setdefault((e["question_en"].strip(), e["data_type"]), []).append(code)
    code_of = {}
    for name, e in old.items():
        hits = by_question.get((e["question_en"].strip(), e["data_type"]), [])
        assert len(hits) == 1, f"evidence {name!r} does not map to exactly one code: {hits}"
        code_of[name] = hits[0]
    used = {n for c in conditions.values() for n in list(c["symptoms"]) + list(c["antecedents"])}
    assert used <= code_of.keys(), f"unmapped condition evidences: {sorted(used - code_of.keys())}"
    return code_of


def main():
    raw, out_dir, report = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
    out_dir.mkdir(parents=True, exist_ok=True)
    conditions, evidences = load_conditions(raw), load_evidences(raw)
    urgency_of = {c["cond-name-eng"]: SEVERITY_TO_URGENCY[c["severity"]] for c in conditions.values()}
    fs = Features(evidences)
    binary = set(fs.questions)
    code_of = evidence_code_map(raw, evidences, conditions)

    t0 = time.time()
    full_train = load_split(raw, "train")
    train = full_train.sample(n=TRAIN_PATIENTS, random_state=7).reset_index(drop=True)
    test = load_split(raw, "test")
    print(f"loaded train={len(full_train)} (using {len(train)}) test={len(test)} in {time.time() - t0:.0f}s; "
          f"features={len(fs.names)}")

    # ── Main complaints and their follow-up questions ─────────────────────
    complaints, followups = [], {}
    for code, count in Counter(full_train["INITIAL_EVIDENCE"]).most_common():
        if code not in binary:
            continue
        related = [c for c in conditions.values() if code in {code_of[s] for s in c["symptoms"]}]
        if not related:
            continue
        follow = set()
        for c in related:
            follow |= {code_of[s] for s in c["symptoms"]} | {code_of[a] for a in c["antecedents"]}
        follow = sorted((f for f in follow if f in binary and f != code),
                        key=lambda f: (bool(evidences[f]["is_antecedent"]), int(f.split("_")[1])))
        followups[code] = follow
        complaints.append({"code": code, "question": evidences[code]["question_en"],
                           "share": count / len(full_train), "conditions": len(related), "followUps": follow})

    def interview_sets(df, rng, fraction=None):
        """Questions each patient answered: the complaint plus a random share of its follow-ups.
        fraction=None draws the share uniformly in [0, 1] per patient (training); a number fixes it (evaluation)."""
        sets = []
        for init in df["INITIAL_EVIDENCE"]:
            f = followups.get(init, [])
            r = rng.random() if fraction is None else fraction
            sets.append({init} | {q for q in f if rng.random() < r})
        return sets

    # ── Train on simulated partial interviews ─────────────────────────────
    t0 = time.time()
    Xtr = fs.matrix(train, interview_sets(train, np.random.default_rng(7)))
    model = LogisticRegression(max_iter=500, C=1.0)
    model.fit(Xtr, train["PATHOLOGY"])
    fit_s = time.time() - t0
    classes = model.classes_
    del Xtr
    print(f"trained in {fit_s:.0f}s")

    # ── Evaluate: every follow-up answered, and only 70% answered ─────────
    rng = np.random.default_rng(11)
    Xte = fs.matrix(test, interview_sets(test, rng, fraction=1.0))
    full = evaluate(model.predict_proba(Xte), classes, test["PATHOLOGY"], urgency_of)
    X70 = fs.matrix(test, interview_sets(test, rng, fraction=1 - DROPOUT))
    partial = evaluate(model.predict_proba(X70), classes, test["PATHOLOGY"], urgency_of)
    del X70
    print("test:", {k: v for k, v in full.items() if k != "urgency_confusion"})
    print(f"test, {int(DROPOUT * 100)}% unanswered:", {k: v for k, v in partial.items() if k != "urgency_confusion"})

    # ── ONNX export + equivalence check ───────────────────────────────────
    onx = convert_sklearn(model, initial_types=[("features", FloatTensorType([None, len(fs.names)]))],
                          options={id(model): {"zipmap": False}}, target_opset=17)
    onnx_path = out_dir / "triage-model.onnx"
    onnx_path.write_bytes(onx.SerializeToString())
    sess = ort.InferenceSession(str(onnx_path), providers=["CPUExecutionProvider"])
    sample = Xte[:2000]
    max_diff = float(np.abs(sess.run(["probabilities"], {"features": sample})[0] - model.predict_proba(sample)).max())
    print(f"ONNX outputs {[o.name for o in sess.get_outputs()]}; max probability difference vs scikit-learn on "
          f"2000 patients: {max_diff:.2e}")
    assert max_diff < 1e-4, "ONNX export does not match the trained model"

    # ── P(question = yes | condition), from all training patients ─────────
    class_index = {c: k for k, c in enumerate(classes)}
    q_col = {q: k for k, q in enumerate(fs.questions)}
    counts = np.zeros((len(classes), len(fs.questions)))
    totals = np.zeros(len(classes))
    for path, toks in zip(full_train["PATHOLOGY"], full_train["EVIDENCES"]):
        k = class_index[path]
        totals[k] += 1
        for q in {base_code(t) for t in toks}:
            j = q_col.get(q)
            if j is not None:
                counts[k, j] += 1
    likelihood = counts / totals[:, None]

    meta = {
        "modelVersion": MODEL_VERSION,
        "trainedOn": str(date.today()),
        "algorithm": "scikit-learn LogisticRegression (multinomial, lbfgs, C=1.0), exported with skl2onnx",
        "encoding": "sex/age one-hot (1); questions: +1 yes, -1 no, 0 not asked",
        "dataset": {
            "name": "DDXPlus", "licence": "CC BY 4.0",
            "url": "https://figshare.com/articles/dataset/DDXPlus_Dataset/20043374",
            "citation": "Fansi Tchango A. et al., DDXPlus: A New Dataset For Automatic Medical Diagnosis, NeurIPS 2022",
            "note": "Synthetic patients; research use; biased toward acute, high-acuity conditions.",
            "trainPatients": int(len(train)), "trainPoolPatients": int(len(full_train)),
            "testPatients": int(len(test)),
        },
        "input": {"name": "features", "ageBuckets": AGE_BINS, "features": fs.names},
        "output": {"name": "probabilities", "classes": list(classes)},
        "questions": {c: {"text": evidences[c]["question_en"], "antecedent": bool(evidences[c]["is_antecedent"])}
                      for c in fs.questions},
        "conditions": {name: {"urgency": urgency_of[name], "specialty": specialty_of(name)} for name in classes},
        "urgencyLevels": URGENCY,
        "cautionThreshold": CAUTION_THRESHOLD,
        "complaints": complaints,
        "questionLikelihood": [[round(float(v), 4) for v in row] for row in likelihood],
        "metrics": {"test": full, f"test_{int(DROPOUT * 100)}pct_unanswered": partial,
                    "onnxMaxProbabilityDifference": max_diff, "trainSeconds": round(fit_s)},
    }
    (out_dir / "triage-model.json").write_text(json.dumps(meta, indent=1, ensure_ascii=False), encoding="utf-8")

    def table(m):
        rows = "\n".join(f"| {k} | {v:.4f} |" for k, v in m.items() if isinstance(v, float))
        conf = "\n".join(f"| **{t}** | " + " | ".join(str(m['urgency_confusion'][t][p]) for p in URGENCY) + " |"
                         for t in URGENCY)
        return (f"| Metric | Value |\n|---|---|\n{rows}\n\nUrgency confusion (rows = true, columns = predicted)\n\n"
                "| true \\ predicted | " + " | ".join(URGENCY) + " |\n|---|" + "---|" * len(URGENCY) + f"\n{conf}\n")
    report.parent.mkdir(parents=True, exist_ok=True)
    report.write_text(f"""# CURA triage model evaluation ({MODEL_VERSION}, {date.today()})

Trained on {len(train):,} DDXPlus synthetic patients (random sample of {len(full_train):,}), each turned into a
simulated partial interview: the main complaint plus a random share of its follow-up questions, coded
yes = +1, no = -1, not asked = 0. Evaluated on the official test split ({len(test):,} patients, never used while
choosing the design). Urgency uses the cautious rule (escalate to any condition with probability >= {CAUTION_THRESHOLD}).

## Test set, every follow-up question answered

{table(full)}
## Test set, {int(DROPOUT * 100)}% of follow-up questions left unanswered

{table(partial)}
ONNX export check: maximum probability difference between scikit-learn and ONNX Runtime on 2,000 patients =
{max_diff:.2e}.

**Caveat.** DDXPlus is synthetic: answers follow cleanly from the condition, so these numbers are far higher than a
model would reach on real patients. They show the pipeline works and the safety rule behaves as intended; they are not
evidence of clinical accuracy.
""", encoding="utf-8")
    print("wrote", onnx_path, out_dir / "triage-model.json", report)


if __name__ == "__main__":
    main()
