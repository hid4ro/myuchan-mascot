package jp.hiromu.myuchan.notice

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

/**
 * 通知テスト: 任意文面の通知を「ボタン押下から5秒後」に投稿するだけのテスト用アプリ。
 * みゅーちゃん常駐（jp.hiromu.myuchan.mascot）の吹き出し表示テストに使う。
 * 5秒の遅延は、ボタンを押してからホーム画面へ戻る時間を確保するため。
 */
class MainActivity : Activity() {

    companion object {
        private const val CHANNEL_ID = "notice_test"
        private const val NOTIFICATION_ID = 1001
        private const val REQ_POST_NOTIFICATIONS = 1
        private const val DEFAULT_TEXT = "レッスン終わったら出発だよ。千葉のホテル、待ってるからね"
    }

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        createNotificationChannel()
        requestNotificationPermissionIfNeeded()

        val editText = EditText(this).apply {
            setText(DEFAULT_TEXT)
            hint = "通知の本文"
        }
        val button = Button(this).apply {
            text = "5秒後に通知を出す"
            setOnClickListener {
                val body = editText.text.toString()
                Toast.makeText(this@MainActivity, "5秒後に通知します", Toast.LENGTH_SHORT).show()
                handler.postDelayed({ postNotification(body) }, 5000)
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 48, 48, 48)
            addView(editText, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(button, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        setContentView(root)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "通知テスト", NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = "テスト通知用チャンネル"
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_POST_NOTIFICATIONS)
        }
    }

    private fun postNotification(body: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "通知権限が許可されていません", Toast.LENGTH_LONG).show()
            return
        }
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("みゅーちゃん")
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }
}
