"""Shared helpers for the CURA triage model: loading DDXPlus, building features, urgency mapping.

DDXPlus (Fansi Tchango et al., NeurIPS 2022) is a synthetic patient dataset released under CC BY 4.0:
https://figshare.com/articles/dataset/DDXPlus_Dataset/20043374
Severity in DDXPlus: 1 = most severe ... 5 = least severe.
"""
from __future__ import annotations

import ast
import json
import zipfile
from pathlib import Path

import numpy as np
import pandas as pd
from scipy import sparse

# CURA urgency levels, most urgent first. The index is the "urgency rank" (0 = most urgent).
URGENCY = ["EMERGENCY", "URGENT", "SEE_DOCTOR", "SELF_CARE"]

# DDXPlus severity -> CURA urgency. Severity 4 conditions (e.g. pericarditis, SLE, anemia) still need a doctor,
# so only severity 5 (URTI, chronic rhinosinusitis, panic attack) becomes self-care.
SEVERITY_TO_URGENCY = {1: "EMERGENCY", 2: "URGENT", 3: "SEE_DOCTOR", 4: "SEE_DOCTOR", 5: "SELF_CARE"}


def load_conditions(raw_dir: Path) -> dict:
    return json.loads((raw_dir / "release_conditions.json").read_text(encoding="utf-8"))


def load_evidences(raw_dir: Path) -> dict:
    return json.loads((raw_dir / "release_evidences.json").read_text(encoding="utf-8"))


def load_split(raw_dir: Path, split: str, nrows: int | None = None, seed: int = 7) -> pd.DataFrame:
    """Loads one split ('train', 'validate', 'test'); optionally a reproducible random sample of nrows."""
    name = f"release_{split}_patients"
    with zipfile.ZipFile(raw_dir / f"{name}.zip") as z, z.open(name) as f:
        df = pd.read_csv(f)
    if nrows is not None and nrows < len(df):
        df = df.sample(n=nrows, random_state=seed).reset_index(drop=True)
    df["EVIDENCES"] = df["EVIDENCES"].map(ast.literal_eval)
    return df


def urgency_of(conditions: dict) -> dict[str, str]:
    """Pathology name as used in the PATHOLOGY column (the English name, 'cond-name-eng') -> CURA urgency.
    Note: release_conditions.json is keyed by the French name, so the key must not be used here."""
    return {c["cond-name-eng"]: SEVERITY_TO_URGENCY[c["severity"]] for c in conditions.values()}


def base_code(token: str) -> str:
    """'E_54_@_V_180' -> 'E_54'; 'E_7' -> 'E_7'."""
    return token.split("_@_")[0]


class FeatureSpace:
    """Maps a patient (age, sex, evidence tokens) to a sparse feature row.

    mode='base'  : one 0/1 feature per question answered "yes" (values such as pain location are ignored).
    mode='full'  : 'base' plus one 0/1 feature per categorical answer value, and numeric scales as value/10.
    Age is bucketed (0-4, 5-15, 16-30, 31-45, 46-60, 61-75, 76+) and sex is one-hot, both as 0/1 features.
    """

    AGE_BINS = [0, 5, 16, 31, 46, 61, 76, 200]

    def __init__(self, evidences: dict, mode: str = "base"):
        assert mode in ("base", "full")
        self.mode = mode
        names = ["sex_F", "sex_M"] + [f"age_{lo}" for lo in self.AGE_BINS[:-1]]
        names += [f"ev_{code}" for code in sorted(evidences)]
        if mode == "full":
            for code, e in sorted(evidences.items()):
                if e["data_type"] in ("C", "M") and isinstance(e.get("possible-values"), list):
                    if e["data_type"] == "C" and all(isinstance(v, (int, float)) for v in e["possible-values"]):
                        names.append(f"num_{code}")  # numeric scale, e.g. pain intensity 0-10
                    else:
                        names += [f"val_{code}_{v}" for v in e["possible-values"]]
        self.names = names
        self.index = {n: i for i, n in enumerate(names)}

    def row(self, age: float, sex: str, tokens: list[str]) -> dict[int, float]:
        r: dict[int, float] = {}
        r[self.index[f"sex_{sex}"]] = 1.0
        bucket = max(lo for lo in self.AGE_BINS[:-1] if age >= lo)
        r[self.index[f"age_{bucket}"]] = 1.0
        for t in tokens:
            code = base_code(t)
            i = self.index.get(f"ev_{code}")
            if i is not None:
                r[i] = 1.0
            if self.mode == "full" and "_@_" in t:
                value = t.split("_@_")[1]
                j = self.index.get(f"val_{code}_{value}")
                if j is not None:
                    r[j] = 1.0
                else:
                    k = self.index.get(f"num_{code}")
                    if k is not None:
                        try:
                            r[k] = float(value) / 10.0
                        except ValueError:
                            pass
        return r

    def matrix(self, df: pd.DataFrame) -> sparse.csr_matrix:
        rows, cols, vals = [], [], []
        for i, (age, sex, toks) in enumerate(zip(df["AGE"], df["SEX"], df["EVIDENCES"])):
            for j, v in self.row(age, sex, toks).items():
                rows.append(i)
                cols.append(j)
                vals.append(v)
        return sparse.csr_matrix((np.array(vals, dtype=np.float32), (rows, cols)),
                                 shape=(len(df), len(self.names)))
