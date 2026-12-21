#!/usr/bin/env python3
"""Sets the confidence thresholds of the shipped ONNX file on the TUNE sets (never on the held-out test).

Temperature: one number per task that makes the probabilities honest. Threshold: the lowest one at which the answers the
app would show are right often enough (history 95%, the plan's target; the situation named from a status text 90%) with a
95% Wilson lower bound of at least 90%. The natural questions (tune-natural and the second author's tune-natural2, round 3)
must reach the same target on their own; their set is too small for the lower bound, so that is only reported. If no threshold does both, the threshold is null and the app must keep using its rules for that task.
Round 5 (20 Dec 2026), reply threshold only: see reply_threshold() (most right situations overall, with the shown replies kept
precise); the round-4 value is kept in calibration.json under "round4_rule". The history threshold is unchanged.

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
from scoring import contacts, history_right, load_bank, predict, shown_reply, status_of  # noqa: E402
from reply_rules import fit, read_status  # noqa: E402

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


def reply_threshold(conf: list[float], model_ok: list[bool], rules_ok: list[bool], model_fit: list[bool], natural: list[bool], target: float = 0.90) -> dict:
    """Round 5 (20 Dec 2026). Below the threshold the app does not stay silent: plain code (read_status) names the situation,
    and on the tune texts it is right only 19-41% of the time. So the threshold is the one that gives the most right situations
    overall (model at or above it, plain code below it; generated and natural texts weigh half each), among the thresholds that
    keep what is SHOWN precise: the first reply the app shows from the model's situation fits the true situation (reply_rules.fit)
    on at least `target` of the model's answers, on the generated rows (with a 95% Wilson lower bound of at least 90%) and on
    the natural rows (at least 20 of them). Never below FLOOR. Ties: the higher threshold. None when no threshold keeps that."""
    rows = sorted(zip(conf, model_ok, rules_ok, model_fit, natural), key=lambda x: -x[0])
    n_part = [sum(1 for x in rows if x[4] == nat) for nat in (False, True)]
    rules_right = [sum(x[2] for x in rows if x[4] == nat) for nat in (False, True)]
    best = None
    right, fit_, n = [0, 0], [0, 0], [0, 0]  # model's answers so far: right situation, fitting first reply, count
    gain = [0, 0]  # right situations: model on the answered rows minus plain code on the same rows
    for i, (c, m_ok, r_ok, m_fit, nat) in enumerate(rows):
        right[nat] += m_ok
        fit_[nat] += m_fit
        n[nat] += 1
        gain[nat] += int(m_ok) - int(r_ok)
        if i + 1 < len(rows) and rows[i + 1][0] == c or c < FLOOR:
            continue
        precise = n[0] and fit_[0] / n[0] >= target and wilson_low(fit_[0], n[0]) >= 0.90 and n[1] >= 20 and fit_[1] / n[1] >= target
        if not precise:
            continue
        score = sum((rules_right[k] + gain[k]) / max(1, n_part[k]) for k in (0, 1)) / 2
        if best is None or score > best[0] + 1e-12:
            best = (score, c, list(right), list(fit_), list(n))
    if best is None:
        return {"threshold": None, "note": "no threshold keeps the shown replies precise: keep the rules"}
    score, t, right, fit_, n = best
    total = len(rows)
    return {"threshold": round(t - 5e-5, 4), "rule": "most right situations overall (model above, plain code below), shown replies kept precise",
            "answered": round(sum(n) / total, 4), "answered_right": rate(right[0], n[0]), "answered_right_natural": rate(right[1], n[1]),
            "answered_fit": rate(fit_[0], n[0]), "answered_fit_natural": rate(fit_[1], n[1]), "answered_natural": round(n[1] / max(1, n_part[1]), 4),
            "overall_right": round(score, 4), "overall_right_plain_code_only": round(sum(rules_right[k] / max(1, n_part[k]) for k in (0, 1)) / 2, 4)}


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
        # round 5: what plain code would name, and whether the first reply shown from the model's situation fits the true one
        rules_ok = [read_status(r["situation"]["status_text"]) == r["situation"]["status"] for r, _ in items]
        model_fit = []
        for (st, _, _), (r, _) in zip(named, items):
            top = shown_reply(r["situation"], st, bank)
            model_fit.append(top is not None and fit(r["situation"], top))
        old = threshold(*map(list, zip(*conf)), 0.90)
        new = reply_threshold([c[0] for c in conf], [c[1] for c in conf], rules_ok, model_fit, [c[2] for c in conf], 0.90)
        out["reply"] = {"temperature": ts, "target": 0.90, "what": "the situation named from the status text; below the threshold plain code reads it (read_status)",
                        **(new if new["threshold"] is not None else old),
                        "round4_rule": {"threshold": old.get("threshold"), "answered": old.get("answered"), "answered_right_natural": old.get("answered_right_natural")},
                        "calibration_error": ece([float(x.max()) for x in probs], [int(x.argmax()) == g for x, g in zip(probs, gold)])}
    else:
        out["reply"] = {"temperature": 1.0, "threshold": None, "note": "no status texts in the tune rows"}
    write_json(a.run / "calibration.json", out)
    print(json.dumps(out, indent=1), flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
