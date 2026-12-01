"""Evaluates CURA's deterministic red-flag rules on DDXPlus test patients (no model involved).

Usage:  ml/.venv/Scripts/python -I ml/scripts/red_flags.py <raw_dir> <rules_json>

A rule fires when ALL its questions are answered yes. Any firing rule makes the triage result EMERGENCY,
before and regardless of the model (AGENTS.md: emergency red flags must be deterministic).
Reports, per rule and overall: emergency patients caught (sensitivity) and other patients flagged (false alarms).
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from ddxplus_common import SEVERITY_TO_URGENCY, base_code, load_conditions, load_split  # noqa: E402


def main():
    raw, rules_path = Path(sys.argv[1]), Path(sys.argv[2])
    rules = json.loads(rules_path.read_text(encoding="utf-8"))["rules"]
    conditions = load_conditions(raw)
    urgency = {c["cond-name-eng"]: SEVERITY_TO_URGENCY[c["severity"]] for c in conditions.values()}
    test = load_split(raw, "test")
    emerg = [urgency[p] == "EMERGENCY" for p in test["PATHOLOGY"]]
    n_em, n_other = sum(emerg), len(emerg) - sum(emerg)
    any_fire = [False] * len(test)
    print(f"test patients: {len(test)}  emergencies: {n_em}")
    for rule in rules:
        hit_em = hit_other = 0
        for i, toks in enumerate(test["EVIDENCES"]):
            yes = {base_code(t) for t in toks}
            if all(q in yes for q in rule["allOf"]):
                any_fire[i] = True
                if emerg[i]:
                    hit_em += 1
                else:
                    hit_other += 1
        print(f"  {rule['id']:3} {rule['name']:45} emergencies caught {hit_em / n_em:6.1%}   "
              f"false alarms {hit_other / n_other:6.2%}")
    caught = sum(1 for f, e in zip(any_fire, emerg) if f and e)
    false = sum(1 for f, e in zip(any_fire, emerg) if f and not e)
    print(f"  ALL rules: emergencies caught {caught / n_em:.1%}   false alarms {false / n_other:.2%} "
          f"({false} of {n_other})")
    by_cond = {}
    for f, p in zip(any_fire, test["PATHOLOGY"]):
        if urgency[p] == "EMERGENCY":
            a = by_cond.setdefault(p, [0, 0])
            a[0] += f
            a[1] += 1
    for p, (c, t) in sorted(by_cond.items()):
        print(f"     {p:30} caught {c / t:6.1%} of {t}")


if __name__ == "__main__":
    main()
