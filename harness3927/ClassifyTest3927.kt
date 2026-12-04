const val KIND_BROWSER = 0

const val KIND_WORKING = 1

const val KIND_NORMAL = 2

const val KIND_UNKNOWN_TASK = 3

const val KIND_SPECIAL = 4

const val KIND_BROWSER_COMPLETED = 5

const val KIND_BROWSER_ACTION = 6

const val KIND_BROWSER_FAILED = 7

const val KIND_DISCARD = -1

const val SPECIAL_APPROVAL_START = 10

const val SPECIAL_APPROVAL_END = 11

const val SPECIAL_DOWNLOAD = 12

const val SPECIAL_BROWSER_ACTION_START = 14

const val SPECIAL_BROWSER_ACTION_END = 15

const val SPECIAL_APPROVAL_NOTICE = 13

const val SPECIAL_WAITING_START = 16

const val SPECIAL_WAITING_END = 17

const val APPROVAL_NOTICE_REQUEST_ID = "notification"

const val APPROVAL_NOTICE_PHRASE = "承認を得る必要があります"

const val APPROVAL_NOTICE_TEXT_MAX_CHARS = 120

const val STATUS_TEXT_MAX_CHARS = 30

const val BROWSER_ACTION_TEXT_MAX_CHARS = 120

data class SpecialTag(
    val kind: Int,
    val payload: String,
    val displayText: String,
    val taskId: String? = null
)

const val BROWSER_STATUS_LABEL =
    """(?:Browser\b(?:\s+(?:task|work|operation)\b)?|ブラウザー?(?:の?(?:作業|操作|タスク))?)"""

const val SUCCESS_STATUS =
    """(?:(?:successfully\s+)?completed?(?:\s+(?:the\s+)?task)?(?:\s+successfully)?|succeeded|done|(?:正常に)?完了(?:しました|いたしました)?|(?:作業|タスク)完了(?:しました|いたしました)?)"""

val BROWSER_LABEL = Regex(BROWSER_STATUS_LABEL, RegexOption.IGNORE_CASE)

val BROWSER_SUCCESS_STATUS = Regex(SUCCESS_STATUS, RegexOption.IGNORE_CASE)

val BROWSER_ACTION_PATTERN_EN =
    Regex("""(?i)(navigating to|opening|loading|waiting for|clicking|typing|scrolling|searching|reading|pressing|selecting|submitting|visiting)\s+.{1,40}""")

val BROWSER_SUCCESS_HEADER = Regex(
    """$BROWSER_STATUS_LABEL\s*(?:が|は|の|[:：・—–-])?\s*$SUCCESS_STATUS""",
    RegexOption.IGNORE_CASE
)

val BROWSER_FAILURE_HEADER = Regex(
    """(?:$BROWSER_STATUS_LABEL\s*(?:が|は|の|に|[:：・—–-])?\s*)?(?:failed\b|cancell?ed\b|timed out\b|失敗|キャンセル|タイムアウト).*""",
    RegexOption.IGNORE_CASE
)

val BROWSER_FAILURE_HEADER_STRICT = Regex(
    """$BROWSER_STATUS_LABEL\s*(?:が|は|の|に|[:：・—–-])?\s*(?:failed\b|cancell?ed\b|timed out\b|失敗|キャンセル|タイムアウト).*""",
    RegexOption.IGNORE_CASE
)

val BROWSER_FAILURE_DETAIL = Regex(
    """(?i)(?:partially\b|with\s+(?:an?\s+)?errors?\b|一部失敗|エラー).*"""
)

val BROWSER_FAILURE_STATUS_ONLY = Regex(
    """(?:failed|cancell?ed|timed\s?out|失敗(?:しました)?|キャンセル(?:しました)?|タイムアウト(?:しました)?)""",
    RegexOption.IGNORE_CASE
)

val BROWSER_ACTION_TEMPLATE = Regex(
    """(?:ブラウザの|引き継ぎのために|このウェブサイトの管理を完了するために)?""" +
        """操作を引き継ぎエージェントに戻してください"""
)

val BROWSER_ACTION_QUOTE_MARKERS = listOf(
    "『", "』", "「", "」", "例：", "例:",
    "と表示され", "と言われ", "という表示", "とのこと",
    "って言", "と言って"
)

val STATUS_TEXT_PATTERNS: List<Regex> = listOf(
    // 「処理中」「考え中…」などキーワード単体（＋末尾の句読点・省略記号のみ）
    Regex("""(処理中|考え中|生成中|応答中|入力中|作業中|実行中|読み込み中|接続中)[。…・]*"""),
    // 「処理中です」「生成中です」形式
    Regex("""(処理中|考え中|生成中|応答中|入力中|作業中|実行中|読み込み中|接続中)です[。…]*"""),
    // 「処理中です…アシスタントからのリクエストを処理中です」のような連結形式
    Regex("""(処理中|考え中|生成中|応答中|入力中|作業中|実行中|読み込み中|接続中)です[。…].*"""),
    // 「リクエストを処理中です」「〜を処理中です」形式
    Regex(""".{1,24}を(処理中|実行中)です[。…]*"""),
    // 「みゅーちゃんがリクエストを処理中です」形式（主語＋目的語）
    Regex(""".{1,16}が.{1,16}を(処理中|実行中)です[。…]*"""),
    // 「ページを開いています」形式
    Regex(""".{0,24}(開いています|読み込んでいます|接続しています|実行しています|考えています|生成しています)[。…]*"""),
    // 英語の状態文（単体／短い文末）
    Regex("""(?i)(thinking|processing|working|loading|opening)[.…]*"""),
    Regex("""(?i).{1,24}\b(thinking|processing|working|loading|opening)\b[.…]*""")
)

val BROWSER_BODY_PATTERNS: List<Regex> = listOf(
    // 「ブラウザを操作しています」「ブラウザで開いています」形式
    Regex(""".{0,24}ブラウザ.{0,16}(操作しています|操作中|開いています|実行しています|実行中)[。…]*"""),
    // 「ブラウザで〜を開く」のようなアクション文そのものが短文で来た場合
    Regex("""ブラウザで.{1,20}(開く|開いています|表示しています)[。…]*""")
)

val BROWSER_BODY_PATTERNS_EN: List<Regex> = listOf(
    BROWSER_ACTION_PATTERN_EN,
    // 「Browser completed ...」のような、Browser で始まる短い状態・要約文
    Regex("""(?i)browser\s+.{1,40}""")
)

val BROWSER_RESUME_PATTERNS: List<Regex> = listOf(
    Regex("""(?:.{1,20}を)?再開(?:しました|した|済み|されました|された)"""),
    Regex("""(?i)(?:browser(?:\s+(?:task|work|operation))?\s+|task\s+)?resumed""")
)

val TASK_CARD_GUARD_WORDS =
    listOf("ブラウザ", "処理中", "リクエスト")

val TASK_CARD_GUARD_WORDS_EN =
    listOf("Browser", "Running", "Completed", "Failed")

val REQUIREMENT_DISPLAY_MENTION = run {
    // 引用助詞「と」と表示動詞の間は、表示内容を指す主語と
    // 頻度・場所・書式の修飾句を受ける。「鍵が」など別の主語は受けない。
    val spaces = "[ \t　]*"
    val displaySubject =
        "(?:赤字|文字|文言|警告(?:文|メッセージ)?|(?:エラー|注意|通知|案内)?メッセージ|通知文|テキスト)が$spaces"
    val frequency = "(?:(?:何度|何回|幾度|数回)も|何回か|繰り返し|時々|ときどき|毎回|常に|再度)"
    val screen = "[a-zA-Z0-9０-９ァ-ヶー一-龯]*(?:画面|ウィンドウ|ダイアログ|ページ|パネル)"
    val screenArea = "(?:${screen}の)?(?:中央|真ん中|上|下|左|右|左上|左下|右上|右下)(?:の?隅|端|部)?"
    val position = "(?:$screenArea|$screen|ここ|そこ)(?:に|で)"
    val format = "(?:赤字|黒字|青字|太字|斜体|(?:赤い|黒い|青い|白い|大きな|小さな)?文字|" +
        "英語|日本語|吹き出し|ポップアップ)(?:で|に)"
    val manner = "(?:(?:とても|より|もっと|少し)?(?:大きく|小さく)|はっきり|目立つように)"
    val modifiers = "(?:(?:$frequency|$position|$format|$manner)$spaces)*+"
    val verb = "(?:表示(?:され|する|し(?:ます|ました|た|て|ない|ません))|" +
        "言(?:われ|って|った|います|いました|う))"
    Regex("が必要です[、 \t　]*と$spaces$modifiers(?:$displaySubject$modifiers)?$verb")
}

fun parseSpecialTag(text: String): SpecialTag? {
    val words = listOf(
        "承認待ち" to SPECIAL_APPROVAL_START,
        "承認終了" to SPECIAL_APPROVAL_END,
        "ダウンロード完了" to SPECIAL_DOWNLOAD,
        // v3.9.22 (subtask 988): ブラウザ対応必須の開始・終了
        "ブラウザ対応必須" to SPECIAL_BROWSER_ACTION_START,
        "ブラウザ対応終了" to SPECIAL_BROWSER_ACTION_END,
        // v3.9.27 (subtask 1260): 対応待ちの開始・終了。
        // 承認系と同じ else 側の解析（先頭トークン＝ID、
        // 残り＝表示本文、IDなしは無効入力）へ流す
        "対応待ち" to SPECIAL_WAITING_START,
        "対応待ち終了" to SPECIAL_WAITING_END
    )
    for ((word, kind) in words) {
        for (form in listOf("#$word", "＃$word", word)) {
            if (!text.startsWith(form)) continue
            val rest = text.substring(form.length)
            if (rest.isNotEmpty() &&
                rest[0] != ' ' && rest[0] != '　' && rest[0] != '\n'
            ) {
                continue
            }
            val after = rest.trimStart(' ', '　', '\n')
            return when (kind) {
                SPECIAL_DOWNLOAD -> downloadSpecial(after.trim())
                SPECIAL_BROWSER_ACTION_START, SPECIAL_BROWSER_ACTION_END -> {
                    // v3.9.22: 先頭2トークンが「タスクID 要求ID」、
                    // 残りが表示本文。トークンが1つだけなら要求ID
                    // のみ（タスクIDなし）として扱う。どちらも
                    // 無いタグは承認系と同じく無効入力にする。
                    val tokens = after.split(' ', '　', '\n')
                        .filter { it.isNotEmpty() }
                    when {
                        tokens.isEmpty() -> null
                        tokens.size == 1 -> SpecialTag(kind, tokens[0], "")
                        else -> {
                            val sep1 = after.indexOfFirst {
                                it == ' ' || it == '　' || it == '\n'
                            }
                            val rest1 = after.substring(sep1 + 1)
                                .trimStart(' ', '　', '\n')
                            val sep2 = rest1.indexOfFirst {
                                it == ' ' || it == '　' || it == '\n'
                            }
                            val display = if (sep2 < 0) {
                                ""
                            } else {
                                rest1.substring(sep2 + 1).trim()
                            }
                            SpecialTag(kind, tokens[1], display, tokens[0])
                        }
                    }
                }
                else -> {
                    // 先頭トークンが要求ID、残りが表示本文。
                    // 要求IDのない承認タグは無効入力として
                    // 扱い、特殊タグとは認めない
                    val sep = after.indexOfFirst {
                        it == ' ' || it == '　' || it == '\n'
                    }
                    val id = if (sep < 0) {
                        after
                    } else {
                        after.substring(0, sep)
                    }
                    if (id.isBlank()) {
                        null
                    } else if (sep < 0) {
                        SpecialTag(kind, id, "")
                    } else {
                        SpecialTag(
                            kind,
                            id,
                            after.substring(sep + 1).trim()
                        )
                    }
                }
            }
        }
    }
    return null
}

fun downloadSpecial(name: String): SpecialTag {
    val headline = "ダウンロードが完了しました"
    // v3.9.6: 長いファイル名は中間省略で表示する（subtask 278）。
    // 拡張子を含む末尾を残し、先頭と末尾の間で省略する。
    val displayName = if (name.length > 36) {
        name.substring(0, 18) + "…" + name.substring(name.length - 14)
    } else {
        name
    }
    return SpecialTag(
        SPECIAL_DOWNLOAD, name,
        if (name.isEmpty()) headline else "$headline\n$displayName"
    )
}

fun parseNotificationSpecial(title: String, body: String): SpecialTag? {
    val result = parseNotificationSpecialRaw(title, body) ?: return null
    if (result.kind != SPECIAL_APPROVAL_NOTICE) return result
    // v3.9.27 レビュー修正（subtask 1264、P2-2）: 分類に使った
    // 文面と表示する本文を分ける。承認バナーで検知した場合の
    // 表示本文は、バナーの行そのものではなく元の本文（空なら
    // タイトル）全体にする。タイトル側で検知した形では元の
    // 本文にある操作依頼が、行単位で検知した形では説明文を
    // 含む本文全体が、吹き出しと呼び戻し通知に残るようにする。
    val source = (if (body.isNotBlank()) body else title).trim()
    return if (source.isNotEmpty() && source != result.displayText) {
        result.copy(displayText = source)
    } else {
        result
    }
}

fun parseNotificationSpecialRaw(title: String, body: String): SpecialTag? {
    if (body.isBlank()) {
        return parseSpecialTag(title.trim())
            ?: parseApprovalNotice(title.trim())
    }
    return parseSpecialTag(body.trim())
        ?: parseApprovalNotice(body.trim())
        // v3.9.23 (subtask 1196): 承認バナーの文面がタイトル側に
        // 載り、本文に別の文がある形でも検知する。従来は本文が
        // 空でない場合に parseApprovalNotice をタイトルへ適用
        // しておらず、承認通知が通常メッセージ扱いに落ちていた
        // （933 再調査 §1.3 の設計記述「本文またはタイトル」と
        // 実装が非対称だった）。ダウンロードのタイトル側
        // フォールバックと同じ型で、120字上限と中核句の
        // ガードは parseApprovalNotice 側にそのまま委ねる。
        ?: parseApprovalNotice(title.trim())
        ?: parseSpecialTag(title.trim())
            ?.takeIf { it.kind == SPECIAL_DOWNLOAD }
            ?.let { if (it.payload.isEmpty()) downloadSpecial(body.trim()) else it }
}

fun parseApprovalNotice(text: String): SpecialTag? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    // v3.9.27 再々々々レビュー修正（subtask 1283、継続P2-2）:
    // 全文照合でも引用符を含む文は照合対象にしない（行単位
    // 照合と扱いを揃えた）。1268 で入れた引用符剥がしは
    // 「文面全体が引用行だけ」の形を強い形として残して
    // いたが、その形は実機で確認された本物のバナー
    // （引用符なし2形式）には無く、通常返信がバナー文を
    // 1行だけ引用した形と区別がつかない（先生の指摘）。
    // 検知の本命はタグ方式で、バナー検知は補助のため、
    // 引用符で囲まれた形は言及として外す。判定の実体は
    // isApprovalBannerLine 側（引用符を含む行・文は一律に
    // 対象外）にある。
    if (trimmed.length <= APPROVAL_NOTICE_TEXT_MAX_CHARS &&
        isApprovalBannerLine(trimmed)
    ) {
        return SpecialTag(
            SPECIAL_APPROVAL_NOTICE, APPROVAL_NOTICE_REQUEST_ID, trimmed
        )
    }
    for (line in trimmed.lineSequence()) {
        val segment = line.trim()
        if (segment.isEmpty() ||
            segment.length > APPROVAL_NOTICE_TEXT_MAX_CHARS
        ) continue
        // v3.9.27 再々々レビュー修正（subtask 1278、P2-2）:
        // 行単位の照合では、引用符を含む行は言及・引用と
        // みなして照合対象にしない。
        // v3.9.27 再々々々レビュー修正（subtask 1283、
        // 継続P2-2）: 全文照合も同じ扱いに揃えた（上の
        // 全文照合のコメントを参照）。引用符剥がしは廃止し、
        // 引用符を含む行・文は全文・行単位のどちらでも
        // 照合対象にしない。
        if (!isApprovalBannerLine(segment)) {
            continue
        }
        return SpecialTag(
            SPECIAL_APPROVAL_NOTICE, APPROVAL_NOTICE_REQUEST_ID, segment
        )
    }
    return null
}

fun isApprovalBannerLine(line: String): Boolean {
    if (line.startsWith("例：") || line.startsWith("例:")) return false
    if (line.endsWith("？") || line.endsWith("?")) return false
    // v3.9.27 再々々々々レビュー修正（subtask 1287、補足）:
    // 引用符ガードの対象を「」『』以外へ広げた。下の正規化は
    // 文字と数字以外を全て取り除くため、「“…”」や半角の
    // "…" で囲まれた引用行でも、囲みが剥がれて文型に一致
    // してしまう偽陽性があった（先生の補足指摘）。引用符の
    // 類を含む行・文は言及・引用として一律に対象外にする。
    // 本物のバナー（実機確認済みの2形式）は引用符の類を
    // 含まないため、この拡張で取りこぼしは生じない。
    if (line.contains('「') || line.contains('」') ||
        line.contains('『') || line.contains('』') ||
        line.contains('“') || line.contains('”') ||
        line.contains('‘') || line.contains('’') ||
        line.contains('"') || line.contains('\'')
    ) return false
    // v3.9.27 再々々々々々レビュー修正（subtask 1291、確認
    // 事項）: Markdown の引用行（行頭の >）も言及として
    // 対象外にする。下の正規化は > も剥がしてしまうため、
    // 「> みゅーちゃんさんは承認を得る必要があります」が
    // 文型に一致して承認に化ける偽陽性があった（先生の
    // 確認事項）。引用符ガードと同じ考え方で、全文照合
    // （引数が文面全体）ではいずれかの行が引用行なら全体
    // を対象外にし、行単位照合ではその行だけを対象外に
    // する。本物のバナー（実機確認済みの2形式）は引用行
    // を含まないため、取りこぼしは生じない。
    if (line.lineSequence().any {
            it.trimStart().startsWith(">")
        }
    ) return false
    val normalized = line.filter { it.isLetterOrDigit() }
    return APPROVAL_NOTICE_TEMPLATE.matches(normalized)
}

fun isBrowserActionRequired(title: String, body: String): Boolean {
    val text = (if (body.isNotBlank()) body else title).trim()
    if (text.isEmpty() ||
        text.length > BROWSER_ACTION_TEXT_MAX_CHARS
    ) return false
    if (BROWSER_ACTION_QUOTE_MARKERS.any { text.contains(it) }) {
        return false
    }
    // 読点等の揺れを吸収するため、句読点と空白を除いてから
    // 定型文全体と照合する
    val normalized = text.filterNot {
        it in "、。・，,.　 \n\t：:！!？?"
    }
    return BROWSER_ACTION_TEMPLATE.matches(normalized)
}

fun isBrowserActionStatusCard(title: String, body: String): Boolean {
    // v3.9.35 (subtask 2259): 明示的な再開通知は対象外にする。
    // 再開の信号は同じタスクの赤グロー解除に使うため、再開通知
    // に定型句が併記されていても赤へ振り分けない。
    if (isBrowserResumeSignal(title, body)) return false
    // v3.9.35 (subtask 2259): カード形を実通知で確認した形に
    // 絞る。タイトルがブラウザラベルそのもの（「ブラウザ」／
    // 「Browser」等）の場合だけ対象にする。「ブラウザ通知の
    // 説明」のように「ブラウザ」を含むだけのタイトルは、会話文・
    // 説明文の可能性があるため外す。
    if (!BROWSER_LABEL.matches(terminalFirstLine(title))) {
        return false
    }
    val text = (if (body.isNotBlank()) body else title).trim()
    if (text.isEmpty()) return false
    // 状態行は先頭行だけを見る。実通知のカード（2026-11-25）は
    // 状態行が先頭にあり、2行目以降は別の状態文が続く形だった。
    // 「表示例：」の後に状態行が来る説明文は対象外になる。
    val firstLine = text.lineSequence().first().trim()
    // 疑問符を含む行は照合前に除外する（isBrowserResumeSignal
    // と同じ考え方）。「対応が必要です？」は質問であり状態では
    // ないため、正規化で疑問符を落として一致させない。
    if (firstLine.contains('？') || firstLine.contains('?')) {
        return false
    }
    // isBrowserActionRequired と同じ正規化（句読点・空白を除く）
    // で行全体と照合する。
    val normalized = firstLine.filterNot {
        it in "、。・，,.　 \n\t：:！!"
    }
    if (normalized != "対応が必要です" &&
        normalized != "待機中対応が必要です"
    ) {
        return false
    }
    // v3.9.36 (subtask 2260): 定型句の後に表示例だと分かる文が
    // 続く説明文は対象外にする。実通知のカードは後続行も状態文
    // だけだが、「待機中・対応が必要です\n上の行は通知の表示例
    // です。」のように先頭行が表示例だと分かる文が来る形は、
    // 定型句の言及であり実通知ではない（Codex再レビュー指摘2）。
    // 後続行に例示・引用・伝聞のマーカーがあれば赤にしない
    // （isApprovalBannerLine・BROWSER_ACTION_QUOTE_MARKERS と
    // 同じ考え方）。
    // v3.9.37 (subtask 2261): 説明文マーカーを拡充する。既存の
    // マーカーに加え、「見本」「上記は」「不要です」「説明です」
    // も説明文の印とする。「上記は通知画面の見本です。操作は
    // 不要です。」のような表示例の言及は、これらのいずれかに
    // 当たるため赤にしない。実通知の後続行は状態文だけのため
    // 正系は維持される。
    // v3.9.38 (subtask 2264): 後続行の判定を文単位に分ける
    // （Codex再々々レビュー指摘2）。「ログインが必要です。再登
    // 録は不要です。」のように、対応が残っている文と「不要です」
    // の文が同じ行にある場合、行全体にマーカーを当てると対応
    // そのものまで除外してしまう。文ごとに分け、「〜が必要です」
    // のように対応が残っている文が1つでもあれば赤を維持し、説
    // 明文だけの場合だけ赤にしない。引用符の中の「が必要です」
    // は言及のため、引用部分を除いてから判定する。引用符の扱い
    // は removeQuotedParts に寄せたため、引用符そのもののマー
    // カーは一覧から外す（行全体が引用だけの行は、除いた後に空
    // になるため説明文として扱う）。
    val exampleMarkers = listOf(
        "表示例", "例です", "例文", "例えば", "例：", "例:",
        "上の行は", "この文面は例", "実際には", "サンプル",
        "という表示", "と表示され", "と言われ", "とのこと",
        "って言", "と言って",
        "見本", "上記は", "不要です", "説明です"
    )
    // v3.9.39 (subtask 2265): 後続行の判定をさらに精緻化する
    // （Codex再々々々レビュー指摘1・2・3）。(a) 文の中では表示・
    // 言及のマーカーを先に評価する。「ログインが必要ですと表示
    // されても、対応は不要です。」のように、同じ文に「が必要です」
    // と「と表示され」が同居する場合は、文全体が表示の言及のた
    // め対応の文として数えない。マーカーを含む文は例示の文と
    // し、「が必要です」を含んでいても対応にはしない。ただし
    // 「不要です」だけは別で、同じ文に「が必要です」と「不要です」
    // が同居しても、不要なのが別の対象（再登録）なら対応は残る
    // ため、「不要です」はこの優先判定には入れない（「不要です」
    // だけの文は従来どおり例示の文）。(b) 行の先頭に「以下は表示
    // 例です」のような例示導入がある場合、その行に続く例文（2文
    // 目以降の「が必要です」）も例として扱う。例示のスコープを
    // 行全体に広げる。導入の印は「表示例」「例です」「例文」
    // 「見本」「サンプル」など、文面そのものが例だと示す語に限
    // る。(c) 引用除去後に句読点・空白だけが残る行は、引用だけの
    // 行として扱う。「「ログインが必要です」。」は除いた後に
    // 「。」だけが残るため、従来は文分割後に空文しかなく末尾の
    // return true に達して赤になっていた。
    // v3.9.40 (subtask 2266): 名詞型のマーカー（「表示例」
    // 「例文」「サンプル」「見本」）は言及マーカーから外す
    // （Codex 5回目レビュー指摘2）。これらは対応対象を表す名詞
    // の修飾語になりうるため、「サンプル画像のアップロードが
    // 必要です。」のような実際の対応要件まで例示にしてしまう。
    // これらの語だけの文（「これはサンプルです」）は、後段の
    // exampleMarkers で従来どおり例示になる。
    val mentionMarkers = exampleMarkers.filter {
        it != "不要です" && it != "表示例" && it != "例文" &&
            it != "サンプル" && it != "見本"
    }
    val framingMarkers = listOf(
        "表示例", "例です", "例文", "例えば", "例：", "例:",
        "見本", "サンプル"
    )
    // v3.9.40 (subtask 2266): 行全体を例とするのは、先頭文が
    // 後続の例を導入する形の場合に絞る（Codex 5回目レビュー指
    // 摘2）。導入の印は「以下は」「次の」「下記」「上記」
    // 「この」のような後続を示す語で、先頭文そのものが対応要
    // 件の文（「が必要です」を含む）場合は導入ではない。
    // v3.9.41 (subtask 2267): 「これは」も導入の語に加える
    // （Codex 6回目レビュー指摘2）。「これは表示例です」は
    // 例示を明示する文だが、「これは」は「この」を部分文字列
    // として含まない（これは＝こ・れ・は、に対して「この」は
    // こ・の）ため従来の判定に当たらず、2文目の「が必要です」
    // が実際の要件として拾われて赤になっていた。「サンプル画
    // 像」のような対応対象の名詞との区別は、従来どおり先頭文
    // そのものに「が必要です」が無い場合だけ導入とする条件で
    // 保つ（「サンプル画像のアップロードが必要です。」は「これ
    // は」を含まず、先頭文そのものが対応要件のため赤のまま）。
    val framingIntroWords = listOf(
        "以下は", "以下に", "次の", "下記の", "下記は",
        "上記の", "上記は", "この", "これは"
    )
    var hasActionSentence = false
    var hasExampleSentence = false
    for (line in text.lineSequence().drop(1)) {
        val rest = line.trim()
        if (rest.isEmpty()) continue
        val unquotedLine = removeQuotedParts(rest) ?: return false
        // (c) 引用除去後に句読点・空白だけが残る行は、引用だけの
        // 言及の行（空の行も同じ扱い）。
        if (unquotedLine.filterNot {
                it in "、。・，,.　 \n\t：:！!？?"
            }.isEmpty()
        ) {
            hasExampleSentence = true
            continue
        }
        val sentences = unquotedLine.split('。', '！', '？')
            .map { it.trim() }.filter { it.isNotEmpty() }
        // (b) 行の先頭の文が例示導入なら、その行全体を例として
        // 扱う（2文目以降の「が必要です」も例文）。v3.9.40
        // (subtask 2266): 導入の形に絞る。先頭文が例を示す語を
        // 含むだけでは足りず、後続を示す語（「以下は」「次の」
        // など）も含み、かつ先頭文そのものに「が必要です」が無
        // い場合だけ行全体を例とする。「サンプル画像のアップ
        // ロードが必要です。」は先頭文そのものが対応要件の文
        // のため導入ではない。
        if (sentences.isNotEmpty() &&
            framingMarkers.any { sentences[0].contains(it) } &&
            framingIntroWords.any { sentences[0].contains(it) } &&
            !sentences[0].contains("が必要です")
        ) {
            hasExampleSentence = true
            continue
        }
        for (s in sentences) {
            // (a) 表示・言及のマーカーを含む文は例示の文とし、
            // 「が必要です」を含んでいても対応の文にはしない。
            // v3.9.40 (subtask 2266): ただし表示・伝聞のマー
            // カーの後ろの別の節に「が必要です」がある場合は、
            // その要件は実際の対応として数える（Codex 5回目レ
            // ビュー指摘3）。「画面にエラーと表示されています
            // が、ログインが必要です。」は、後半の節が実際の対
            // 応要件。マーカーより前にある「が必要です」は表示
            // 内容そのもののため言及のまま。
            val requirementMentions = REQUIREMENT_DISPLAY_MENTION.findAll(s).toList()
            if (requirementMentions.isNotEmpty() || mentionMarkers.any { s.contains(it) }) {
                if (hasSeparateRequirementClause(s, requirementMentions)) {
                    hasActionSentence = true
                } else {
                    hasExampleSentence = true
                }
            } else if (s.contains("が必要です")) {
                hasActionSentence = true
            } else if (exampleMarkers.any { s.contains(it) }) {
                hasExampleSentence = true
            }
        }
    }
    if (hasExampleSentence && !hasActionSentence) return false
    return true
}

fun isBrowserResumeSignal(title: String, body: String): Boolean {
    val line = (if (body.isNotBlank()) body else title)
        .trim().lineSequence().first().trim()
    if (line.contains('？') || line.contains('?')) return false
    val text = line.trimEnd('.', '。', '!', '！', '…')
    if (text.isEmpty() || text.length > STATUS_TEXT_MAX_CHARS) {
        return false
    }
    return BROWSER_RESUME_PATTERNS.any { it.matches(text) }
}

fun removeQuotedParts(line: String): String? {
    val openToClose = mapOf(
        '「' to '」', '『' to '』', '"' to '"', '“' to '”',
        '‘' to '’', '\'' to '\''
    )
    // Don't・Tom's・80's や L'écran の ' は単語内のアポストロフィ。
    // 英字・ラテン文字と、日本語のラベルに続く「'ボタン」を区別する。
    fun isLatinLetter(ch: Char): Boolean {
        return ch in 'a'..'z' || ch in 'A'..'Z' ||
            ch in '\u00C0'..'\u00D6' || ch in '\u00D8'..'\u00F6' ||
            ch in '\u00F8'..'\u00FF' || ch in '\u0100'..'\u017F'
    }
    fun isApostrophe(index: Int): Boolean {
        if (index <= 0 || index >= line.length - 1) return false
        val prev = line[index - 1]
        val next = line[index + 1]
        val prevIsWordChar = isLatinLetter(prev) || prev.isDigit()
        val nextIsWordChar = isLatinLetter(next)
        return prevIsWordChar && nextIsWordChar
    }
    val labelSuffix = Regex(
        "buttons?|links?|labels?|menus?|tabs?|icons?|checkbox(?:es)?", RegexOption.IGNORE_CASE
    )
    val out = StringBuilder()
    val stack = mutableListOf<Char>()
    var i = 0
    while (i < line.length) {
        val ch = line[i]
        if (ch == '\'' && isApostrophe(i)) {
            // 'Continue'button は、直後に独立した UI 名詞があるため
            // 引用を閉じる。単語内の ' は行末近くでもスタックを動かさない。
            val suffix = if (stack.lastOrNull() == '\'') labelSuffix.matchAt(line, i + 1) else null
            val closesLabel = suffix != null && line.getOrNull(suffix.range.last + 1).let {
                it == null || (!isLatinLetter(it) && !it.isDigit())
            }
            if (!closesLabel) {
                if (stack.isEmpty()) out.append(ch)
                i++
                continue
            }
        }
        if (stack.isEmpty()) {
            val close = openToClose[ch]
            if (close != null) {
                stack.add(close)
            } else if (ch == '」' || ch == '』' || ch == '”' || ch == '’') {
                // 対応する開き引用符のない閉じ引用符。
                return null
            } else {
                out.append(ch)
            }
        } else {
            if (ch == stack.last()) {
                stack.removeAt(stack.size - 1)
            } else {
                val close = openToClose[ch]
                if (close != null) stack.add(close)
            }
        }
        i++
    }
    if (stack.isNotEmpty()) return null
    return out.toString()
}

fun hasSeparateRequirementClause(
    sentence: String,
    requirementMentions: List<MatchResult>
): Boolean {
    val displayMentionMarkers = Regex("と表示され|と言われ|という表示|とのこと|って言|と言って")
    val directMention = displayMentionMarkers.find(sentence)
    val firstMentionEnd = listOfNotNull(
        directMention?.range?.last,
        requirementMentions.firstOrNull()?.range?.last
    ).minOrNull()?.plus(1) ?: return false
    val clauseSeparators = listOf("が", "けど", "けれど", "しかし", "、")
    val requirement = "が必要です"
    var reqAt = sentence.indexOf(requirement, if (directMention == null) 0 else firstMentionEnd)
    while (reqAt >= 0) {
        val afterReq = sentence.substring(reqAt + requirement.length).trimStart('、', ' ', '　')
        val isMentioned = requirementMentions.any { it.range.first == reqAt } ||
            displayMentionMarkers.matchAt(afterReq, 0) != null
        if (!isMentioned && (reqAt < firstMentionEnd ||
                clauseSeparators.any { sentence.substring(firstMentionEnd, reqAt).contains(it) })
        ) {
            return true
        }
        reqAt = sentence.indexOf(requirement, reqAt + requirement.length)
    }
    return false
}

fun terminalFirstLine(text: String): String {
    return text.trim().lineSequence().first().trim()
        .trimEnd('.', '。', '!', '！', '…')
}

fun terminalStatusLines(text: String): List<String> =
    text.trim().lineSequence().map { raw ->
        var line = raw.trim()
        if (line.length >= 2) {
            val close = when (line.first()) {
                '「' -> '」'
                '『' -> '』'
                '"' -> '"'
                '“' -> '”'
                else -> null
            }
            if (close != null && line.last() == close) {
                line = line.substring(1, line.length - 1).trim()
            }
        }
        line.trimEnd('.', '。', '!', '！', '…')
    }.filter { it.isNotEmpty() }.toList()

fun isTerminalCardShaped(
    title: String,
    firstTitleLine: String,
    firstBodyLine: String
): Boolean {
    if (BROWSER_LABEL.matches(firstTitleLine)) return true
    if (BROWSER_LABEL.matches(firstBodyLine)) return true
    if (BROWSER_SUCCESS_HEADER.matches(firstTitleLine) ||
        BROWSER_FAILURE_HEADER_STRICT.matches(firstTitleLine) ||
        BROWSER_SUCCESS_HEADER.matches(firstBodyLine) ||
        BROWSER_FAILURE_HEADER_STRICT.matches(firstBodyLine)
    ) return true
    return false
}

fun terminalFailureCombo(
    tLines: List<String>,
    bLines: List<String>
): Boolean {
    val labelT = tLines.any { BROWSER_LABEL.matches(it) }
    val labelB = bLines.any { BROWSER_LABEL.matches(it) }
    val statusT = tLines.any {
        BROWSER_FAILURE_STATUS_ONLY.matches(it)
    }
    val statusB = bLines.any {
        BROWSER_FAILURE_STATUS_ONLY.matches(it)
    }
    return (labelT && statusB) || (labelB && statusT) ||
        (labelT && statusT) || (labelB && statusB)
}

fun isBrowserFailure(title: String, body: String): Boolean {
    val tFirst = terminalFirstLine(title)
    val bFirst = terminalFirstLine(body)
    val cardShaped = isTerminalCardShaped(title, tFirst, bFirst)
    val tLines = if (cardShaped) {
        terminalStatusLines(title)
    } else {
        listOf(tFirst)
    }
    val bLines = if (cardShaped) {
        terminalStatusLines(body)
    } else {
        listOf(bFirst)
    }
    if (tLines.any { BROWSER_FAILURE_HEADER_STRICT.matches(it) } ||
        bLines.any { BROWSER_FAILURE_HEADER_STRICT.matches(it) }
    ) return true
    // v3.9.22 再レビュー修正（subtask 1079、P1・989）: ブラウザ
    // ラベルと失敗ステータスがタイトル／本文に分かれている形
    // （タイトル「Browser」・本文「Failed」）も、組み合わせで
    // 失敗と判定する。片方だけ（ラベルだけ・失敗の語だけ）では
    // 従来どおり失敗にしない。同じフィールド内で行が分かれて
    // いる形も組み合わせに含める（subtask 1268）。
    return terminalFailureCombo(tLines, bLines)
}

fun isBrowserSuccess(title: String, body: String): Boolean {
    fun matchesSuccess(line: String, pattern: Regex): Boolean {
        if (pattern.matches(line)) return true
        // 完了ラベルの区切りだけを探す。長い返答の本文は走査しない。
        for (i in 0 until minOf(line.length, 80)) {
            if (line[i] !in ":：・·•") continue
            if (!pattern.matches(line.substring(0, i).trim())) continue
            val detail = line.substring(i + 1).trimStart()
            return !BROWSER_FAILURE_HEADER.matches(detail) && !BROWSER_FAILURE_DETAIL.matches(detail)
        }
        return false
    }
    val tFirst = terminalFirstLine(title)
    val bFirst = terminalFirstLine(body)
    if (BROWSER_FAILURE_HEADER.matches(tFirst) ||
        BROWSER_FAILURE_HEADER.matches(bFirst)
    ) return false
    if (isBrowserFailure(title, body)) return false
    val cardShaped = isTerminalCardShaped(title, tFirst, bFirst)
    val tLines = if (cardShaped) {
        terminalStatusLines(title)
    } else {
        listOf(tFirst)
    }
    val bLines = if (cardShaped) {
        terminalStatusLines(body)
    } else {
        listOf(bFirst)
    }
    val browserTitle = BROWSER_LABEL.matches(tFirst) ||
        isBrowserNotification(tFirst, "")
    return tLines.any { matchesSuccess(it, BROWSER_SUCCESS_HEADER) } ||
        bLines.any { matchesSuccess(it, BROWSER_SUCCESS_HEADER) } ||
        (browserTitle && bLines.any {
            matchesSuccess(it, BROWSER_SUCCESS_STATUS)
        }) ||
        (bLines.any { BROWSER_LABEL.matches(it) } &&
            tLines.any {
                matchesSuccess(it, BROWSER_SUCCESS_STATUS)
            }) ||
        (tLines.any { BROWSER_LABEL.matches(it) } &&
            tLines.any {
                matchesSuccess(it, BROWSER_SUCCESS_STATUS)
            }) ||
        (bLines.any { BROWSER_LABEL.matches(it) } &&
            bLines.any {
                matchesSuccess(it, BROWSER_SUCCESS_STATUS)
            })
}

fun isBrowserNotification(title: String, body: String): Boolean {
    if (title.contains("ブラウザ")) return true
    // v3.6.5: 英語カードのタイトル（例: "Browser"）。日本語側と対称。
    if (title.contains("Browser")) return true
    val text = body.replace('\n', ' ').trim()
    if (text.isEmpty()) return false
    if (text.length > STATUS_TEXT_MAX_CHARS) return false
    if (text.contains("ブラウザ")) {
        return isStatusText(text) || BROWSER_BODY_PATTERNS.any { it.matches(text) }
    }
    // v3.6.5: 英語のアクション文・状態文（短文＋文型の全文一致のみ）
    return BROWSER_BODY_PATTERNS_EN.any { it.matches(text) }
}

fun isStatusText(raw: String): Boolean {
    val text = raw.replace('\n', ' ').trim()
    if (text.isEmpty() || text.length > STATUS_TEXT_MAX_CHARS) return false
    return STATUS_TEXT_PATTERNS.any { it.matches(text) }
}

fun isStatusNotification(title: String, body: String): Boolean {
    if (body.isNotBlank()) {
        if (isStatusText(body)) return true
        val bodyText = body.replace('\n', ' ').trim()
        if (bodyText.length <= STATUS_TEXT_MAX_CHARS) {
            return isStatusText(title)
        }
        return false
    }
    return isStatusText(title)
}

fun containsTaskCardWord(title: String, body: String): Boolean {
    if (TASK_CARD_GUARD_WORDS.any { title.contains(it) || body.contains(it) }) {
        return true
    }
    return TASK_CARD_GUARD_WORDS_EN.any {
        title.contains(it, ignoreCase = true) ||
            body.contains(it, ignoreCase = true)
    }
}

fun looksLikeTaskCard(title: String, body: String): Boolean {
    if (!containsTaskCardWord(title, body)) return false
    val text = (if (body.isNotBlank()) body else title)
        .replace('\n', ' ').trim()
    return text.length <= STATUS_TEXT_MAX_CHARS
}

fun classifyNotification(title: String, body: String): Int {
    // 文頭タグとダウンロード通知はサービス側と同じ入口で判定する。
    if (parseNotificationSpecial(title, body) != null) return KIND_SPECIAL
    // v3.9.22 (subtask 988): ブラウザ対応必須は汎用のブラウザ
    // カード判定より前に置く専用カテゴリ（タイトルに Browser が
    // あるだけでも通る isBrowserNotification へ先に渡すと、青の
    // 作業中として拾ってしまうため）。
    if (isBrowserActionRequired(title, body)) return KIND_BROWSER_ACTION
    if (isBrowserSuccess(title, body)) return KIND_BROWSER_COMPLETED
    // v3.9.22 (subtask 989): 失敗・キャンセル・タイムアウトは
    // ブラウザカード（作業中）として拾わず、対応必須の解除
    // 信号専用の分類にする
    if (isBrowserFailure(title, body)) return KIND_BROWSER_FAILED
    // v3.9.34 (subtask 1473): ブラウザの状態カードが「対応が必要
    // です」を示す場合も同じ理由で汎用ブラウザ判定より前に置く。
    // 文型・タグのどちらにも当たらない実例（2026-11-25「待機中・
    // 対応が必要です」）が青の作業中として拾われ、赤グローに
    // ならなかったため。
    // v3.9.35 (subtask 2259): 状態カード判定は完了・失敗判定の
    // 後に置く。1473 では完了・失敗判定より前に置いていたため、
    // 完了・失敗・再開の通知に定型句が併記されていると赤へ横取り
    // され、同じタスクの赤グロー解除（完了・失敗・再開の信号）に
    // 届かなかった。再開信号の除外は isBrowserActionStatusCard 側。
    if (isBrowserActionStatusCard(title, body)) return KIND_BROWSER_ACTION
    if (isBrowserNotification(title, body)) return KIND_BROWSER
    if (isStatusNotification(title, body)) return KIND_WORKING
    if (looksLikeTaskCard(title, body)) return KIND_UNKNOWN_TASK
    return KIND_NORMAL
}

fun kindName(kind: Int): String = when (kind) {
    KIND_BROWSER -> "browser"
    KIND_BROWSER_COMPLETED -> "browser_completed"
    KIND_BROWSER_ACTION -> "browser_action"
    KIND_BROWSER_FAILED -> "browser_failed"
    KIND_WORKING -> "working"
    KIND_UNKNOWN_TASK -> "unknown_task"
    KIND_SPECIAL -> "special"
    else -> "normal"
}

val APPROVAL_NOTICE_TEMPLATE = Regex(
    """(?:.{1,24}さんは)?承認を得る必要があります"""
)

object StickySim {

    val stickyKindByKey = LinkedHashMap<String, Int>()

    val terminatedStickyKeys = LinkedHashMap<String, Long>()

    val terminatedCardTaskIds = LinkedHashMap<String, String>()

    private const val MAX_STICKY_KIND_KEYS = 64

    private const val TOMBSTONE_TTL_MS = 120_000L

    fun isStickyKind(kind: Int): Boolean {
        return kind == KIND_BROWSER ||
            kind == KIND_WORKING ||
            kind == KIND_SPECIAL ||
            kind == KIND_BROWSER_ACTION
    }

    fun applyStickyKind(
        key: String?,
        newKind: Int,
        cardTaskId: String? = null
    ): Int {
        if (key.isNullOrBlank()) return newKind
        synchronized(stickyKindByKey) {
            when {
                newKind == KIND_BROWSER_COMPLETED ||
                    newKind == KIND_BROWSER_FAILED -> {
                    // v3.9.27 レビュー修正（subtask 1264、P2-1）:
                    // 明示完了は分類保持より優先する。保持を解く
                    // だけでなく墓標を立て、その後の走査で旧
                    // カードから再点灯しないようにする。
                    // v3.9.27 再レビュー修正（subtask 1268、P2-1）:
                    // 墓標には立てた時刻を持たせ、有効期限
                    // （TOMBSTONE_TTL_MS）を過ぎたものは自動で
                    // 下ろす。立てる時に期限切れの掃除も行う。
                    stickyKindByKey.remove(key)
                    // v3.9.27 再々々レビュー修正（subtask 1278、
                    // P2-1）: 墓標の時刻は単調時計で記録する
                    // （TOMBSTONE_TTL_MS のコメントを参照）
                    val nowMs = System.currentTimeMillis()
                    terminatedStickyKeys[key] = nowMs
                    // v3.9.27 再々々々レビュー修正（subtask
                    // 1283、継続P2-1）: 完了を観測したカードの
                    // 投稿時刻も記録する。走査側はこの投稿時刻と
                    // 照合し、同じカードが残る間は TTL が切れて
                    // いても除外を維持する（scanKindFor）。
                    // v3.9.27 再々々々々レビュー修正（subtask
                    // 1287、継続P2）: 投稿時刻による照合は廃止
                    // し、完了した実行のID（ブラウザカードの
                    // taskId）を記録する形へ置き換えた。同一
                    // キー・同一実行IDの更新は同じ実行のカード
                    // の更新であり、新しい回ではない
                    // （scanKindFor と同じ判定を投稿経路でも
                    // 行う）。
                    // v3.9.27 再々々々々々レビュー修正
                    // （subtask 1291、新規P2）: 1287 で対に記録
                    // していた終端種別（terminatedCardKinds）
                    // は廃止した。投稿経路で同一実行の更新へ
                    // 終端種別を返して配送へ回すと、その通知
                    // 自身の投稿時刻で対応必須の解除信号が送
                    // られ、新しい要求を巻き込むため（下の
                    // isStickyKind 分岐のコメントを参照）。
                    if (!cardTaskId.isNullOrBlank()) {
                        terminatedCardTaskIds[key] = cardTaskId
                    } else {
                        terminatedCardTaskIds.remove(key)
                    }
                    pruneTerminatedStickyKeys(nowMs)
                    return newKind
                }
                isStickyKind(newKind) -> {
                    // v3.9.27 再々々々々レビュー修正（subtask
                    // 1287、継続P2）: 墓標があり、完了した実行の
                    // ID と今回の投稿の実行ID がどちらも読めて
                    // 一致する場合は、完了済みカードの同一キー
                    // 更新（進捗表示への差し替え等）であり、
                    // 新しい回ではない。対象は進捗系（ブラウザ／
                    // 作業中）だけに限る。
                    // v3.9.27 再々々々々々レビュー修正
                    // （subtask 1291、新規P2）: 1287 ではこの
                    // 一致で記録した終端種別を返し、重複の終端
                    // 信号として配送へ回していた。しかし完了・
                    // 失敗の配送は重複でも、この通知自身の投稿
                    // 時刻で対応必須の解除信号
                    // （notifyBrowserActionResolved）を送る。
                    // 完了の後に同じ taskId を参照する新しい
                    // 対応必須が始まっていた場合、その解除信号
                    // が新しい要求まで解除してしまう（先生の
                    // 具体例：完了200・新しい対応必須の開始
                    // 230・旧進捗の更新250）。捨てるべき旧進捗
                    // は配送へ回さず、墓標は下ろさないまま
                    // KIND_DISCARD を返して投稿経路でその場で
                    // 破棄する（呼び出し側は表示・状態・解除の
                    // いずれにも使わない）。
                    val tombTaskId = terminatedCardTaskIds[key]
                    if ((newKind == KIND_BROWSER ||
                            newKind == KIND_WORKING) &&
                        terminatedStickyKeys.containsKey(key) &&
                        tombTaskId != null &&
                        !cardTaskId.isNullOrBlank() &&
                        cardTaskId == tombTaskId
                    ) {
                        return KIND_DISCARD
                    }
                    // 新しい状態系の投稿は新しい回とみなし、墓標を
                    // 下ろす（キー再利用での再開を取りこぼさない）
                    terminatedStickyKeys.remove(key)
                    terminatedCardTaskIds.remove(key)
                    stickyKindByKey[key] = newKind
                    while (stickyKindByKey.size > MAX_STICKY_KIND_KEYS) {
                        stickyKindByKey.remove(stickyKindByKey.keys.first())
                    }
                    return newKind
                }
                else -> {
                    val stored = stickyKindByKey[key]
                    if (stored != null && isStickyKind(stored)) {
                        return stored
                    }
                    return newKind
                }
            }
        }
    }

    fun isTerminatedStickyKey(key: String, nowMs: Long): Boolean {
        val markedAt = terminatedStickyKeys[key] ?: return false
        if (nowMs - markedAt >= TOMBSTONE_TTL_MS) {
            terminatedStickyKeys.remove(key)
            terminatedCardTaskIds.remove(key)
            return false
        }
        return true
    }

    fun pruneTerminatedStickyKeys(nowMs: Long) {
        val iterator = terminatedStickyKeys.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (!terminatedCardTaskIds.containsKey(entry.key) &&
                nowMs - entry.value >= TOMBSTONE_TTL_MS
            ) {
                iterator.remove()
            }
        }
        while (terminatedStickyKeys.size > MAX_STICKY_KIND_KEYS) {
            val eldest = terminatedStickyKeys.keys.first()
            terminatedStickyKeys.remove(eldest)
            terminatedCardTaskIds.remove(eldest)
        }
        terminatedCardTaskIds.keys
            .retainAll(terminatedStickyKeys.keys)
    }

    fun scanKindFor(
        key: String?,
        rawKind: Int,
        cardTaskId: String? = null
    ): Int {
        if (key.isNullOrBlank()) return rawKind
        if (!isStickyKind(rawKind)) return rawKind
        synchronized(stickyKindByKey) {
            // v3.9.27 再々々々々レビュー修正（subtask 1287、
            // 継続P2）: 墓標に完了した実行IDの記録があり、
            // 走査中のカードの実行IDも読める場合は、実行ID
            // で判定する。同じ実行ID＝完了した旧カードがまだ
            // 残っている（同一キーの更新で投稿時刻が進んで
            // いても、TTL が切れていても除外を維持）。違う
            // 実行ID＝新しい回（墓標を下ろして受理する）。
            // 削除の観測のあとの再投稿は、削除の時点で墓標
            // が下りているため、この判定以前に受理される。
            val tombTaskId = terminatedCardTaskIds[key]
            if (terminatedStickyKeys.containsKey(key) &&
                tombTaskId != null && !cardTaskId.isNullOrBlank()
            ) {
                return if (cardTaskId == tombTaskId) {
                    KIND_NORMAL
                } else {
                    terminatedStickyKeys.remove(key)
                    terminatedCardTaskIds.remove(key)
                    rawKind
                }
            }
            return if (isTerminatedStickyKey(
                    key,
                    System.currentTimeMillis()
                )
            ) {
                KIND_NORMAL
            } else {
                rawKind
            }
        }
    }

    fun stickyKindFor(key: String?): Int? {
        if (key.isNullOrBlank()) return null
        synchronized(stickyKindByKey) {
            return stickyKindByKey[key]
        }
    }

    fun consumeStickyKind(key: String?): Int? {
        if (key.isNullOrBlank()) return null
        synchronized(stickyKindByKey) {
            // v3.9.27 レビュー修正（subtask 1264、P2-1）: 削除を
            // 観測したら墓標も下ろす（キーの寿命が終わったため）
            // v3.9.27 再々々々々レビュー修正（subtask 1287、
            // 継続P2）: この「削除の観測で墓標が下りる」ことが、
            // 削除のあとの再投稿を新しい回として受理する根拠
            // になる（実行IDが同じ再投稿でも、削除を挟めば
            // 受理される）。
            terminatedStickyKeys.remove(key)
            terminatedCardTaskIds.remove(key)
            return stickyKindByKey.remove(key)
        }
    }

}

object DedupeSim {

    var lastFingerprint: String? = null

    var lastPostedAtMs: Long = 0L

    var lastPostedKey: String? = null

    private const val DEDUPE_WINDOW_MS = 10_000L

    fun dedupeFingerprint(
        key: String?,
        taskId: String?,
        title: String,
        body: String
    ): String {
        return key + "|" + (taskId ?: "") + "|" + title + "|" + body
    }

    fun isDuplicatePost(fingerprint: String, nowMs: Long): Boolean {
        return fingerprint == lastFingerprint &&
            nowMs - lastPostedAtMs < DEDUPE_WINDOW_MS
    }

    fun recordDedupePost(fingerprint: String, key: String?, nowMs: Long) {
        lastFingerprint = fingerprint
        lastPostedAtMs = nowMs
        lastPostedKey = key
    }

}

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
