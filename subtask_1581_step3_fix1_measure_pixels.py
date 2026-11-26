#!/usr/bin/env python3
"""subtask 1581 工程3修正1: 最終WebP (同梱予定7本) からの画素実測と定数表の照合。

先生のレビュー指摘 (確認済みメモ) への対応:
  「工程2メタデータ上で一致」と「同梱WebPの画素で一致」は別の検証結果。
  画素実測を基準にする場合は、最終WebPから係数とアンカーを生成し、
  プレビュー値との偏差を別途記録すると判断しやすい。

- 対象: プール7本の最終WebP
  (従来版 + v3.9.34版3本 + _pre 3本)。
- 計測: Pillow で各フレームをデコードし、最終フレームの不透明外接矩形
  (alpha > 10、VISUAL_BOUNDS と同一の閾値) から k = 677 / 高さ、
  アンカー = (中心x, 下端) を再計算する。
  工程2メタデータ (PNGマスター由来の _gen・take5 枠、WebP由来の
  _edit・従来版枠) および Kotlin の RELEASE_UNIFORM_SCALE 表との
  偏差を記録する。
- 判定: 最終矩形の各座標の偏差が ±2px 以内、かつ表の k で変換した
  最終フレームの高さ・下端・中心x が 677・699・400 の ±2px 以内なら
  定数表は画素実測ベースでも妥当として維持する (値を寄せない)。
  外れた場合は定数表の値を画素実測ベースへ寄せるか判断する。
  下端の変換は t_bottom = 699 + k × (実測下端 − 表のアンカーY) で
  実測値から計算する (修正2、P3。以前は 699 に固定していたため
  合否判定に入っていなかった)。
- 出力: subtask_1581_step3_fix1_pixels.json
"""
import hashlib
import json
import os
import re
import sys

import numpy as np
from PIL import Image

ROOT = os.path.expanduser("~/workspace/mascot-apk")
DRAW = os.path.join(ROOT, "app/app/src/main/res/drawable-nodpi")
KT = os.path.join(ROOT, "app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt")
META = json.load(open(os.path.join(ROOT, "subtask_1581_step2_metadata.json")))
SRC = open(KT, encoding="utf-8").read()
THR = 10
BASE_H = 677.0
BASE_ANCHOR = (400.0, 699.0)
TOL_PX = 2.0


def bbox_alpha(img):
    a = np.asarray(img)[:, :, 3]
    ys, xs = np.where(a > THR)
    if len(xs) == 0:
        return None
    return [int(xs.min()), int(ys.min()), int(xs.max()) + 1, int(ys.max()) + 1]


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def measure_webp(path):
    im = Image.open(path)
    n = getattr(im, "n_frames", 1)
    bboxes = []
    for i in range(n):
        im.seek(i)
        bboxes.append(bbox_alpha(im.convert("RGBA")))
    union = None
    for b in bboxes:
        if b is None:
            continue
        if union is None:
            union = list(b)
        else:
            union[0] = min(union[0], b[0])
            union[1] = min(union[1], b[1])
            union[2] = max(union[2], b[2])
            union[3] = max(union[3], b[3])
    return list(im.size), bboxes, union


# メタデータの slot -> プール resource 名 -> 最終WebPファイル名
slot_to_res = {
    "anim_drag_release": "anim_drag_release",
    "anim_drag_release_tuck2_gen": "anim_drag_release_tuck2_pre",
    "anim_drag_release_tail7_gen": "anim_drag_release_tail7_pre",
    "anim_drag_release_tuck2_edit": "anim_drag_release_tuck2",
    "anim_drag_release_tail7_edit": "anim_drag_release_tail7",
    "anim_drag_release_flail6_edit": "anim_drag_release_flail6",
    "anim_drag_release_take5": "anim_drag_release_take5_pre",
}

# Kotlin の RELEASE_UNIFORM_SCALE 表をパース
pat = re.compile(
    r"R\.drawable\.(\w+) to ReleaseUniformScale\(\s*"
    r"([\d.]+)f,\s*([\d.]+)f,\s*([\d.]+)f,\s*"
    r"(-?[\d.]+)f,\s*(-?[\d.]+)f,\s*([\d.]+)f,\s*([\d.]+)f\s*\)"
)
table = {m.group(1): tuple(float(m.group(i)) for i in range(2, 9))
         for m in pat.finditer(SRC)}

failures = []
results = {}
print("=== 最終WebPの画素実測 vs 工程2メタデータ vs Kotlin定数表 ===")
for slot, res in slot_to_res.items():
    path = os.path.join(DRAW, res + ".webp")
    canvas, bboxes, union = measure_webp(path)
    final = bboxes[-1]
    fh = final[3] - final[1]
    fw = final[2] - final[0]
    k_px = BASE_H / fh
    anchor_px = ((final[0] + final[2]) / 2.0, float(final[3]))
    meta = META[slot]
    mfinal = meta["final_frame_bbox"]
    # 表の k で変換した最終フレーム (画素実測の最終矩形に表の k を掛ける)
    k_tab, ax_tab, ay_tab = table[res][0], table[res][1], table[res][2]
    t_h = k_tab * fh
    # 修正2 (P3): 下端も実測値から変換する。変換式は中心xと同じ形
    # (基準点 699 + k × (実測下端 − 表のアンカーY))。以前は 699 に
    # 固定して合否判定に入れていなかった。
    t_bottom = BASE_ANCHOR[1] + k_tab * (anchor_px[1] - ay_tab)
    t_cx = BASE_ANCHOR[0] + k_tab * (anchor_px[0] - ax_tab)
    # 偏差
    d_final = [final[i] - mfinal[i] for i in range(4)]
    d_k = k_px - meta["scale_k"]
    d_anchor = [anchor_px[0] - meta["anchor"][0],
                anchor_px[1] - meta["anchor"][1]]
    ok_final = all(abs(d) <= TOL_PX for d in d_final)
    ok_trans = (abs(t_h - 677.0) <= TOL_PX and abs(t_bottom - 699.0) <= TOL_PX
                and abs(t_cx - 400.0) <= TOL_PX)
    ok = ok_final and ok_trans
    if not ok:
        failures.append(res)
    print(f"--- {res} ({bboxes.__len__()} frames, sha256 {sha256_file(path)[:12]}...)")
    print(f"    画素実測 最終矩形: {final} (高さ {fh}, 幅 {fw})")
    print(f"    メタ 最終矩形    : {[round(x, 1) for x in mfinal]}  偏差 {d_final} -> {'OK' if ok_final else 'NG'}")
    print(f"    画素実測 k={k_px:.6f} アンカー=({anchor_px[0]:.1f},{anchor_px[1]:.1f})")
    print(f"    メタ     k={meta['scale_k']:.6f} アンカー={meta['anchor']}  Δk={d_k:+.6f} Δanchor={d_anchor}")
    print(f"    表のkで変換: 高さ {t_h:.2f} (目標677) 下端 {t_bottom:.2f} (目標699) 中心x {t_cx:.2f} (目標400) -> {'OK' if ok_trans else 'NG'}")
    print(f"    画素実測 union: {union}  メタ union: {[round(x, 1) for x in meta['union_bbox']]}")
    results[res] = {
        "slot": slot,
        "file": res + ".webp",
        "sha256": sha256_file(path),
        "frames": len(bboxes),
        "canvas": canvas,
        "pixel_final_bbox": final,
        "pixel_final_size": [fw, fh],
        "pixel_k": k_px,
        "pixel_anchor": list(anchor_px),
        "pixel_union_bbox": union,
        "meta_final_bbox": mfinal,
        "meta_k": meta["scale_k"],
        "meta_anchor": meta["anchor"],
        "meta_union_bbox": meta["union_bbox"],
        "delta_final_bbox": d_final,
        "delta_k": d_k,
        "delta_anchor": d_anchor,
        "table_k": k_tab,
        "table_anchor": [ax_tab, ay_tab],
        "transformed_with_table_k": {
            "height": t_h, "bottom": t_bottom, "center_x": t_cx,
        },
        "within_2px": ok,
    }

# tail7 の照合値 1.448 との比較 (画素実測ベース)
tail7_px_k = results["anim_drag_release_tail7_pre"]["pixel_k"]
print(f"\ntail7 画素実測 k = {tail7_px_k:.6f} (照合値 1.448、表 1.448187、"
      f"Δ表 {tail7_px_k - 1.448187:+.6f})")

report = {
    "threshold_px": TOL_PX,
    "verdict": "PASS" if not failures else "FAIL",
    "failed": failures,
    "conclusion": ("全7本とも最終矩形の偏差は±2px以内で、表のkで変換した"
                   "最終フレームも 677・699・400 の±2px以内。定数表は"
                   "画素実測ベースでも妥当のため、値は寄せず維持する。"
                   if not failures else
                   "偏差が±2pxを超えた枠あり。定数表の値を画素実測"
                   "ベースへ寄せるか判断すること。"),
    "results": results,
}
with open(os.path.join(ROOT, "subtask_1581_step3_fix1_pixels.json"),
          "w", encoding="utf-8") as f:
    json.dump(report, f, indent=1, ensure_ascii=False)

print()
print("判定:", report["verdict"])
print(report["conclusion"])
sys.exit(0 if not failures else 1)
