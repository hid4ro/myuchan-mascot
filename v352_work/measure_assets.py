#!/usr/bin/env python3
"""v3.5.2: 全アニメ素材のキャラ描画サイズ/アンカーを計測する。

各フレームについて alpha>10 の外接矩形を求め、素材ごとに
- 中央値フレーム高さ (median height)
- 下端 (bottom) の中央値
- 中心X (center x) の中央値
- 全フレーム和集合 bbox
を集計する。基準は anim_idle_main。
"""
import json
import os
import statistics
import sys

from PIL import Image

RES_DIR = os.path.expanduser(
    "~/workspace/mascot-apk/app/app/src/main/res/drawable-nodpi"
)
ALPHA_TH = 10


def frame_bbox(im: Image.Image):
    alpha = im.getchannel("A")
    # threshold: alpha > ALPHA_TH -> 255
    mask = alpha.point(lambda a: 255 if a > ALPHA_TH else 0)
    return mask.getbbox()


def measure(path: str):
    im = Image.open(path)
    n = getattr(im, "n_frames", 1)
    heights, bottoms, cxs = [], [], []
    durations = []
    union = None
    for i in range(n):
        im.seek(i)
        durations.append(im.info.get("duration", 0))
        frame = im.convert("RGBA")
        bb = frame_bbox(frame)
        if bb is None:
            continue
        l, t, r, b = bb
        heights.append(b - t)
        bottoms.append(b)
        cxs.append((l + r) / 2.0)
        if union is None:
            union = [l, t, r, b]
        else:
            union[0] = min(union[0], l)
            union[1] = min(union[1], t)
            union[2] = max(union[2], r)
            union[3] = max(union[3], b)
    return {
        "frames": n,
        "canvas": list(im.size),
        "median_height": statistics.median(heights),
        "median_bottom": statistics.median(bottoms),
        "median_cx": statistics.median(cxs),
        "min_height": min(heights),
        "max_height": max(heights),
        "min_bottom": min(bottoms),
        "max_bottom": max(bottoms),
        "union": union,
        "durations_ms_total": sum(durations),
        "duration_first": durations[0] if durations else 0,
    }


def main():
    files = sorted(f for f in os.listdir(RES_DIR) if f.startswith("anim_") and f.endswith(".webp"))
    result = {}
    for f in files:
        result[f] = measure(os.path.join(RES_DIR, f))
        r = result[f]
        print(
            f"{f:34s} frames={r['frames']:4d} medH={r['median_height']:7.1f} "
            f"medB={r['median_bottom']:7.1f} medCX={r['median_cx']:7.1f} "
            f"union={r['union']} total={r['durations_ms_total']}ms"
        )
    ref = result["anim_idle_main.webp"]
    print("\n--- vs idle_main (H=%.1f B=%.1f CX=%.1f) ---" % (
        ref["median_height"], ref["median_bottom"], ref["median_cx"]))
    for f, r in result.items():
        s = ref["median_height"] / r["median_height"]
        db = ref["median_bottom"] - r["median_bottom"]
        dcx = ref["median_cx"] - r["median_cx"]
        print(f"{f:34s} scale_needed={s:6.3f} bottom_off={db:+7.1f} cx_off={dcx:+7.1f}")
    with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "measure_v352.json"), "w") as fh:
        json.dump(result, fh, indent=1)


if __name__ == "__main__":
    main()
