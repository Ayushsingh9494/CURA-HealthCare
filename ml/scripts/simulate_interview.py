"""Simulates CURA's adaptive triage interview on DDXPlus test patients, using the exported ONNX model and metadata
exactly as the Java backend does.

Usage:  ml/.venv/Scripts/python -I ml/scripts/simulate_interview.py <raw_dir> <model_dir> <report_md> [patients]

Interview:
  1. The patient gives age, sex and a main complaint (their DDXPlus INITIAL_EVIDENCE).
  2. Repeatedly ask the unanswered follow-up question with the lowest expected entropy of the condition
     distribution after the answer: P(yes) * H(p | yes) + P(no) * H(p | no). P(yes) comes from the
     condition-question likelihood table; "no" leaves the features unchanged (a 0 feature means "no / not reported").
  3. Stop when the top condition has probability >= STOP_CONFIDENCE (after MIN_QUESTIONS), or at MAX_QUESTIONS.
  4. Urgency = most urgent level among conditions with probability >= cautionThreshold (same rule as the backend).
The simulated patient answers "yes" exactly when the question is in their DDXPlus evidence list.
"""
import json
import sys
from pathlib import Path

import numpy as np
import onnxruntime as ort

sys.path.insert(0, str(Path(__file__).parent))
from ddxplus_common import base_code, load_split  # noqa: E402

MIN_QUESTIONS = 3
STOP_CONFIDENCE = 0.90


def entropy(p):
    p = np.clip(p, 1e-12, 1)
    return -(p * np.log(p)).sum(axis=-1)


class Interviewer:
    def __init__(self, model_dir: Path):
        self.meta = json.loads((model_dir / "triage-model.json").read_text(encoding="utf-8"))
        self.sess = ort.InferenceSession(str(model_dir / "triage-model.onnx"), providers=["CPUExecutionProvider"])
        self.names = self.meta["input"]["features"]
        self.index = {n: i for i, n in enumerate(self.names)}
        self.classes = self.meta["output"]["classes"]
        self.like = np.array(self.meta["questionLikelihood"])           # [classes, questions]
        self.q_codes = [n[3:] for n in self.names if n.startswith("ev_")]
        self.q_col = {q: k for k, q in enumerate(self.q_codes)}
        self.complaints = {c["code"]: c["followUps"] for c in self.meta["complaints"]}
        levels = self.meta["urgencyLevels"]
        self.rank = np.array([levels.index(self.meta["conditions"][c]["urgency"]) for c in self.classes])
        self.levels = levels
        self.th = self.meta["cautionThreshold"]
        flags = json.loads((model_dir / "red-flags.json").read_text(encoding="utf-8"))
        self.screening = flags["screeningQuestions"]
        self.rules = [set(r["allOf"]) for r in flags["rules"]]

    def predict(self, X):
        return self.sess.run(["probabilities"], {"features": X.astype(np.float32)})[0]

    def base(self, age, sex):
        x = np.zeros(len(self.names), dtype=np.float32)
        x[self.index[f"sex_{sex}"]] = 1
        buckets = self.meta["input"]["ageBuckets"]
        x[self.index[f"age_{max(b for b in buckets if age >= b)}"]] = 1
        return x

    def urgency(self, p):
        cand = p >= self.th
        cand[p.argmax()] = True
        return int(self.rank[cand].min())

    def urgency_mass(self, P):
        """Probability per urgency level, for each row of condition probabilities P [n, classes]."""
        out = np.zeros((P.shape[0], len(self.levels)))
        for lvl in range(len(self.levels)):
            out[:, lvl] = P[:, self.rank == lvl].sum(axis=1)
        return out

    def settled(self, p, risk):
        """Safe to stop: the decision is EMERGENCY, or the total probability of anything more urgent than the
        current (cautious) decision is below `risk`."""
        u = self.urgency(p)
        return u == 0 or p[self.rank < u].sum() < risk

    def interview(self, age, sex, complaint, answers_yes: set, max_questions: int,
                  target="urgency", risk=0.02, min_questions=MIN_QUESTIONS):
        x = self.base(age, sex)
        x[self.index[f"ev_{complaint}"]] = 1
        # 1. Fixed red-flag screening questions, always asked first; any firing rule = EMERGENCY (no model).
        yes_so_far = {complaint}
        for q in self.screening:
            if q == complaint:
                continue
            if q in answers_yes:
                yes_so_far.add(q)
                x[self.index[f"ev_{q}"]] = 1
            else:
                x[self.index[f"ev_{q}"]] = -1
        if any(rule <= yes_so_far for rule in self.rules):
            p = np.zeros(len(self.classes))
            p[self.rank.argmin()] = 1.0  # marker: forces EMERGENCY through urgency()
            return p, len(self.screening), True
        candidates = [q for q in self.complaints.get(complaint, []) if q not in self.screening]
        asked = len(self.screening)
        p = self.predict(x[None])[0]
        while candidates and asked < max_questions:
            if target == "condition":
                if asked >= min_questions and p.max() >= STOP_CONFIDENCE:
                    break
            elif asked >= min_questions and self.settled(p, risk):
                break
            # Expected entropy for every candidate in one batch: rows with the answer "yes" (+1) and "no" (-1).
            cols = [self.index[f"ev_{q}"] for q in candidates]
            X_yes = np.repeat(x[None], len(candidates), axis=0)
            X_no = X_yes.copy()
            X_yes[np.arange(len(cols)), cols] = 1
            X_no[np.arange(len(cols)), cols] = -1
            post = self.predict(np.vstack([X_yes, X_no]))
            p_yes_post, p_no_post = post[:len(cols)], post[len(cols):]
            p_yes = np.clip(self.like[:, [self.q_col[q] for q in candidates]].T @ p, 0, 1)
            if target == "condition":
                score = p_yes * entropy(p_yes_post) + (1 - p_yes) * entropy(p_no_post)
            else:  # settle the urgency level first; condition entropy breaks ties
                score = (p_yes * entropy(self.urgency_mass(p_yes_post)) + (1 - p_yes) * entropy(self.urgency_mass(p_no_post))
                         + 0.1 * (p_yes * entropy(p_yes_post) + (1 - p_yes) * entropy(p_no_post)))
            best = int(score.argmin())
            q = candidates.pop(best)
            asked += 1
            if q in answers_yes:
                x[cols[best]] = 1
                p = p_yes_post[best]
            else:
                x[cols[best]] = -1
                p = p_no_post[best]
        return p, asked, False


def main():
    raw, model_dir, report = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
    n = int(sys.argv[4]) if len(sys.argv) > 4 else 3000
    iv = Interviewer(model_dir)
    test = load_split(raw, "test", nrows=n, seed=21)
    cond_urg = {c: iv.levels.index(v["urgency"]) for c, v in iv.meta["conditions"].items()}
    lines = []
    configs = [("urgency", 0.01, 12, 25), ("urgency", 0.01, 18, 30), ("urgency", 0.01, 25, 40)]
    for target, risk, min_q, budget in configs:
        top1 = under = over = correct = 0
        em_total = em_hit = 0
        asked_total = 0
        for age, sex, path, toks, init in zip(test["AGE"], test["SEX"], test["PATHOLOGY"], test["EVIDENCES"],
                                              test["INITIAL_EVIDENCE"]):
            yes = {base_code(t) for t in toks}
            p, asked, flagged = iv.interview(age, sex, init, yes, budget, target=target, risk=risk, min_questions=min_q)
            asked_total += asked
            top1 += (not flagged) and iv.classes[int(p.argmax())] == path
            u, t = iv.urgency(p), cond_urg[path]
            correct += u == t
            under += u > t
            over += u < t
            if t == 0:
                em_total += 1
                em_hit += u == 0
        label = "condition, stop at 90%" if target == "condition" else f"urgency, risk<{risk}, min {min_q}"
        row = (label, budget, asked_total / n, top1 / n, correct / n, em_hit / max(em_total, 1), under / n, over / n)
        lines.append(row)
        print("%-28s budget=%d  avg_q=%.1f  cond_top1=%.3f  urg_acc=%.3f  emerg_recall=%.4f  "
              "under=%.4f  over=%.4f" % row, flush=True)
    with report.open("a", encoding="utf-8") as f:
        f.write(f"\n## Adaptive interview simulation ({n:,} test patients)\n\n"
                f"Patients state age, sex and their main complaint, then answer the follow-up questions the interviewer "
                f"chooses (expected-entropy reduction), stopping at {STOP_CONFIDENCE:.0%} confidence or the question "
                f"budget. This uses the exported ONNX model and metadata exactly as the backend does.\n\n"
                "| Strategy | Max questions | Avg asked | Condition top-1 | Urgency accuracy | Emergency recall | Under-triage | Over-triage |\n"
                "|---|---|---|---|---|---|---|---|\n")
        for r in lines:
            f.write("| %s | %d | %.1f | %.3f | %.3f | %.4f | %.4f | %.4f |\n" % r)


if __name__ == "__main__":
    main()
