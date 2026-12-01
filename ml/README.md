# CURA ML workspace — triage model

Trains CURA's own triage model (replacing the Gemini API, decision DL-16). Educational prototype: synthetic data only,
not a validated clinical tool.

## What is here

| Path | Purpose |
|---|---|
| `scripts/ddxplus_common.py` | Loading DDXPlus and urgency mapping (severity 1-5 to EMERGENCY / URGENT / SEE_DOCTOR / SELF_CARE) |
| `scripts/experiment.py` | Early comparison of feature designs and models (logistic regression vs gradient boosting) |
| `scripts/train_triage.py` | Final training, evaluation on the test split, ONNX export and equivalence check |
| `scripts/simulate_interview.py` | Simulates the adaptive question-by-question interview with the exported ONNX model |
| `scripts/red_flags.py` | Measures the deterministic red-flag rules on test patients |
| `reports/triage-evaluation.md` | All measured results |
| `../backend/src/main/resources/ml/triage/` | The model the backend will load: `triage-model.onnx`, `triage-model.json`, `red-flags.json` |

## Dataset

DDXPlus (Fansi Tchango et al., NeurIPS 2022), 1.3 million synthetic patients, 49 conditions, licence CC BY 4.0:
https://figshare.com/articles/dataset/DDXPlus_Dataset/20043374. The raw files are not committed (`ml/data/` is
gitignored).

## Reproduce

```bash
python -m venv ml/.venv
ml/.venv/Scripts/pip install -r ml/requirements.txt

# Download into ml/data/raw/ddxplus/ (Figshare file ids):
#   release_train_patients.zip 40495568, release_validate_patients.zip 40495571, release_test_patients.zip 40495565,
#   release_conditions.json 62657140, release_evidences.json 40495562,
#   release_evidences_v14.json 35829017  (older evidences file, needed to map condition symptom names to codes)
#   curl -L -o <name> https://ndownloader.figshare.com/files/<id>

ml/.venv/Scripts/python -I ml/scripts/train_triage.py ml/data/raw/ddxplus backend/src/main/resources/ml/triage ml/reports/triage-evaluation.md
ml/.venv/Scripts/python -I ml/scripts/red_flags.py ml/data/raw/ddxplus backend/src/main/resources/ml/triage/red-flags.json
ml/.venv/Scripts/python -I ml/scripts/simulate_interview.py ml/data/raw/ddxplus backend/src/main/resources/ml/triage ml/reports/triage-evaluation.md 1500
```

Training takes about 2 minutes on a laptop; the interview simulation about 5-10 minutes.

## Model in one paragraph

Multinomial logistic regression on 217 features: sex, age bucket, and 208 yes/no questions coded +1 (yes),
-1 (no), 0 (not asked). It is trained on simulated partial interviews so that "not asked" is not read as "no".
It predicts one of 49 conditions, which is never shown to the patient: the app shows only an urgency level (cautious
rule: escalate to any condition with probability of at least 10%), a specialty, and the disclaimer. Seven
deterministic red-flag rules run first and override the model.
