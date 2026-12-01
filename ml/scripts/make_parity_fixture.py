"""Writes backend/src/test/resources/ml/triage-parity.json: reference probabilities from the exported ONNX model
for six DDXPlus test patients, so the Java test can prove the backend computes exactly the same thing."""
import json, sys
from pathlib import Path
import numpy as np, onnxruntime as ort
sys.path.insert(0, r"C:\Users\Ayush\Desktop\CURA\ml\scripts")
from ddxplus_common import base_code, load_split
model_dir = Path(r"C:\Users\Ayush\Desktop\CURA\backend\src\main\resources\ml\triage")
meta = json.loads((model_dir / "triage-model.json").read_text(encoding="utf-8"))
sess = ort.InferenceSession(str(model_dir / "triage-model.onnx"), providers=["CPUExecutionProvider"])
names = meta["input"]["features"]; idx = {n: i for i, n in enumerate(names)}
test = load_split(Path(r"C:\Users\Ayush\Desktop\CURA\ml\data\raw\ddxplus"), "test", nrows=6, seed=99)
cases = []
for age, sex, toks, init in zip(test["AGE"], test["SEX"], test["EVIDENCES"], test["INITIAL_EVIDENCE"]):
    yes = {base_code(t) for t in toks}
    follow = next(c["followUps"] for c in meta["complaints"] if c["code"] == init)
    answers = {q: (q in yes) for q in follow[:10]}
    x = np.zeros(len(names), dtype=np.float32)
    x[idx[f"sex_{sex}"]] = 1
    x[idx[f"age_{max(b for b in meta['input']['ageBuckets'] if age >= b)}"]] = 1
    x[idx[f"ev_{init}"]] = 1
    for q, a in answers.items():
        x[idx[f"ev_{q}"]] = 1 if a else -1
    p = sess.run(["probabilities"], {"features": x[None]})[0][0]
    cases.append({"age": int(age), "sex": sex, "complaint": init, "answers": answers, "probabilities": [float(v) for v in p]})
out = Path(r"C:\Users\Ayush\Desktop\CURA\backend\src\test\resources\ml\triage-parity.json")
out.write_text(json.dumps({"modelVersion": meta["modelVersion"], "cases": cases}), encoding="utf-8")
print("wrote", len(cases), "cases")
