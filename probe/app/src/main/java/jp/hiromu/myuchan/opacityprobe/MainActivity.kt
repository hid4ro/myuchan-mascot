package jp.hiromu.myuchan.opacityprobe

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast

/**
 * OpacityProbe の入口。
 * - サービス停止中に起動 → 権限を確認して ProbeService を開始し、即終了する。
 * - サービス表示中に起動（アイコン再タップ） → サービスを停止する。
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (ProbeService.isRunning) {
            stopService(Intent(this, ProbeService::class.java))
            Toast.makeText(this, "OpacityProbe を停止しました", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                "「他のアプリの上に表示」を許可してください",
                Toast.LENGTH_LONG
            ).show()
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
            finish()
            return
        }

        val intent = Intent(this, ProbeService::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        finish()
    }
}
