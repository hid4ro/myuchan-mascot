# 顔まわり・耳の白残り除去 QC記録（2026-11-15）

対象：`animation_assets/mascot_*_transparent.webp` 正規27本のみ（アプリ側コピー・APK・drag_* には未介入）。
方法：ピクセル統計では髪のツヤと判別不能だったため、生成元 raw フレーム（960×960）との対照＋拡大目視でクラスタ単位に判定し、確定クラスタのみリージョン方式で除去（alphaのみ変更、RGB無変更、fringe拡張＋1pxフェザー、ANMF duration完全維持で再エンコード）。

## 顔の白残り（除去済み・再検出0）
- idle_eartilt：右目外側の楔（最大246px、フレーム72〜166付近）＋左目横スライバー。本人のスクリーンショットと同一現象。
- news／delivery／transfer／mail／browser：右目外側コーナーのスライバー。
- normal2／normal3／trivia／visit／working_check：左目外側エッジのスライバー（半透明、alpha平均144〜238）。
- cheer：挙げた腕に沿う半透明ベール（952px、alpha平均98）。
- idle_sniff：前髪の隙間の小楔（f69/169ほか、54px）。
- 判定で除外（原画）：departure の目尻の白（瞬膜でなく白目、rawで確認）、各素材の髪ツヤ・白目・頬ツヤ・牙・小道具。

## 耳の「残像」について
- 白フリンジではない：耳輪郭の半透明ピクセルのRGBは本来の毛色（ラベンダー）で、白ブレンド除染は不要・未実施（暗背景合成でもハローなし、生成工程もプリマルチプライ済み）。
- 実体は耳付け根ノッチと耳下の髪エッジに残った背景スライバー／斑点（ほぼ全ポーズに存在）。23素材の耳リージョンで除去。
- 残存：耳リムのツヤ塊と一体化した微小インスタンス約25件（成分>900px、除去するとリム自体を削るため打ち止め）。内訳は `v34_work/face/recheck.log` と `verify_supp.log`。

## 除去量
- 本パス：25素材・約57,500px。追加パス（耳残存分）：10素材・約5,100px。

## 検証結果
- 未対象素材（departure／working_think）はMD5不変。drag_* は処理対象外で未書込。
- 書込25素材すべて：フレーム数・ANMF duration が原版と完全一致、alpha増加ゼロ、alpha差分は対象リージョン内（cheer追加パスの耳リム帯のみリージョン外675px＝残存ライン自体で目視確認済み）。
- 元基準での再検出：顔の確定クラスタは全素材0件。
- バックアップ：`v34_work/backup/*.pre_face`（25件、尻尾側の既存バックアップは不変）。
- 前後比較：`v34_work/face/qc_before_after.png`。

## 事故と復旧
- 適用中にサービス再起動で `mascot_wake_transparent.webp` が0バイト化。`.pre_face` バックアップから復元（MD5が作業前と一致）後に再処理し、最終検証OK。

## 境界ケース（消さずに残置）
- idle_sniff クラスタ4,7（112件）：前髪越しの白目と判定（`v34_work/face/sniff_cl47.png`）。
- idle_yawn 耳8,3：耳下の417px三日月状（`v34_work/face/earmont/idle_yawn.png` 3行目）。
- working_check 顔8,6：残存1件（18〜26pxの斑点）。
- 未検証の耳小クラスタ群（working_think 全件、cheer 10,5/9,5、normal3 の小クラスタ等）。
