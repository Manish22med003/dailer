# Git Dailer on-device AI heads (replaces the Qwen3-0.6B download)

Trained by GIANT ROCK on Google Cloud. One ONNX file (int8, about 19 MB): multilingual-e5-small cut to
6 layers and a 20,000-word vocabulary, with heads for call-history questions (intent, period, call type,
name / min / max tags) and reply picking. MIT base model.

- `model-r2/`: round 2 (17 Dec 2026). Verify with `sha256sum -c SHA256SUMS`.
- Held-out test: call-history questions 134/189 (70.9%). Target 95% (Wilson lower bound >= 90%).
  Until then the rules parser stays the safety net: the model answers only above its calibrated threshold.
- `reference/guardrails.py` is the specification for the Kotlin code; `reference/common.py` shows the
  input text the model expects (`prepare`); `reference/README.md` explains inputs, outputs and calibration.
- Newer rounds are published at https://models.giantrock.org/dailer/manifest.json; a model update needs
  no new APK. The held-out test set is never in this repo.

## Round 6 (23 Dec 2026): owner-approved BETA
- `model-r6/`: same architecture and size class as round 2 (int8 ONNX, about 19 MB). Verify with `sha256sum -c SHA256SUMS`.
- Held-out scores (app path: code rules + model + calibrated threshold):
  call history 179/189 = 94.7% (Wilson low 90.5%); fresh history set 228/242 = 94.2% (low 90.5%);
  best reply with a status text 103/117 = 88.0% (low 80.9%). Below the 95% gate: shipped as a beta on the owner's decision.
- Weak spots: staying silent when it should on replies (6 of 33), tricky status texts (11/16), misspelt (20/24).
- `reference-r6/`: guardrails.py adds (a) "doctor" / "doctor sahab" / "डॉक्टर साहब" / "dr" alone = the one contact saved with a
  Dr/Doctor/डॉ title (0 or 2+ -> ask), (b) "Dr X" prefers the doctor-titled contact, and Pandey = पांडे, Singh = सिंह.
  The doctor rules match app 1.5.1; the two spelling rules still need the Kotlin port. common.py `prepare()` is the input format
  the round 3+ models expect: the app needs this port before it can read model-r6.
- Publish order: app version with the prepare() port first, then models.giantrock.org/dailer/r6/ and a manifest bump with
  min_app_version = that version.
