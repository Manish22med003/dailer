# -*- coding: utf-8 -*-
"""read_period bugs found in AI training (2026-12-20). Same cases as the app's ReadPeriodTest. Run: python -I test_read_period.py"""
import sys, types
sys.modules.setdefault("reply_rules", types.SimpleNamespace(STATUSES=[], fit=lambda *a: True))
sys.path.insert(0, __import__("os").path.dirname(__file__))
from guardrails import read_period as p

assert p("calls from day b4 yesterday") == ("DAY", -2)
assert p("calls from day before yesterday") == ("DAY", -2)
assert p("calls from yesterday") == ("DAY", -1)
assert p("calls last to last week") == ("WEEK", -2)
assert p("calls last week") == ("WEEK", -1)
assert p("pichle se pichle hafte ki calls") == ("WEEK", -2)
for w in ("parson", "parsoon", "parsun", "parso"):
    assert p(f"{w} kitni call aayi") == ("DAY", -2), w
print("ok")
