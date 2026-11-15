package jp.hiromu.myuchan.mascot

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.hypot

/**
* 定型メッセージの自動送信サービス（v2.4 機能1、本人がアクセシビリティ方式を選択）。
*
* Mascot アプリには Muse アプリへ外部からメッセージを送り込む公式の窓口がないため、
* ユーザー補助（AccessibilityService）で対象アプリの画面を操作して
* 「対象アプリを開く → 入力欄を探して ACTION_SET_TEXT で文を入れる → 送信ボタンを押す」
* までを自動で行う。定型メッセージパネルで候補が選ばれた時だけ、
* かつ設定の「自動送信」トグルが ON の時だけ動作する（MascotService 側で判定）。
*
*
* - 動作対象は対象アプリ（Prefs.targetPackage）のウィンドウ内のみ。
* アクティブウィンドウのパッケージが対象と一致しない間は一切操作しない。
* - serviceInfo の packageNames も対象パッケージに動的に絞る（二重の限定）。
* - 送信ボタンの特定は根拠ある方法に限定する:
* 入力欄と同じ行付近（縦近接）にあり、入力欄より右側にあるクリック可能な要素で、
* ラベル（text / contentDescription / viewId）に送信系キーワードを含むものを優先し、
* 入力欄右端からの距離が最も近いものを1つだけ選ぶ。
* 画面内の無関係なボタンを手当たり次第押すような実装はしない。
* - 入力欄・送信ボタンが見つからない、想定外の画面、全体タイムアウト（10秒）の場合は
* 何も押さずに中止し、トーストで失敗を伝える。
* - ジェスチャ（dispatchGesture）は使わない。ノードへのアクションのみで操作する。
*
*
* - 対象アプリの画面構造に強く依存する。Muse アプリの実画面（チャット画面の入力欄と
* 送信ボタンの構造）に対する検証は実機必須であり、アプリ更新で壊れうる。
* - 起動直後の画面（チャット一覧等）に入力欄が無ければ、そのまま失敗で終わる。
* 特定の会話を開くところまでは自動化しない（誤送信防止のため意図的に範囲外）。
*/
class AutoSendService: AccessibilityService() {

private val handler = Handler(Looper.getMainLooper())

// --- 送信ジョブの状態（同時に1件だけ） ---
private var pendingText: String? = null
private var pendingTarget: String? = null
private var deadlineMs = 0L
private var stage = STAGE_WAIT_INPUT
private var focusAttempted = false
private var setTextAttempts = 0
private var ticker: Runnable? = null

override fun onServiceConnected() {
super.onServiceConnected()
instance = this
applyPackageFilter()
}

override fun onDestroy() {
cancelPending()
if (instance === this) instance = null
super.onDestroy()
}

override fun onUnbind(intent: Intent?): Boolean {
cancelPending()
if (instance === this) instance = null
return super.onUnbind(intent)
}

override fun onInterrupt() {
// 割り込み時は安全側に倒し、進行中の送信を打ち切る（何も押さない）
cancelPending()
}

override fun onAccessibilityEvent(event: AccessibilityEvent?) {
// 操作はポーリング（ticker）で決定的に行うため、イベント自体は使わない。
// イベント購読は、サービス接続を維持し画面変化へ追随するための宣言上の要件。
}

/** serviceInfo の対象パッケージ絞り込みを、現在の設定値に合わせて更新する。 */
private fun applyPackageFilter() {
val target = Prefs.targetPackage(this)?: return
try {
val info = serviceInfo?: return
info.packageNames = arrayOf(target)
serviceInfo = info
} catch (_: Exception) {
// 絞り込みに失敗しても、コード側のガード（ウィンドウのパッケージ一致確認）で担保する
}
}

/** 送信ジョブを開始する。対象アプリの起動はここで行う。 */
private fun beginSend(text: String, targetPkg: String) {
pendingText = text
pendingTarget = targetPkg
deadlineMs = System.currentTimeMillis() + SEND_TIMEOUT_MS
stage = STAGE_WAIT_INPUT
focusAttempted = false
setTextAttempts = 0
applyPackageFilter()

// 対象アプリを開く
try {
val launch = packageManager.getLaunchIntentForPackage(targetPkg)
if (launch!= null) {
launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
startActivity(launch)
}
} catch (_: Exception) {
fail("対象アプリを開けなかった")
return
}
startTicker()
}

private fun startTicker() {
stopTicker()
val runnable = object: Runnable {
override fun run() {
if (pendingText == null) return
if (System.currentTimeMillis() > deadlineMs) {
fail("時間内に操作が終わらなかった")
return
}
step()
if (pendingText!= null) {
handler.postDelayed(this, TICK_MS)
}
}
}
ticker = runnable
handler.postDelayed(runnable, TICK_MS)
}

private fun stopTicker() {
ticker?.let { handler.removeCallbacks(it)}
ticker = null
}

private fun step() {
val target = pendingTarget?: return
val text = pendingText?: return
val root = try {
rootInActiveWindow
} catch (_: Exception) {
null
}?: return
// 対象アプリのウィンドウでなければ絶対に操作しない
if (root.packageName?.toString()!= target) return

when (stage) {
STAGE_WAIT_INPUT -> {
val input = findEditable(root)?: return // まだ入力欄が無い画面。期限まで待つ
if (!input.isFocused &&!focusAttempted) {
focusAttempted = true
val focused = try {
input.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
} catch (_: Exception) {
false
}
if (!focused) {
try {
input.performAction(AccessibilityNodeInfo.ACTION_CLICK)
} catch (_: Exception) {
}
}
return
}
val args = Bundle().apply {
putCharSequence(
AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text
)
}
val ok = try {
input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
} catch (_: Exception) {
false
}
if (ok) {
stage = STAGE_WAIT_SEND
} else {
setTextAttempts++
if (setTextAttempts >= MAX_SET_TEXT_ATTEMPTS) {
fail("入力欄に文字を入れられなかった")
}
}
}
STAGE_WAIT_SEND -> {
val input = findEditable(root)?: return
val send = findSendButton(root, input)?: return // 見つからなければ期限まで待つ
val clicked = try {
send.performAction(AccessibilityNodeInfo.ACTION_CLICK)
} catch (_: Exception) {
false
}
if (clicked) {
succeed(text)
} else {
fail("送信ボタンを押せなかった")
}
}
}
}

/** 編集可能なテキストフィールドを探す。フォーカス済みを最優先、次に面積の大きいもの。 */
private fun findEditable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
val editables = ArrayList<AccessibilityNodeInfo>()
traverse(root, 0) { node ->
val className = node.className?.toString().orEmpty()
if (node.isEditable || className == "android.widget.EditText" ||
className.endsWith("EditText")
) {
if (node.isEnabled && node.isVisibleToUser) editables.add(node)
}
}
if (editables.isEmpty()) return null
editables.firstOrNull { it.isFocused}?.let { return it}
return editables.maxByOrNull { boundsOf(it).width() * boundsOf(it).height()}
?: editables.first()
}

/**
* 送信ボタンの特定（根拠ある方法に限定する。仕様書 v2.4 記録参照）:
* - クリック可能・有効・表示中のノードだけを候補にする（入力欄自身と大きなコンテナは除外）
* - 入力欄の中心と同じ行付近（縦の近接）にあり、入力欄の左端より右にあること
* - ラベル（text / contentDescription / viewIdResourceName）に送信系キーワードを
* 含む候補はスコアを優遇する
* - スコア = 入力欄の右端・中心から候補中心までの距離（キーワード候補は割引）
* - 生の距離が上限（480dp）を超える候補は「根拠が弱い」として採用しない
*/
private fun findSendButton(
root: AccessibilityNodeInfo,
input: AccessibilityNodeInfo
): AccessibilityNodeInfo? {
val inputBounds = boundsOf(input)
val inputCenterY = inputBounds.centerY()
val verticalTolerance = maxOf(inputBounds.height() * 2, dpToPx(120))
val clickables = ArrayList<AccessibilityNodeInfo>()
traverse(root, 0) { node ->
if (node!== input && node.isClickable && node.isEnabled && node.isVisibleToUser) {
clickables.add(node)
}
}
var best: AccessibilityNodeInfo? = null
var bestScore = Double.MAX_VALUE
for (node in clickables) {
val b = boundsOf(node)
// 大きなコンテナ類はボタンとみなさない
if (b.width() > dpToPx(240) || b.height() > dpToPx(240)) continue
if (abs(b.centerY() - inputCenterY) > verticalTolerance) continue
if (b.centerX() < inputBounds.left) continue
val label = listOfNotNull(
node.text?.toString(),
node.contentDescription?.toString(),
node.viewIdResourceName
).joinToString(" ")
val keywordHit = SEND_KEYWORDS.any { label.contains(it, ignoreCase = true)}
val distance = hypot(
(b.centerX() - inputBounds.right).toDouble(),
(b.centerY() - inputCenterY).toDouble()
)
if (distance > dpToPx(480)) continue
val score = if (keywordHit) distance * 0.4 else distance
if (score < bestScore) {
bestScore = score
best = node
}
}
return best
}

private fun boundsOf(node: AccessibilityNodeInfo): Rect {
val rect = Rect()
try {
node.getBoundsInScreen(rect)
} catch (_: Exception) {
}
return rect
}

/** 深さ・件数に上限を設けた単純な DFS。 */
private fun traverse(
node: AccessibilityNodeInfo,
depth: Int,
visit: (AccessibilityNodeInfo) -> Unit
) {
if (depth > MAX_DEPTH) return
visit(node)
val count = node.childCount
for (i in 0 until count) {
val child = try {
node.getChild(i)
} catch (_: Exception) {
null
}?: continue
traverse(child, depth + 1, visit)
}
}

private fun succeed(text: String) {
val shown = text.replace('\n', ' ').take(30)
cancelPending()
Toast.makeText(
applicationContext, "「$shown」を自動送信したよ", Toast.LENGTH_LONG
).show()
}

private fun fail(reason: String) {
if (pendingText == null) return
cancelPending()
Toast.makeText(
applicationContext,
"自動送信できなかったよ（$reason）。画面が想定と違うみたい",
Toast.LENGTH_LONG
).show()
}

private fun cancelPending() {
stopTicker()
pendingText = null
pendingTarget = null
stage = STAGE_WAIT_INPUT
}

private fun dpToPx(dp: Int): Int =
(dp * resources.displayMetrics.density).toInt()

companion object {
private const val STAGE_WAIT_INPUT = 0
private const val STAGE_WAIT_SEND = 1

/** 送信ジョブ全体のタイムアウト（仕様: 例として10秒）。 */
private const val SEND_TIMEOUT_MS = 10_000L
private const val TICK_MS = 250L
private const val MAX_SET_TEXT_ATTEMPTS = 3
private const val MAX_DEPTH = 60

/** 送信ボタンのラベル判定に使うキーワード（text / contentDescription / viewId）。 */
private val SEND_KEYWORDS = listOf("送信", "送る", "Send", "send_button", "sendButton")

@Volatile
private var instance: AutoSendService? = null

/** サービスが接続中（ユーザー補助が有効でバインド済み）かどうか。 */
fun isConnected(): Boolean = instance!= null

/** OS のユーザー補助設定で本サービスが有効化されているか（設定画面の状態表示用）。 */
fun isEnabledInSettings(context: Context): Boolean {
return try {
val enabled = Settings.Secure.getString(
context.contentResolver,
Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
)?: return false
val expected = ComponentName(
context, AutoSendService::class.java
).flattenToString()
val expectedShort = ComponentName(
context, AutoSendService::class.java
).flattenToShortString()
enabled.split(':').any {
it.equals(expected, ignoreCase = true) ||
it.equals(expectedShort, ignoreCase = true)
}
} catch (_: Exception) {
false
}
}

/**
* 自動送信を要求する。サービス未接続なら false を返し、
* 呼び出し側（MascotService）がクリップボード方式へフォールバックする。
*/
fun requestSend(context: Context, text: String, targetPkg: String): Boolean {
val service = instance?: return false
service.handler.post {
service.beginSend(text, targetPkg)
}
return true
}
}
}
