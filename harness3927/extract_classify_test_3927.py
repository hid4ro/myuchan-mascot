#!/usr/bin/env python3
"""MascotService.kt から分類まわり（classifyNotification とその依存一式）を
切り出してスタンドアロンの Kotlin 検証プログラムを生成する。
subtask 1196: 件2（承認バナーが通常通知に落ちる）の検証用。
parseNotificationSpecial が、本文が空でない場合に parseApprovalNotice を
タイトルへ適用しない非対称（タイトル側フォールバックはダウンロード
タグだけ）を再現ケースで示し、修正後にタイトル側でも検知できることと、
既存の分類（通常／作業中／ブラウザ／対応必須／完了／失敗／UNKNOWN_TASK／
タグ方式の承認開始／ダウンロード完了）が壊れていないことを確認する。
切り出し方式は harness1142 と同じ（現行ソースから機械的に切り出す）。"""
from pathlib import Path

HARNESS = Path(__file__).resolve().parent
SOURCE_DIR = HARNESS.parent / "app/app/src/main/java/jp/hiromu/myuchan/mascot"
SRC = SOURCE_DIR / "MascotService.kt"
OUT = HARNESS / "ClassifyTest3927.kt"
lines = SRC.read_text(encoding="utf-8").splitlines()


def find_block(start_pred, end_pred):
    out = []
    started = False
    for ln in lines:
        if not started:
            if start_pred(ln):
                started = True
                out.append(ln)
                if end_pred(ln):
                    break
        else:
            out.append(ln)
            if end_pred(ln):
                break
    if not out:
        raise SystemExit("block not found")
    return out


def extract_fun(name, expr_lines=0):
    start = next(i for i, ln in enumerate(lines) if f"fun {name}(" in ln)
    if expr_lines > 0:
        return lines[start:start + expr_lines]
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


def const_line(name):
    ln = next(ln for ln in lines if f"const val {name} =" in ln)
    return dedent([ln])


def lines_from(marker, count):
    idx = next(i for i, ln in enumerate(lines) if marker in ln)
    return dedent(lines[idx:idx + count])


parts = []

# ---- 定数 ----
for name in ("KIND_BROWSER", "KIND_WORKING", "KIND_NORMAL",
             "KIND_UNKNOWN_TASK", "KIND_SPECIAL", "KIND_BROWSER_COMPLETED",
             "KIND_BROWSER_ACTION", "KIND_BROWSER_FAILED", "KIND_DISCARD",
             "SPECIAL_APPROVAL_START", "SPECIAL_APPROVAL_END",
             "SPECIAL_DOWNLOAD", "SPECIAL_BROWSER_ACTION_START",
             "SPECIAL_BROWSER_ACTION_END", "SPECIAL_APPROVAL_NOTICE",
             "SPECIAL_WAITING_START", "SPECIAL_WAITING_END",
             "APPROVAL_NOTICE_REQUEST_ID", "APPROVAL_NOTICE_PHRASE",
             "APPROVAL_NOTICE_TEXT_MAX_CHARS", "STATUS_TEXT_MAX_CHARS"):
    parts.append(const_line(name))
ln = next(ln for ln in lines if "BROWSER_ACTION_TEXT_MAX_CHARS =" in ln)
parts.append(dedent([ln]))

# ---- SpecialTag ----
parts.append(dedent(find_block(
    lambda ln: "data class SpecialTag(" in ln,
    lambda ln: ln == "        )",
)))

# ---- ブラウザ判定まわりの定型・パターン（初期化順に依存するため定義順を保つ） ----
parts.append(lines_from("const val BROWSER_STATUS_LABEL", 2))
parts.append(lines_from("const val SUCCESS_STATUS", 2))
parts.append(dedent([next(ln for ln in lines if "val BROWSER_LABEL = Regex(" in ln)]))
parts.append(dedent([next(ln for ln in lines if "val BROWSER_SUCCESS_STATUS = Regex(" in ln)]))
parts.append(lines_from("val BROWSER_ACTION_PATTERN_EN", 2))
for name in ("BROWSER_SUCCESS_HEADER", "BROWSER_FAILURE_HEADER",
             "BROWSER_FAILURE_HEADER_STRICT", "BROWSER_FAILURE_DETAIL",
             "BROWSER_FAILURE_STATUS_ONLY", "BROWSER_ACTION_TEMPLATE",
             "BROWSER_ACTION_QUOTE_MARKERS", "STATUS_TEXT_PATTERNS",
             "BROWSER_BODY_PATTERNS: List<Regex>", "BROWSER_BODY_PATTERNS_EN: List<Regex>",
             "BROWSER_RESUME_PATTERNS"):
    parts.append(dedent(find_block(
        lambda ln, n=name: f"val {n}" in ln,
        lambda ln: ln.strip() == ")",
    )))
parts.append(lines_from("val TASK_CARD_GUARD_WORDS =", 2))
parts.append(lines_from("val TASK_CARD_GUARD_WORDS_EN =", 2))
parts.append(dedent(find_block(
    lambda ln: "val REQUIREMENT_DISPLAY_MENTION =" in ln,
    lambda ln: ln == "        }",
)))

# ---- 関数 ----
for name in ("parseSpecialTag", "downloadSpecial", "parseNotificationSpecial",
             "parseNotificationSpecialRaw", "parseApprovalNotice",
             "isApprovalBannerLine", "isBrowserActionRequired",
             "isBrowserActionStatusCard", "isBrowserResumeSignal",
             "removeQuotedParts", "hasSeparateRequirementClause",
             "terminalFirstLine", "terminalStatusLines",
             "isTerminalCardShaped", "terminalFailureCombo",
             "isBrowserFailure", "isBrowserSuccess", "isBrowserNotification",
             "isStatusText", "isStatusNotification", "containsTaskCardWord",
             "looksLikeTaskCard", "classifyNotification", "kindName"):
    parts.append(dedent(extract_fun(name)))
parts.append(dedent(find_block(
    lambda ln: "val APPROVAL_NOTICE_TEMPLATE" in ln,
    lambda ln: ln.strip() == ")",
)))

body = "\n\n".join("\n".join(p) for p in parts)

# ---- SpeechListener の sticky／墓標（subtask 1264、P2-1） ----
SL_SRC = SOURCE_DIR / "SpeechListener.kt"
sl_lines = SL_SRC.read_text(encoding="utf-8").splitlines()


def sl_extract_fun(name):
    start = next(i for i, ln in enumerate(sl_lines) if f"fun {name}(" in ln)
    out = []
    depth = 0
    seen = False
    for ln in sl_lines[start:]:
        out.append(ln)
        depth += ln.count("{") - ln.count("}")
        if "{" in ln:
            seen = True
        if seen and depth <= 0:
            break
    return out


sl_parts = []
sl_parts.append(["object StickySim {"])
sl_parts.append(["    val stickyKindByKey = LinkedHashMap<String, Int>()"])
sl_parts.append(["    val terminatedStickyKeys = LinkedHashMap<String, Long>()"])
sl_parts.append(["    val terminatedCardTaskIds = LinkedHashMap<String, String>()"])
ln = next(ln for ln in sl_lines if "const val MAX_STICKY_KIND_KEYS" in ln)
sl_parts.append(["    " + ln.strip()])
ln = next(ln for ln in sl_lines if "const val TOMBSTONE_TTL_MS" in ln)
sl_parts.append(["    " + ln.strip()])
for name in ("isStickyKind", "applyStickyKind", "isTerminatedStickyKey",
             "pruneTerminatedStickyKeys", "scanKindFor",
             "stickyKindFor", "consumeStickyKind"):
    block = sl_extract_fun(name)
    # subtask 1278 (P2-1): 墓標の時刻基準は単調時計
    # （SystemClock.elapsedRealtime）へ移った。JVM 上には無いため、
    # シミュレーションでは壁時計で代替する（TTL の比較動作は等価）。
    block = [ln.replace("MascotService.", "")
             .replace("SystemClock.elapsedRealtime()",
                      "System.currentTimeMillis()") for ln in block]
    sl_parts.append(["    " + ln if ln.strip() else ln for ln in dedent(block)])
sl_parts.append(["}"])
body += "\n\n" + "\n\n".join("\n".join(p) for p in sl_parts)

# ---- SpeechListener の重複判定（subtask 1295） ----
dd_parts = []
dd_parts.append(["object DedupeSim {"])
dd_parts.append(["    var lastFingerprint: String? = null"])
dd_parts.append(["    var lastPostedAtMs: Long = 0L"])
dd_parts.append(["    var lastPostedKey: String? = null"])
ln = next(ln for ln in sl_lines if "const val DEDUPE_WINDOW_MS" in ln)
dd_parts.append(["    " + ln.strip()])
for name in ("dedupeFingerprint", "isDuplicatePost", "recordDedupePost"):
    block = sl_extract_fun(name)
    block = [ln.replace("MascotService.", "") for ln in block]
    dd_parts.append(["    " + ln if ln.strip() else ln for ln in dedent(block)])
dd_parts.append(["}"])
body += "\n\n" + "\n\n".join("\n".join(p) for p in dd_parts)

test = r'''
private var passed = 0
private var failed = 0

fun check(name: String, actual: Boolean, expected: Boolean) {
    checkEq(name, actual, expected)
}

fun checkEq(name: String, actual: Any?, expected: Any?) {
    val ok = actual == expected
    println((if (ok) "PASS" else "FAIL") + " " + name + " -> " + actual + " (expected " + expected + ")")
    if (ok) passed++ else failed++
}

fun main() {
    // ---- 件2: 承認バナーの検知（subtask 895 の経路b） ----
    // 既存の正系: 文言が本文に載る形
    checkEq("approval phrase in body is special",
        classifyNotification("みゅーちゃん", "みゅーちゃんさんは承認を得る必要があります"),
        KIND_SPECIAL)
    checkEq("approval phrase in body parses as approval notice",
        parseNotificationSpecial("みゅーちゃん", "みゅーちゃんさんは承認を得る必要があります")?.kind,
        SPECIAL_APPROVAL_NOTICE)
    // 既存の正系: 本文が空でタイトルに載る形
    checkEq("approval phrase in title only is special",
        classifyNotification("みゅーちゃんさんは承認を得る必要があります", ""),
        KIND_SPECIAL)
    // subtask 1196 の再現ケース: 文言がタイトルに載り、本文に別の文がある形。
    // 修正前は parseApprovalNotice がタイトルへ適用されず KIND_NORMAL に落ちる。
    checkEq("approval phrase in title with body is special",
        classifyNotification("みゅーちゃんさんは承認を得る必要があります", "承認リクエストの内容を確認してください"),
        KIND_SPECIAL)
    checkEq("approval phrase in title with body parses as approval notice",
        parseNotificationSpecial("みゅーちゃんさんは承認を得る必要があります", "承認リクエストの内容を確認してください")?.kind,
        SPECIAL_APPROVAL_NOTICE)
    // ガード: タイトル側も120字上限が効く（長いタイトルは検知しない）
    checkEq("long title with approval phrase is not approval notice",
        parseNotificationSpecial(
            "みゅーちゃんさんは承認を得る必要があります。" +
                "これは承認バナーの文言を引用した長いタイトルの例です。" +
                "あくまで会話の中での言及であり、実際の承認リクエストではありません。" +
                "長さの確認のためにもう少し文章を続けておきますね。" +
                "ついでに昨日の作業の進捗も書いておきます。",
            "本文です")?.kind,
        null)
    // ガード: 長い通常メッセージに文言が引用されても検知しない（従来どおり）
    checkEq("long body quoting approval phrase is normal",
        classifyNotification("みゅーちゃん",
            "さっきの件です。「みゅーちゃんさんは承認を得る必要があります」という表示が出ていたので、" +
                "スクリーンショットを撮っておきました。あとで一緒に確認しましょう。" +
                "今日の作業はひとまずここまでで、残りは明日に回します。よろしくお願いします。" +
                "明日の朝にまた続きを報告しますね。"),
        KIND_NORMAL)

    // ---- 既存分類の回帰 ----
    checkEq("plain chat reply is normal",
        classifyNotification("みゅーちゃん", "今日はいい天気ですね"), KIND_NORMAL)
    checkEq("status text is working",
        classifyNotification("みゅーちゃん", "処理中です"), KIND_WORKING)
    checkEq("browser card is browser",
        classifyNotification("Browser", "Navigating to example.com"), KIND_BROWSER)
    checkEq("handover template is browser_action",
        classifyNotification("", "操作を引き継ぎ、エージェントに戻してください。"),
        KIND_BROWSER_ACTION)
    checkEq("browser completed",
        classifyNotification("Browser", "Completed"), KIND_BROWSER_COMPLETED)
    checkEq("browser failed",
        classifyNotification("Browser", "Browser task failed"), KIND_BROWSER_FAILED)
    checkEq("short task-like word is unknown_task",
        classifyNotification("みゅーちゃん", "リクエスト"), KIND_UNKNOWN_TASK)
    checkEq("long reply mentioning request is normal",
        classifyNotification("みゅーちゃん",
            "リクエストの件、確認しました。内容は問題なかったので、そのまま進めておきますね。"),
        KIND_NORMAL)
    checkEq("approval start tag is special",
        classifyNotification("みゅーちゃん", "#承認待ち req-1 確認をお願いします"),
        KIND_SPECIAL)
    checkEq("approval start tag parses with id",
        parseNotificationSpecial("みゅーちゃん", "#承認待ち req-1 確認をお願いします")?.payload,
        "req-1")
    checkEq("download tag in title with filename body is special",
        classifyNotification("#ダウンロード完了", "myuchan_mascot_v3922.apk"),
        KIND_SPECIAL)

    // ---- v3.9.27 (subtask 1210): 承認バナーの行単位照合 ----
    // 承認文言の行＋説明文が同居し、合計が120字を超える形でも検知する
    checkEq("approval phrase line with long explanation is special",
        classifyNotification("みゅーちゃん",
            "みゅーちゃんさんは承認を得る必要があります\n" +
                "このリクエストは進捗ボードのサブタスク登録に関するものです。" +
                "内容を確認して、問題なければ承認してください。" +
                "不明点があればチャットで聞いてください。"),
        KIND_SPECIAL)
    checkEq("approval phrase line parses as approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "みゅーちゃんさんは承認を得る必要があります\n" +
                "このリクエストは進捗ボードのサブタスク登録に関するものです。" +
                "内容を確認して、問題なければ承認してください。" +
                "不明点があればチャットで聞いてください。")?.kind,
        SPECIAL_APPROVAL_NOTICE)
    // ガード: 中核句を含む行自体が120字を超える場合は検知しない
    // （全文が120字以内の場合は従来の全文照合で検知されるため、
    // ここでは行・全文とも120字を超える文で確認する）
    checkEq("long single line quoting approval phrase is not approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "さっきの件です。「みゅーちゃんさんは承認を得る必要があります」という表示が出ていたので、" +
                "スクリーンショットを撮っておきました。あとで一緒に確認しましょう。" +
                "今日の作業はひとまずここまでで、残りは明日に回します。" +
                "明日の朝いちばんに、昨日の続きと合わせて報告しますね。")?.kind,
        null)

    // ---- v3.9.27 (subtask 1210): 短文カードのタイトルフォールバック ----
    checkEq("status title with short non-status body is working",
        classifyNotification("作業中", "内容を確認しています"),
        KIND_WORKING)
    // ガード: 長い本文ではタイトルを見ない（従来どおり）
    checkEq("status title with long chat body is normal",
        classifyNotification("作業中",
            "確認しました。内容は問題なかったので、そのまま進めておきますね。" +
                "残りの作業は明日の朝にまとめて報告します。"),
        KIND_NORMAL)

    // ---- 実機の処理中通知の実物形（2026-11-23 本人のスクショ） ----
    // タイトル1行のみ・本文なし・サイレント欄
    checkEq("real processing card title only is working",
        classifyNotification("みゅーちゃんがリクエストを処理中です", ""),
        KIND_WORKING)
    checkEq("real processing card with same text in body is working",
        classifyNotification("みゅーちゃんがリクエストを処理中です",
            "みゅーちゃんがリクエストを処理中です"),
        KIND_WORKING)

    // ---- v3.9.27 (subtask 1260): 対応待ちタグ ----
    checkEq("waiting start tag is special",
        classifyNotification("みゅーちゃん", "#対応待ち wait-1 確認をお願いします"),
        KIND_SPECIAL)
    checkEq("waiting start tag parses kind",
        parseNotificationSpecial("みゅーちゃん", "#対応待ち wait-1 確認をお願いします")?.kind,
        SPECIAL_WAITING_START)
    checkEq("waiting start tag parses id",
        parseNotificationSpecial("みゅーちゃん", "#対応待ち wait-1 確認をお願いします")?.payload,
        "wait-1")
    checkEq("waiting start tag parses display text",
        parseNotificationSpecial("みゅーちゃん", "#対応待ち wait-1 確認をお願いします")?.displayText,
        "確認をお願いします")
    checkEq("waiting end tag parses kind",
        parseNotificationSpecial("みゅーちゃん", "#対応待ち終了 wait-1")?.kind,
        SPECIAL_WAITING_END)
    checkEq("waiting end tag parses id",
        parseNotificationSpecial("みゅーちゃん", "#対応待ち終了 wait-1")?.payload,
        "wait-1")
    checkEq("waiting tag without id is invalid",
        parseSpecialTag("#対応待ち"), null)
    checkEq("waiting end tag without id is invalid",
        parseSpecialTag("#対応待ち終了"), null)
    checkEq("waiting tag without id classifies as normal",
        classifyNotification("みゅーちゃん", "#対応待ち"),
        KIND_NORMAL)
    // ガード: 文頭が「対応待ちの…」の通常文はタグ扱いしない
    checkEq("sentence starting with taiou-machi-no is not a tag",
        parseSpecialTag("対応待ちの件ですが、確認しました"), null)

    // ---- v3.9.27 レビュー修正（subtask 1264、P2-2）: バナー文型の行全体一致 ----
    // 引用行（短い行でも部分一致で拾わない）
    checkEq("quoted short approval line in report is not approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "報告です\n「承認を得る必要があります」は表示例です\n以上です")?.kind,
        null)
    checkEq("quoted approval line classifies as normal",
        classifyNotification("みゅーちゃん",
            "報告です\n「承認を得る必要があります」は表示例です\n以上です"),
        KIND_NORMAL)
    // 例示の行
    checkEq("example approval line is not approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "例：みゅーちゃんさんは承認を得る必要があります")?.kind,
        null)
    // 疑問形の行
    checkEq("question approval line is not approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "承認を得る必要がありますか？")?.kind,
        null)
    checkEq("question approval line with name is not approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "みゅーちゃんさんは承認を得る必要があります？")?.kind,
        null)
    // バナー行＋説明文の正系は従来どおり検知し、表示本文は本文全体
    checkEq("approval banner line display text is full body",
        parseNotificationSpecial("みゅーちゃん",
            "みゅーちゃんさんは承認を得る必要があります\n" +
                "このリクエストは進捗ボードのサブタスク登録に関するものです。" +
                "内容を確認して、問題なければ承認してください。" +
                "不明点があればチャットで聞いてください。")?.displayText,
        "みゅーちゃんさんは承認を得る必要があります\n" +
            "このリクエストは進捗ボードのサブタスク登録に関するものです。" +
            "内容を確認して、問題なければ承認してください。" +
            "不明点があればチャットで聞いてください。")
    // タイトルで検知した形では、表示本文は元の本文（操作依頼）
    checkEq("approval in title display text is original body",
        parseNotificationSpecial("みゅーちゃんさんは承認を得る必要があります",
            "承認リクエストの内容を確認してください")?.displayText,
        "承認リクエストの内容を確認してください")

    // ---- v3.9.27 レビュー修正（subtask 1264、P2-1）: sticky と生存確認の分離 ----
    // 投稿で working に分類 → 保持される（自動消去の保護）
    checkEq("sticky: post working applies working",
        StickySim.applyStickyKind("k1", KIND_WORKING), KIND_WORKING)
    // 文面更新で normal に落ちても投稿経路では保持が効く
    checkEq("sticky: text update to normal keeps working on post path",
        StickySim.applyStickyKind("k1", KIND_NORMAL), KIND_WORKING)
    // しかし走査（生存確認）では保持を使わない: 現行分類が normal なら normal
    checkEq("sticky: scan does not use sticky (normal stays normal)",
        StickySim.scanKindFor("k1", KIND_NORMAL), KIND_NORMAL)
    // 現行カードが今も working と判定できれば生存確認は通る
    checkEq("sticky: scan passes current working classification",
        StickySim.scanKindFor("k1", KIND_WORKING), KIND_WORKING)
    // 明示完了は保持より優先され、保持は解ける
    checkEq("sticky: explicit completion wins over sticky",
        StickySim.applyStickyKind("k1", KIND_BROWSER_COMPLETED),
        KIND_BROWSER_COMPLETED)
    checkEq("sticky: sticky cleared after completion",
        StickySim.stickyKindFor("k1"), null)
    // 完了後に旧カードが working に見えても走査では再点灯しない（墓標）
    checkEq("sticky: tombstoned key does not relight in scan",
        StickySim.scanKindFor("k1", KIND_WORKING), KIND_NORMAL)
    // 同じキーで新しい状態系の投稿が来たら墓標は下り、新しい回として扱う
    checkEq("sticky: new working post clears tombstone",
        StickySim.applyStickyKind("k1", KIND_WORKING), KIND_WORKING)
    checkEq("sticky: scan passes working after new post",
        StickySim.scanKindFor("k1", KIND_WORKING), KIND_WORKING)
    // 削除観測で保持と墓標は消費される
    checkEq("sticky: removal consumes sticky",
        StickySim.consumeStickyKind("k1"), KIND_WORKING)
    checkEq("sticky: sticky gone after removal",
        StickySim.stickyKindFor("k1"), null)

    // ---- v3.9.27 再レビュー修正（subtask 1268、P2-1）: 墓標の有効期限 ----
    checkEq("ttl: completion applies on k2",
        StickySim.applyStickyKind("k2", KIND_BROWSER_COMPLETED),
        KIND_BROWSER_COMPLETED)
    checkEq("ttl: fresh tombstone blocks scan",
        StickySim.scanKindFor("k2", KIND_WORKING), KIND_NORMAL)
    // 墓標を期限切れの時刻（10分前）へ巻き戻すと、走査で自動解除される
    StickySim.terminatedStickyKeys["k2"] =
        System.currentTimeMillis() - 600_000L
    checkEq("ttl: expired tombstone does not block scan",
        StickySim.scanKindFor("k2", KIND_WORKING), KIND_WORKING)
    check("ttl: expired tombstone entry removed",
        !StickySim.terminatedStickyKeys.containsKey("k2"), true)
    // 期限切れで下りた後に新しい完了が来れば、墓標は立て直される
    checkEq("ttl: re-mark after expiry applies completion",
        StickySim.applyStickyKind("k2", KIND_BROWSER_COMPLETED),
        KIND_BROWSER_COMPLETED)
    checkEq("ttl: re-marked tombstone blocks scan again",
        StickySim.scanKindFor("k2", KIND_WORKING), KIND_NORMAL)

    // ---- v3.9.27 再レビュー修正（subtask 1268、P2-1）: 墓標解除のキー限定 ----
    // キーAの墓標は、キーBの継続カード再送（状態系の投稿・走査）では下りない
    checkEq("per-key: completion applies on keyA",
        StickySim.applyStickyKind("keyA", KIND_BROWSER_COMPLETED),
        KIND_BROWSER_COMPLETED)
    checkEq("per-key: continuation post on keyB applies working",
        StickySim.applyStickyKind("keyB", KIND_WORKING), KIND_WORKING)
    checkEq("per-key: scan on keyB passes working",
        StickySim.scanKindFor("keyB", KIND_WORKING), KIND_WORKING)
    checkEq("per-key: keyA tombstone survives keyB activity",
        StickySim.scanKindFor("keyA", KIND_WORKING), KIND_NORMAL)
    // キーAへの通常投稿でも墓標は下りない（下りるのは状態系の投稿・
    // 削除の観測・期限切れだけ）
    checkEq("per-key: normal post on keyA returns normal",
        StickySim.applyStickyKind("keyA", KIND_NORMAL), KIND_NORMAL)
    checkEq("per-key: keyA tombstone survives normal post",
        StickySim.scanKindFor("keyA", KIND_WORKING), KIND_NORMAL)

    // ---- v3.9.27 再レビュー修正（subtask 1268、P2-1）: 終端判定の全行化 ----
    checkEq("terminal: completed on last line",
        classifyNotification("Browser", "Navigating to example.com\nCompleted"),
        KIND_BROWSER_COMPLETED)
    checkEq("terminal: failed on last line",
        classifyNotification("Browser", "Opening the page\nBrowser failed"),
        KIND_BROWSER_FAILED)
    checkEq("terminal: label and status lines in one field (completed)",
        classifyNotification("Muse", "Browser\nCompleted"),
        KIND_BROWSER_COMPLETED)
    checkEq("terminal: label and status lines in one field (failed)",
        classifyNotification("Muse", "Browser\nFailed"),
        KIND_BROWSER_FAILED)
    // 表現揺れ
    checkEq("terminal: sagyou-kanryou variant is completed",
        classifyNotification("Browser", "作業完了"),
        KIND_BROWSER_COMPLETED)
    checkEq("terminal: kanryou-itashimashita variant is completed",
        classifyNotification("Browser", "完了いたしました"),
        KIND_BROWSER_COMPLETED)
    checkEq("terminal: complete variant is completed",
        classifyNotification("Browser", "Browser complete"),
        KIND_BROWSER_COMPLETED)
    // ガード: incomplete は完了にしない
    checkEq("terminal: incomplete is not completed",
        classifyNotification("Browser", "Browser incomplete"),
        KIND_BROWSER)
    // 引用符で囲まれた終端行（カード形）
    checkEq("terminal: quoted completed line in card",
        classifyNotification("Browser", "「Completed」"),
        KIND_BROWSER_COMPLETED)
    // ガード: 引用符の外側に文が続く行は終端にしない
    checkEq("terminal: quoted mention line is not terminal",
        classifyNotification("Browser", "「Completed」と表示されました"),
        KIND_BROWSER)
    // ガード: 通常の返信の途中行にある完了文は終端にしない
    checkEq("terminal: completion line in chat reply is normal",
        classifyNotification("みゅーちゃん",
            "作業の報告です\nBrowser completed the task\n" +
                "という表示が出ていました。スクリーンショットも撮ってあります。" +
                "あとで一緒に確認しましょう。残りの作業は明日に回します。"),
        KIND_NORMAL)

    // ---- v3.9.27 再々レビュー修正（subtask 1272、P2-2）: カード形の厳格化 ----
    // ガード: 会話タイトルにブラウザの語を含むだけでは全行展開しない。
    // 途中行の完了語（ユーザーの入力内容の引用等）を終端にしない。
    checkEq("terminal: browser word in chat title does not expand lines",
        isBrowserSuccess("ブラウザ作業の相談",
            "進捗を共有します\n作業完了\n残りは明日対応します"),
        false)
    // タイトルにブラウザの語がある通知の「ブラウザ作業中」分類自体は
    // 従来どおり（isBrowserNotification は無変更）。完了にはならない。
    checkEq("terminal: browser word in chat title still classifies browser",
        classifyNotification("ブラウザ作業の相談",
            "進捗を共有します\n作業完了\n残りは明日対応します"),
        KIND_BROWSER)
    // ガード: 本文の先頭行がブラウザに触れる文でも全行展開しない。
    // ラベル行＋引用符で囲まれた完了語の貼り付けでも終端にしない。
    checkEq("terminal: quoted user input lines are not success",
        isBrowserSuccess("みゅーちゃん",
            "ブラウザの結果を貼ります\nBrowser\n「作業完了」\n以上が貼り付け内容です"),
        false)
    checkEq("terminal: quoted user input lines are not failure",
        isBrowserFailure("みゅーちゃん",
            "ブラウザの結果を貼ります\nBrowser\n「失敗しました」\n以上が貼り付け内容です"),
        false)
    // ガード: 英語の会話タイトルに Browser を含むだけでも展開しない
    checkEq("terminal: browser word in english chat title does not expand",
        isBrowserSuccess("Browser settings help",
            "Checking the settings now\n作業完了"),
        false)
    // 正系の維持: 先頭行がラベル付き状態行なら従来どおり終端にする
    // （カード形でなくても先頭行は親版から照合対象）
    checkEq("terminal: header on first body line still completes",
        classifyNotification("みゅーちゃん", "Browser completed the task"),
        KIND_BROWSER_COMPLETED)

    // ---- v3.9.27 再レビュー修正（subtask 1268、P2-2）: 承認の引用符と正規化 ----
    // subtask 1283（継続P2-2）で変更: 行全体が引用符で囲まれている
    // だけの行も、言及として承認にしない（引用符剥がしは廃止。
    // 実バナーは引用符なしの2形式のみ確認済み）
    checkEq("approval: fully quoted banner line is not approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "「みゅーちゃんさんは承認を得る必要があります」")?.kind,
        null)
    // 先生の再現ケースそのもの: 通常返信の本文が引用1行だけ
    checkEq("approval: fully quoted banner line classifies normal",
        classifyNotification("みゅーちゃん",
            "「みゅーちゃんさんは承認を得る必要があります」"),
        KIND_NORMAL)
    // 引用符の内側が疑問形なら検知しない
    checkEq("approval: quoted question banner is not approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "「承認を得る必要がありますか？」")?.kind,
        null)
    // 未列挙だった全角記号（括弧）があっても文型が外れない
    checkEq("approval: banner with parentheses is approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "（みゅーちゃんさんは承認を得る必要があります）")?.kind,
        SPECIAL_APPROVAL_NOTICE)
    // 空白の正規化（ノーブレークスペース混じりでも完全一致する）
    checkEq("approval: banner with nbsp separators is approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "みゅーちゃんさんは\u00A0承認を\u00A0得る\u00A0必要があります")?.kind,
        SPECIAL_APPROVAL_NOTICE)
    // バナー行が最終行にある形（行単位照合）
    checkEq("approval: banner on last line is approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "これは承認リクエストの説明です。内容を確認してください。\n" +
                "みゅーちゃんさんは承認を得る必要があります")?.kind,
        SPECIAL_APPROVAL_NOTICE)

    // ---- v3.9.27 再々々レビュー修正（subtask 1278、P2-2）: 複数行中の引用行 ----
    // ガード: 複数行の中の引用行は言及として扱い、承認にしない
    checkEq("approval: quoted banner line among lines is not approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "さっきの表示はこれでした\n" +
                "「みゅーちゃんさんは承認を得る必要があります」\n" +
                "確認をお願いします")?.kind,
        null)
    checkEq("approval: quoted banner line among lines classifies normal",
        classifyNotification("みゅーちゃん",
            "さっきの表示はこれでした\n" +
                "「みゅーちゃんさんは承認を得る必要があります」\n" +
                "確認をお願いします"),
        KIND_NORMAL)
    // 正系の維持: 引用符なしのバナー行＋説明文は従来どおり検知する
    checkEq("approval: unquoted banner line among lines still approval",
        parseNotificationSpecial("みゅーちゃん",
            "これは承認リクエストの説明です\n" +
                "みゅーちゃんさんは承認を得る必要があります\n" +
                "内容を確認してください")?.kind,
        SPECIAL_APPROVAL_NOTICE)
    // subtask 1283（継続P2-2）で変更: 文面全体が引用行だけの通知も
    // 承認にしない（全文照合でも引用符剥がしを廃止したため）
    checkEq("approval: whole text quoted banner is not approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "「みゅーちゃんさんは承認を得る必要があります」")?.kind,
        null)

    // ---- v3.9.27 再々々々々レビュー修正（subtask 1287、補足）:
    // 引用符ガードの拡張（“” ‘’ と半角の " '） ----
    // 正規化は文字と数字以外を全て剥がすため、「」『』以外の
    // 引用符で囲まれただけの文も、ガードが無いと文型に一致して
    // しまう。いずれの囲みでも承認にしない
    checkEq("approval: curly-quoted banner is not approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "“みゅーちゃんさんは承認を得る必要があります”")?.kind,
        null)
    checkEq("approval: curly-quoted banner classifies normal",
        classifyNotification("みゅーちゃん",
            "“みゅーちゃんさんは承認を得る必要があります”"),
        KIND_NORMAL)
    checkEq("approval: halfwidth-quoted banner is not approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "\"みゅーちゃんさんは承認を得る必要があります\"")?.kind,
        null)
    checkEq("approval: curly-single-quoted banner is not approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "‘みゅーちゃんさんは承認を得る必要があります’")?.kind,
        null)
    // 正例: 引用符なしのバナー行と、引用を含む別行（「保存先」を
    // 確認してください）が同居する形は、バナー行で従来どおり検知
    // する（別行の引用で承認まで落ちる退行を防ぐ）
    checkEq("approval: banner line with quoted other line still approval",
        parseNotificationSpecial("みゅーちゃん",
            "みゅーちゃんさんは承認を得る必要があります\n" +
                "「保存先」を確認してください")?.kind,
        SPECIAL_APPROVAL_NOTICE)

    // ---- v3.9.27 再々々々々レビュー修正（subtask 1287、継続P2）:
    // 墓標の解除条件を実行ID（taskId）へ移した判定 ----
    // 先生の回帰ケース (1): 進捗（実行ID taskA）→ 完了 → 削除なしで
    // 同一キーのまま進捗へ更新（投稿時刻だけが進む）。投稿時刻では
    // 区別できないため、実行IDが同じ間は新しい回として扱わない
    checkEq("identity: progress applies on k4",
        StickySim.applyStickyKind("k4", KIND_BROWSER, "taskA"),
        KIND_BROWSER)
    checkEq("identity: completion applies on k4",
        StickySim.applyStickyKind("k4", KIND_BROWSER_COMPLETED, "taskA"),
        KIND_BROWSER_COMPLETED)
    // 投稿経路: 同一実行IDの進捗更新は、subtask 1291（新規P2）で
    // 終端種別ではなく破棄（KIND_DISCARD）として返り、墓標は
    // 下りない（経緯は下の 1291 の節を参照。1287 時点では終端
    // 種別を返していた）
    checkEq("identity: same-task update at post is discarded",
        StickySim.applyStickyKind("k4", KIND_BROWSER, "taskA"),
        KIND_DISCARD)
    check("identity: tombstone kept after same-task update",
        StickySim.terminatedStickyKeys.containsKey("k4"), true)
    // 走査経路: 同じ実行IDのカードは除外を維持する
    checkEq("identity: same-task card stays excluded at scan",
        StickySim.scanKindFor("k4", KIND_BROWSER, "taskA"), KIND_NORMAL)
    // TTL を大きく過ぎても、同じ実行IDの間は除外を維持する
    StickySim.terminatedStickyKeys["k4"] =
        System.currentTimeMillis() - 600_000L
    checkEq("identity: same-task card excluded beyond ttl",
        StickySim.scanKindFor("k4", KIND_BROWSER, "taskA"), KIND_NORMAL)
    check("identity: tombstone kept for same-task card beyond ttl",
        StickySim.terminatedStickyKeys.containsKey("k4"), true)
    // 先生の回帰ケース (2): 削除の観測のあとの再投稿は、実行IDが
    // 同じでも正当な新しい回として受理する（削除で墓標が下りる）
    StickySim.consumeStickyKind("k4")
    checkEq("identity: repost after removal accepted at post",
        StickySim.applyStickyKind("k4", KIND_BROWSER, "taskA"),
        KIND_BROWSER)
    checkEq("identity: repost after removal accepted at scan",
        StickySim.scanKindFor("k4", KIND_BROWSER, "taskA"), KIND_BROWSER)
    // 実行IDの変化は新しい回として受理し、墓標は下りる
    checkEq("identity: completion applies for taskB on k5",
        StickySim.applyStickyKind("k5", KIND_BROWSER_COMPLETED, "taskB"),
        KIND_BROWSER_COMPLETED)
    checkEq("identity: different-task card accepted at scan",
        StickySim.scanKindFor("k5", KIND_BROWSER, "taskC"), KIND_BROWSER)
    check("identity: tombstone cleared on different task",
        !StickySim.terminatedStickyKeys.containsKey("k5"), true)
    // 墓標の立て直し: 受理後に新しい完了が来れば、新しい実行IDで
    // 立て直され、その実行の除外と次の実行の受理が続く
    checkEq("identity: re-mark applies completion for taskC",
        StickySim.applyStickyKind("k5", KIND_BROWSER_COMPLETED, "taskC"),
        KIND_BROWSER_COMPLETED)
    checkEq("identity: re-marked tombstone excludes its task",
        StickySim.scanKindFor("k5", KIND_BROWSER, "taskC"), KIND_NORMAL)
    checkEq("identity: re-marked tombstone accepts next task",
        StickySim.scanKindFor("k5", KIND_BROWSER, "taskD"), KIND_BROWSER)
    // 実行IDが読めない完了は従来どおり TTL の予備判定で効く
    // （新鮮な墓標は除外する）
    checkEq("identity: completion without task id applies on k6",
        StickySim.applyStickyKind("k6", KIND_BROWSER_COMPLETED),
        KIND_BROWSER_COMPLETED)
    checkEq("identity: no-id tombstone excludes while fresh",
        StickySim.scanKindFor("k6", KIND_WORKING), KIND_NORMAL)

    // ---- v3.9.27 再々々々々々レビュー修正（subtask 1291、新規P2）:
    // 捨てるべき旧進捗が対応必須の解除信号として届く問題 ----
    // 先生の具体例を時刻つきで再現する: タスクTの進捗（100）→
    // 完了（200）→ 同じ taskId を参照する新しい対応必須の開始
    // （230、サービス側の状態でリスナーの保持対象外）→ 墓標に
    // 一致する旧進捗の更新（250）。1287 の設計では 250 の更新が
    // 終端種別で返り、deliverBrowserCompletion／Failure が 250
    // の投稿時刻で notifyBrowserActionResolved を送るため、
    // 230 に始まった新しい要求まで解除された。修正後は 250 の
    // 更新が KIND_DISCARD で返り、投稿経路は完了・失敗の配送へ
    // 一切回さない（＝解除信号が送られない）。配送へ回るのは
    // 戻り値が KIND_BROWSER_COMPLETED／KIND_BROWSER_FAILED の
    // 時だけなので、破棄であること自体が「解除信号が送られず、
    // 新しい要求が残る」ことの担保になる。
    checkEq("discard: progress of taskT applies on k7",
        StickySim.applyStickyKind("k7", KIND_BROWSER, "taskT"),
        KIND_BROWSER)
    checkEq("discard: completion of taskT applies on k7",
        StickySim.applyStickyKind("k7", KIND_BROWSER_COMPLETED, "taskT"),
        KIND_BROWSER_COMPLETED)
    checkEq("discard: stale progress update of taskT is discarded",
        StickySim.applyStickyKind("k7", KIND_BROWSER, "taskT"),
        KIND_DISCARD)
    check("discard: discarded update is not a completion delivery",
        StickySim.applyStickyKind("k7", KIND_BROWSER, "taskT") !=
            KIND_BROWSER_COMPLETED, true)
    check("discard: discarded update is not a failure delivery",
        StickySim.applyStickyKind("k7", KIND_BROWSER, "taskT") !=
            KIND_BROWSER_FAILED, true)
    // 破棄しても墓標は下りず、青は再点灯しない
    check("discard: tombstone kept after discard",
        StickySim.terminatedStickyKeys.containsKey("k7"), true)
    checkEq("discard: same-task card stays excluded at scan",
        StickySim.scanKindFor("k7", KIND_BROWSER, "taskT"), KIND_NORMAL)
    // 作業中に分類される旧進捗の更新も同じく破棄する
    checkEq("discard: stale working update of taskT is discarded",
        StickySim.applyStickyKind("k7", KIND_WORKING, "taskT"),
        KIND_DISCARD)
    // 新しい実行（別の taskId）の進捗は従来どおり受理される
    checkEq("discard: next task progress accepted on k7",
        StickySim.applyStickyKind("k7", KIND_BROWSER, "taskU"),
        KIND_BROWSER)
    // 失敗で終わった実行の旧進捗も、失敗種別ではなく破棄で返す
    // （deliverBrowserFailure も解除信号を送るため、同じ巻き込み
    // が起きていた）
    checkEq("discard: progress of taskF applies on k8",
        StickySim.applyStickyKind("k8", KIND_BROWSER, "taskF"),
        KIND_BROWSER)
    checkEq("discard: failure of taskF applies on k8",
        StickySim.applyStickyKind("k8", KIND_BROWSER_FAILED, "taskF"),
        KIND_BROWSER_FAILED)
    checkEq("discard: stale progress after failure is discarded",
        StickySim.applyStickyKind("k8", KIND_BROWSER, "taskF"),
        KIND_DISCARD)

    // ---- v3.9.27 レビュー7回目確認点の修正（subtask 1295）:
    // 破棄した旧進捗が直後の新しい実行を重複扱いにしない ----
    // 先生の再現ケース: 実行T1の旧進捗を KIND_DISCARD で捨てた
    // 直後に、同じキー・同じ文面で実行IDだけがT2に変わった通知
    // が来る。修正前の入口は、キー・タイトル・本文だけで重複
    // 判定を行い、記録も分類より前に更新していたため、T1の
    // 破棄で残った記録が T2 を applyStickyKind の手前で落として
    // いた。以下は onNotificationPosted の処理順（フィンガー
    // プリント→重複判定→分類→破棄なら記録しない／配送が確定
    // したら記録）をそのままなぞる。
    // 準備: k9 で taskT1 の進捗→完了が適用され、墓標が立つ
    checkEq("dedupe: taskT1 progress applies on k9",
        StickySim.applyStickyKind("k9", KIND_BROWSER, "taskT1"),
        KIND_BROWSER)
    checkEq("dedupe: taskT1 completion applies on k9",
        StickySim.applyStickyKind("k9", KIND_BROWSER_COMPLETED, "taskT1"),
        KIND_BROWSER_COMPLETED)
    // T1 の旧進捗が届く（キー・タイトル・本文は T2 と同一文面）
    val fpT1 = DedupeSim.dedupeFingerprint(
        "k9", "taskT1", "Browser", "作業中です")
    check("dedupe: stale T1 post is not a duplicate",
        DedupeSim.isDuplicatePost(fpT1, 1_000L), false)
    checkEq("dedupe: stale T1 progress is discarded",
        StickySim.applyStickyKind("k9", KIND_BROWSER, "taskT1"),
        KIND_DISCARD)
    // 破棄したので記録は更新しない（処方 (2)）。同一フィンガー
    // プリントの再投稿でも、記録が無いため重複にはならない
    // （破棄の繰り返し自体は無害）
    check("dedupe: discarded post leaves no dedupe record",
        DedupeSim.lastFingerprint != fpT1, true)
    check("dedupe: discarded fingerprint is not a duplicate",
        DedupeSim.isDuplicatePost(fpT1, 2_000L), false)
    // 直後（5秒後）に T2 の同一文面が届く。実行IDが違うため
    // フィンガープリントが変わり（処方 (1)）、重複として
    // 落ちずに分類へ届いて受理される
    val fpT2 = DedupeSim.dedupeFingerprint(
        "k9", "taskT2", "Browser", "作業中です")
    check("dedupe: fingerprint differs by task id",
        fpT1 != fpT2, true)
    check("dedupe: T2 post right after discard is not a duplicate",
        DedupeSim.isDuplicatePost(fpT2, 6_000L), false)
    checkEq("dedupe: T2 progress accepted after T1 discard",
        StickySim.applyStickyKind("k9", KIND_BROWSER, "taskT2"),
        KIND_BROWSER)
    // 配送が確定した T2 は記録する。以後の同一文面の繰り返しは
    // 従来どおり重複として抑制され、窓を過ぎれば通る
    DedupeSim.recordDedupePost(fpT2, "k9", 6_000L)
    check("dedupe: delivered T2 post is recorded",
        DedupeSim.lastFingerprint == fpT2, true)
    check("dedupe: same T2 post within window is duplicate",
        DedupeSim.isDuplicatePost(fpT2, 9_000L), true)
    check("dedupe: same T2 post after window is not duplicate",
        DedupeSim.isDuplicatePost(fpT2, 16_001L), false)

    // ---- v3.9.27 再々々々々々レビュー修正（subtask 1291、確認
    // 事項）: Markdown 引用行の承認偽陽性 ----
    // 行頭の > は引用符ガードの対象外で、正規化が > を剥がして
    // 文型に一致してしまっていた。引用として承認にしない
    checkEq("approval: markdown-quoted banner is not approval notice",
        parseNotificationSpecial("みゅーちゃん",
            "> みゅーちゃんさんは承認を得る必要があります")?.kind,
        null)
    checkEq("approval: markdown-quoted banner classifies normal",
        classifyNotification("みゅーちゃん",
            "> みゅーちゃんさんは承認を得る必要があります"),
        KIND_NORMAL)
    // 複数行の中の引用行も承認にしない（全文照合でも化けない）
    checkEq("approval: markdown-quoted banner among lines is not approval",
        parseNotificationSpecial("みゅーちゃん",
            "さっきの表示はこれでした\n" +
                "> みゅーちゃんさんは承認を得る必要があります")?.kind,
        null)
    // 正系の維持: 引用でないバナー行は従来どおり検知する
    checkEq("approval: unquoted banner still approval after md guard",
        parseNotificationSpecial("みゅーちゃん",
            "みゅーちゃんさんは承認を得る必要があります")?.kind,
        SPECIAL_APPROVAL_NOTICE)


    // ---- v3.9.34 (subtask 1473): ブラウザの状態カード「対応が必要です」 ----
    // 2026-11-25 の実機確認: ブラウザ担当が「待機中・対応が必要です」状態
    // でも赤グローにならなかった。カード（タイトルにブラウザ）＋行全体が
    // 状態文の場合だけ対応必須にする。
    checkEq("browser status card waiting-action is browser_action",
        classifyNotification("ブラウザ", "待機中・対応が必要です"),
        KIND_BROWSER_ACTION)
    checkEq("browser status card bare action-required is browser_action",
        classifyNotification("ブラウザ", "対応が必要です"),
        KIND_BROWSER_ACTION)
    checkEq("browser status card action-required with period is browser_action",
        classifyNotification("ブラウザ", "対応が必要です。"),
        KIND_BROWSER_ACTION)
    checkEq("browser status card action-required among lines is browser_action",
        classifyNotification("ブラウザ", "待機中・対応が必要です\nログインが必要です"),
        KIND_BROWSER_ACTION)
    checkEq("browser card with empty body stays browser",
        classifyNotification("ブラウザ", ""),
        KIND_BROWSER)
    // ガード: ブラウザカードでない通知の同じ文面は通常メッセージのまま
    // （会話文の引用を拾わない）
    checkEq("same status text without browser card is normal",
        classifyNotification("みゅーちゃん", "待機中・対応が必要です"),
        KIND_NORMAL)
    // 注意: この文面は30字ちょうどで「ブラウザ」を含むため、既存の
    // v3.9.19 ルール（語の一致＋短文の構造）で KIND_UNKNOWN_TASK に
    // なる。ここで見るのは対応必須（赤）にならないことで、通常扱い
    // への期待値ではない。
    checkEq("same status text in long chat line is not browser_action",
        classifyNotification("みゅーちゃん",
            "さっきブラウザの画面に「待機中・対応が必要です」と出ていたよ"),
        KIND_UNKNOWN_TASK)
    // ガード: カードでも行全体が状態文でなければ青のまま
    checkEq("browser card with other action text stays browser",
        classifyNotification("ブラウザ", "食べログの口コミ一覧を開く"),
        KIND_BROWSER)
    checkEq("browser card quoting status text in longer line stays browser",
        classifyNotification("ブラウザ", "対応が必要です、と表示されました"),
        KIND_BROWSER)
    // 既存の正系は維持: 引き継ぎ定型は従来どおり対応必須
    checkEq("handover template still browser_action",
        classifyNotification("", "操作を引き継ぎ、エージェントに戻してください。"),
        KIND_BROWSER_ACTION)

    // ---- v3.9.35 (subtask 2259): Codexレビュー指摘1・2の修正 ----
    // 指摘1: 完了・失敗・再開の通知に定型句が併記されても赤にしない。
    // 状態カード判定は完了・失敗判定の後に置き、再開信号は対象外。
    checkEq("browser completed with action phrase is completed not action",
        classifyNotification("ブラウザ", "完了しました\n対応が必要です"),
        KIND_BROWSER_COMPLETED)
    checkEq("browser failed with action phrase is failed not action",
        classifyNotification("ブラウザ", "ブラウザが失敗しました\n対応が必要です"),
        KIND_BROWSER_FAILED)
    checkEq("browser resumed with action phrase is browser not action",
        classifyNotification("ブラウザ", "再開しました\n対応が必要です"),
        KIND_BROWSER)
    // 状態行が先頭で完了行が後続でも、完了が優先される
    checkEq("browser action phrase first with completed after is completed",
        classifyNotification("ブラウザ", "対応が必要です\n完了しました"),
        KIND_BROWSER_COMPLETED)
    // 指摘2: 疑問符・説明文では赤にしない。カード形を実通知の形に絞る。
    checkEq("browser status card question is browser not action",
        classifyNotification("ブラウザ", "対応が必要です？"),
        KIND_BROWSER)
    checkEq("browser status card question ascii is browser not action",
        classifyNotification("ブラウザ", "対応が必要です?"),
        KIND_BROWSER)
    checkEq("explanation title with example status line is browser not action",
        classifyNotification("ブラウザ通知の説明", "表示例：\n対応が必要です"),
        KIND_BROWSER)
    checkEq("browser card with example header before status line is browser",
        classifyNotification("ブラウザ", "表示例：\n対応が必要です"),
        KIND_BROWSER)

    // ---- v3.9.36 (subtask 2260): Codex再レビュー指摘2の修正 ----
    // 定型句の後に表示例だと分かる文が続く説明文は赤にしない。
    // 実通知のカードは後続行も状態文だけのため、後続行に例示・
    // 引用・伝聞のマーカーがあれば説明文として扱う。
    checkEq("browser status card with example note after is browser not action",
        classifyNotification("ブラウザ", "待機中・対応が必要です\n上の行は通知の表示例です。"),
        KIND_BROWSER)
    checkEq("browser status card with quoted line after is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n「対応が必要です」と表示されました"),
        KIND_BROWSER)
    checkEq("browser status card with actually-not-needed note after is browser",
        classifyNotification("ブラウザ", "対応が必要です\n実際には対応不要です"),
        KIND_BROWSER)
    checkEq("browser status card with example sentence after is browser",
        classifyNotification("ブラウザ", "待機中・対応が必要です\nこの文面は例です"),
        KIND_BROWSER)
    // 正系の維持: 後続行が状態文だけの実通知形は従来どおり赤になる
    checkEq("browser status card bare with second status line is browser_action",
        classifyNotification("ブラウザ", "対応が必要です\nログインが必要です"),
        KIND_BROWSER_ACTION)

    // ---- v3.9.37 (subtask 2261): Codex再々レビュー指摘2の修正 ----
    // 後続行の説明文マーカーを拡充（見本／上記は／不要です／説明です）。
    // 既存マーカーを含まない表示例の言及（「上記は通知画面の見本です。
    // 操作は不要です。」）も赤にしない。後続行が2行に分かれる形も
    // 行ごとに判定されるため同じく赤にしない。
    checkEq("browser status card with sample note after is browser not action",
        classifyNotification("ブラウザ", "待機中・対応が必要です\n上記は通知画面の見本です。操作は不要です。"),
        KIND_BROWSER)
    checkEq("browser status card with split sample note after is browser",
        classifyNotification("ブラウザ", "待機中・対応が必要です\n上記は通知画面の見本です。\n操作は不要です。"),
        KIND_BROWSER)
    // 正系の維持: 待機中形の後続行が状態文だけの実通知形も赤になる
    checkEq("browser status card waiting with second status line is browser_action",
        classifyNotification("ブラウザ", "待機中・対応が必要です\nログインが必要です"),
        KIND_BROWSER_ACTION)

    // ---- v3.9.38 (subtask 2264): Codex再々々レビュー指摘2の修正 ----
    // 後続行の判定を文単位に分ける。「ログインが必要です。再登録は不要です。」
    // のように、対応が残っている文と「不要です」の文が同じ行にある場合、
    // 行全体にマーカーを当てると対応そのものまで除外してしまう。対応が残る
    // 文が1つでもあれば赤を維持し、説明文だけの場合だけ赤にしない。
    checkEq("browser status card with remaining action plus not-needed note is browser_action",
        classifyNotification("ブラウザ", "対応が必要です\nログインが必要です。再登録は不要です。"),
        KIND_BROWSER_ACTION)
    checkEq("browser status card with remaining action and not-needed note on separate lines is browser_action",
        classifyNotification("ブラウザ", "対応が必要です\nログインが必要です\n再登録は不要です。"),
        KIND_BROWSER_ACTION)
    // 行全体が引用符で囲まれた言及だけの後続行は、従来どおり説明文として扱う。
    checkEq("browser status card with quoted-only line after is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n「ログインが必要です」"),
        KIND_BROWSER)
    // 引用符の外側に「が必要です」がある後続行は、対応が残っている文として赤になる。
    checkEq("browser status card with quoted noun plus needed after is browser_action",
        classifyNotification("ブラウザ", "対応が必要です\n「ログイン」が必要です"),
        KIND_BROWSER_ACTION)

    // ---- v3.9.39 (subtask 2265): Codex再々々々レビュー指摘1・2・3の修正 ----
    // 1: 同じ文に「が必要です」と「と表示され」が同居する場合は、文全体を
    // 表示の言及とし、対応の文にはしない。
    checkEq("browser status card with needed plus display-mention in one sentence is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\nログインが必要ですと表示されても、対応は不要です。"),
        KIND_BROWSER)
    // 1の変形：引用除去と「と表示され」の組み合わせ。
    checkEq("browser status card with quoted needed plus display-mention is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n「ログインが必要です」と表示されても対応は不要です。"),
        KIND_BROWSER)
    // 2: 行の先頭に例示導入がある場合、その行全体を例として扱う。
    checkEq("browser status card with example framing at line start is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n以下は表示例です。ログインが必要です。"),
        KIND_BROWSER)
    // 2の変形：導入の印が「見本」の場合。
    checkEq("browser status card with sample framing at line start is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n以下は見本です。ログインが必要です。"),
        KIND_BROWSER)
    // 3: 引用除去後に句読点だけが残る行は、引用だけの行として扱う。
    checkEq("browser status card with quoted-only line plus period is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n「ログインが必要です」。"),
        KIND_BROWSER)
    // 3の変形：残りが「！」の場合。
    checkEq("browser status card with quoted-only line plus exclamation is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n「ログインが必要です」！"),
        KIND_BROWSER)

    // ---- v3.9.40 (subtask 2266): Codex 5回目レビュー指摘1・2・3の修正 ----
    // 1: ASCII の ' は、単語内のアポストロフィと対になった引用符を区別する。
    // 'ログインが必要です' は引用として除去され、赤にしない。
    checkEq("browser status card with single-quoted needed line is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n'ログインが必要です'"),
        KIND_BROWSER)
    // 1の変形：ダブルクォート対の場合も引用として除去される。
    checkEq("browser status card with double-quoted needed line is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n\"ログインが必要です\""),
        KIND_BROWSER)
    // 1の変形：引用符の中のアポストロフィ（Tom's）は引用を壊さない。
    checkEq("browser status card with apostrophe inside single quotes is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n'Tom's carが必要です'"),
        KIND_BROWSER)
    // 2: 行全体の例示導入は、先頭文が後続の例を導入する形に絞る。
    // 「サンプル画像のアップロードが必要です。」は先頭文そのものが対応要件のため赤になる。
    checkEq("browser status card with sample noun as action subject is browser_action",
        classifyNotification("ブラウザ", "対応が必要です\nサンプル画像のアップロードが必要です。"),
        KIND_BROWSER_ACTION)
    // 2の変形：「見本」も同じく対応対象の名詞として扱う。
    checkEq("browser status card with sample-image noun as action subject is browser_action",
        classifyNotification("ブラウザ", "対応が必要です\n見本画像のアップロードが必要です。"),
        KIND_BROWSER_ACTION)
    // 2の変形：導入の形（「以下はサンプルです」）は従来どおり行全体を例とする。
    checkEq("browser status card with sample intro framing at line start is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n以下はサンプルです。ログインが必要です。"),
        KIND_BROWSER)
    // 3: 表示・伝聞のマーカーの後ろの別の節にある「が必要です」は実際の対応要件。
    checkEq("browser status card with display-mention plus separate needed clause is browser_action",
        classifyNotification("ブラウザ", "対応が必要です\n画面にエラーと表示されていますが、ログインが必要です。"),
        KIND_BROWSER_ACTION)
    // 3の変形：マーカーより前の「が必要です」は表示内容のままだが、別の節の要件があれば赤になる。
    checkEq("browser status card with mentioned needed plus separate needed clause is browser_action",
        classifyNotification("ブラウザ", "対応が必要です\nログインが必要ですと表示されていますが、再登録が必要です。"),
        KIND_BROWSER_ACTION)
    // 3の変形：節の区切りが無い場合は、要件は表示内容のままで赤にしない。
    checkEq("browser status card with display-mention and needed without clause break is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\nと表示されるログインが必要です。"),
        KIND_BROWSER)

    // ---- v3.9.41 (subtask 2267): Codex 6回目レビュー指摘の修正 ----
    // 2: 「これは表示例です」のように例示を明示する文が先頭文の場合も、
    // 後続の「が必要です」は例文として扱い赤にしない（Codex 6回目レビュー例）。
    checkEq("browser status card with this-is-example framing at line start is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\nこれは表示例です。ログインが必要です。"),
        KIND_BROWSER)
    // 3: 要件の候補自体が表示・伝聞の内容に含まれる場合は、独立した要件
    // として数えない（Codex 6回目レビュー例）。「ログインが必要ですと
    // 表示されます」は表示内容そのもののため赤にしない。
    checkEq("browser status card with needed inside display mention is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n画面にはエラーと表示されますが、時々ログインが必要ですと表示されます。"),
        KIND_BROWSER)
    // 3の変形：表示内容の要件の後に、独立した要件があれば赤になる。
    checkEq("browser status card with displayed needed plus separate real needed is browser_action",
        classifyNotification("ブラウザ", "対応が必要です\n画面にはエラーと表示されますが、時々ログインが必要ですと表示されますが、対応が必要です。"),
        KIND_BROWSER_ACTION)
    // 3の変形：「と言われ」の形で表示内容に含まれる要件も赤にしない。
    checkEq("browser status card with needed inside hearsay mention is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n画面にはエラーと言われていますが、時々ログインが必要ですと言われています。"),
        KIND_BROWSER)

    // ---- v3.9.42 (subtask 2268): Codex 7回目レビュー指摘の修正 ----
    // 赤の確認候補：引用助詞「と」と表示動詞の間に短い修飾語（「赤字で」）
    // が挟まっても、表示内容として扱い赤にしない（Codex 7回目レビュー例）。
    checkEq("browser status card with needed inside display mention with short modifier is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n画面にはエラーと表示されますが、時々ログインが必要ですと赤字で表示されます。"),
        KIND_BROWSER)
    // 赤の確認候補の変形：修飾語が副詞（「大きく」）の場合も表示内容として扱う。
    checkEq("browser status card with needed inside display mention with adverb modifier is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n画面にはエラーと表示されますが、時々ログインが必要ですと大きく表示されます。"),
        KIND_BROWSER)
    // 赤の確認候補の変形：修飾語付きの表示内容の後に、独立した要件があれば赤になる。
    checkEq("browser status card with modified display mention plus separate real needed is browser_action",
        classifyNotification("ブラウザ", "対応が必要です\n画面にはエラーと表示されますが、時々ログインが必要ですと赤字で表示されますが、対応が必要です。"),
        KIND_BROWSER_ACTION)

    // ---- v3.9.43 (subtask 2269): Codex 8回目レビュー指摘の修正 ----
    // 5: 同じ節内で表示の修飾句と動詞の活用を認識する。「赤い文字で」
    // （5文字）のような長い修飾語や、「表示します」の活用形も表示内容
    // として扱い赤にしない（Codex 8回目レビュー例）。
    checkEq("browser status card with needed inside display mention with long modifier is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n画面にはエラーと表示されますが、時々ログインが必要ですと赤い文字で表示されます。"),
        KIND_BROWSER)
    checkEq("browser status card with needed inside display mention with verb conjugation is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n画面にはエラーと表示されますが、時々ログインが必要ですと赤字で表示します。"),
        KIND_BROWSER)
    // 5の変形：修飾語が5文字を超える副詞（「とても大きく」）の場合も表示内容として扱う。
    checkEq("browser status card with needed inside display mention with long adverb modifier is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n画面にはエラーと表示されますが、時々ログインが必要ですととても大きく表示されます。"),
        KIND_BROWSER)
    // 5の変形：位置の修飾句（「画面の中央に」）の場合も表示内容として扱う。
    checkEq("browser status card with needed inside display mention with position modifier is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n画面にはエラーと表示されますが、時々ログインが必要ですと画面の中央に表示されます。"),
        KIND_BROWSER)
    // 6: 文字数だけで許容せず、色・位置・大きさなど表示を修飾する句を
    // 判定する。「鍵が」のような表示内容でない名詞は表示内容にしない
    // ため赤のまま（Codex 8回目レビュー例）。
    checkEq("browser status card with needed before non-display noun is browser_action",
        classifyNotification("ブラウザ", "対応が必要です\n画面にはエラーと表示されますが、ログインが必要ですと鍵が表示されます。"),
        KIND_BROWSER_ACTION)
    // 6の変形：表示を表す名詞（「赤字」）＋がの形は、要件そのものの表示
    // のため赤にしない。
    checkEq("browser status card with needed inside display mention with display noun is browser not action",
        classifyNotification("ブラウザ", "対応が必要です\n画面にはエラーと表示されますが、ログインが必要ですと赤字が表示されます。"),
        KIND_BROWSER)

    // ---- Codex 9回目レビュー: 引用の後ろの表示内容・位置・頻度・活用 ----
    val neededLead = "対応が必要です\n画面にはエラーと表示されますが、"
    checkEq("display with a frequency modifier is browser not action",
        classifyNotification("ブラウザ", neededLead + "時々ログインが必要ですと何度も表示されます。"),
        KIND_BROWSER)
    checkEq("a key displayed in the center does not make the requirement a quote",
        classifyNotification("ブラウザ", neededLead + "ログインが必要ですと鍵が中央に表示されます。"),
        KIND_BROWSER_ACTION)
    checkEq("a warning displaying the requirement is browser not action",
        classifyNotification("ブラウザ", neededLead + "時々ログインが必要ですと警告が表示されます。"),
        KIND_BROWSER)
    checkEq("a message displaying the requirement is browser not action",
        classifyNotification("ブラウザ", neededLead + "時々ログインが必要ですとメッセージが表示されます。"),
        KIND_BROWSER)
    checkEq("display at the upper right of the login screen is browser not action",
        classifyNotification("ブラウザ", neededLead + "時々ログインが必要ですとログイン画面の右上に表示されます。"),
        KIND_BROWSER)
    checkEq("display in red with a polite past verb is browser not action",
        classifyNotification("ブラウザ", neededLead + "時々ログインが必要ですと赤字で表示しました。"),
        KIND_BROWSER)
    checkEq("display with frequency and position needs no preceding display marker",
        classifyNotification("ブラウザ", "対応が必要です\nログインが必要ですと何度も右上に表示されます。"),
        KIND_BROWSER)
    checkEq("a display noun and a location can both follow the quoted requirement",
        classifyNotification("ブラウザ", neededLead + "ログインが必要ですと警告が中央に表示されます。"),
        KIND_BROWSER)
    checkEq("a real requirement after a modified display stays browser_action",
        classifyNotification("ブラウザ", "対応が必要です\nログインが必要ですと赤字で表示しましたが、再登録が必要です。"),
        KIND_BROWSER_ACTION)
    checkEq("a real requirement before a modified display stays browser_action",
        classifyNotification("ブラウザ", "対応が必要です\n本人確認が必要です、ログインが必要ですと赤字で表示しました。"),
        KIND_BROWSER_ACTION)

    println("TOTAL: ${passed + failed} / PASS: $passed / FAIL: $failed")
    if (failed > 0) kotlin.system.exitProcess(1)
    println("ALL PASS")
}
'''

out = body + "\n" + test
OUT.write_text(out, encoding="utf-8")
print(f"written {OUT}")
