# CURA triage model evaluation (triage-lr-2.0, 2026-12-01)

Trained on 300,000 DDXPlus synthetic patients (random sample of 1,025,602), each turned into a
simulated partial interview: the main complaint plus a random share of its follow-up questions, coded
yes = +1, no = -1, not asked = 0. Evaluated on the official test split (134,529 patients, never used while
choosing the design). Urgency uses the cautious rule (escalate to any condition with probability >= 0.1).

## Test set, every follow-up question answered

| Metric | Value |
|---|---|
| condition_top1 | 0.9645 |
| condition_top3 | 0.9838 |
| urgency_accuracy | 0.9642 |
| emergency_recall | 0.9974 |
| under_triage_rate | 0.0048 |
| over_triage_rate | 0.0310 |

Urgency confusion (rows = true, columns = predicted)

| true \ predicted | EMERGENCY | URGENT | SEE_DOCTOR | SELF_CARE |
|---|---|---|---|---|
| **EMERGENCY** | 10166 | 13 | 14 | 0 |
| **URGENT** | 179 | 26767 | 409 | 34 |
| **SEE_DOCTOR** | 618 | 817 | 80463 | 172 |
| **SELF_CARE** | 37 | 104 | 2415 | 12321 |

## Test set, 30% of follow-up questions left unanswered

| Metric | Value |
|---|---|
| condition_top1 | 0.9221 |
| condition_top3 | 0.9721 |
| urgency_accuracy | 0.9395 |
| emergency_recall | 0.9866 |
| under_triage_rate | 0.0085 |
| over_triage_rate | 0.0520 |

Urgency confusion (rows = true, columns = predicted)

| true \ predicted | EMERGENCY | URGENT | SEE_DOCTOR | SELF_CARE |
|---|---|---|---|---|
| **EMERGENCY** | 10056 | 70 | 67 | 0 |
| **URGENT** | 434 | 26230 | 682 | 43 |
| **SEE_DOCTOR** | 627 | 2128 | 79029 | 286 |
| **SELF_CARE** | 55 | 204 | 3544 | 11074 |

ONNX export check: maximum probability difference between scikit-learn and ONNX Runtime on 2,000 patients =
1.80e-06.

**Caveat.** DDXPlus is synthetic: answers follow cleanly from the condition, so these numbers are far higher than a
model would reach on real patients. They show the pipeline works and the safety rule behaves as intended; they are not
evidence of clinical accuracy.




## Adaptive interview simulation (1,500 test patients)

Patients state age, sex and their main complaint, then answer the follow-up questions the interviewer chooses (expected-entropy reduction), stopping at 90% confidence or the question budget. This uses the exported ONNX model and metadata exactly as the backend does.

| Strategy | Max questions | Avg asked | Condition top-1 | Urgency accuracy | Emergency recall | Under-triage | Over-triage |
|---|---|---|---|---|---|---|---|
| urgency, risk<0.01, min 12 | 25 | 13.6 | 0.499 | 0.849 | 0.9118 | 0.0473 | 0.1033 |
| urgency, risk<0.01, min 18 | 30 | 17.4 | 0.563 | 0.869 | 0.8824 | 0.0487 | 0.0827 |
| urgency, risk<0.01, min 25 | 40 | 22.9 | 0.639 | 0.877 | 0.8922 | 0.0460 | 0.0767 |

## Red-flag rules alone (no model), all 134,529 test patients

Rules in `backend/src/main/resources/ml/triage/red-flags.json`; a rule fires when all its questions are answered yes.

| Rules | Emergencies caught | False alarms on other patients |
|---|---|---|
| R1-R7 together | 89.0% | 7.1% |

Per emergency condition: acute pulmonary edema 94.2%, anaphylaxis 95.9%, Ebola 99.0%, laryngospasm 100%,
possible NSTEMI/STEMI 71.8% (heart-attack pain is described by detailed pain-location answers, which yes/no rules
cannot use).

## Summary and open work

- With every follow-up question answered, the model catches 99.7% of emergencies (0.5% under-triage).
- In a short adaptive interview (about 14 questions), red-flag screening plus the model catches about 91% of
  emergencies; about 4% of patients are under-triaged, mostly URGENT patients told "see a doctor soon".
  Never recommending self-care removes the worst of these errors.
- Main reason: with few answers the model is over-confident. Next steps for the AI/ML members: retrain on
  interview-shaped data (simulated adaptive interviews), add pain-location questions for heart attacks, and
  calibrate the probabilities.
- Not yet done: loading the ONNX model in the Spring Boot backend and the triage chat screen.
