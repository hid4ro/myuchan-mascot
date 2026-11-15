// v3.4 修正A の単体検証: MascotService.kt の TAG_TABLE / TAG_CANDIDATES /
// parseLeadingTag をそのまま複製し（R.drawable はダミーIDに置換）、
// 照合・除去・誤認防止を確認する。
object TagLogic {
    // ダミーID: transfer=1, departure=2, trivia=3, wake=4, news=5, mail=6,
    // cheer=7, visit=8, battery=9, delivery=10, spot=null
    private val TAG_TABLE: List<Pair<String, Int?>> = listOf(
        "#乗り換え" to 1,
        "#次発" to 2,
        "#トリビア" to 3,
        "#起床" to 4,
        "#朝" to 5,
        "#転職朝" to 6,
        "#転職夜" to 7,
        "#訪問" to 8,
        "#バッテリー" to 9,
        "#取り込み" to 10,
        "#スポット" to null
    )

    private val TAG_CANDIDATES: List<Pair<String, Int?>> =
        TAG_TABLE.flatMap { (tag, res) ->
            val word = tag.removePrefix("#")
            listOf(tag to res, "＃$word" to res, word to res)
        }.sortedByDescending { it.first.length }

    data class TagParse(val categoryRes: Int?, val strippedText: String)

    fun parseLeadingTag(text: String): TagParse? {
        for ((tag, res) in TAG_CANDIDATES) {
            if (!text.startsWith(tag)) continue
            val rest = text.substring(tag.length)
            if (rest.isNotEmpty() &&
                rest[0] != ' ' && rest[0] != '　' && rest[0] != '\n' && rest[0] != '\r'
            ) {
                continue
            }
            val stripped = if (rest.isEmpty()) "" else rest.substring(1)
            return TagParse(res, stripped)
        }
        return null
    }
}

var failures = 0

fun expect(name: String, text: String, wantRes: Int?, wantStripped: String?) {
    val got = TagLogic.parseLeadingTag(text)
    val ok = if (wantStripped == null) {
        got == null
    } else {
        got != null && got.categoryRes == wantRes && got.strippedText == wantStripped
    }
    if (!ok) {
        failures++
        println("FAIL: $name input=<$text> got=$got want res=$wantRes stripped=<$wantStripped>")
    } else {
        println("ok: $name")
    }
}

fun main() {
    // 従来形（#付き）: v3.3 までの動作を維持
    expect("hash basic", "#転職夜 タグテスト 4/11", 7, "タグテスト 4/11")
    expect("hash news", "#朝 おはよう", 5, "おはよう")
    expect("hash transfer", "#乗り換え 次は八柱", 1, "次は八柱")
    // 記号なし形（v3.4 の主目的: 実機で # が消費されて届く形）
    expect("bare cheer", "転職夜 タグテスト 4/11", 7, "タグテスト 4/11")
    expect("bare mail priority over news", "転職朝 本文です", 6, "本文です")
    expect("bare news", "朝 おはよう", 5, "おはよう")
    expect("bare transfer", "乗り換え 次は八柱", 1, "次は八柱")
    expect("bare battery", "バッテリー 残量38%", 9, "残量38%")
    expect("bare spot null-res", "スポット 近くにいます", null, "近くにいます")
    expect("bare tag only", "訪問", 8, "")
    // 全角＃形
    expect("fullwidth hash", "＃転職夜 タグテスト", 7, "タグテスト")
    expect("fullwidth hash news", "＃朝　おはよう", 5, "おはよう")
    // 区切り条件: 全角スペース・改行
    expect("fullwidth space delim", "#起床　起きて", 4, "起きて")
    expect("newline delim", "次発\n10:12発", 2, "10:12発")
    // 誤認防止: 通常文はマッチしない
    expect("no false positive morning news", "朝のニュースです", null, null)
    expect("no false positive transfer guide", "#乗り換え案内はこちら", null, null)
    expect("no false positive bare transfer guide", "乗り換え案内はこちら", null, null)
    expect("no false positive visit verb", "訪問しました", null, null)
    expect("no false positive departure word", "次発は10時です", null, null)
    expect("plain text", "こんにちは", null, null)
    expect("empty", "", null, null)
    if (failures > 0) {
        println("RESULT: $failures FAILURES")
        kotlin.system.exitProcess(1)
    }
    println("RESULT: ALL PASS")
}
