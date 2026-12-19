# Golden data for the Kotlin port

`gen.py` makes `core/ai/src/test/resources/heads/golden.json` (206 questions: English, Hinglish, Hindi, odd inputs) from
`reference/guardrails.py`, `reference/common.py` and `model-r2/`. `reply_rules.py` is a stub the reference imports.
Run from a folder holding copies of guardrails.py, common.py and reply_rules.py, with onnxruntime, numpy and tokenizers<0.23:

    python -I gen.py "$PWD" ../model-r2 golden.json

The shipped model is round 2 (plain text in, one call-type head), so gen.py decodes with `r2_result`, not
`guardrails.history_result` (round 3). HeadsGoldenTest checks token ids, the code readers and the decoded answer.
