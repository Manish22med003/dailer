"""Shared helpers of the Git Dailer heads: files, the model, the trimmed tokenizer, running it, small statistics."""
from __future__ import annotations

import gzip
import json
import math
import random
from pathlib import Path

HERE = Path(__file__).resolve().parent
INTENTS = ["TOP_BY_CALLS", "TOP_BY_TIME", "COUNT", "TALK_TIME", "LONGEST", "LAST_CALL", "LIST", "NONE", "ABSTAIN"]
NOT_A_QUERY = ("NONE", "ABSTAIN")
PERIODS = ["NULL:0"] + [f"{p}:{o}" for p in ("DAY", "WEEK", "MONTH", "YEAR") for o in (0, -1)]
TYPES = ["NULL", "INCOMING", "OUTGOING", "MISSED", "REJECTED"]  # the call type the app gets: direction and outcome together
# Round 3 (18 Dec 2026): the call type is learnt as two decisions. Missed and rejected calls are incoming calls.
DIRECTIONS = ["NULL", "INCOMING", "OUTGOING"]
OUTCOMES = ["ANY", "MISSED", "REJECTED"]
TAGS = ["O", "B-PER", "I-PER", "B-MIN", "I-MIN", "B-MAX", "I-MAX"]
FITS = ["FIT", "UNFIT", "ABSTAIN"]  # round 2 reply labels, kept for reading old runs
# Round 3: the reply head reads the owner's status text alone and names the situation; reply_rules.fit() and
# rule_replies() then choose the replies as plain code does. Same order as reply_rules.STATUSES, plus "ambiguous".
STATUS_LABELS = ["none", "driving", "class", "prayer", "travel", "gym", "hospital", "funeral", "film", "exam", "wedding",
                 "asleep", "boarding", "overnight", "long", "unknown", "ambiguous"]
HEADS = {"intent": INTENTS, "period": PERIODS, "direction": DIRECTIONS, "outcome": OUTCOMES, "tags": TAGS, "status": STATUS_LABELS}
MAX_LEN = {"history_query": 64, "status": 48}


# ------------------------------------------------------------------ files
def read_jsonl(path: Path) -> list[dict]:
    op = gzip.open if str(path).endswith(".gz") else open
    with op(path, "rt", encoding="utf-8") as f:
        return [json.loads(line) for line in f if line.strip()]


def data_file(folder: Path, name: str) -> Path:
    """The leak-checked file. Never falls back to the unchecked one."""
    for p in (folder / f"{name}.clean.jsonl.gz", folder / f"{name}.clean.jsonl"):
        if p.exists():
            return p
    raise SystemExit(f"no {name}.clean.jsonl(.gz) in {folder}")


def load_split(folder: Path, name: str) -> list[dict]:
    rows = read_jsonl(data_file(folder, name))
    bad = [r.get("id") for r in rows if r.get("split") != name or r.get("held_out")]
    if bad:
        raise SystemExit(f"{name}: {len(bad)} rows are not from the {name} split (first: {bad[:3]}); held-out data must never be used here")
    return rows


TUNE_SPLITS = ("tune", "tune-natural", "tune-natural2", "tune-natural3", "tune-natural4", "tune-natural5", "tune-natural6")


def load_tune(folder: Path) -> list[dict]:
    """tune (same generator as the training data) + tune-natural (written questions, kept out of training) + tune-natural2
    (a second author's questions, round 3: the checkpoint is chosen on these) + tune-natural3 (round-3 written frames held
    out whole from written-r3, 19 Dec 2026: reported and used for the thresholds, not for the checkpoint) + tune-natural4 (round 4,
    20 Dec 2026: written-r4 frames and status texts held out whole; reported and used for the thresholds, not for the checkpoint) + tune-natural5
    (round 5, 20 Dec 2026: written-r5 frames and status texts held out whole; the same use as tune-natural4)."""
    return [r for k in TUNE_SPLITS for r in load_split(folder, k)]


def write_json(path: Path, value) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=1, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")


def spread(rows: list[dict], n: int, key=lambda r: (r["task"], r["label"], r["lang"])) -> list[dict]:
    """About n rows, spread evenly over the groups, the same ones every time."""
    groups: dict = {}
    for r in rows:
        groups.setdefault(key(r), []).append(r)
    rng = random.Random(17)
    queues = [rng.sample(groups[k], len(groups[k])) for k in sorted(groups)]
    out: list[dict] = []
    i = 0
    while len(out) < min(n, len(rows)):
        for q in queues:
            if i < len(q) and len(out) < n:
                out.append(q[i])
        i += 1
    return out


# ------------------------------------------------------------------ statistics
def wilson_low(right: int, n: int, z: float = 1.959964) -> float:
    """Lower end of the 95% Wilson interval for right/n."""
    if n == 0:
        return 0.0
    p = right / n
    half = z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n))
    return (p + z * z / (2 * n) - half) / (1 + z * z / n)


def rate(right: int, n: int) -> dict:
    return {"right": right, "n": n, "rate": round(right / n, 4) if n else None, "wilson_low": round(wilson_low(right, n), 4)}


def softmax(x):
    import numpy as np

    e = np.exp(x - x.max(axis=-1, keepdims=True))
    return e / e.sum(axis=-1, keepdims=True)


# ------------------------------------------------------------------ model
def make_model(encoder):
    """One encoder, five small linear heads. Sentence heads read the mean of the tokens (as e5 was trained)."""
    import torch

    class DailerHeads(torch.nn.Module):
        def __init__(self, enc):
            super().__init__()
            self.encoder = enc
            self.drop = torch.nn.Dropout(0.1)
            self.heads = torch.nn.ModuleDict({f"to_{k}": torch.nn.Linear(enc.config.hidden_size, len(v)) for k, v in HEADS.items()})

        def forward(self, input_ids, attention_mask):
            h = self.encoder(input_ids=input_ids, attention_mask=attention_mask).last_hidden_state
            m = attention_mask.unsqueeze(-1).to(h.dtype)
            mean = self.drop((h * m).sum(1) / m.sum(1).clamp(min=1))
            return {k: self.heads[f"to_{k}"](self.drop(h) if k == "tags" else mean) for k in HEADS}

    return DailerHeads(encoder)


def save_model(model, folder: Path) -> None:
    from safetensors.torch import save_file

    folder.mkdir(parents=True, exist_ok=True)
    model.encoder.save_pretrained(folder)
    save_file({k: v.contiguous() for k, v in model.heads.state_dict().items()}, str(folder / "heads.safetensors"))


def load_model(folder: Path):
    from safetensors.torch import load_file
    from transformers import BertModel

    model = make_model(BertModel.from_pretrained(folder, add_pooling_layer=False, attn_implementation="eager"))
    model.heads.load_state_dict(load_file(str(folder / "heads.safetensors")))
    return model.eval()


def load_tokenizer(path: Path):
    from tokenizers import Tokenizer

    tok = Tokenizer.from_file(str(path))
    tok.no_padding()
    tok.no_truncation()
    return tok


def encode(tok, texts: list[str], max_len: int):
    """ids, mask (numpy int64) and the character offsets of every token."""
    import numpy as np

    encs = tok.encode_batch(texts)
    end = tok.token_to_id("</s>")
    ids = [e.ids if len(e.ids) <= max_len else e.ids[:max_len - 1] + [end] for e in encs]
    offs = [e.offsets[:len(i)] if len(e.ids) <= max_len else e.offsets[:max_len - 1] + [(0, 0)] for e, i in zip(encs, ids)]
    width = max(map(len, ids))
    a = np.full((len(ids), width), tok.token_to_id("<pad>"), dtype="int64")
    m = np.zeros_like(a)
    for k, i in enumerate(ids):
        a[k, :len(i)] = i
        m[k, :len(i)] = 1
    return a, m, offs


class TorchRunner:
    """Logits of every head for a list of texts."""

    def __init__(self, model, tok, batch: int = 64):
        self.model, self.tok, self.batch = model, tok, batch

    def __call__(self, texts: list[str], max_len: int) -> list[dict]:
        import torch

        was = self.model.training
        self.model.eval()
        device = next(self.model.parameters()).device
        order = sorted(range(len(texts)), key=lambda i: len(texts[i]))
        out: list = [None] * len(texts)
        with torch.no_grad():
            for s in range(0, len(order), self.batch):
                idx = order[s:s + self.batch]
                ids, mask, offs = encode(self.tok, [texts[i] for i in idx], max_len)
                res = {k: v.float().cpu().numpy() for k, v in self.model(torch.from_numpy(ids).to(device), torch.from_numpy(mask).to(device)).items()}
                for j, i in enumerate(idx):
                    n = int(mask[j].sum())
                    out[i] = {**{k: (v[j, :n] if k == "tags" else v[j]) for k, v in res.items()}, "offsets": offs[j]}
        self.model.train(was)
        return out


class OnnxRunner:
    """The shipped file, one text at a time by default, as the phone runs it (int8 ranges depend on the batch)."""

    def __init__(self, path: Path, tok, threads: int = 0):
        import onnxruntime as ort

        so = ort.SessionOptions()
        if threads:
            so.intra_op_num_threads = threads
        self.sess, self.tok = ort.InferenceSession(str(path), so, providers=["CPUExecutionProvider"]), tok
        self.names = [o.name for o in self.sess.get_outputs()]
        self.ms: list[float] = []

    def __call__(self, texts: list[str], max_len: int) -> list[dict]:
        import time

        out = []
        for t in texts:
            ids, mask, offs = encode(self.tok, [t], max_len)
            t0 = time.perf_counter()
            res = dict(zip(self.names, self.sess.run(None, {"input_ids": ids, "attention_mask": mask})))
            self.ms.append((time.perf_counter() - t0) * 1000)
            out.append({**{k: v[0] for k, v in res.items()}, "offsets": offs[0]})
        return out
