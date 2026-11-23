#!/usr/bin/env python3
"""MascotService.kt から isWaitingStartText（v3.9.28 再々レビュー修正
継続P2: 文面ベース対応待ち補助検知の「待ち開始を表す短文の全文一致」
判定）を切り出してスタンドアロンの Kotlin 検証プログラムを生成する。
切り出し方式は従来と同じ（現行ソースから機械的に切り出す）。
旧 extract_waiting_negation_test_3928.py（否定ガード方式）の後継。
"""
import pathlib

SRC = pathlib.Path.home() / "workspace/mascot-apk/app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt"
OUT = pathlib.Path.home() / "workspace/mascot-apk/harness3928/WaitingStartTest3928.kt"
lines = SRC.read_text(encoding="utf-8").splitlines()


def extract_fun(name):
    start = next(i for i, ln in enumerate(lines) if f"fun {name}(" in ln)
    out = []
    depth = 0
    seen = False
    for ln in lines[start:]:
        out.append(ln)
        depth += ln.count("{") - ln.count("}")
        if "{" in ln:
            seen = True
        if seen and depth <= 0:
            break
    if not seen:
        raise SystemExit(f"fun {name}: no body found")
    return out


def dedent(block):
    if not block:
        return block
    base = len(block[0]) - len(block[0].lstrip(" "))
    res = []
    for ln in block:
        if base > 0 and ln.startswith(" " * base):
            res.append(ln[base:])
        else:
            res.append(ln)
    res = [ln for ln in res if not ln.strip().startswith(("*", "/*", "*/"))]
    res = [ln.replace("private ", "", 1) if ln.lstrip().startswith("private ") else ln
           for ln in res]
    return res


fun = "\n".join(dedent(extract_fun("isWaitingStartText")))

test_main = '''
private var passed = 0
private var failed = 0

private fun check(label: String, text: String, expected: Boolean) {
    val actual = isWaitingStartText(text)
    if (actual == expected) {
        passed++
        println("PASS: $label")
    } else {
        failed++
        println("FAIL: $label expected=$expected actual=$actual text=$text")
    }
}

fun main() {
    // --- 待ち開始の定型文は発火する（true = 補助検知が立つ） ---
    check("正規形そのもの", "対応待ちが発生しました", true)
    check("正規形＋句点", "対応待ちが発生しました。", true)
    check("口語形", "対応待ちになりました", true)
    check("最短形", "対応待ちです", true)
    check("通常口調形", "対応待ちだよ", true)
    check("通常口調形＋感嘆符", "対応待ちだよ！", true)
    check("前後の空白・改行は正規化で吸収", " 対応待ちが発生しました\\n", true)

    // --- それ以外の文面は一切発火しない（false） ---
    // 先生の再現文3件（レビュー3回目、継続P2）
    check("先生再現1: まだありません", "対応待ちの案件はまだありません。", false)
    check("先生再現2: 説明文", "対応待ちではありません。対応待ちタグの説明です。", false)
    check("先生再現3: 解消には入力が必要（説明文であり定型ではない）", "対応待ちの解消には本人の入力が必要です。", false)
    // 旧方式で問題になった否定・解消の報告
    check("否定文", "対応待ちはありません", false)
    check("前置き付き否定文", "現在、対応待ちの案件はありません。", false)
    check("解消の報告", "対応待ちは解消しました", false)
    // 定型に似ていても全文一致でなければ発火しない
    check("定型＋依頼の続き", "対応待ちです。確認をお願いします", false)
    check("定型で始まる説明文", "対応待ちが発生しましたので確認してください", false)
    check("依頼文", "対応待ちの件、よろしくお願いします", false)
    check("件数の報告", "対応待ちの件数は3件です", false)
    check("存在の報告", "対応待ちの案件が1件あります", false)
    check("質問文", "対応待ちの表示について質問です", false)
    check("語のみ", "対応待ち", false)
    check("無関係な文", "作業が終わりました", false)
    check("空文", "", false)

    println("----")
    println("TOTAL: ${passed + failed} / PASS: $passed / FAIL: $failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
'''

OUT.write_text(fun + "\n" + test_main, encoding="utf-8")
print(f"wrote {OUT}")
