#!/usr/bin/env python3
"""各素材の先頭フレーム付近（生成の基準ポーズ）の bbox を計測する。"""
import os

from PIL import Image

RES_DIR = os.path.expanduser(
    "~/workspace/mascot-apk/app/app/src/main/res/drawable-nodpi"
)


def bbox_of(im):
    mask = im.getchannel("A").point(lambda a: 255 if a > 10 else 0)
    return mask.getbbox()


def main():
    files = sorted(f for f in os.listdir(RES_DIR) if f.startswith("anim_") and f.endswith(".webp"))
    for f in files:
        im = Image.open(os.path.join(RES_DIR, f))
        n = getattr(im, "n_frames", 1)
        # 先頭3フレームと末尾3フレームの平均（ピンポン素材は両端が基準ポーズ）
        idxs = [0, 1, 2, n - 3, n - 2, n - 1]
        hs, bs, cxs, ts = [], [], [], []
        for i in idxs:
            im.seek(i)
            bb = bbox_of(im.convert("RGBA"))
            if bb:
                hs.append(bb[3] - bb[1])
                bs.append(bb[3])
                ts.append(bb[1])
                cxs.append((bb[0] + bb[2]) / 2.0)
        k = len(hs)
        print(
            f"{f:34s} H0={sum(hs)/k:7.1f} B0={sum(bs)/k:7.1f} T0={sum(ts)/k:6.1f} CX0={sum(cxs)/k:7.1f}"
        )


if __name__ == "__main__":
    main()
