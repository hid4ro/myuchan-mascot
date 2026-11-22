#!/bin/bash
# v3.9.22: versionCode 79。v3.9.21 本体への同梱5件（コードのみ、素材は無変更）。987 グロー色入れ替え（承認系＝オレンジ／対応待ち＝黄色へ。未読の紫は色を濃く AB47BC＋alpha 110〜160 で視認性アップ、半径は据え置き）と、承認・ブラウザ対応必須の表示判定の共通化（hasUrgentAttention）。988・989 ブラウザ対応必須（明示タグ #ブラウザ対応必須／#ブラウザ対応終了＋文型の補助検知を専用カテゴリ KIND_BROWSER_ACTION にし、承認と同じグローと本体プールで表示。状態は承認と別管理で、解除は同じタスクの完了・失敗・再開、終了タグ、設定画面の手動解除だけ）。996 ステータス小窓の常駐廃止（状態変化時だけ短時間表示し、期限後は青グローだけ残す。完了ステータスの既読化タイマーは独立のまま）。1050 到着リリースの保留（ハイブリッド案。到着識別子つきの要求を最新1件だけ持ち、到着末尾と先行再生の復帰時に消費。931 の二度流し対策は識別子照合で維持）。1051 前面抑制の抜け封じ（判定の3値化、起動時は初回判定まで表示待ち、初回遡りを24時間へ拡大、ユーザー補助の窓通知による即時経路、入る時は3窓を即時除去、開く操作では仮抑制）。納品前に Codex先生の実装レビューを通す手順のため、本ビルド時点では未納品。
# v3.9.21: versionCode 78。v3.9.20 本体に、subtask 977（v3.9.20レビュー指摘の修正＝954のP2×2）をまとめた版。P2-1 尾の先端X（tailTipXPx）を付け根中心から分離し、最小サイズ＋ジェスチャー領域でも先端がアンカーに合う形へ（拡張シミュレーション6,480ケースでずれ最大0.0dp）。P2-2 尾の帯を含む実際の窓で障害物・ステータス小窓との交差を最終確認（帯に重なる配置では吹き出しを保留）。素材は無変更（コードのみ）。納品前に Codex先生の再レビューを通す手順のため、本ビルド時点では未納品。詳細は qc_v3921_build.md。
# v3.9.20: versionCode 77。v3.9.19 本体に、subtask 953（紫グロー＝未読の濃さ引き上げ、コミット f0d589b。計数・種別解決の鎖は無傷で、原因は紫ハローの実効的な淡さと特定。renderGlow で未読の alpha を 65〜95→95〜150、ぼかし半径を 5dp→6dp へ）と subtask 954（吹き出しの寄せ＋尾の中心合わせ、コミット 0273955。縦間隔を吹き出し専用定数 2dp へ分離し尾の突出を 7→5dp へ、横は端揃え（subtask 928）を廃止して吹き出し自体をキャンバス中心へ合わせ尾が真上／真下に来る配置へ）をまとめた版。素材は無変更（コードのみ）。納品前に Codex先生の実装レビューを通す手順のため、本ビルド時点では未納品。詳細は qc_v3920_build.md。
# v3.9.19: versionCode 76。v3.9.18 本体（ホップ耳切れ修正）に、subtask 928（吹き出しの尾の一筆輪郭化、コミット 3974bf1）・subtask 930（リリースモーションを v3.9.16 版へ復元、コミット 5591285。素材はバイト同一・67フレーム・2,791ms）・subtask 931（キーボード避難・復帰の到着でリリースを二度流す問題の修正、コミット 9ba4cf5）・subtask 936（グロー不発の弱点2点の修正：リスナー再接続と UNKNOWN_TASK 誤判定是正、コミット 619f556）をまとめた版。バリエーション素材（subtask 935）は本人のプレビュー判定待ちのため入れていない（DRAG_RELEASE_POOL は1本のまま）。納品前に Codex先生の実装レビューを通す手順のため、本ビルド時点では未納品。詳細は qc_v3919_build.md。
# v3.9.18: versionCode 75。ホップ頂点で耳が切れる問題の修正（subtask 926、コミット b5fe548）。playHop の下隅経路に残っていた素の平行移動（translationY=-rise）を廃止し、全隅で dip 変形（中心基点の scaleY 縮小＋符号付き平行移動）へ統一した。本体窓は表示枠のみで上余白が 0、素材の上側の透明余白は実測で枠高の 1.8〜2.8%（既定180dpで約3.2〜5.1dp）しかなく、跳躍量 14dp が頂点で約 9〜11dp 窓の上辺を越えて耳が切れていた。dip 変形では素材上端が常に窓内に残り、足の浮き上がりは約13.6dp と従来どおり確保できる。通常表示の位置・サイズ・四隅配置は無変更。素材は無変更（コードのみ）。詳細は qc_hop_ears.md。
# v3.9.17: versionCode 74。リリースモーションの復元＋到着プール廃止（subtask 922、コミット 4aaf0b1）。①anim_drag_release を種素材の全125フレーム逆再生構成へ復元（総尺 5,208ms、最終フレーム＝基本フレーム、animDurationMs 2,791L→5,208L）。②到着プール（ARRIVAL_POOL）の再生を廃止しスライド完了後は元の状態プールへ速やかに復帰、到着系の残骸コードを整理。③旧・到着素材5本をアイドルプールへ振り分け（anim_idle_*2 へ改名、IDLE_POOL 9本→14本）。④IME避難・復帰の到着でリリースモーションを1回再生（実移動24dp以上、RELEASE_MOTION_MIN_TRAVEL_DP）。詳細は qc_v3917_release.md。
# v3.9.16: versionCode 73。v3.9.15実機NG 3点の修正（item 190 やり直し）＋吹き出しの尾の修正（2026-11-21 本人指摘）。修正① subtask 900: 未読カウントから承認（開始・通知・終了）とダウンロード完了を除外。修正② subtask 898: 移動判定を緩める（dragOverlayBy両軸フリー化・フリックの軸不一致棄却を削除）。修正③ subtask 901: 着地モーションの等速化（anim_arrival_* 5本を作り直し、animDurationMs 2,075/2,083ms・VISUAL_BOUNDS更新）。修正④ subtask 915: 吹き出しの尾の向き（下配置で▼・上配置で▲）と端寄せ（BUBBLE_EDGE_MARGIN_DP 2→0）、尾の先端をキャラの中心へ。あわせて subtask 895: 承認待ちの通知文を検知して承認グローを開始。
# v3.9.15: versionCode 72。吹き出しとステータス小窓の消滅をフェードアウト化（subtask 842、2026-11-21 本人希望）: 吹き出しの消滅フェードを 160ms→400ms へ延ばし、ステータス小窓の消滅にも 400ms のフェードアウトを新設（hideBrowserTextWindowAnimated）。本体と一緒に消える時は本体のフェード時間（160ms）に合わせる。消滅中の再表示は世代ガードでフェードを止めて不透明へ戻す。配置保留のデタッチ（ドラッグ・移動中の付け直し）は消滅ではないため即時のまま。素材は無変更（コードのみ）。
# v3.9.14: versionCode 71。承認待ちグローの持続化（subtask 801、2026-11-21 本人希望）: 承認待ちの120秒の安全側解除（v3.9.6 subtask 650 (a)）を廃止し、#承認終了タグ・通常メッセージ到着・チャットを開く操作でのみ解除する。描画側（無限繰り返しの明滅・v3.9.13の穏やかな色）は無変更。素材は無変更（コードのみ）。
# v3.9.13: versionCode 70。到着モーションの速度正規化（素材の作り替えのみ: サンプリング step8→step2・45ms→55ms、39フレーム×55ms=2,145ms。実効速度は通常アニメの約7倍→約2.7倍）と、グローの穏やか化（彩度を落とした色・アルファ約半分・にじみ4段減衰・明滅周期の延長）。描画方式と色分けは v3.9.12 のまま。
# v3.9.12: versionCode 69。グロー同期バグの修正: v3.9.10 の「描画のたびに表示中 Drawable を再描画してシルエットを作り直す」方式を廃止（明滅アニメーターの vsync 頻度 invalidate のたびに、フレーム寸法 Bitmap の消去＋WebP 1フレームのソフト描画＋全画素 getPixel 走査がメインスレッドで走り、本体の描画が飢餓して「グローだけ動いて本体が固まる」状態になっていた）。代わりに素材 WebP の ANMF を自前解析して全フレーム合成した低解像度シルエット列（ALPHA_8、キャッシュ3件）を事前に作り、本体と同じ再生時計（armAnimWatchdog の開始点）でフレームを選んで描く。合成ロジックは libwebp の合成結果と全フレーム画素一致で検証済み。到着モーション・タップ導線など v3.9.11 の他挙動は無変更。
# v3.9.11: versionCode 68。到着後モーションを逆再生方式のフレーム素材ワンショットへ作り替え（anim_arrival_* 5種: ear/look/paw/tail/sniff、全素材フレーム0＝共通デフォポーズ・最終フレーム＝フレーム0と同一、31フレーム×45ms）。playArrivalMotion のコード変形（scale/translation/rotation）は廃止し、離しワンショットと同型の素材再生へ置換。先行デコードは次番1個だけ保持。v3.9.10 のグロー追随・タップ導線は無変更。
# v3.9.10: versionCode 67。到着後モーション作り直し（hop／double-hop／stretch／squash／wiggle を動きの種類で分離し、上隅では下方向へ跳ねる）、IME避難・復帰で到着後モーションが出ない問題の修正（到着した隅をモーションへ渡す＋実移動距離の下限＋IME追随の補正スライドでモーションを畳まない）、作業中グローのフレーム追随（シルエットを描画ごとに現在フレームから作り直す）、吹き出し・ステータス小窓タップで対象アプリを開く導線（吹き出し省略中は最終行タップだけ展開、それ以外はチャット。ステータス小窓はタッチ透過を廃止）。
# みゅーちゃん常駐 手動ビルドスクリプト（v3.9.9対応）
# 背景: このVMでは生TCP（GradleデーモンIPC）とJavaのHTTPS（依存解決）が
# サンドボックスのネットワークポリシーで遮断されるため、Gradle assembleDebug が使えない。
# そのため aapt2 / kotlinc / d8 / zipalign / apksigner を直接使う等価パイプラインでビルドする。
#
# v3.9.9: versionCode 66。連続メッセージの切替をクロスフェード化（subtask 773）。自動進行・見返し・×での前進・割り込みで表示メッセージが替わる際、旧本文をフェードアウト（140ms）→透明な間に本文と窓寸法を差し替え→フェードイン（200ms）する。自動進行の仕様（古い順・表示時間で次へ・最新で停止・見返し／展開中は停止・承認割り込み優先）は v3.8 系のまま不変で、単一メッセージでは遷移は発生しない。あわせて吹き出しの端寄せ（同 subtask の追加指示）: 横幅の上限（78%／320dp）は維持し、水平位置は安全領域の余分マージン（8dp）を BUBBLE_EDGE_MARGIN_DP（2dp）まで詰めて画面端へ寄せる（インセット自体は越えない。尾の追随は従来どおり）。
# v3.9.8: versionCode 65。作業中グロー不発の修正（シルエットの Bitmap ラスタライズ方式＋画素検証・静止画フォールバック、effectView.alpha の復帰漏れ修正、GlowDiag ログ追加）。フリンジ処理済み素材6本を含む。
# v3.9.7: versionCode 64。移動モーションの作り直し（距離比例の時間・大きな軌跡の膨らみ・無移動でローテーションを消費しない）と、IME避難／復帰のモーション保証（最低520ms・追随もスライド経路）。
# v3.9.6: versionCode 63。小窓の配置、角へのスライド、状態エフェクト、
# 吹き出しの幅、ダウンロード通知の認識、上隅での耳切れを更新。
#
# v3.9.0での変更点:
# - versionCode 57 / versionName 3.9.0
# - 成果物は ~/workspace/your_files/myuchan_mascot_v390.apk（旧バージョンのファイルは残す）
# - 四隅配置（本人の発案「エウレーカ」、Codex先生の設計回答に基づく。仕様書 §64）。
#   素材は無変更（コードのみ）。保存する位置は隅IDだけにし、座標は安全領域・
#   本体サイズ・キーボード状態から計算する。静止位置は四隅のみ、移動は端に
#   沿った辺スライド（フリック1回で隣接する隅へ1辺、対角は2区間、ドラッグ
#   終了時は最寄りの隅へ吸着）。ステータス小窓は本体と同じ段の反対端、
#   吹き出しは上の隅なら下へ・下の隅なら上へ（幅は最長で安全領域いっぱい、
#   窓は測定幅に合わせる）。キーボード表示中は下の隅がキーボード上端から
#   本文3行分上に浮き、下段の小窓も同じ高さへ。IME取得は WindowInsets を
#   第一経路、ユーザー補助経由の TYPE_INPUT_METHOD 矩形をフォールバックに
#   用意し、観測は ImeLayout ログへ残す（実機での確定は未実施）。詳細は
#   qc_v390.md。
#
# v3.8.6での変更点:
# - versionCode 56 / versionName 3.8.6
# - 成果物は ~/workspace/your_files/myuchan_mascot_v390.apk（旧バージョンのファイルは残す）
# - Codex完成品レビュー第6回（v3.8.5、修正後に再レビュー）への修正（仕様書 §63）。
#   素材は無変更（コードのみ）。
#   P2 再付着時に窓の本文と shown を付けるメッセージがずれる:
#   ビューに反映済みの本文のID（bubbleViewTextMessageId）を本文の
#   書き込み時点で記録し、現在の表示対象と一致するときだけ再付着で
#   shown を立てる。不一致の間は再付着と計時を表示同期まで待たせる
#   （旧本文の一時表示も防ぐ）。詳細は qc_v386.md。
#
# v3.8.5での変更点:
# - versionCode 55 / versionName 3.8.5
# - 成果物は ~/workspace/your_files/myuchan_mascot_v385.apk（旧バージョンのファイルは残す）
# - Codex完成品レビュー第5回（v3.8.4、修正後に再レビュー）への修正（仕様書 §62）。
#   素材は無変更（コードのみ）。
#   P2 配置保留中の承認開始が解決後に表示される: 表示対象への選択
#   （displayed）と実際の表示（shown）を区別し、一度も表示されて
#   いない開始通知は、現在位置にあっても承認終了時に取り下げる。
#   実際に表示された開始通知は従来どおり取り下げない。
#   P3 本文なしの承認終了で取り下げると件数表示が古いまま残る:
#   キューが変わった時点で表示同期をかけ、展開状態とスクロール
#   位置を保ったまま件数・前後ボタンを更新する。詳細は qc_v385.md。
#
# v3.8.4での変更点:
# - versionCode 54 / versionName 3.8.4
# - 成果物は ~/workspace/your_files/myuchan_mascot_v384.apk（旧バージョンのファイルは残す）
# - Codex完成品レビュー第4回（v3.8.3、修正後に再レビュー）への修正（仕様書 §61）。
#   素材は無変更（コードのみ）。
#   P2 復帰後の再配置で小窓が反対側へ移る: 展開を閉じた直後は保持
#   した側へ戻っても、一回限りの先行指定が消費済みのため、次の
#   配置計算で半分基準が反対側を選んでいた。保持した側の優先を
#   「安全に置ける間は維持する」形に変え（statusRestoredAbove）、
#   保持した側に置けず反対側へ置けた時点で優先を解く。
#   P2 解決済みの承認開始通知が未解決より先に表示される: 承認開始
#   の本文に要求IDを紐づけ（approvalStartRequestId）、承認終了時に
#   そのIDの未表示の開始通知をキューから取り下げる。探査
#   （indexOfApprovalNoticeAhead）でも、要求が解決済みの開始通知は
#   飛び越し先にしない。詳細は qc_v384.md。
#
# v3.8.3での変更点:
# - versionCode 53 / versionName 3.8.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v383.apk（旧バージョンのファイルは残す）
# - Codex完成品レビュー第3回（v3.8.2、修正後に再レビュー）への修正（仕様書 §60）。
#   素材は無変更（コードのみ）。
#   P2 承認通知が保留中の通常メッセージの後ろで止まる: 自動進行が
#   保留中の通常メッセージで止まるときでも、後ろに承認通知があれば
#   承認通知を現在位置の直後へ移して飛び越えて表示する。保留した
#   通常メッセージ同士の到着順は維持し、承認の解決後は保留分から
#   再開する。
#   P2 復帰時の最初の候補に保持した側が使われない: 展開を閉じた
#   直後のステータス配置では、保持していた側を明示的に最初に試し、
#   安全に収まらない場合だけ反対側を試す（方向保持も保持した側へ
#   揃える）。
#   P3 フェード中のタイマー再登録: armBubbleTimer でフェード
#   アウト中（bubbleFadingOut）の起動を止める。再配置経由と承認
#   終了による再開経由の両方をカバーする。詳細は qc_v383.md。
#
# v3.8.2での変更点:
# - versionCode 52 / versionName 3.8.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v382.apk（旧バージョンのファイルは残す）
# - Codex完成品レビュー第2回（v3.8.1、修正後に再レビュー）への修正（仕様書 §59）。
#   素材は無変更（コードのみ）。
#   P1 承認待ちで本体モーションが途切れる: 承認プールへの切替時に
#   承認開始前の古い保留を破棄し、素材終了時の保留消費でも未解決の
#   承認がある間は承認プール以外への保留を消費しない（未解決の承認が
#   ある間は承認プールが優先され続ける）。
#   P2 展開中の小窓復帰: 展開開始時点のステータス採用側を保持し、
#   展開中は表示されない仮配置で採用側を書き換えない。復帰先は
#   保持した配置から決める。
#   P2 承認前の表示が進む: 未解決の承認がある間は、未読の通常
#   メッセージへの自動進行を止める（承認通知自体への進行と、
#   割り込まれた表示済みメッセージへの復帰は妨げない）。最後の
#   要求の解決で自動進行を再開する。詳細は qc_v382.md。
#
# v3.8.1での変更点:
# - versionCode 51 / versionName 3.8.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v381.apk（旧バージョンのファイルは残す）
# - Codex完成品レビュー第1回（v3.8.0、不合格）への修正（仕様書 §58）。
#   素材は無変更（コードのみ）。
#   P1-1 吹き出しの自動進行: 未読進行と見返しを別の状態
#   （bubbleBrowsing）として持ち、表示同期で作動中のタイマーを
#   取り消さない。配置保留中は計時を止め、付け直された時点から
#   残り時間で再開する。
#   P1-2 特殊タグの入口分類: 有効な文頭タグを文面分類より先に
#   判定する KIND_SPECIAL を分類に追加し、投稿・存在確認・削除で
#   共有する。要求IDなしの #承認待ち は無効入力。
#   P1-3 展開中の承認通知: 展開中は承認印だけ即時に切り替え、本文は
#   キューへ。表示中のID・展開状態・スクロール位置を維持する。
#   折りたたみ中の割り込みは残り時間付きで元へ復帰させる。
#   P2-1 吹き出しの退避: 確定した小窓矩形を候補判定へ渡し、行数を
#   減らす→反対側→上下の空き領域の順で退避させる。
#   P2-2 承認中の本体モーション: アニメーション選択に承認プール
#   （最優先・即時切替）を定義し、本文なしの開始タグでも出るように
#   する。素材は anim_cat_wake の仮割り当て。
#   281の注記: 展開中は採用側を書き換えず、実座標ログは配置IDの
#   照合を通った場合だけ採取する。詳細は qc_v381.md。
#
# v3.8.0での変更点:
# - versionCode 50 / versionName 3.8.0
# - 成果物は ~/workspace/your_files/myuchan_mascot_v380.apk（旧バージョンのファイルは残す）
# - Codex先生の設計処方（codex_design_consult_v38_20261119.md）に基づく
#   6項目の実装（仕様書 §57）。素材は無変更（コードのみ）。
#   ①ステータス小窓の最上部被り対策: 配置IDつき診断ログ、ステータス
#   候補の「安全領域へ寄せてから補正後の矩形で再判定」、実際に置けた
#   側（採用側）の保存と次回初回判定での優先試行（吹き出し側も対称に）。
#   ②吹き出し表示仕様: 表示時間を「基本4秒＋10文字（書記素クラスタ）
#   ごとに1秒・上限30秒」へ変更し、到着順キュー化（自動進行は末尾
#   表示中だけ、タイマーはメッセージIDに紐付け）。折りたたみ最大
#   3行・末尾省略は維持し、タップで全文展開（小窓を一時的に隠し、
#   自動消去を止めて閉じたら残り時間から再開）。前後ボタン＋件数で
#   見返し可能にし、×は表示中メッセージを閉じる。承認待ち開始の
#   本文ありは割り込み表示。
#   ③横配置の長い吹き出しと小窓の衝突: 小窓を先に確定する従来の
#   決定順を維持し、吹き出しは空き領域の測定で収め、成立しなければ
#   反対側→（展開時は）上下退避の順で試す。
#   ④状態エフェクト3種: 本体の描画領域に追従する小さな印（本体窓の
#   子ビュー）を新設。優先度は承認待ち（琥珀・「!」・ゆっくり明滅＋
#   脈動）＞ブラウザ（青・再生三角・二度点滅）＞作業中（緑・点・
#   控えめな点滅）で、最優先の1種だけ表示。承認待ちは文頭タグ
#   「#承認待ち <要求ID> [本文]」で開始し、「#承認終了 <要求ID>
#   [本文]」で同じIDだけを解除する（吹き出し消去・120秒タイマー
#   では解除しない）。
#   ⑤ダウンロード完了の専用カテゴリ: 文頭タグ「#ダウンロード完了
#   [ファイル名]」の完全一致で分類し、配達アニメ＋「ダウンロードが
#   完了しました」の文面で吹き出しキューへ出す。ファイル名は表示
#   データとして取り出すだけで、本文中・ファイル名中の語句では
#   分類しない。作業中／ブラウザ状態は解除しない。
#   ⑥潜在的な穴: 状態タイマー（120秒）を世代番号＋単調時計
#   （elapsedRealtime）の期限管理にし、コールバックと前面ポーリング・
#   復帰時の照合で期限そのものに満了を確定させる。分類できない削除の
#   一括解除は共通処理へ集約。SpeechListener の存在確認に世代番号を
#   持たせ適用直前に照合し、状態カードが残っていないことが確定した
#   削除では定期存在確認もその場で止める。詳細は qc_v380.md。
#
# v3.7.3での変更点:
# - versionCode 49 / versionName 3.7.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v373.apk（旧バージョンのファイルは残す）
# - 本物のCodex完成品レビューの再レビュー（v3.7.2 不合格）への最小修正
#   （仕様書 §56）。残っていた不合格理由は1点だけ: 分類の一元化が
#   投稿時だけで、存在確認（接続時・45秒）と削除経路には従来の独立
#   判定（isBrowserNotification／isStatusNotification）が残っていた。
#   SpeechListener の走査を scanActiveStateCards に一本化し、1枚の
#   カードを classifyNotification の結果で1つの分類だけに数える
#   （例: タイトル「Browser」・本文「Processing」のカードは BROWSER
#   のみに数え、作業中の存在確認に重複計上しない）。削除経路も
#   削除された通知の分類で分岐し、対応する状態だけを解除する。
#   詳細は qc_v373.md。
#
# v3.7.2での変更点:
# - versionCode 48 / versionName 3.7.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v372.apk（旧バージョンのファイルは残す）
# - 本物のCodex完成品レビュー（v3.7.1 不合格）への最小修正（仕様書 §55）。
#   P1-a: 通知分類を4状態（BROWSER／WORKING／NORMAL／UNKNOWN_TASK）に
#   し、分類結果を Intent の extra で MascotService へ伝える。
#   UNKNOWN_TASK は消去しない・吹き出しに出さない・既存の作業中／
#   ブラウザ状態を変更しない。45秒の存在確認の対象にも含める。
#   P1-b: 診断ログは通常時メタデータのみとし、文面の記録は設定
#   「詳細診断ログ（通常はOFF）」を ON にした時だけにする。
#   P2: 存在確認を「存在／不在／取得失敗」の3状態に区別し、取得
#   失敗時は不在扱いせず確認ループを続け、削除経路でも解除しない。
#   P3: 設定画面の説明文を実装に合わせた（状態タイムアウトは
#   「通知の存在を最後に確認できてから120秒」、自動消去の対象外と
#   投稿時点での消去要求を明記）。詳細は qc_v372.md。
#
# v3.7.1での変更点:
# - versionCode 47 / versionName 3.7.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v371.apk（旧バージョンのファイルは残す）
# - 吹き出しが本体と同じ側の画面端で帯状に潰れる不具合の修正
#   （Codex先生の第8弾レビューの処方、仕様書 §54）。①吹き出しの
#   最低幅 BUBBLE_MIN_READABLE_WIDTH_DP = 120dp を導入し、候補側の
#   空き幅が最低幅未満ならその側は不採用（優先側→反対側の順で試し、
#   両側とも不足なら保留）。②幅計算を左右共通の availableBubbleWidth
#   へ分離。③優先側と実際に置いた側を分けて保持し、AuxLayout ログに
#   採否理由と側判定への入力（visual / safe / 各中心 / 決定値）を追加。
# - 状態タイマーの延長の穴埋め: SpeechListener がブラウザ／ステータス
#   状態のアクティブな間、45秒間隔でアクティブ通知の存在確認を行い、
#   カードが残っていれば存在シグナルを再送してサービス側の解除
#   タイマー（120秒）を延長する。状態が無い間は止まる。
# - 自動消去の安全化＋診断ログ: 対象アプリのブラウザカードが分類に
#   一致せず通常メッセージ扱いで即時消去され、通知欄に残らない疑い
#   への対策。タスクカードらしい語（Browser / ブラウザ / Running /
#   Completed / Failed / 処理中 / リクエスト）をタイトルか本文に
#   含む通知は、分類に一致しなくても消去しない。あわせて分類結果
#   （browser/status/normal）と消去有無を、タイトル・本文の冒頭
#   30字付きで Log.d（タグ SpeechListener）に残す。
# - 画面回避（Accessibility）まわりは無変更（本人が棚上げを決定済み）。
#   詳細は qc_v371.md。
#
# v3.7.0での変更点:
# - versionCode 46 / versionName 3.7.0
# - 成果物は ~/workspace/your_files/myuchan_mascot_v370.apk（旧バージョンのファイルは残す）
# - 画面コンテンツ自動回避の最小実用版（仕様書 §53、Codex先生の第7弾
#   レビューの処方）。新規のユーザー補助サービス ScreenAvoidanceService
#   が他アプリの操作要素（ボタン・入力欄）の矩形だけを検出し、
#   ScreenObstacleRepository 経由で MascotService の小窓配置計算へ
#   排除矩形として追加する。逃がすのは吹き出しとステータス小窓だけ
#   （本体は動かさない）。設定トグルは初期値 OFF で、OFF の間や
#   ユーザー補助未有効化の間は v3.6.8 の挙動と完全に同じ。
#   詳細は qc_v370.md。
#
# v3.6.8での変更点:
# - versionCode 45 / versionName 3.6.8
# - 成果物は ~/workspace/your_files/myuchan_mascot_v368.apk（旧バージョンのファイルは残す）
# - 小窓（吹き出し・ブラウザステータス）が本体に重なる問題への本修正。
#   本人が実機の挙動を見て提示した見立て（本体だけ上限のしきい値が低く、
#   小窓だけが一番上まで行けてしまう基準の不一致が重なりの元）と配置
#   ルールの設計に基づく。詳細は仕様書 §52 / qc_v368.md。
#   ①配置を半分基準ルールへ作り替え: 本体の表示矩形の中心と安全領域の
#   中心との比較だけで決める。吹き出しは横（左半分なら本体の右、右半分
#   なら左。縦は中心合わせ＋安全領域クランプ、幅は出す側の空き幅で
#   測定）、ステータスは縦（上半分なら本体の下、下半分なら上。横は
#   本体に揃えてクランプ）。従来の候補探索（上下分離・反転・同側積層・
#   左右配置）と救済スキャンは廃止。最終検証（安全領域への包含・表示
#   矩形との非交差・小窓同士の非交差）は安全網として残し、収まらない
#   小窓は保留にする。吹き出しとステータスが交差したら吹き出しを保留。
#   本体の移動範囲自体は無変更。
#   ②Codex先生の第6弾レビューの推奨を反映: 反対側フォールバック
#   （優先側に置けない時、同じ軸の中でだけ反対側を1回試す）、
#   ヒステリシス（safe中心±24dp の不感帯＋方向保持。判定は独立関数
#   bubbleSideOnRight / statusGoesAbove、基準は safe 領域の中心）、
#   isAuxMoving()（ドラッグ中 or 隅スライド実行中）の軽量追随
#   （方向保持・再測定省略、非交差チェックは省略しない。終了後の
#   最終再配置は従来どおり）。
#   ③v3.6.7診断ビルドの後片付け: 排除矩形の可視化（赤矩形 Overlay）を
#   削除。AuxLayout ログ（呼び出し元ラベル・layout 行・actual 行）は
#   Log.d のみで残置。
#
# v3.6.7での変更点:
# - versionCode 44 / versionName 3.6.7
# - 成果物は ~/workspace/your_files/myuchan_mascot_v367.apk（旧バージョンのファイルは残す）
# - 診断ビルド（Codex先生の第5弾診断に基づく。仕様書 §51）。重なり問題の
#   原因切り分け専用で、配置アルゴリズム・素材・挙動は v3.6.6 から無変更。
#   ①コード照合: 本体窓・ブラウザ文小窓・吹き出し窓の3窓は
#   FLAG_LAYOUT_IN_SCREEN・Gravity（TOP|START）・原点（実画面左上）が
#   すべて一致していることを確認したため、座標系の統一修正は入れていない。
#   ②実座標ログ（AuxLayout）: layoutAuxiliaryWindows に呼び出し元ラベル
#   （reason）を新設し、配置計算ログ（logical／overlayParams／visualRect／
#   chosen／calcOverlap／animPool／currentAssetRes／missingVisualBounds）と、
#   配置反映後に post で採取する実座標ログ（rootActual／rootSize／scale／
#   wrapScale・wrapTrans／statusActual・bubbleActual／params との差分）を追加。
#   ③排除矩形の可視化: visualRect を半透明の赤矩形（枠線＋薄い塗り、
#   タッチ不能）で表示するデバッグ Overlay を追加。小窓が表示されている
#   間は常時ONで、小窓が消えれば一緒に消える。
#
# v3.6.6での変更点:
# - versionCode 43 / versionName 3.6.6
# - 成果物は ~/workspace/your_files/myuchan_mascot_v366.apk（旧バージョンのファイルは残す）
# - 隅フリック到達後にブラウザステータス小窓が本体へ重なったまま残る
#   不具合への最小修正（Codex先生のレビュー処方）。素材は無変更。
#   詳細は仕様書 §50 / qc_v366.md。
#   ①applyWindowGeometry の反映順序を変更: params 設定の後、先に
#   本体窓の updateViewLayout で確定させてから（失敗時はログを出して
#   打ち切り）、判定ビュー・小窓を配置し、最後に半透明化を再評価する。
#   ②スライド到達後の最終再配置: 隅フリック専用の世代カウンタ
#   （cornerAuxRelayoutGen）を追加し、到達確定（moveOverlayTo）の
#   直後に次の描画タイミング（postOnAnimation）で小窓を1回だけ
#   再配置する。取消し・本体除去・破棄で世代を無効化する。
#   ③ログの追加: 小窓の updateViewLayout 失敗時にパラメータ付きで
#   Log.e（AuxLayout）を出し、最終再配置の実行時に採用矩形・
#   visualRect・交差有無・論理座標を Log.d（AuxLayout）へ1回記録する。
#   排除矩形・配置規則・スライドの補間と目標座標は無変更。
#
# v3.6.5での変更点:
# - versionCode 42 / versionName 3.6.5
# - 成果物は ~/workspace/your_files/myuchan_mascot_v365.apk（旧バージョンのファイルは残す）
# - 英語のブラウザ通知カードを検知できるよう、isBrowserNotification を
#   拡張したコードのみの修正。素材は無変更。詳細は仕様書 §49 / qc_v365.md。
#   対象アプリのブラウザカードは英語で届くことがあり（タイトル
#   「Browser」、本文「Navigating to …」）、従来の「ブラウザ」の語必須の
#   判定では通常メッセージに落ちていた。追加したのは、タイトルに
#   「Browser」を含む場合の対称判定と、短文＋全文一致の英語アクション
#   文型（BROWSER_BODY_PATTERNS_EN）。日本語側の判定は従来どおり。
#
# v3.6.4での変更点:
# - versionCode 41 / versionName 3.6.4
# - 成果物は ~/workspace/your_files/myuchan_mascot_v364.apk（旧バージョンのファイルは残す）
# - Codex先生の設計レビュー（自動消去／復活後の重なり、全3弾）に基づく
#   コードのみの修正。素材は無変更。詳細は仕様書 §48 / qc_v364.md。
#   ①復帰後再配置の保証: unsuppressOverlay と showOverlayInternal の
#   復帰3分岐すべてで再配置を予約し（requestAuxRelayoutAfterRestore）、
#   レイアウト確定後（pre-draw＋保険）に実行する二段構えにした。
#   restoreFadingOverlay は即時同期を残しつつ確定後の再配置も予約し、
#   新規生成経路は初期座標の確定後に予約する。世代カウンタで古い要求を
#   無効化し、リスナー解除・実行済み管理で再入と二重実行を防ぐ。
#   ②実座標の検証ログ: 再配置後に本体窓の実位置と小窓の実矩形を取り、
#   計算上の排除矩形との交差を AuxLayout タグで記録する（交差時のみ警告）。
#   ③左右配置Eの測定値不整合の修正: E案の測定を試行化し、フィールドは
#   採用確定時だけ更新する（不採用時に E案の寸法が残らない）。
#   ④WindowManager の updateViewLayout / addView / removeView の
#   例外握りつぶしにログを追加（小窓は AuxLayout、本体窓は MascotService）。
#   ⑤自動消去の限定: SpeechListener の自動消去は通常メッセージだけを
#   対象にし、ブラウザカード・ステータス通知は消去しない。
#   ⑥状態解除の独立化: 通知削除は削除された通知の種別ごとに独立して
#   解除する（ブラウザ削除→ブラウザだけ解除、ステータス削除→作業中
#   だけ解除、通常メッセージ削除→解除しない）。一括解除は分類できない
#   削除のフォールバックとしてのみ残る。
#
# v3.6.3での変更点:
# - versionCode 40 / versionName 3.6.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v363.apk（旧バージョンのファイルは残す）
# - v3.6.2 で入れた「ステータス小窓が本体の描画矩形と絶対に重ならない」
#   明示検証＋救済配置でも、本人の実機（v3.6.2）で小窓の右端が本体へ
#   約30〜40px 被る事象が再発した。切り分けで VISUAL_BOUNDS の実測値・
#   配置検証・座標変換・再レイアウト経路はいずれも正しいことを確認し、
#   構造的な弱点は「排除矩形が表示中の1素材の外接矩形に依存し、プール
#   内ローテーション（素材ごとに外接矩形が最大0.14ほど異なる）への
#   再アンカーに保証が依存する」点と特定した。対策として、小窓の
#   アンカー／排除矩形を現プール全素材＋表示中素材の和集合
#   （auxVisualBoundsOnScreen）へ替え、ローテーションで矩形が縮ま
#   ないようにした。あわせて検証用矩形を 4dp 外側へ広げ、閾値未満の
#   縁ピクセルや丸め誤差を吸収する。候補の作り方・優先順位・救済配置
#   は不変。素材は無変更。詳細は仕様書 §47 / qc_v363.md。
#
# v3.6.2での変更点:
# - versionCode 39 / versionName 3.6.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v362.apk（旧バージョンのファイルは残す）
# - 本命: ブラウザステータスの小窓がマスコット本体の描画矩形と絶対に
#   重ならない配置にした（本人の訂正報告: 問題は「マスコットが文字に
#   被る」ことではなく「天井にいる時に小窓が本体に被って姿が見えない」
#   ことだった）。layoutAuxiliaryWindows の全候補を、外側へ丸めた
#   描画矩形（visualRect）と照合して交差する位置は採用せず、通常候補が
#   全滅した場合は statusRescueRect が横ずらし・反対側・画面端への
#   退避・段階走査で非交差位置を必ず探す。最終検証でも本体へ被る
#   小窓は保留にする。吹き出しとの非重複ルールは従来どおり。
# - 設定「上部の半透明化」トグルの初期値を ON→OFF へ変更（機能自体は
#   残す。既存インストールの保存済み設定値は移行しない）。
#   素材は無変更。詳細は仕様書 §46 / qc_v362.md。
#
# v3.6.1での変更点:
# - versionCode 38 / versionName 3.6.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v361.apk（旧バージョンのファイルは残す）
# - 上部滞在時の被り対策（本人の実機動画での指摘）: マスコットが画面
#   上部にアイドル状態で滞在している間、本体（mascotStack の alpha）を
#   0.5 へ半透明化する。操作中（ドラッグ/フリック/ピンチ/リサイズ）・
#   吹き出し表示中・ブラウザ文小窓の表示中は不透明に戻す。設定画面に
#   「上部の半透明化」カード（ON/OFF、初期値 ON）を追加。あわせて
#   ブラウザ文小窓の横位置を、描画矩形の中央揃えから「本体がいる側の
#   画面端へ寄せる」配置へ変更した（上下の配置判断は §41 のまま）。
#   素材は無変更。詳細は仕様書 §45 / qc_v361.md。
#
# v3.6.0での変更点:
# - versionCode 37 / versionName 3.6.0
# - 成果物は ~/workspace/your_files/myuchan_mascot_v360.apk（旧バージョンのファイルは残す）
# - 「隅フリック」の意味を作り直し（本人が実機確認のうえ明言）:
#   v3.5.9 の「隅ごとに割り当てたアクションを発動する」方式（右下=設定を
#   開く、左下=隠す）は本人の意図と違ったため廃止し、「ドラッグ中に画面の
#   隅へ素早くフリックすると、その隅へマスコットがすぐ移動する」移動式へ
#   変更した。判定はリリース速度（直近100ms、最低 500dp/s）＋フリック方向
#   が四隅いずれかへの対角方向から60°以内、の2条件のみ（v3.5.9 の位置
#   条件「実描画矩形の角が隅ゾーン（各辺10%）内」は廃止し、どこにいても
#   方向で発動）。行き先はホームコーナーと同じ画面端マージン（左右8dp・
#   上下24dp）の隅で、約180ms のイージング付きスライドで移動し、到達
#   位置を保存する。隅ごとのアクション割当とその設定行・保存値・実行
#   コードは削除し、設定はマスターON/OFF（初期値ON）のみ残した。素材は
#   無変更。他のジェスチャにも触れていない。詳細は仕様書 §44 / qc_v360.md。
#
# v3.5.9での変更点:
# - versionCode 36 / versionName 3.5.9
# - 成果物は ~/workspace/your_files/myuchan_mascot_v359.apk（旧バージョンのファイルは残す）
# - 新機能「隅フリック」（本人が方式を承認済み）: ドラッグ中に画面の隅へ
#   素早くフリックすると、隅に割り当てた動作が発動する。判定はリリース
#   速度（直近100msの移動から算出、最低 500dp/s）＋実描画矩形の隅の角が
#   隅ゾーン（各辺10%以内）に入っていること＋速度が隅の対角方向から
#   60°以内、の全条件を満たした場合のみ（誤発防止最優先。不発は通常の
#   ドラッグ終了）。割り当ては4隅ごとに「設定を開く/マスコットを隠す/
#   なし」から設定可能（初期値: 右下=設定を開く、左下=隠す、上2隅=なし、
#   全体の有効/無効スイッチつき）。素材は無変更。ジェスチャ状態機械への
#   変更は速度サンプルの記録と onDragEnd 直前の速度通知の追加のみで、
#   遷移・既存コールバックの順序には触れていない。
#   詳細は仕様書 §43 / qc_v359.md。
#
# v3.5.8での変更点:
# - versionCode 35 / versionName 3.5.8
# - 成果物は ~/workspace/your_files/myuchan_mascot_v358.apk（旧バージョンのファイルは残す）
# - フリンジ再検討（qc_fringe_rethink_20261116.md）のブロブ修復済み素材を組み込み:
#   ①ブラウザプールを 6本→8本化。候補 cand3r（読み進める）・cand4r
#   （前足で払う）の blobfix 版を正規素材 mascot_browser_read_transparent /
#   mascot_browser_swipe_transparent へ昇格し、res anim_browser_read /
#   anim_browser_swipe として追加、BROWSER_POOL と animDurationMs
#   （19,754ms 区分）へ配線。VISUAL_BOUNDS はブロブ修復でアルファが
#   変わるため最終素材から実測して2件追加した。
#   ②同梱済み5素材を blobfix 版へ差し替え（anim_msg_normal4 / normal6 /
#   normal7 / normal9 / anim_browser_typing）。いずれもフレーム数・
#   デュレーション・描画矩形は従来と一致（実測確認済み）。
# - コード変更は素材の配線とバージョン表記のみ。ジェスチャ・レイアウト等の
#   ロジックには触れていない。詳細は仕様書 §42 / qc_v358.md。
#
# v3.5.7での変更点:
# - versionCode 34 / versionName 3.5.7
# - 成果物は ~/workspace/your_files/myuchan_mascot_v357.apk（旧バージョンのファイルは残す）
# - 通常メッセージプールへ新規6本（normal4〜9）を追加し9本体制に、ブラウザ
#   プールへ cand2（タイピング）を追加し6本体制にした（本人の採用判定
#   2026-11-16）。新規7素材は v3.5.6 と同じ色デコンタミネーション済み
#   （アルファ無変更、元素材は .pre_fringe に保存）。
# - 小窓レイアウトの一元化（layout_consult_codex_20261116.md の設計）:
#   アンカーを実描画矩形（素材ごとの不透明外接矩形）基準へ変更し、吹き出しと
#   ステータス小窓の配置判断を layoutAuxiliaryWindows へ統合。吹き出しは
#   fit-aware 測定（行数 3→2→1 適応）と表示時間 約5秒への短縮。
#   詳細は仕様書 §41 / qc_v357.md。
#
# v3.5.6での変更点:
# - versionCode 33 / versionName 3.5.6
# - 成果物は ~/workspace/your_files/myuchan_mascot_v356.apk（旧バージョンのファイルは残す）
# - 素材の輪郭フリンジ（エッジ半透明ピクセルの色汚染）を全素材監査のうえ除去した。
#   ①通常素材は色デコンタミネーション（アルファは無変更、エッジ半透明ピクセルの
#   色のみを内側の不透明色へ寄せる）で処理し、正規素材32本と res 29本を差し替えた。
#   ②v3.5.2のリフィット時にプリマルチプライ相当の色破損が混入していた res 4本
#   （anim_work_main / anim_work_focus / anim_idle_tailsway / anim_drag_release）は、
#   alpha依存の係数 f を推定して RGB を復元したうえでデコンタミネーションした。
# - フレーム数・デュレーション・基準ポーズ・アルファ形状は全素材で不変
#   （デュレーションは ANMF 実測で元素材と完全一致を確認済み）。
#   コード変更はバージョン表記のみ。詳細は仕様書 §40 / qc_fringe.md / qc_v356.md。
#
# v3.5.5での変更点:
# - versionCode 32 / versionName 3.5.5
# - 成果物は ~/workspace/your_files/myuchan_mascot_v355.apk（旧バージョンのファイルは残す）
# - ジェスチャ不具合の根本修正（gesture_review_20261115.md の設計 + Codex 読解）:
#   ①負の論理座標でウィンドウ更新が止まる問題を、初期化フラグ
#   （positionInitialized）の分離と「一時変数→クランプ→反映」で解消。
#   ②判定ビューの状態を単一 enum（GestureState）へ集約し、ScaleGestureDetector
#   へ全イベント転送＋クイックスケール無効化＋ピンチ開始ゲートを追加。
#   ③離しモーション専用経路 playReleaseFromStart で、再ドラッグ→再リリース時に
#   必ずフレーム0から再生し直す。④ダブルタップ後の縦スライドリサイズを復活
#   （累積 dy のみの絶対写像、上＝拡大／下＝縮小）。⑤通常メッセージ到着時は
#   再生終了を待たず即時フェード切替（2026-11-16 本人方針）。
# - 素材: 首かしげ（anim_idle_eartilt）の白目抜け修正版を同梱
#   （正規素材 mascot_idle_eartilt_transparent.webp、MD5 5f35aeeb…）。
#   他の素材は v3.5.4 から無変更。通常メッセージ新規候補は未同梱（採用判定待ち）。
#   詳細は仕様書 §39 / qc_v355.md。
#
# v3.5.4での変更点:
# - versionCode 31 / versionName 3.5.4
# - 成果物は ~/workspace/your_files/myuchan_mascot_v354.apk（旧バージョンのファイルは残す）
# - #スポット に専用アニメを配線: 正規素材 mascot_spot_transparent.webp を
#   res/drawable-nodpi/anim_cat_spot.webp として追加し、MascotService の
#   TAG_TABLE で "#スポット" を anim_cat_spot へ割り当てた（v3.5.3 までは
#   専用なし＝通常メッセージプール）。あわせて animDurationMs の 19,754ms
#   区分へ anim_cat_spot を追加。他の素材・種別・挙動は v3.5.3 から無変更。
#   詳細は仕様書 §38 / qc_v354.md。
#
# v3.5.3での変更点:
# - versionCode 30 / versionName 3.5.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v353.apk（旧バージョンのファイルは残す）
# - 白フランジ（凹部に残った不透明な白ブロブ）除去: 全40素材を監査し、検出された
#   13素材にデフリンジ処理（r3方式のブロブ除去のみ。輪郭の半透明エッジはキャラ
#   本来の淡色毛として不介入）。v3.5.2のリフィット形状・フレーム数・
#   デュレーションは不変。詳細は仕様書 §37 / qc_v353.md。
#
# v3.5.2での変更点:
# - versionCode 29 / versionName 3.5.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v353.apk（旧バージョンのファイルは残す）
# - 全素材の共通基準リフィット（基準ポーズ基準。実変更は tailsway/work_main/
#   work_focus と離し素材）と、離し素材の冒頭トリム（58フレーム目から）＋
#   先行デコード＋短縮フェード（90ms）。設定画面を構成から再設計（行レイアウト化）。
# - 【仕様変更 2026-11-15 本人の決定】自動送信（AutoSendService）・定型文
#   パネル・自由入力（FreeInputActivity / CopyRelayActivity）を機能ごと削除
#   （ユーザー補助が有効だと PayPay が利用制限されるため）。ダブルタップの
#   割当は「サイズの最小化/元のサイズへ復帰」トグルへ変更し、ダブルタップ後
#   スライドのリサイズは実装しない（仕様から削除）。詳細は仕様書 §36。
#
# v3.5.1での変更点:
# - versionCode 28 / versionName 3.5.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v351.apk（旧バージョンのファイルは残す）
# - 実機テストで見つかった5件の修正: ダブルタップ後スライドのリサイズ発動、
#   ドラッグ中の表現変更（ゆらゆら＋離しワンショット）、ワンショット末尾の
#   ループ見え修正、自由入力の入力専用画面化、設定画面のモダン化（仕様書 §35）
#
# v3.5での変更点:
# - versionCode 27 / versionName 3.5
# - 成果物は ~/workspace/your_files/myuchan_mascot_v35.apk（旧バージョンのファイルは残す）
# - 素材一括更新: 白残り除去済み正規素材27本の反映＋透過化バッチ第2弾13本の
#   追加（全40本）。作業中プール9本化、訪問は r4/r5 の2本ローテーション、
#   ブラウザは5本プール化、タイピング引き直し・tailswayリメイク・あくびr4を
#   後継枠へ差し替え、ドラッグ専用素材（grab/move/release）を投入。
# - コード: ブラウザ文の折り返し幅変更（176dp・最大3行）、ブラウザ検知の
#   厳格化、ドラッグ修正3点（判定矩形拡大・長押し遅延・パネル背景DOWN閉じ）、
#   ダブルタップ後スライドでのリサイズ、定型文パネルの自由入力欄、
#   表示コーナー設定、暫定デバッグログ MascotTagDebug の削除。
#   詳細は仕様書 §34。
#
# v3.4での変更点:
# - versionCode 26 / versionName 3.4
# - 成果物は ~/workspace/your_files/myuchan_mascot_v34.apk（旧バージョンのファイルは残す）
# - タグ種別アニメが再生されない問題の修正のみ（素材は v3.3 と完全同一）:
#   照合拡張（文頭タグの「#なし形」「全角＃形」も厳密マッチ対象に追加）、
#   種別プールへの即時切替（保留方式の例外に追加。種別から下位への復帰は
#   保留のままで最低1周を保証）、handleSpeech 入口の暫定デバッグログ
#   （MascotTagDebug）。詳細は仕様書 §33。
#
# v3.3での変更点:
# - versionCode 25 / versionName 3.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v33.apk（旧バージョンのファイルは残す）
# - 状態遷移の保留方式化＋ドラッグ3フェーズの骨組み（コードのみ。素材は v3.2 と同一）:
#   プール切替は表示中素材の再生終了時点まで保留し、ドラッグだけは例外として
#   即時切替（掴む=気づき素材の仮素材／移動中=待機メイン＋速度連動の傾き・
#   バネ揺れ／終わり=バネで傾きを戻しドラッグ前の状態へ即時復帰）。
#   詳細は仕様書 §32。
#
# v3.2での変更点:
# - versionCode 24 / versionName 3.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v32.apk（旧バージョンのファイルは残す）
# - 吹き出しの横方向配置ルールのみ変更（素材・他機能は v3.1 と同一）:
#   右端揃えで左端が画面外へはみ出す場合に左端揃え（右へ伸ばす）も検討し、
#   利用可能幅の広い方を採用する。出現アニメーションの pivotX も方向に追随。
#   詳細は仕様書 §31。
#
# v3.1での変更点:
# - versionCode 23 / versionName 3.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v31.apk（旧バージョンのファイルは残す）
# - フリーズ修正のみ（素材は v3.0 と同一）: ローテーション進行に Handler
#   ベースの見張りタイマー（実尺＋1500ms、世代トークン＋同一性ガード）を
#   併用し、Animatable2 コールバック登録をメインスレッド側へ移設。
#   素材側の作業（シームレスループ統一・白残り除去）は v3.2 へ分離。
#   詳細は仕様書 §30。
#
# v3.0での変更点:
# - versionCode 22 / versionName 3.0
# - 成果物は ~/workspace/your_files/myuchan_mascot_v31.apk（旧バージョンのファイルは残す）
# - 採用アニメーション全27本（待機9・作業中4・通常3・種別11）を drawable
#   リソース anim_* として同梱し、状態機械を5状態＋プール内ランダム
#   ローテーション（repeatCount=0＋onAnimationEnd 駆動）に拡張。文頭タグ
#   検知とブラウザ操作中状態（アニメ＋アクション文の小窓）を追加。
#   詳細は仕様書 §29。
#
# v2.6.3での変更点:
# - versionCode 21 / versionName 2.6.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v263.apk（旧バージョンのファイルは残す）
# - 吹き出しが本体から離れた位置（画面下部）に単独で出る不具合の修正:
#   吹き出し表示時に本体窓の実位置（getLocationOnScreen）で論理座標を
#   再検証・修復し、構成変更時にも同じ修復を行い、positionBubbleWindow の
#   最終座標を現在の画面内へ必ずクランプする。その他は v2.6.2 から無変更。
#   詳細は仕様書 §28。
#
# v2.6.2での変更点:
# - versionCode 20 / versionName 2.6.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v262.apk（旧バージョンのファイルは残す）
# - v2.6.1 の代償（吹き出し用リザーブ帯のタッチ吸収が広すぎる）への対応:
#   本体窓は表示枠のみのサイズに戻し（リザーブ廃止）、吹き出しは本体窓と
#   重ならない別窓へ分離。本体窓のジオメトリは吹き出しで変更しない。
#   詳細は仕様書 §27。
#
# v2.6.1での変更点:
# - versionCode 19 / versionName 2.6.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v261.apk（旧バージョンのファイルは残す）
# - 吹き出し表示時に本体が「ギューン」と動く問題の修正のみ: 窓を生成時に最大
#   サイズ（表示枠＋吹き出し用リザーブ）で常時確保し、吹き出しの表示・消去では
#   窓枠を変更しない方式へ変更。その他は v2.6 から無変更。詳細は仕様書 §26。
#
# v2.6での変更点:
# - versionCode 18 / versionName 2.6
# - 成果物は ~/workspace/your_files/myuchan_mascot_v26.apk（旧バージョンのファイルは残す）
# - 幽霊化の恒常対策として単一窓アーキテクチャへ移行（表示窓をタッチ可能にし、
#   表示スタック・判定ビュー・吹き出しを同居。吹き出し表示時は窓を上方向へ拡張し
#   論理座標を固定して本体が動かないようにする）。診断セクション（トグルA〜D・
#   透明度チェーン読み出し）は削除。詳細は仕様書 §25。
#
# v2.5.5での変更点:
# - versionCode 17 / versionName 2.5.5
# - 成果物は ~/workspace/your_files/myuchan_mascot_v255.apk（旧バージョンのファイルは残す）
# - 幽霊化の切り分け第2弾: 設定⑫に診断トグルD「単一窓モード」を追加（ONで窓を
#   表示窓1つだけ＋待機レイヤー1枚の構成に作り替え、ドラッグのみ可能）。
#   透明度チェーン読み出しに判定窓の LayoutParams・各ビューの layerType /
#   isHardwareAccelerated・表示窓の flags 主要ビットを追加。通常動作は無変更。
#
# v2.5.4での変更点:
# - versionCode 16 / versionName 2.5.4
# - 成果物は ~/workspace/your_files/myuchan_mascot_v254.apk（旧バージョンのファイルは残す）
# - 幽霊化の切り分け専用: 設定⑫に診断トグル3種（フェード/モーション/抑制の個別無効化、
#   初期値OFF）と「現在の透明度チェーン」読み出し表示を追加。通常動作は無変更。
#
# v2.5.3での変更点:
# - versionCode 15 / versionName 2.5.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v253.apk（旧バージョンのファイルは残す）
# - コード変更なし。統一キャンバス＋ピンポン素材を、色が正常な修正版へ差し替え
#   （v2.5.2 同梱素材は加工ミスで RGB が全ゼロだった）
#
# v2.5での変更点:
# - versionCode 14 / versionName 2.5.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v252.apk（旧バージョンのファイルは残す）
#
# - versionCode 13 / versionName 2.5.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v251.apk（旧バージョンのファイルは残す）
#
# - versionCode 12 / versionName 2.5.0
# - 成果物は ~/workspace/your_files/myuchan_mascot_v25.apk（旧バージョンのファイルは残す）
#
# v2.4.5での変更点:
# - versionCode 11 / versionName 2.4.5
# - 成果物は ~/workspace/your_files/myuchan_mascot_v245.apk（旧バージョンのファイルは残す）
#
# v2.4.4での変更点:
# - versionCode 10 / versionName 2.4.4
# - 成果物は ~/workspace/your_files/myuchan_mascot_v244.apk（旧バージョンのファイルは残す）
#
# v2.4.3での変更点:
# - versionCode 9 / versionName 2.4.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v243.apk（旧バージョンのファイルは残す）
#
# v2.4.2での変更点:
# - versionCode 8 / versionName 2.4.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v242.apk（旧バージョンのファイルは残す）
#
# v2.4.1での変更点:
# - versionCode 7 / versionName 2.4.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v241.apk（旧バージョンのファイルは残す）
#
# v2.4での変更点:
# - versionCode 6 / versionName 2.4
# - 成果物は ~/workspace/your_files/myuchan_mascot_v24.apk（旧バージョンのファイルは残す）
#
# v2.3での変更点:
# - versionCode 5 / versionName 2.3
# - 成果物は ~/workspace/your_files/myuchan_mascot_v23.apk（v1/v2/v2.1/v2.2 ファイルは残す）
#
# v2.2での変更点:
# - versionCode 4 / versionName 2.2
# - 成果物は ~/workspace/your_files/myuchan_mascot_v22.apk（v1/v2/v2.1 ファイルは残す）
#
# v2.1での変更点:
# - versionCode 3 / versionName 2.1
# - 成果物は ~/workspace/your_files/myuchan_mascot_v21.apk（v1/v2 ファイルは残す）
#
# v2での変更点:
# - versionCode 2 / versionName 2.0
# - 署名鍵は manual-build の外（~/workspace/mascot-apk/debug.keystore）に恒久保管し、
#   ビルドのたびに作り直さない。これにより v1 と同一署名になり、上書きインストールできる。
#   ※ manual-build/debug.keystore は v1 ビルド時の生成物。恒久鍵はそこからコピーしたもの。
#   ※ 鍵を失うと上書きインストールできなくなるので、debug.keystore は絶対に消さないこと。
# - （v2当時）成果物は ~/workspace/your_files/myuchan_mascot_v2.apk（v1 ファイルは残す）
set -e
export JAVA_HOME=~/workspace/mascot-apk/toolchain/jdk-17.0.21+9
export PATH=$JAVA_HOME/bin:$PATH
TC=~/workspace/mascot-apk/toolchain
SDK=$TC/android-sdk
BT=$SDK/build-tools/34.0.0
ANDROID_JAR=$SDK/platforms/android-34/android.jar
PROJ=~/workspace/mascot-apk/app
OUT=$PROJ/manual-build
SRC=$PROJ/app/src/main
KEYSTORE=~/workspace/mascot-apk/debug.keystore

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/rclasses"

# 1. リソース compile + link（R.java生成、未署名APK）
# v2.4: res.zip を -R（オーバーレイ）ではなく通常入力として渡す。
# オーバーレイ扱いだと values の文字列リソースが「既存リソースの上書きでない」と
# 弾かれるため（v2.4 で strings.xml を追加したことで顕在化）。ベースのリソースは
# この res だけなので、通常入力で等価にリンクできる。
$BT/aapt2 compile --dir "$SRC/res" -o "$OUT/res.zip"
$BT/aapt2 link -o "$OUT/app-unsigned.apk" -I "$ANDROID_JAR" \
  --manifest "$SRC/AndroidManifest.xml" "$OUT/res.zip" \
  --java "$OUT/gen" --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 79 --version-name 3.9.22

# 2. Kotlinコンパイル（R.javaはシンボル解決用に渡すだけ）
$TC/kotlinc/bin/kotlinc "$SRC/java/jp/hiromu/myuchan/mascot/"*.kt \
  "$OUT/gen/jp/hiromu/myuchan/mascot/R.java" \
  -cp "$ANDROID_JAR" -include-runtime -d "$OUT/app-classes.jar"

# 3. R.javaのバイトコードをマージ
# v2.4: -encoding UTF-8 を明示する。文字列リソース（日本語の説明文）を追加したことで
# R.java に日本語コメントが含まれるようになり、環境のデフォルト文字コード
# （US-ASCII 等）では javac が unmappable character で失敗するため。
javac -encoding UTF-8 -cp "$ANDROID_JAR" -d "$OUT/rclasses" "$OUT/gen/jp/hiromu/myuchan/mascot/R.java"
(cd "$OUT/rclasses" && jar uf "$OUT/app-classes.jar" .)

# 4. dex化
$BT/d8 --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" "$OUT/app-classes.jar"

# 5. APKへdexを組み込み、整列、デバッグ署名（恒久鍵を使用）
cp "$OUT/app-unsigned.apk" "$OUT/app-with-dex.apk"
(cd "$OUT/dex" && jar uf "$OUT/app-with-dex.apk" classes.dex)
$BT/zipalign -f 4 "$OUT/app-with-dex.apk" "$OUT/app-aligned.apk"
if [ ! -f "$KEYSTORE" ]; then
  echo "ERROR: 恒久キーストア $KEYSTORE がありません。" >&2
  echo "v1と署名が変わり上書きインストールできなくなるため、ビルドを中止します。" >&2
  echo "manual-build/debug.keystore が残っていれば、それを上記パスへコピーしてください。" >&2
  exit 1
fi
$BT/apksigner sign --ks "$KEYSTORE" --ks-pass pass:android \
  --key-pass pass:android --out "$OUT/myuchan_mascot_v3922.apk" "$OUT/app-aligned.apk"

$BT/apksigner verify "$OUT/myuchan_mascot_v3922.apk"
cp "$OUT/myuchan_mascot_v3922.apk" ~/workspace/your_files/myuchan_mascot_v3922.apk
ls -la ~/workspace/your_files/myuchan_mascot_v3922.apk
echo "BUILD OK (v3.9.22)"
