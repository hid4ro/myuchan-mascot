#!/usr/bin/env python3
"""v3.3 納品前QC: v3.2 APK と v3.3 APK の内蔵アニメ素材27本の MD5・サイズ比較。"""
import hashlib
import sys
import zipfile

OLD = "/home/hatch/workspace/your_files/myuchan_mascot_v32.apk"
NEW = "/home/hatch/workspace/your_files/myuchan_mascot_v33.apk"


def asset_map(path):
    result = {}
    with zipfile.ZipFile(path) as z:
        for info in z.infolist():
            name = info.filename
            if "anim_" in name and (name.endswith(".webp") or name.endswith(".png")):
                data = z.read(name)
                result[name] = (len(data), hashlib.md5(data).hexdigest())
    return result


old = asset_map(OLD)
new = asset_map(NEW)
print(f"v3.2 assets: {len(old)}, v3.3 assets: {len(new)}")
mismatch = 0
for name in sorted(set(old) | set(new)):
    o, n = old.get(name), new.get(name)
    if o != n:
        mismatch += 1
        print(f"MISMATCH {name}: v3.2={o} v3.3={n}")
print(f"total compared: {len(set(old) | set(new))}, mismatches: {mismatch}")
sys.exit(1 if mismatch or len(new) != 27 else 0)
