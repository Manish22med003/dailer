# Git Dailer heads: training run

Trains one small model for two jobs on the phone: turn a question about call history into a search, and pick a busy or
missed-call reply that fits. **The GPU job costs money: submit it only after the owner's OK.**

| | |
|---|---|
| Expected cost, round 2 | about Rs 75-125 (50-75 minutes at Rs 90-100 an hour, indicative; round 1 took 37 minutes) |
| Most it can cost | Rs 180-200: Vertex stops the job after 2 hours |
| Expected size | 18.7 MB (6 layers) or 29.5 MB (12 layers), plus a 1 MB tokenizer file. The plan allows about 30 MB |
| Base model | `intfloat/multilingual-e5-small`, MIT licence, open download |

## Run it

In Git Bash, from this folder:

```bash
python test_guardrails.py --data ..       # the code rules, about a minute, no model
bash vertex/submit.sh --dry-run           # builds the package and prints the job; uploads nothing
bash vertex/submit.sh --yes               # only after the owner's OK
```

`--yes` refuses to start while 3 jobs are waiting or running in the project. Ask the Statz session first
(DATA-STANDARD 6). Results go to `gs://giantrock-ai-training/dailer/<run>/`: `status.json`, `winner/` (model, tokenizer,
thresholds, report, SHA256SUMS), `runs/` and `report/`.

## What the job does

1. Cuts e5-small's word table from 250,037 to 20,000 pieces. It keeps English, Hindi and Hinglish; rare words split into smaller pieces.
2. Trains the 12-layer model (`full`) on `train.clean.jsonl`, keeping the weights that do best on `tune.clean.jsonl` and
   `tune-natural.clean.jsonl` (half each). It stops when six checks in a row (200 steps apart) bring no better score, or at the time limit.
3. Trains a 6-layer model (`small`) to copy it (distillation).
4. Trains a third model on 10% of the data (`full-10pct`), for DATA-STANDARD rule 8. It is never shipped.
5. Exports each to int8. int8 is kept only if it is within 1 point of the trained model on history, reply pairs and first reply
   shown, and gives at least 97% the same answers. Otherwise fp16 is used, which is about twice the size
   and only has to pass the 1 point rule.
6. Sets the confidence thresholds. The target must hold on the generated and on the natural tune rows.
7. Chooses the smallest file within 1 point of the best, on the tune sets. Only then does it score the held-out tests, including the
   reply test with status text. Its headline is "the first reply is one of the best", printed next to the plain code rules (70 of 117).

## Why one model with two heads

Two models would need two encoders, so about 37 MB for two 6-layer ones against 18.7 MB for one. The five output layers
together are about 13 KB. The thing to watch is one job hurting the other: the tune scores are reported apart for that reason.

This is **not** the plan's shared CORE. Training changes the whole encoder, so this file serves Git Dailer only and another
app cannot reuse it with its own 2 MB head.

## Sizes and speed, measured without training

Random weights in the real shape, int8, one processor thread of this PC while other jobs were running:

| Word pieces | Layers | int8 file | History question (middle) | One reply candidate (middle) |
|---|---|---|---|---|
| 20,000 | 12 | 29.5 MB | 39 ms | 205 ms |
| 20,000 | 6 | 18.7 MB | 21 ms | 135 ms |
| 12,000 | 12 | 26.5 MB | 39 ms | 208 ms |

**Ranking replies while the phone rings would be too slow.** The model runs once per candidate, so `guardrails.py` first drops
everything the clock, calendar, caller and gender setting rule out: 1 to 9 candidates are left (6.9 on average). The app should:

- use the code rules alone when there is no status text, because then nothing is left for the model to decide;
- score the candidates when the user sets the status, not when a call arrives;
- fall back to the rules after 300 ms.

## Time and cost (estimate written before round 1; see the first table for round 2)

Round 1 measured: 0.19 s a step for the 6-layer model with its teacher, tune checks included; 37 minutes for the whole job.

| Step | Time |
|---|---|
| Set-up and downloads | 8-12 min |
| `full`: about 1,950 steps of 64 + 64 rows | 15-22 min, stops at 34 |
| `small`: the same with the teacher | 13-20 min, stops at 26 |
| `full-10pct`: about 650 steps | 5-8 min, stops at 15 |
| int8 checks, thresholds and scoring for three models, on the CPU | 20-30 min |
| **Total** | **about 70-90 min, Rs 110-150** |

The step time is scaled from the Statz job on the same GPU (0.37 s for 128 short rows); reply rows are longer. It was not
measured for this model. Settings: `MAX_MINUTES`, `TIMEOUT` (at most 2 h), `VOCAB`, `CANDIDATE`.

## Reading the result

The owner's bar is above 90% **and** a 95% lower bound of at least 90%. On this test set that means:

| Set | Items | Right answers needed |
|---|---|---|
| History, all | 189 | 179 (the plan's 95% target needs 180) |
| History: English / Hinglish / Hindi | 68 / 67 / 54 | 67 / 66 / 53 |
| Replies, all | 115 | 110 |
| Replies: English / Hinglish | 46 / 45 | all of them |
| Replies: Hindi | 24 | cannot be shown: even 24 of 24 gives 86.2% |

- **History best case:** `python eval.py --ceiling --testset ../../../ai-testsets/dailer` gives 186 of 189 for a model that is always
  right (person counted as right). Today's rules get 40 of 189.
- **Replies need a reviewer.** `eval.py` writes `judge-sheet.jsonl`. Fill `model_ok` and `rules_ok` with true or false, then run it
  again with `--judged`. Until then the 90% score is "NOT MEASURED".
- **The old reply test cannot show that the model helps;** `new-test/reply-status-testset.jsonl` is for that. The old one has no status text, which is the only thing the model adds to the code
  rules. Compare `model_ok` with `rules_ok`.
- **Known conflict:** 96 of its 230 acceptable texts use a male or female form ("karti hoon") and the test has no gender field. Missing
  means neutral, so the training rule calls those UNFIT. They are counted apart, and the test set was not changed.

## How the test set stays unseen

- `train.py`, `quantize.py` and `calibrate.py` only open the train, tune and tune-natural files, and stop if a row is marked held out.
- The test files sit in a separate `heldout/` folder of the package, read only by `eval.py` after the model is chosen.
- The word lists in `guardrails.py` come from general knowledge, the training templates and the gaps listed in the test README (offset -2,
  "between X and Y", spelled-out durations). They were not written from the questions. Do not tune them on the test.

## Choices that go beyond the data files

- **Extra UNFIT rows:** one per FIT row, made in memory from the same situation and another bank reply, labelled by the data's own rule.
  The file has four FIT rows for each UNFIT one, while on the phone most replies do not fit. `--unfit-share 0` turns it off.
- **Code reads the facts:** period, minutes and explicit call types are read from the text. A weekday, clock time or "last 7 days" gives
  "not understood", because the query cannot express it.
- **NONE and ABSTAIN show "not understood".** The data card sends them to today's rules, which would answer "delete all calls" with a list.
  Below the threshold the rules still answer; `eval.py` also reports the score when the app asks instead.

## For the app

Input: `input_ids` and `attention_mask` (int64) from the shipped `tokenizer.json` (SentencePiece Unigram with its own text
normaliser; do not use e5's original tokenizer). At most 64 tokens for a question and 160 for a reply. Output: raw scores
`intent`, `period`, `type`, `tags` (one row per token) and `fit`; label order is in `run.json`. Divide by the temperature in
`calibration.json` before softmax. `guardrails.py` is the specification for the Kotlin code.

## Test without a GPU

```bash
python train.py --smoke --data .. --out <folder>/l4
python train.py --smoke --data .. --out <folder>/l2 --teacher <folder>/l4 --layers 2
python quantize.py --run <folder>/l2 --data .. --check-rows 60 --rank 4
python calibrate.py --run <folder>/l2 --data .. --rows 60 --rank 4
python eval.py --run <folder>/l2 --testset ../../../ai-testsets/dailer --bank .. --out <folder>/report
```

This uses a tiny random model: its scores mean nothing, it only shows that the code runs. It needs torch, transformers,
onnx and onnxruntime.


## Round 3 (18 Dec 2026): what changed

| Change | Where |
|---|---|
| The person is looked up in the contact list by code (`find_contact`); the model reads lower-case text with `<per>`, `<period>`, `<dur>`, `<range>` marks for what code already read (`prepare`). The app must build the same text. | `guardrails.py` |
| Call type is two heads, `direction` (NULL/INCOMING/OUTGOING) and `outcome` (ANY/MISSED/REJECTED); the missed/rejected word lists (`read_outcome`) override the model. Missed and rejected win over the direction. | `common.py`, `guardrails.py` |
| The pairwise reply model (`fit` head, 160 tokens per candidate) is gone. One `status` head names the situation from the status text (48 tokens, once per status); `reply_rules.rule_replies()` then picks the replies. Below the threshold, `read_status()` as before. | `train.py`, `scoring.py`, `eval.py` |
| 2,271 more written questions (all into training) and a second author's 254 questions (`tune-natural2`): the checkpoint is chosen on these. | `data/merge_written.py`, `data/leak_check.py` |
| ONNX outputs now: `intent`, `period`, `direction`, `outcome`, `tags`, `status` (order in `run.json`). | `quantize.py` |

Checks before a run: `python test_guardrails.py --data ..` and `python test_round3.py --data ..` (no model, a few minutes).
