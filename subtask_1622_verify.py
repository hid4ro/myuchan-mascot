#!/usr/bin/env python3
"""subtask 1622 構造検証: 元の隅への戻りが全てスライド経路かを確認する。

検査対象: app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt
- (1) onConfigurationChanged: 回転後の置き直しが slideToCorner で、
      moveOverlayTo を含まないこと
- (2) refreshImeDrivenLayout: 元の隅への再配置が slideToCorner のみで、
      moveOverlayTo を含まないこと（従来は上の隅・X方向のずれで瞬間移動）
- (3) moveOverlayTo の残存呼び出しは、初回表示 (showOverlay) と
      スライド到着時の微調整 (finishSlideToCorner) の2か所だけであること
- (4) slideDurationMs が 180〜340ms に収まること（v3.9.6 の体感）
- (5) IME避難・避難中追随・復帰の3経路が引き続き slideToCorner +
      useImeEvacVariant=true であること（IME到着リリースの識別子維持）
- (6) slideToCorner のシグネチャ（temporary / useImeEvacVariant）が
      変わっていないこと

使い方: python3 subtask_1622_verify.py
終了コード 0 = 全件合格。
"""
import re
import sys

SRC = "app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt"

failures = []


def check(name, ok, detail=""):
    print(("PASS " if ok else "FAIL ") + name + (f" ({detail})" if detail else ""))
    if not ok:
        failures.append(name)


def func_region(lines, start_marker, end_markers):
    """start_marker を含む行から、次の end_markers のいずれかを含む行の直前まで。"""
    start = next(i for i, l in enumerate(lines) if start_marker in l)
    end = len(lines)
    for i in range(start + 1, len(lines)):
        if any(m in lines[i] for m in end_markers):
            end = i
            break
    return start, end, lines[start:end]


def enclosing_func(lines, lineno):
    """lineno (0-based) を含む最も近い上位の private fun / override fun を返す。"""
    for i in range(lineno, -1, -1):
        m = re.search(r"(private fun|override fun)\s+(\w+)", lines[i])
        if m:
            return m.group(2)
    return "?"


def main():
    with open(SRC, encoding="utf-8") as f:
        text = f.read()
    lines = text.splitlines()

    # (1) onConfigurationChanged
    _, _, region = func_region(
        lines,
        "override fun onConfigurationChanged",
        ["// ---------- 吹き出しの入口"],
    )
    body = "\n".join(region)
    check(
        "(1a) 回転後の置き直しが slideToCorner(displayCorner) である",
        "slideToCorner(displayCorner, horizontalFirst = false)" in body,
    )
    check("(1b) onConfigurationChanged に moveOverlayTo が残っていない",
          "moveOverlayTo" not in body.replace(
              "スライド経路で滑らかに戻す（従来は moveOverlayTo の瞬間移動", ""))

    # (2) refreshImeDrivenLayout
    _, _, region = func_region(
        lines,
        "private fun refreshImeDrivenLayout",
        ["private fun isAuxMoving"],
    )
    body = "\n".join(region)
    check(
        "(2a) IME駆動の再配置が slideToCorner(corner) のみである",
        "slideToCorner(corner, horizontalFirst = false)" in body,
    )
    # コメント中の言及を除いて moveOverlayTo の呼び出しが無いこと
    calls = [l for l in region
             if "moveOverlayTo(" in l and l.strip().startswith("moveOverlayTo")]
    check("(2b) refreshImeDrivenLayout に moveOverlayTo 呼び出しが残っていない",
          not calls, f"残存: {calls}")

    # (3) moveOverlayTo の残存呼び出し箇所の列挙
    sites = []
    for i, l in enumerate(lines):
        if "moveOverlayTo(" in l and l.strip().startswith("moveOverlayTo"):
            sites.append(enclosing_func(lines, i))
    check("(3) moveOverlayTo 残存は showOverlay 初回配置と finishSlideToCorner 到着調整のみ",
          sorted(sites) == ["finishSlideToCorner", "showOverlay"],
          f"残存箇所: {sites}")

    # (4) スライド時間 180〜340ms
    check("(4) slideDurationMs が 180〜340ms に収まる",
          "coerceIn(180f, 340f)" in text)

    # (5) IME 3経路が useImeEvacVariant=true のまま
    n = text.count("useImeEvacVariant = true")
    check("(5) IME避難・追随・復帰の slideToCorner が useImeEvacVariant=true のまま",
          n == 3, f"{n}件")

    # (6) slideToCorner シグネチャ
    m = re.search(
        r"private fun slideToCorner\(\n\s+targetCorner: Int,\n"
        r"\s+horizontalFirst: Boolean[^\n]*\n\s+directDiagonal: Boolean[^\n]*\n"
        r"\s+temporary: Boolean = false,\n\s+useImeEvacVariant: Boolean = false\n\s+\)",
        text)
    check("(6) slideToCorner のシグネチャが変わっていない", m is not None)

    # (7) 顔・絵柄の変更が無いこと（コードのみの変更であることの補助確認）
    print("INFO 顔・絵柄ファイルの変更は git diff --stat で別途確認すること")

    if failures:
        print(f"\n{len(failures)}件の失敗: {failures}")
        return 1
    print("\n全件合格")
    return 0


if __name__ == "__main__":
    sys.exit(main())
