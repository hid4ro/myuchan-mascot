#!/usr/bin/env python3
"""モーション素材の実測範囲と VISUAL_BOUNDS の突き合わせ（v3.9.73）。

v3.9.69 の 600 パックで、anim_browser_typing だけ正規化前の素材から
作られ、実物（0.183, 0.007, 0.815, 0.993）が VISUAL_BOUNDS
（0.2192, 0.0257, 0.7795, 0.8999）から最大 0.093 ずれていた。
パックを作り直したときに必ずこれを流して、同じずれを止める。

各素材について、全フレームの alpha>10 の和集合を取り、キャンバス比の
矩形（左 = 最小x/幅、上 = 最小y/高さ、右 = (最大x+1)/幅、
下 = (最大y+1)/高さ。MascotService.kt の値と同じ取り方）を
MascotService.kt の VISUAL_BOUNDS と比べる。

  - どれかの辺の差が --tol（既定 0.01）を超えたら失敗
  - VISUAL_BOUNDS に無い素材があれば一覧に出して失敗
  - 素材が1本も無ければ失敗

使い方:
  # 取り出し済みの素材のフォルダを調べる（パックの zip を展開したもの等）
  python3 tools/check_motion_bounds.py --dir <素材フォルダ>

  # motion_pack.json の範囲で、リリース素材から必要な分だけ取って調べる
  # （gh にログイン済みであること。トークンは表示しない）
  python3 tools/check_motion_bounds.py \
      --manifest app/app/src/main/assets/motion_pack.json \
      --asset-url <releases/assets/<id> の API URL> \
      --fetch-dir <空のフォルダ> [--names anim_browser_tap,anim_browser_read]

  --dir と --fetch-dir は一緒に使える（両方のファイルを調べる）。
  終了コード: 0 = すべて一致、1 = ずれ・対応なし・素材なし。
"""
import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import urllib.request

import numpy as np
from PIL import Image

DEFAULT_SERVICE = os.path.join(
    os.path.dirname(os.path.abspath(__file__)), "..",
    "app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt")
ALPHA_THRESHOLD = 10
ENTRY_RE = re.compile(
    r"R\.drawable\.(\w+)\s+to\s+floatArrayOf\(\s*([-0-9.]+)f\s*,\s*([-0-9.]+)f\s*,"
    r"\s*([-0-9.]+)f\s*,\s*([-0-9.]+)f\s*\)")


def parse_visual_bounds(service_path: str) -> dict:
    """MascotService.kt の `VISUAL_BOUNDS: Map<Int, FloatArray> = mapOf(...)` を読む。"""
    text = open(service_path, encoding="utf-8").read()
    start = text.find("VISUAL_BOUNDS: Map<Int, FloatArray> = mapOf(")
    if start < 0:
        raise SystemExit(f"VISUAL_BOUNDS が見つからない: {service_path}")
    # mapOf( の対応する閉じ括弧までを取る
    pos = text.index("mapOf(", start) + len("mapOf(")
    depth = 1
    end = pos
    while depth:
        c = text[end]
        if c == "(":
            depth += 1
        elif c == ")":
            depth -= 1
        end += 1
    body = text[pos:end - 1]
    bounds = {}
    for m in ENTRY_RE.finditer(body):
        bounds[m.group(1)] = tuple(float(v) for v in m.group(2, 3, 4, 5))
    if not bounds:
        raise SystemExit("VISUAL_BOUNDS の項目を1つも読めなかった")
    return bounds


def measure(path: str):
    """全フレームの alpha>THRESHOLD の和集合（キャンバス比）とフレーム情報。"""
    im = Image.open(path)
    w, h = im.size
    n = getattr(im, "n_frames", 1)
    union = np.zeros((h, w), dtype=bool)
    total_ms = 0
    for i in range(n):
        im.seek(i)
        a = np.asarray(im.convert("RGBA"))[:, :, 3]
        # duration は load（convert の中）のあとで info に入る
        total_ms += im.info.get("duration", 0) or 0
        union |= a > ALPHA_THRESHOLD
    ys, xs = np.nonzero(union)
    if len(xs) == 0:
        return None, (w, h), n, total_ms
    box = (xs.min() / w, ys.min() / h, (xs.max() + 1) / w, (ys.max() + 1) / h)
    return box, (w, h), n, total_ms


def gh_token() -> str:
    tok = os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN")
    if tok:
        return tok
    return subprocess.run(["gh", "auth", "token"], check=True, capture_output=True,
                          text=True).stdout.strip()


def fetch_from_pack(manifest_path: str, asset_url: str, out_dir: str, names) -> list:
    """motion_pack.json の offset/size で、リリース素材から1本ずつ Range 取得する。"""
    manifest = json.load(open(manifest_path, encoding="utf-8"))
    entries = manifest["files"]
    if names:
        wanted = set(names)
        entries = [e for e in entries if e["name"] in wanted]
        missing = wanted - {e["name"] for e in entries}
        if missing:
            raise SystemExit(f"マニフェストに無い名前: {sorted(missing)}")
    os.makedirs(out_dir, exist_ok=True)
    token = gh_token()
    paths = []
    for e in entries:
        path = os.path.join(out_dir, os.path.basename(e["file"]))
        if not (os.path.exists(path) and os.path.getsize(path) == e["size"]):
            req = urllib.request.Request(asset_url, headers={
                "Accept": "application/octet-stream",
                "Authorization": f"Bearer {token}",
                "Range": f"bytes={e['offset']}-{e['offset'] + e['size'] - 1}",
            })
            with urllib.request.urlopen(req) as res, open(path, "wb") as f:
                f.write(res.read())
        digest = hashlib.sha256(open(path, "rb").read()).hexdigest()
        if digest != e["sha256"]:
            raise SystemExit(f"{e['file']}: sha256 がマニフェストと違う ({digest})")
        paths.append(path)
    return paths


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--dir", help="素材（.webp/.png）が入ったフォルダ")
    ap.add_argument("--service", default=DEFAULT_SERVICE, help="MascotService.kt のパス")
    ap.add_argument("--manifest", help="motion_pack.json")
    ap.add_argument("--asset-url", help="リリース素材の API URL（releases/assets/<id>）")
    ap.add_argument("--fetch-dir", help="Range 取得した素材を置く空のフォルダ")
    ap.add_argument("--names", help="取得する素材名（カンマ区切り）。省略時は全部")
    ap.add_argument("--tol", type=float, default=0.01)
    args = ap.parse_args()

    bounds = parse_visual_bounds(args.service)
    files = []
    if args.dir:
        files += [os.path.join(args.dir, n) for n in sorted(os.listdir(args.dir))
                  if n.endswith((".webp", ".png"))]
    if args.manifest:
        if not (args.asset_url and args.fetch_dir):
            raise SystemExit("--manifest には --asset-url と --fetch-dir が要る")
        names = [n for n in (args.names or "").split(",") if n]
        files += fetch_from_pack(args.manifest, args.asset_url, args.fetch_dir, names)
    if not files:
        print("FAIL: 調べる素材が無い")
        return 1

    bad, unmapped = [], []
    for path in files:
        name = os.path.splitext(os.path.basename(path))[0]
        box, size, n, total_ms = measure(path)
        if name not in bounds:
            unmapped.append(name)
            print(f"MISSING {name}: VISUAL_BOUNDS に無い（{size[0]}x{size[1]}, {n} frames）")
            continue
        ref = bounds[name]
        if box is None:
            bad.append(name)
            print(f"FAIL    {name}: 不透明な画素が無い")
            continue
        diff = max(abs(a - b) for a, b in zip(box, ref))
        status = "ok     " if diff <= args.tol else "FAIL   "
        if diff > args.tol:
            bad.append(name)
        print(f"{status} {name}: measured=({', '.join(f'{v:.4f}' for v in box)}) "
              f"code=({', '.join(f'{v:.4f}' for v in ref)}) maxdiff={diff:.4f} "
              f"[{size[0]}x{size[1]}, {n} frames, {total_ms} ms]")
    print(f"checked {len(files)} files: {len(bad)} off by > {args.tol}, "
          f"{len(unmapped)} not in VISUAL_BOUNDS")
    if unmapped:
        print("not in VISUAL_BOUNDS: " + ", ".join(unmapped))
    return 1 if bad or unmapped else 0


if __name__ == "__main__":
    sys.exit(main())
