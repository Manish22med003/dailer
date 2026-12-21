# Round 5 rules: reference for the Kotlin port

Python reference from the round 5 training run (21 Dec 2026). The round 4 misses were mostly
contact matching, not the model, so these rules matter more than the model file.

Port into the app's `HeadsGuardrails` (Kotlin), with a failing unit test first for each rule:

1. **Contact matching** (`guardrails.py`): titles and honorifics (Dr, doctor, ji, sir, bhaiya, didi...)
   are stripped before matching; relation words (mummy, papa, bhai, wife...) map to the saved contact;
   longest label first; the old "Dr." bug is fixed.
2. **Owner rule (21 Dec):** if the question says "doctor" / "doctor sahab" and the phone has
   **exactly one** contact saved as "Dr. ...", use that contact. With 0 or 2+, ask as today.
3. **Time words**: "day before yesterday", "last to last week", "parson" (cloud fix fb07210, ported here).
4. **Reply threshold** (`calibrate.py`): replies below the calibrated confidence fall back to the rules.

Do not tune on the held-out test; it stays on the owner PC. The round 5 model ships only after it
passes 95% there and on a fresh test set.
