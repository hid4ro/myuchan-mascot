import jp.hiromu.myuchan.mascot.GlowSchedule

// v3.9.28 (subtask 1303): GlowSchedule（グロー下段の交互表示）の
// 切り出しハーネス。実物の GlowSchedule.kt をそのままコンパイルして
// JVM で検証する。種別の値は MascotService の EFFECT_* と同じ
// （NONE=0 / WORKING=1 / BROWSER=2 / WAITING=5 / UNREAD=6）。
// v3.9.33 (subtask 1363): 対応待ち（黄）が下段へ移ったため、黄の
// ケースを追加（緑×黄の交互表示・4色サイクル・紫の頻度維持）。
private const val N = GlowSchedule.KIND_NONE
private const val W = GlowSchedule.KIND_WORKING
private const val B = GlowSchedule.KIND_BROWSER
private const val Y = GlowSchedule.KIND_WAITING
private const val U = GlowSchedule.KIND_UNREAD

private var passed = 0
private var failed = 0

private fun name(kind: Int): String = when (kind) {
    B -> "青"
    W -> "緑"
    Y -> "黄"
    U -> "紫"
    else -> "なし"
}

private fun check(label: String, actual: Any?, expected: Any?) {
    if (actual == expected) {
        passed++
        println("PASS: $label")
    } else {
        failed++
        println("FAIL: $label expected=$expected actual=$actual")
    }
}

private fun checkKind(label: String, actual: Int, expected: Int) {
    if (actual == expected) {
        passed++
        println("PASS: $label (${name(expected)})")
    } else {
        failed++
        println("FAIL: $label expected=${name(expected)} actual=${name(actual)}")
    }
}

fun main() {
    // --- 定数（MascotService の EFFECT_* との一致は run スクリプトでも照合） ---
    check("KIND_NONE=0", GlowSchedule.KIND_NONE, 0)
    check("KIND_WORKING=1", GlowSchedule.KIND_WORKING, 1)
    check("KIND_BROWSER=2", GlowSchedule.KIND_BROWSER, 2)
    check("KIND_WAITING=5", GlowSchedule.KIND_WAITING, 5)
    check("KIND_UNREAD=6", GlowSchedule.KIND_UNREAD, 6)
    check("提示順は青→緑→紫→黄", GlowSchedule.ORDER, listOf(B, W, U, Y))

    // --- サイクルの組み立て ---
    run {
        val s = GlowSchedule()
        checkKind("空集合は表示なし", s.updateSet(emptySet()), N)
        check("空集合のサイクルは空", s.cycle, emptyList<Int>())
        checkKind("青だけ→青", s.updateSet(setOf(B)), B)
        check("青だけのサイクル", s.cycle, listOf(B))
        check("1色は回転しない", s.isRotating(), false)
    }
    run {
        val s = GlowSchedule()
        s.updateSet(setOf(B, W, U))
        check("3色のサイクルは青・紫・緑・紫", s.cycle, listOf(B, U, W, U))
        check("3色は回転する", s.isRotating(), true)
        check("紫は2回・青緑は1回ずつ", s.cycle.groupingBy { it }.eachCount(), mapOf(B to 1, U to 2, W to 1))
    }
    run {
        val s = GlowSchedule()
        s.updateSet(setOf(B, U))
        check("青+紫のサイクル", s.cycle, listOf(B, U))
        val s2 = GlowSchedule()
        s2.updateSet(setOf(W, U))
        check("緑+紫のサイクル", s2.cycle, listOf(W, U))
        val s3 = GlowSchedule()
        s3.updateSet(setOf(U))
        check("紫だけのサイクル", s3.cycle, listOf(U))
        check("紫だけは回転しない", s3.isRotating(), false)
        val s4 = GlowSchedule()
        s4.updateSet(setOf(B, W))
        check("青+緑のサイクル", s4.cycle, listOf(B, W))
    }

    // --- v3.9.33 (subtask 1363): 対応待ち（黄）の下段入り ---
    run {
        val s = GlowSchedule()
        checkKind("黄だけ→黄", s.updateSet(setOf(Y)), Y)
        check("黄だけのサイクル", s.cycle, listOf(Y))
        check("黄だけは回転しない", s.isRotating(), false)
    }
    run {
        // 本題：作業中（緑）と対応待ち（黄）が同時に立ったら交互表示する。
        // v3.9.28 では黄は上段で回転を止めていたため、黄だけが光り続け
        // 緑は一度も出なかった。
        val s = GlowSchedule()
        checkKind("緑+黄の一括到着は緑から", s.updateSet(setOf(W, Y)), W)
        check("緑+黄のサイクル", s.cycle, listOf(W, Y))
        check("緑+黄は回転する", s.isRotating(), true)
        val seq = (1..5).map { s.advance() }
        check("緑+黄の回転列は黄→緑の繰り返し", seq, listOf(Y, W, Y, W, Y))
    }
    run {
        // 4色そろった時のサイクル：青・紫・緑・紫・黄・紫。紫は1つおき
        // （頻度2倍の扱いはそのまま。紫3回・他は1回ずつ）。
        val s = GlowSchedule()
        s.updateSet(setOf(B, W, U, Y))
        check("4色のサイクルは青・紫・緑・紫・黄・紫", s.cycle, listOf(B, U, W, U, Y, U))
        check("4色は回転する", s.isRotating(), true)
        check("紫は3回・青緑黄は1回ずつ", s.cycle.groupingBy { it }.eachCount(), mapOf(B to 1, U to 3, W to 1, Y to 1))
        // 紫が1つおきに入っていること（連続しない・間隔が1つずつ）
        val purpleIdx = s.cycle.mapIndexedNotNull { i, k -> if (k == U) i else null }
        check("紫は1つおき（位置 1,3,5）", purpleIdx, listOf(1, 3, 5))
    }
    run {
        val s = GlowSchedule()
        checkKind("4色一括到着は青から", s.updateSet(setOf(B, W, U, Y)), B)
        val seq = (1..7).map { s.advance() }
        check("4色の回転列は紫→緑→紫→黄→紫→青の繰り返し", seq, listOf(U, W, U, Y, U, B, U))
    }
    run {
        // v3.9.33 レビュー修正（低1）: 4色回転で緑の直後の紫を表示中に
        // 黄が消えても、紫の付け替えが起きず次は青へ進む（緑の繰り返しなし）。
        // 旧実装（色だけの indexOf）では紫が先頭側へ付き、緑→紫→緑→紫→青
        // と緑がもう一度表示された（先生の JVM 再現）。
        val s = GlowSchedule()
        checkKind("4色一括到着は青から", s.updateSet(setOf(B, W, U, Y)), B)
        checkKind("次は紫", s.advance(), U)
        checkKind("次は緑", s.advance(), W)
        checkKind("次は紫（緑の直後）", s.advance(), U)
        checkKind("黄が消えても紫のまま", s.updateSet(setOf(B, W, U)), U)
        check("黄なし3色のサイクル", s.cycle, listOf(B, U, W, U))
        checkKind("次は青（緑の繰り返しなし）", s.advance(), B)
        checkKind("その次は紫", s.advance(), U)
        checkKind("その次は緑", s.advance(), W)
    }
    run {
        // v3.9.33 レビュー修正（低1）: 表示中の緑が消えて直後の紫へ
        // 繰り上がる時も、紫の付け替えが起きないこと。旧実装では紫が
        // 先頭側へ付き、次は黄へ進んでいた。
        val s = GlowSchedule()
        checkKind("4色一括到着は青から", s.updateSet(setOf(B, W, U, Y)), B)
        checkKind("次は紫", s.advance(), U)
        checkKind("次は緑", s.advance(), W)
        checkKind("緑が消えたら直後の紫へ", s.updateSet(setOf(B, U, Y)), U)
        check("消滅後のサイクル", s.cycle, listOf(B, U, Y, U))
        checkKind("次は青", s.advance(), B)
        checkKind("その次は紫", s.advance(), U)
        checkKind("その次は黄", s.advance(), Y)
    }
    run {
        // 黄が無い集合のサイクルは v3.9.28 と同一（既存3色の相対順を維持）
        val s = GlowSchedule()
        s.updateSet(setOf(B, W, U))
        check("黄なし3色のサイクルは変わらず青・紫・緑・紫", s.cycle, listOf(B, U, W, U))
        val s2 = GlowSchedule()
        s2.updateSet(setOf(W, U, Y))
        check("緑+紫+黄のサイクル", s2.cycle, listOf(W, U, Y, U))
    }

    // --- 回転の並び（本人の設計: 青→紫→緑→紫→青→…） ---
    run {
        val s = GlowSchedule()
        checkKind("3色一括到着は青から", s.updateSet(setOf(B, W, U)), B)
        val seq = (1..7).map { s.advance() }
        check("回転列は紫→緑→紫→青の繰り返し", seq, listOf(U, W, U, B, U, W, U))
    }
    run {
        val s = GlowSchedule()
        checkKind("2色は青から", s.updateSet(setOf(B, W)), B)
        checkKind("2色の次は緑", s.advance(), W)
        checkKind("2色は青へ戻る", s.advance(), B)
    }

    // --- 新規到着の即時表示 ---
    run {
        val s = GlowSchedule()
        checkKind("青を表示中", s.updateSet(setOf(B)), B)
        checkKind("緑が来たら即緑を表示", s.updateSet(setOf(B, W)), W)
        checkKind("その後は固定順で青へ", s.advance(), B)
        checkKind("次は緑へ", s.advance(), W)
    }
    run {
        val s = GlowSchedule()
        s.updateSet(setOf(B, W))
        checkKind("紫が来たら即紫を表示", s.updateSet(setOf(B, W, U)), U)
        // サイクルは青・紫・緑・紫。紫の最初のスロットから固定順で回る
        checkKind("紫の次は緑", s.advance(), W)
        checkKind("緑の次は紫", s.advance(), U)
        checkKind("紫の次は青", s.advance(), B)
    }

    // --- v3.9.33 (subtask 1363): 黄の到着・消滅 ---
    run {
        val s = GlowSchedule()
        checkKind("緑を表示中", s.updateSet(setOf(W)), W)
        checkKind("黄が来たら即黄を表示", s.updateSet(setOf(W, Y)), Y)
        checkKind("黄の次は緑へ", s.advance(), W)
        checkKind("緑の次は黄へ", s.advance(), Y)
    }
    run {
        val s = GlowSchedule()
        s.updateSet(setOf(W, Y))
        s.advance() // 黄
        checkKind("黄が消えたら即緑へ", s.updateSet(setOf(W)), W)
        check("1色になったら回転しない", s.isRotating(), false)
        checkKind("黄が来たら即黄を表示", s.updateSet(setOf(W, Y)), Y)
        checkKind("緑が消えても黄のまま", s.updateSet(setOf(Y)), Y)
    }
    run {
        // 承認待ち（赤・上段）で停止中に黄が来たら、再開時にまず黄を表示
        // （停止中の到着は紫と同じ扱い。赤だけが上段に残る）。
        val s = GlowSchedule()
        checkKind("緑を表示中", s.updateSet(setOf(W)), W)
        s.suspend()
        checkKind("停止中に黄が来ても表示は緑のまま", s.updateSet(setOf(W, Y)), W)
        checkKind("再開時はまず黄を表示", s.resume(), Y)
        checkKind("その後は固定順で緑へ", s.advance(), W)
    }

    // --- 表示中の色の消滅（残り時間を待たず次の色へ） ---
    run {
        val s = GlowSchedule()
        s.updateSet(setOf(B, W, U))
        s.advance() // 紫
        checkKind("緑を表示中", s.advance(), W)
        checkKind("緑が消えたら即紫へ", s.updateSet(setOf(B, U)), U)
        check("消滅後のサイクル", s.cycle, listOf(B, U))
        checkKind("次は青", s.advance(), B)
    }
    run {
        val s = GlowSchedule()
        s.updateSet(setOf(B, U))
        checkKind("紫を表示中", s.advance(), U)
        checkKind("紫が消えたら青だけ残る", s.updateSet(setOf(B)), B)
        check("1色になったら回転しない", s.isRotating(), false)
        checkKind("advance しても青のまま", s.advance(), B)
    }

    // --- 表示中でない色の消滅（サイクルを回し直さない） ---
    run {
        val s = GlowSchedule()
        checkKind("青を表示中", s.updateSet(setOf(B, W, U)), B)
        checkKind("緑が消えても青のまま", s.updateSet(setOf(B, U)), B)
        checkKind("次は紫（最初から回し直さない）", s.advance(), U)
        checkKind("次は青", s.advance(), B)
    }

    // --- 全消滅 ---
    run {
        val s = GlowSchedule()
        s.updateSet(setOf(B, W))
        checkKind("全部消えたら表示なし", s.updateSet(emptySet()), N)
        check("サイクルも空", s.cycle, emptyList<Int>())
        checkKind("再び青が来たら青", s.updateSet(setOf(B)), B)
    }

    // --- 上段による停止と再開（次の色から・位置保持） ---
    run {
        val s = GlowSchedule()
        s.updateSet(setOf(B, W))
        checkKind("緑まで進めた", s.advance(), W)
        s.suspend()
        checkKind("再開は次の色（青）から", s.resume(), B)
        checkKind("その次は緑", s.advance(), W)
    }
    run {
        val s = GlowSchedule()
        checkKind("青を表示中", s.updateSet(setOf(B, W)), B)
        s.suspend()
        checkKind("青で止まっていたら再開は緑", s.resume(), W)
    }
    run {
        // 停止していない時の resume は何もしない
        val s = GlowSchedule()
        checkKind("青を表示中", s.updateSet(setOf(B, W)), B)
        checkKind("通常時の resume は青のまま", s.resume(), B)
    }

    // --- 停止中の到着（再開時にまずその色を1回表示） ---
    run {
        val s = GlowSchedule()
        checkKind("青を表示中", s.updateSet(setOf(B, W)), B)
        s.suspend()
        checkKind("停止中に紫が来ても表示は青のまま", s.updateSet(setOf(B, W, U)), B)
        checkKind("再開時はまず紫を表示", s.resume(), U)
        checkKind("その後は固定順で緑へ", s.advance(), W)
    }
    run {
        // 停止中に来た色が再開前に消えたら、保留は取り消される
        val s = GlowSchedule()
        checkKind("青だけ", s.updateSet(setOf(B)), B)
        s.suspend()
        s.updateSet(setOf(B, U))
        s.updateSet(setOf(B))
        checkKind("再開しても青のまま（1色）", s.resume(), B)
    }

    // --- 停止中に表示中の色が消えた（繰り上がった色をそのまま出す） ---
    run {
        val s = GlowSchedule()
        s.updateSet(setOf(B, W))
        checkKind("緑を表示中", s.advance(), W)
        s.suspend()
        checkKind("停止中に緑が消えたら青へ繰り上げ", s.updateSet(setOf(B)), B)
        checkKind("再開は青をそのまま（飛ばさない）", s.resume(), B)
    }

    // --- 停止中に全部消えた ---
    run {
        val s = GlowSchedule()
        s.updateSet(setOf(B, W))
        s.suspend()
        checkKind("停止中に全部消えたら表示なし", s.updateSet(emptySet()), N)
        checkKind("再開しても表示なし", s.resume(), N)
        checkKind("新しく緑が来たら緑", s.updateSet(setOf(W)), W)
    }

    // --- 先生のテスト4パターンの確認（設計相談の指定） ---
    run {
        // (1) 2色回転 (2) 回転中の消滅 (3) 回転中の追加 (4) 上段による割り込み
        val s = GlowSchedule()
        s.updateSet(setOf(B, W))
        val two = listOf(s.current, s.advance(), s.advance())
        check("(1) 2色回転", two, listOf(B, W, B))
        checkKind("(2) 回転中に緑が消えたら青", s.updateSet(setOf(B)), B)
        checkKind("(3) 回転中に紫が追加されたら即紫", s.updateSet(setOf(B, U)), U)
        s.suspend()
        checkKind("(4) 上段が消えたら次の色（青）から再開", s.resume(), B)
    }

    // --- v3.9.28 レビュー修正（P2-3）: 再開時に停止期間の印を全分岐で消費する ---
    run {
        // 先生の再現シナリオ: 青表示中に上段が割り込み、停止中に青が
        // 消えて緑へ繰り上がり、さらに紫が到着。最初の再開で紫を表示
        // するが、その際「停止中に繰り上がった」印も消費しなければ、
        // 次の再開で本来は緑へ進むところで紫を繰り返してしまう。
        val s = GlowSchedule()
        checkKind("青を表示中", s.updateSet(setOf(B, W)), B)
        s.suspend()
        checkKind("停止中に青が消えたら緑へ繰り上げ", s.updateSet(setOf(W)), W)
        s.updateSet(setOf(W, U))
        checkKind("再開は保留の紫をまず表示", s.resume(), U)
        s.suspend()
        checkKind("次の再開は印が残らず緑へ進む", s.resume(), W)
        checkKind("その次は紫", s.advance(), U)
    }
    run {
        // 繰り上がり分岐で再開した後も、印は消費されていること
        val s = GlowSchedule()
        s.updateSet(setOf(B, W, U))
        s.advance() // 紫
        checkKind("緑を表示中", s.advance(), W)
        s.suspend()
        checkKind("停止中に緑が消えたら紫へ繰り上げ", s.updateSet(setOf(B, U)), U)
        checkKind("再開は紫をそのまま", s.resume(), U)
        s.suspend()
        checkKind("次の再開は青へ進む（印の残存なし）", s.resume(), B)
    }

    // --- v3.9.28 再レビュー修正（新規P2）: 上段表示時は suspend → updateSet の順で取り込む ---
    run {
        // 先生の再現シナリオ: 青の表示中に窓が隠れ、その間に対応待ち
        // （上段・黄）と作業中（緑）が加わる。サービス側は上段を出す
        // 時、集合を取り込む前に suspend するため、緑はまだ見えて
        // いない保留のままになり、黄色が解けたら緑から始まる。
        // （旧順序＝updateSet → suspend では、緑が表示済みの現在色へ
        // 進んでしまい、再開時に advance で青へ飛んでいた）
        val s = GlowSchedule()
        checkKind("青を表示中", s.updateSet(setOf(B)), B)
        s.suspend()
        checkKind("停止中に緑が加わっても表示は青のまま（緑は保留）", s.updateSet(setOf(B, W)), B)
        checkKind("再開は保留していた緑から始まる", s.resume(), W)
        checkKind("次は青へ", s.advance(), B)
    }
    run {
        // 停止中に表示中の色が消え、新色だけが残った場合も、新色が
        // 初回表示を飛ばされずに再開で出ること
        val s = GlowSchedule()
        checkKind("青を表示中", s.updateSet(setOf(B)), B)
        s.suspend()
        checkKind("停止中に青が消え緑だけになったら緑へ繰り上げ", s.updateSet(setOf(W)), W)
        checkKind("再開は緑をそのまま出す", s.resume(), W)
    }
    run {
        // 上段が点いている間の再評価（suspend 中の updateSet 繰り返し）
        // で保留が壊れず、上段が解けた時に新色から始まること
        val s = GlowSchedule()
        checkKind("青を表示中", s.updateSet(setOf(B, U)), B)
        s.suspend()
        s.updateSet(setOf(B, U, W))
        checkKind("停止中の再評価でも表示は青のまま", s.updateSet(setOf(B, U, W)), B)
        checkKind("再開は保留の緑から", s.resume(), W)
        checkKind("次は紫", s.advance(), U)
    }

    println("----")
    println("TOTAL: ${passed + failed} / PASS: $passed / FAIL: $failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
