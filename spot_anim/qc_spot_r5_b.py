#!/usr/bin/env python
"""QC driver for r5 take3/take4, reusing qc_spot_r5 functions."""
import json, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qc_spot_r5 as Q

BASE = Q.BASE
out = {}; golds_all = {}
for tag in ["r5_take3", "r5_take4"]:
    d = os.path.join(BASE, f"{tag}_frames")
    files = Q.frame_files(d)
    res, golds = Q.analyze(d, files)
    golds_all[tag] = golds
    Q.make_sheets(d, files, tag)
    out[tag] = res
    print(tag, json.dumps(res, ensure_ascii=False, indent=1), flush=True)
with open(os.path.join(BASE, "qc_numbers_r5_b.json"), "w") as fh:
    json.dump(out, fh, ensure_ascii=False, indent=1)
with open(os.path.join(BASE, "qc_gold_r5_b.json"), "w") as fh:
    json.dump(golds_all, fh, ensure_ascii=False)
