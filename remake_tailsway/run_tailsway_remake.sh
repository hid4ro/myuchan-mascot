#!/bin/bash
# Tailsway remake take2 transparency conversion.
# Same pipeline as browser redraw r3 (rembg_generic -> assemble_variants ->
# feather_stage2b -> unify_variants, dark preview 43,42,49, 83ms).
# All outputs stay inside remake_tailsway/; canonical assets untouched.
set -u
RT=~/workspace/mascot-apk/remake_tailsway
PY=~/workspace/ds-venv/bin/python
BASE=$RT/frames_tailsway_remake
OUT=mascot_idle_tailsway_remake_transparent.webp
PREV=mascot_idle_tailsway_remake_transparent_darkbg.webp

n=$(ls "$BASE/raw" | wc -l)
echo "raw frames: $n"
[ "$n" -eq 120 ] || { echo "EXTRACT COUNT WRONG"; exit 1; }

echo "===== $BASE -> $OUT ====="
$PY "$RT/pipeline/rembg_generic.py" "$BASE" || { echo "REMBG FAILED"; exit 1; }
$PY "$RT/pipeline/assemble_variants.py" "$BASE"
nfin=$(ls "$BASE/final" 2>/dev/null | wc -l)
echo "final frames: $nfin"
[ "$nfin" -eq 120 ] || { echo "ASSEMBLE INCOMPLETE"; exit 1; }
rm -rf "$BASE/final_feathered"
$PY "$RT/pipeline/feather_stage2b.py" "$BASE" || { echo "FEATHER FAILED"; exit 1; }
$PY "$RT/pipeline/unify_variants_local.py" "$BASE" "$OUT" "$PREV" "43,42,49" 83 || { echo "UNIFY FAILED"; exit 1; }
echo "===== DONE $BASE ====="
