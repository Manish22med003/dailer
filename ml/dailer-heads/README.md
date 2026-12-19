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
