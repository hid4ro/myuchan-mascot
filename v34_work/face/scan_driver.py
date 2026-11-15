#!/usr/bin/env python3
"""Incremental driver: scans each asset and writes per-asset JSON at once."""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from scan_notches import scan

OUTDIR = os.path.expanduser("~/workspace/mascot-apk/v34_work/face/scan_parts")

def main():
    os.makedirs(OUTDIR, exist_ok=True)
    for fn in sys.argv[1:]:
        asset = fn[len("mascot_"):-len("_transparent.webp")]
        part = os.path.join(OUTDIR, asset + ".json")
        if os.path.exists(part):
            print("skip (done)", asset, flush=True)
            continue
        r = scan(fn)
        with open(part, "w") as fh:
            json.dump({asset: r}, fh, indent=1)
        print(f"{asset}: cands={len(r['candidates'])} clusters={len(r['clusters'])}", flush=True)
    print("ALL DONE", flush=True)

if __name__ == "__main__":
    main()
