#!/usr/bin/env python3
"""v3.5.2 素材の共通基準リフィット＋離し素材の冒頭トリム。

方針（計測に基づく）:
- 基準は待機素材 anim_idle_main の基準ポーズ（先頭/末尾フレーム平均）:
  H_ref=675.8, B_ref=698.2, CX_ref=400.0（canvas 780x779）。
- 標準素材は H0（基準ポーズ高さ）からスケール s=H_ref/H0 を求め、
  基準ポーズの下端・中心が基準に一致するよう平行移動する。
  しきい値（|s-1|>0.004 or |dy|>3 or |dx|>3）を超えた素材だけ再エンコードする。
- anim_drag_release は冒頭の静止区間（フレーム 0..57）をカットし、
  残り（58..124）の座り区間（元 74..124）の寸法からスケールとアンカーを決める。
  変換後にキャンバスからはみ出すフレームは、そのフレームだけ最小限
  平行移動して収める（オーバーフローガード。速い揺れの最下点でのみ発動）。
- anim_drag_grab / anim_drag_move は v3.5.1 以降コード未使用で、
  ぶら下がりポーズは座り基準へ拡大するとキャンバスに収まらないため対象外。
- 元素材は assets_backup_v351/ へ退避してから上書きする。
"""
import json
import os
import shutil

from PIL import Image

WORK = os.path.expanduser("~/workspace/mascot-apk/v352_work")
RES_DIR = os.path.expanduser(
    "~/workspace/mascot-apk/app/app/src/main/res/drawable-nodpi"
)
BACKUP = os.path.join(WORK, "assets_backup_v351")
CANVAS_W, CANVAS_H = 780, 779
H_REF, B_REF, CX_REF = 675.8, 698.2, 400.0
RELEASE_TRIM_START = 58  # これより前をカット
RELEASE_SIT_FROM = 74    # 元フレーム番号で座り区間の開始


def bbox_of(im):
    mask = im.getchannel("A").point(lambda a: 255 if a > 10 else 0)
    return mask.getbbox()


def load_frames(path):
    im = Image.open(path)
    n = getattr(im, "n_frames", 1)
    frames, durs = [], []
    for i in range(n):
        im.seek(i)
        frames.append(im.convert("RGBA"))
        d = im.info.get("duration", 42)
        durs.append(42 if not d else int(d))
    return frames, durs


def ref_pose_stats(frames):
    idxs = [0, 1, 2, len(frames) - 3, len(frames) - 2, len(frames) - 1]
    hs, bs, cxs = [], [], []
    for i in idxs:
        bb = bbox_of(frames[i])
        hs.append(bb[3] - bb[1])
        bs.append(bb[3])
        cxs.append((bb[0] + bb[2]) / 2.0)
    k = len(hs)
    return sum(hs) / k, sum(bs) / k, sum(cxs) / k


def segment_stats(frames, lo, hi):
    hs, bs, cxs = [], [], []
    for i in range(lo, min(hi, len(frames))):
        bb = bbox_of(frames[i])
        hs.append(bb[3] - bb[1])
        bs.append(bb[3])
        cxs.append((bb[0] + bb[2]) / 2.0)
    hs.sort()
    bs.sort()
    cxs.sort()
    m = len(hs) // 2
    return hs[m], bs[m], cxs[m]


def transform_frames(frames, s, dx, dy):
    out = []
    guard_max = 0
    for fr in frames:
        w, h = fr.size
        nw, nh = max(1, round(w * s)), max(1, round(h * s))
        resized = fr.resize((nw, nh), Image.LANCZOS) if s != 1.0 else fr
        ox, oy = round(dx), round(dy)
        bb = bbox_of(resized)
        gx = gy = 0
        if bb:
            if bb[0] + ox < 0:
                gx = -(bb[0] + ox)
            elif bb[2] + ox > CANVAS_W:
                gx = CANVAS_W - (bb[2] + ox)
            if bb[1] + oy < 0:
                gy = -(bb[1] + oy)
            elif bb[3] + oy > CANVAS_H:
                gy = CANVAS_H - (bb[3] + oy)
            guard_max = max(guard_max, abs(gx), abs(gy))
        canvas = Image.new("RGBA", (CANVAS_W, CANVAS_H), (0, 0, 0, 0))
        canvas.paste(resized, (ox + gx, oy + gy), resized)
        out.append(canvas)
    return out, guard_max


def save_webp(path, frames, durs):
    frames[0].save(
        path,
        format="WEBP",
        save_all=True,
        append_images=frames[1:],
        duration=durs,
        loop=0,
        lossless=True,
    )


def main():
    os.makedirs(BACKUP, exist_ok=True)
    report = {}
    files = sorted(
        f for f in os.listdir(RES_DIR) if f.startswith("anim_") and f.endswith(".webp")
    )
    for name in files:
        path = os.path.join(RES_DIR, name)
        frames, durs = load_frames(path)
        if name == "anim_drag_release.webp":
            sh, sb, scx = segment_stats(frames, RELEASE_SIT_FROM, len(frames))
            s = H_REF / sh
            dx = CX_REF - scx * s
            dy = B_REF - sb * s
            frames = frames[RELEASE_TRIM_START:]
            durs = durs[RELEASE_TRIM_START:]
            out, guard = transform_frames(frames, s, dx, dy)
            shutil.copy2(path, os.path.join(BACKUP, name))
            save_webp(path, out, durs)
            report[name] = {
                "action": "trim+refit",
                "trim_from": RELEASE_TRIM_START,
                "sit_stats": [sh, sb, scx],
                "s": round(s, 4), "dx": round(dx, 1), "dy": round(dy, 1),
                "guard_max_px": guard,
                "total_ms": sum(durs),
                "frames": len(out),
            }
            continue
        if name in ("anim_drag_grab.webp", "anim_drag_move.webp"):
            report[name] = {"action": "skip (unused in code; dangle pose)"}
            continue
        h0, b0, cx0 = ref_pose_stats(frames)
        s = H_REF / h0
        dx = CX_REF - cx0 * s
        dy = B_REF - b0 * s
        if abs(s - 1.0) > 0.004 or abs(dy) > 3 or abs(dx) > 3:
            out, guard = transform_frames(frames, s, dx, dy)
            shutil.copy2(path, os.path.join(BACKUP, name))
            save_webp(path, out, durs)
            report[name] = {
                "action": "refit",
                "h0": round(h0, 1), "b0": round(b0, 1), "cx0": round(cx0, 1),
                "s": round(s, 4), "dx": round(dx, 1), "dy": round(dy, 1),
                "guard_max_px": guard,
            }
        else:
            report[name] = {
                "action": "skip (within tolerance)",
                "h0": round(h0, 1), "b0": round(b0, 1),
                "s": round(s, 4), "dy": round(dy, 1),
            }
    with open(os.path.join(WORK, "refit_report.json"), "w") as fp:
        json.dump(report, fp, ensure_ascii=False, indent=1)
    for k, v in report.items():
        if v["action"] != "skip (within tolerance)":
            print(k, v)
    print("done")


if __name__ == "__main__":
    main()
