#!/usr/bin/env python3
"""Sets the confidence thresholds of the shipped ONNX file on the TUNE sets (never on the held-out test).

Temperature: one number per task that makes the probabilities honest. Threshold: the lowest one at which the answers the
app would show are right often enough (history 95%, the plan's target; the situation named from a status text 90%) with a
95% Wilson lower bound of at least 90%. The natural questions (tune-natural and the second author's tune-natural2, round 3)
must reach the same target on their own; their set is too small for the lower bound, so that is only reported. If no threshold does both, the threshold is null and the app must keep using its rules for that task.

  python calibrate.py --run runs/l12 --data ..        -> <run>/calibration.json"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import INTENTS, NOT_A_QUERY, STATUS_LABELS, OnnxRunner, load_tokenizer, load_tune, rate, softmax, spread, wilson_low, write_json  # noqa: E402
from guardrails import history_result, prepare  # noqa: E402
from scoring import contacts, history_right, load_bank, predict, status_of  # noqa: E402

# real wording is harder than the tune sets: never go below this
FLOOR = 0.5


def temperature(logits: np.ndarray, gold: np.ndarray, natural: np.ndarray) -> float:
    """natural: which rows are from tune-natural. Both sets count half."""
    grid = np.exp(np.linspace(np.log(0.5), np.log(5), 60))
    w = np.where(natural, .5 / max(1, natural.sum()), .5 / max(1, (~natural).sum()))
    nll = [-(np.log(softmax(logits / t)[np.arange(len(gold)), gold] + 1e-12) * w).sum() for t in grid]
    return round(float(grid[int(np.argmin(nll))]), 3)


def ece(conf: list[float], right: list[bool], bins: int = 10) -> float:
    c, r = np.array(conf), np.array(right, dtype=float)
    at = np.minimum((c * bins).astype(int), bins - 1)
    return round(float(sum((at == b).mean() * abs(c[at == b].mean() - r[at == b].mean()) for b in range(bins) if (at == b).any())), 4)


def threshold(conf: list[float], right: list[bool], natural: list[bool], target: float) -> dict:
    """The lowest threshold (so the most answers) that meets the target on the generated AND on the natural rows."""
    order = sorted(zip(conf, right, natural), reverse=True)
    best, good, n = None, [0, 0], [0, 0]  # [generated, natural]
    for i, (c, ok, nat) in enumerate(order, 1):
        good[nat] += ok
        n[nat] += 1
        last_of_tie = i == len(order) or order[i][0] < c
        if last_of_tie and n[0] and good[0] / n[0] >= target and wilson_low(good[0], n[0]) >= 0.90 and n[1] >= 20 and good[1] / n[1] >= target:
            best = c
    if best is None:
        return {"threshold": None, "note": "no threshold reaches the target: keep the rules"}
    t = max(FLOOR, best)
    kept = [(ok, nat) for c, ok, nat in order if c >= t]
    part = lambda x: rate(sum(ok for ok, nat in kept if nat == x), sum(nat == x for _, nat in kept))  # noqa: E731
    return {"threshold": round(t - 5e-5, 4), "answered": round(len(kept) / len(order), 4), "answered_right": part(False), "answered_right_natural": part(True),
            "answered_natural": round(sum(nat for _, nat in kept) / max(1, sum(natural)), 4)}


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--run", type=Path, required=True)
    ap.add_argument("--data", type=Path, required=True)
    ap.add_argument("--rows", type=int, default=0)
    ap.add_argument("--rank", type=int, default=300, help="kept for the job's command line; not used since round 3")
    a = ap.parse_args()
    check = json.loads((a.run / "onnx_check.json").read_text(encoding="utf-8"))
    run = OnnxRunner(a.run / check["file"], load_tokenizer(a.run / "tokenizer.json"))
    rows, bank = load_tune(a.data), load_bank(a.data)
    if a.rows:
        rows = spread(rows, a.rows)
    names = contacts(rows)
    outs = predict(run, rows, names)
    nat = lambda r: r["split"] != "tune"  # noqa: E731
    h = [(r, o) for r, o in zip(rows, outs) if r["task"] == "history_query"]
    th = temperature(np.stack([o["intent"] for _, o in h]), np.array([INTENTS.index(r["label"]) for r, _ in h]), np.array([nat(r) for r, _ in h]))
    res = [history_result(r["input"], o, names, th) for r, o in h]
    shown = [(x["confidence"], history_right(x["query"], r["output"]), nat(r)) for x, (r, _) in zip(res, h) if x["query"]]
    out = {"file": check["file"], "set_on": "tune (generated), tune-natural and tune-natural2 (written, not trained on): the target holds on the generated and on the written rows",
           "contacts": "every person the tune questions name (guardrails.find_contact)",
           "history": {"temperature": th, "target": 0.95, **(threshold(*map(list, zip(*shown)), 0.95) if shown else {"threshold": None}),
                       "calibration_error": ece(*map(list, zip(*[x[:2] for x in shown]))) if shown else None,
                       "real_questions_turned_away": rate(sum(x["query"] is None for x, (r, _) in zip(res, h) if r["label"] not in NOT_A_QUERY), sum(r["label"] not in NOT_A_QUERY for r, _ in h))}}

    seen = {}
    for r, o in zip(rows, outs):
        if r["task"] == "reply_pick" and o is not None:
            seen.setdefault(r["situation"]["status_text"], (r, o))
    items = list(seen.values())
    if items:
        logits = np.stack([o["status"] for _, o in items])
        gold = np.array([STATUS_LABELS.index(r["situation"]["status"]) for r, _ in items])
        ts = temperature(logits, gold, np.array([nat(r) for r, _ in items]))
        named = [(status_of(r["situation"]["status_text"], o, ts)) for r, o in items]
        conf = [(p, st == r["situation"]["status"], nat(r)) for (st, p, _), (r, _) in zip(named, items)]
        probs = softmax(logits / ts)
        out["reply"] = {"temperature": ts, "target": 0.90, "what": "the situation named from the status text; below the threshold plain code reads it (read_status)",
                        **threshold(*map(list, zip(*conf)), 0.90),
                        "calibration_error": ece([float(x.max()) for x in probs], [int(x.argmax()) == g for x, g in zip(probs, gold)])}
    else:
        out["reply"] = {"temperature": 1.0, "threshold": None, "note": "no status texts in the tune rows"}
    write_json(a.run / "calibration.json", out)
    print(json.dumps(out, indent=1), flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
