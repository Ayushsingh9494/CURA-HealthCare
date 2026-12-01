"""Compares feature designs and model types for the CURA triage model on a sample of DDXPlus.

Usage:  ml/.venv/Scripts/python -I ml/scripts/experiment.py <raw_dir> [train_rows]

Reports, on the official validation split:
  - condition accuracy (top-1, top-3)
  - urgency accuracy, where urgency is derived from the predicted condition
  - emergency recall: share of true EMERGENCY patients predicted EMERGENCY
  - under-triage rate: share of patients given a LESS urgent level than the truth (the dangerous error)
for two decision rules: 'argmax' (urgency of the most likely condition) and 'cautious' (the most urgent level among
conditions whose probability is at least a threshold).
"""
import sys
import time
from pathlib import Path

import numpy as np
from sklearn.linear_model import LogisticRegression
from sklearn.ensemble import HistGradientBoostingClassifier

sys.path.insert(0, str(Path(__file__).parent))
from ddxplus_common import URGENCY, FeatureSpace, load_conditions, load_evidences, load_split, urgency_of  # noqa: E402


def urgency_metrics(true_u, pred_u):
    t = np.array([URGENCY.index(u) for u in true_u])
    p = np.array([URGENCY.index(u) for u in pred_u])
    emerg = t == 0
    return {
        "urgency_acc": float((t == p).mean()),
        "emergency_recall": float((p[emerg] == 0).mean()) if emerg.any() else float("nan"),
        "under_triage": float((p > t).mean()),
        "over_triage": float((p < t).mean()),
    }


def cautious_urgency(proba, classes, urg_of_class, threshold):
    """Most urgent level among classes with probability >= threshold (always includes the argmax)."""
    ranks = np.array([URGENCY.index(urg_of_class[c]) for c in classes])
    out = []
    for row in proba:
        cand = row >= threshold
        cand[row.argmax()] = True
        out.append(URGENCY[ranks[cand].min()])
    return out


def main():
    raw = Path(sys.argv[1])
    n_train = int(sys.argv[2]) if len(sys.argv) > 2 else 100_000
    conditions, evidences = load_conditions(raw), load_evidences(raw)
    urg = urgency_of(conditions)
    t0 = time.time()
    train = load_split(raw, "train", nrows=n_train)
    val = load_split(raw, "validate", nrows=30_000)
    print(f"loaded {len(train)} train / {len(val)} validation rows in {time.time() - t0:.0f}s")
    true_u = [urg[p] for p in val["PATHOLOGY"]]
    print("validation urgency mix:", {u: round(true_u.count(u) / len(true_u), 3) for u in URGENCY})

    for mode in ("base", "full"):
        fs = FeatureSpace(evidences, mode)
        Xtr, Xva = fs.matrix(train), fs.matrix(val)
        models = {
            "logreg": LogisticRegression(max_iter=300, C=1.0),
        }
        for name, model in models.items():
            t0 = time.time()
            Xfit, Xev = (Xtr, Xva) if name == "logreg" else (Xtr.toarray(), Xva.toarray())
            model.fit(Xfit, train["PATHOLOGY"])
            proba = model.predict_proba(Xev)
            classes = model.classes_
            top = np.argsort(-proba, axis=1)
            y = val["PATHOLOGY"].to_numpy()
            top1 = float((classes[top[:, 0]] == y).mean())
            top3 = float(np.mean([y[i] in classes[top[i, :3]] for i in range(len(y))]))
            print(f"\n[{mode:4} features={len(fs.names):4}] {name:6} fit {time.time() - t0:5.0f}s  "
                  f"condition top1={top1:.3f} top3={top3:.3f}")
            argmax_u = [urg[c] for c in classes[top[:, 0]]]
            print("   argmax           ", {k: round(v, 4) for k, v in urgency_metrics(true_u, argmax_u).items()})
            for th in (0.10, 0.20):
                cu = cautious_urgency(proba, classes, urg, th)
                print(f"   cautious p>={th:.2f} ", {k: round(v, 4) for k, v in urgency_metrics(true_u, cu).items()})
            if name == "logreg":
                # Robustness: each validation patient forgets 30% of their answers (age and sex kept).
                rng = np.random.default_rng(11)
                dropped = val.copy()
                dropped["EVIDENCES"] = [[t for t in toks if rng.random() >= 0.30] for toks in val["EVIDENCES"]]
                pd_ = model.predict_proba(fs.matrix(dropped))
                t1 = float((classes[pd_.argmax(axis=1)] == y).mean())
                print(f"   30% answers dropped: condition top1={t1:.3f}")
                am = [urg[c] for c in classes[pd_.argmax(axis=1)]]
                print("     argmax           ", {k: round(v, 4) for k, v in urgency_metrics(true_u, am).items()})
                for th in (0.10, 0.20):
                    cu = cautious_urgency(pd_, classes, urg, th)
                    print(f"     cautious p>={th:.2f} ", {k: round(v, 4) for k, v in urgency_metrics(true_u, cu).items()})


if __name__ == "__main__":
    main()
