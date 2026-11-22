package jp.hiromu.myuchan.mascot

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
* v3.7.0: 画面コンテンツ自動回避（仕様書 §53、Codex先生の第7弾レビュー
* の処方）の検出側。ユーザー補助サービスとして他アプリの画面構造を
* 読み、操作要素（ボタン・入力欄）の矩形だけを ScreenObstacleRepository
* へ渡す。配置の判断は MascotService 側が行い、本サービスは
* WindowManager を直接操作しない（先生の推奨構成どおり）。
*
*
* - 検出対象は isClickable / isEditable な要素だけ（本文テキストは対象外）。
* - 小さすぎる要素（誤検知）と画面の大半を覆う要素（コンテナ）は除外。
* - 自アプリのウィンドウは走査しない。
* - パスワード入力を含む画面は走査自体を中止し、障害物をクリアする
* （金融・認証画面へ干渉しないための最小の安全策）。
* - スクロール中は再配置させない: スクロールイベントが続く間は走査を
* 先送りし、止まってから1回だけ走査する（デバウンス）。
*
* テキスト内容・パスワード・通知本文は読まない／
* 保存しない。使うのは矩形（getBoundsInScreen）と種別フラグだけ。
* ログにも件数と世代しか出さない。
*
* Android の仕様上、ユーザーが設定画面で明示的に ON にする
* 必要がある。設定アプリ内トグル（Prefs.screen_avoidance_enabled）が
* OFF の間は、サービスが接続されていても走査せず障害物は空のまま
* （＝v3.6.8 の挙動）。サービス側の初期状態も OFF 相当。
*/
class ScreenAvoidanceService: AccessibilityService() {

private val handler = Handler(Looper.getMainLooper())

/** デバウンス後の走査。イベントが続く間は張り直され続ける。 */
private val pendingScan = Runnable { scanActiveWindow()}

override fun onServiceConnected() {
super.onServiceConnected()
ScreenObstacleRepository.onServiceConnected()
Log.d(TAG, "connected")
updateImeWindowRect()
// v3.9.22 レビュー修正（subtask 1076）: 接続した時点でフォーカス中の
// 窓のパッケージを即時経路へ渡す。MascotService の起動時判定が
// 「接続済みなのに初期スナップショットが無い」状態にならないように
// するため（対象アプリを開いたまま常駐サービスだけが再起動した
// 場合に、次の窓イベントまで表示が残る経路の封鎖）。読むのは
// パッケージ名だけ。
try {
val fgPkg = rootInActiveWindow?.packageName?.toString()
if (fgPkg != null && fgPkg != packageName && fgPkg != "com.android.systemui") {
ForegroundPackageRepository.update(fgPkg)
}
} catch (_: Exception) {
// 取得できない環境では即時経路が無いものとして扱う
}
// 接続直後に1回走査しておく（トグル OFF なら scan 側で空に保つ）
scheduleScan()
}

override fun onAccessibilityEvent(event: AccessibilityEvent?) {
if (event == null) return
// v3.9.22 (subtask 1051): 窓の切り替えでフォーカス窓のパッケージ名を
// 前面判定の即時経路へ渡す。読むのはパッケージ名だけで、本文・画面
// 内容は読まない。自アプリと通知シェード（前面の変化ではない）は
// 対象外にし、キーボード等の重なりでは直前のアプリを維持させる
// （IMEパッケージの除外は MascotService 側で行う）。
if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
val pkg = event.packageName?.toString()
if (pkg != null && pkg != packageName && pkg != "com.android.systemui") {
ForegroundPackageRepository.update(pkg)
}
}
// v3.9.0: IMEウィンドウの矩形は画面回避トグルの ON/OFF と無関係に
// 取得する（四隅配置のキーボード持ち上げ用。仕様書 §64）。読むのは
// ウィンドウの矩形だけで、入力内容は一切読まない。
if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
) {
updateImeWindowRect()
}
when (event.eventType) {
AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
AccessibilityEvent.TYPE_WINDOWS_CHANGED,
AccessibilityEvent.TYPE_VIEW_SCROLLED -> scheduleScan()
// それ以外のイベント（タッチ探索等）は配置に影響しないため無視
}
}

override fun onInterrupt() {
// 割り込み時は走査を止め、障害物を残さない
handler.removeCallbacks(pendingScan)
ScreenObstacleRepository.clear()
ImeWindowRepository.clear()
ForegroundPackageRepository.clear()
}

/**
* v3.9.0: windows API（FLAG_RETRIEVE_INTERACTIVE_WINDOWS）で
* TYPE_INPUT_METHOD ウィンドウの矩形を取得し、ImeWindowRepository
* へ渡す。IMEが表示されていなければクリアする。取得できない環境
* （フラグ未許可等）では例外を握ってクリアに倒す（フォールバックが
* 効かないだけで、四隅配置の他の部分には影響しない）。
*/
private fun updateImeWindowRect() {
try {
val wins = windows
var imeRect: Rect? = null
if (wins != null) {
for (w in wins) {
try {
if (w.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
val b = Rect()
w.getBoundsInScreen(b)
if (b.width() > 0 && b.height() > 0) {
imeRect = b
break
}
}
} catch (_: Exception) {
// 個別ウィンドウの取得失敗は無視して続ける
}
}
}
ImeWindowRepository.update(imeRect)
} catch (e: Exception) {
Log.w(TAG, "ime window rect failed", e)
ImeWindowRepository.clear()
}
}

override fun onUnbind(intent: android.content.Intent?): Boolean {
handler.removeCallbacks(pendingScan)
ImeWindowRepository.clear()
ForegroundPackageRepository.clear()
ScreenObstacleRepository.onServiceDisconnected()
Log.d(TAG, "unbound")
return super.onUnbind(intent)
}

override fun onDestroy() {
handler.removeCallbacks(pendingScan)
ImeWindowRepository.clear()
ForegroundPackageRepository.clear()
ScreenObstacleRepository.onServiceDisconnected()
super.onDestroy()
}

/**
* 走査をデバウンス付きで予約する（先生の処方: 200〜500ms）。
* スクロールイベントが続く間は予約が先送りされ続けるため、
* 「スクロール中は再配置を抑制し、止まってから再評価する」が
* このデバウンスでそのまま実現する。
*/
private fun scheduleScan() {
handler.removeCallbacks(pendingScan)
handler.postDelayed(pendingScan, SCAN_DEBOUNCE_MS)
}

/** アクティブウィンドウを走査し、操作要素の矩形を抽出する。 */
private fun scanActiveWindow() {
// 設定トグル OFF の間は検出しない（障害物は空＝従来挙動）
if (!Prefs.isScreenAvoidanceEnabled(this)) {
ScreenObstacleRepository.clear()
return
}
val root = try {
rootInActiveWindow
} catch (e: Exception) {
Log.w(TAG, "rootInActiveWindow failed", e)
null
}
if (root == null) {
ScreenObstacleRepository.clear()
return
}
try {
// 自アプリのウィンドウ（設定画面・マスコット関連）は対象外
if (root.packageName?.toString() == packageName) {
ScreenObstacleRepository.clear()
return
}
val display = resources.displayMetrics
val screenRect = Rect(0, 0, display.widthPixels, display.heightPixels)
val minSizePx = (MIN_OBSTACLE_SIZE_DP * display.density).toInt()
val maxArea = screenRect.width().toLong() * screenRect.height() *
MAX_SCREEN_AREA_PERCENT / 100L
val found = ArrayList<ScreenObstacleRepository.Obstacle>()
var passwordSeen = false
var visited = 0
// 深さ優先で走査する（ノード数の上限付き）
val stack = ArrayList<AccessibilityNodeInfo>()
stack.add(root)
while (stack.isNotEmpty() && visited < MAX_NODES) {
val node = stack.removeAt(stack.size - 1)
visited++
try {
if (node.isPassword) {
// パスワード入力を含む画面では解析を抑止する
passwordSeen = true
break
}
if (node.isVisibleToUser &&
(node.isClickable || node.isEditable)
) {
val bounds = Rect()
node.getBoundsInScreen(bounds)
val w = bounds.width()
val h = bounds.height()
if (w >= minSizePx && h >= minSizePx &&
w.toLong() * h <= maxArea &&
Rect.intersects(bounds, screenRect)
) {
val kind = if (node.isEditable) {
ScreenObstacleRepository.Kind.EDITABLE
} else {
ScreenObstacleRepository.Kind.CLICKABLE
}
found.add(
ScreenObstacleRepository.Obstacle(bounds, kind)
)
}
}
for (i in node.childCount - 1 downTo 0) {
node.getChild(i)?.let { stack.add(it)}
}
} catch (_: Exception) {
// 走査中のノード消失等は無視して続ける
} finally {
@Suppress("DEPRECATION")
node.recycle()
}
}
// 残りの未処理ノードも解放する
for (node in stack) {
try {
@Suppress("DEPRECATION")
node.recycle()
} catch (_: Exception) {
}
}
if (passwordSeen) {
ScreenObstacleRepository.clear()
return
}
ScreenObstacleRepository.update(found)
Log.d(
TAG,
"scan: obstacles=${found.size}, visited=$visited, " +
"gen=${ScreenObstacleRepository.currentGeneration()}"
)
} catch (e: Exception) {
Log.w(TAG, "scan failed", e)
ScreenObstacleRepository.clear()
}
}

companion object {
private const val TAG = "ScreenAvoidance"

/** デバウンス間隔ms（先生の処方の 200〜500ms の中央値）。 */
private const val SCAN_DEBOUNCE_MS = 350L

/** これより小さい操作要素は誤検知として拾わない（dp）。 */
private const val MIN_OBSTACLE_SIZE_DP = 24

/** 画面面積のこの割合を超える要素はコンテナとみなして除外する。 */
private const val MAX_SCREEN_AREA_PERCENT = 50L

/** 1回の走査で見るノード数の上限（負荷の上限）。 */
private const val MAX_NODES = 600
}
}
