#!/usr/bin/env python3
"""anim_drag_release のトリム＋リフィットをやり直す。

初回 refit_assets.py では座り区間（74..124）の中央値を使ったが、同区間の
前半（74..96）は着地後の「潰れ」姿勢で、寸法が汚染されていた（中央値
高さ 533）。正しい基準は最終的に落ち着いた座り姿勢（104..124:
高さ 577 / 下端 661 / 中心 375）。

変換: 一様スケール s=675.8/577 ＋ 平行移動（最終姿勢の下端→698.2、
中心→400）。ぶら下がり区間のフレームは変換後にキャンバスより大きく
なるため、そのフレームだけ最小限の追加縮小で収める（アンカーは
変換後の下端と中心）。速い揺れの最中のため視認できない。
"""
import json
import os

from PIL import Image

WORK = os.path.expanduser("~/workspace/mascot-apk/v352_work")
RES = os.path.expanduser(
    "~/workspace/mascot-apk/app/app/src/main/res/drawable-nodpi/anim_drag_release.webp"
)
BACKUP = os.path.join(WORK, "assets_backup_v351/anim_drag_release.webp")
CANVAS_W, CANVAS_H = 780, 779
H_REF, B_REF, CX_REF = 675.8, 698.2, 400.0
TRIM_START = 58
SIT_FROM, SIT_TO = 104, 125  # 元フレーム番号での最終座り区間


def bbox_of(im):
    mask = im.getchannel("A").point(lambda a: 255 if a > 10 else 0)
    return mask.getbbox()


def load_frames(path):
    im = Image.open(path)
    frames, durs = [], []
    for i in range(im.n_frames):
        im.seek(i)
        frames.append(im.convert("RGBA"))
        d = im.info.get("duration", 42)
        durs.append(42 if not d else int(d))
    return frames, durs


def main():
    frames, durs = load_frames(BACKUP)
    # 最終座り区間の中央値
    hs, bs, cxs = [], [], []
    for i in range(SIT_FROM, SIT_TO):
        bb = bbox_of(frames[i])
        hs.append(bb[3] - bb[1])
        bs.append(bb[3])
        cxs.append((bb[0] + bb[2]) / 2.0)
    hs.sort(); bs.sort(); cxs.sort()
    sh, sb, scx = hs[len(hs) // 2], bs[len(bs) // 2], cxs[len(cxs) // 2]
    s = H_REF / sh
    dx = CX_REF - scx * s
    dy = B_REF - sb * s
    print(f"sit stats h={sh} b={sb} cx={scx} -> s={s:.4f} dx={dx:.1f} dy={dy:.1f}")

    frames = frames[TRIM_START:]
    durs = durs[TRIM_START:]
    out = []
    fit_frames = 0
    min_k = 1.0
    for fr in frames:
        w, h = fr.size
        resized = fr.resize((max(1, round(w * s)), max(1, round(h * s))), Image.LANCZOS)
        bb = bbox_of(resized)
        ox, oy = round(dx), round(dy)
        if bb:
            bw, bh = bb[2] - bb[0], bb[3] - bb[1]
            if bh > CANVAS_H or bw > CANVAS_W:
                # キャンバスに収まらないフレーム: 最小限の追加縮小。
                # アンカーは変換後の下端・中心（収まる範囲で）。
                k = min(CANVAS_H / bh, CANVAS_W / bw)
                min_k = min(min_k, k)
                fit_frames += 1
                resized2 = resized.resize(
                    (max(1, round(resized.width * k)), max(1, round(resized.height * k))),
                    Image.LANCZOS,
                )
                bb2 = bbox_of(resized2)
                target_bottom = min(bb[3] + oy, CANVAS_H)
                target_cx = (bb[0] + bb[2]) / 2.0 + ox
                nx = round(target_cx - (bb2[0] + bb2[2]) / 2.0)
                ny = round(target_bottom - bb2[3])
                nx = max(-bb2[0], min(nx, CANVAS_W - bb2[2]))
                ny = max(-bb2[1], min(ny, CANVAS_H - bb2[3]))
                canvas = Image.new("RGBA", (CANVAS_W, CANVAS_H), (0, 0, 0, 0))
                canvas.paste(resized2, (nx, ny), resized2)
                out.append(canvas)
                continue
            gx = gy = 0
            if bb[0] + ox < 0:
                gx = -(bb[0] + ox)
            elif bb[2] + ox > CANVAS_W:
                gx = CANVAS_W - (bb[2] + ox)
            if bb[1] + oy < 0:
                gy = -(bb[1] + oy)
            elif bb[3] + oy > CANVAS_H:
                gy = CANVAS_H - (bb[3] + oy)
            canvas = Image.new("RGBA", (CANVAS_W, CANVAS_H), (0, 0, 0, 0))
            canvas.paste(resized, (ox + gx, oy + gy), resized)
            out.append(canvas)
        else:
            out.append(Image.new("RGBA", (CANVAS_W, CANVAS_H), (0, 0, 0, 0)))

    out[0].save(
        RES, format="WEBP", save_all=True, append_images=out[1:],
        duration=durs, loop=0, lossless=True,
    )
    record = {
        "sit_stats": [sh, sb, scx], "s": round(s, 4),
        "dx": round(dx, 1), "dy": round(dy, 1),
        "trim_from": TRIM_START, "frames": len(out),
        "total_ms": sum(durs), "fit_frames": fit_frames,
        "min_extra_scale": round(min_k, 4),
    }
    with open(os.path.join(WORK, "refit_release_fix.json"), "w") as fp:
        json.dump(record, fp, ensure_ascii=False, indent=1)
    print(record)


if __name__ == "__main__":
    main()
