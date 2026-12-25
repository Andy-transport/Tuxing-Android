package com.andytransport.tuxing

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 上次运行崩溃过：在 setContent 之前用系统原生 AlertDialog 展示可复制堆栈。
        // 用原生对话框而不是 Compose 页面，即使本次首帧 Compose 仍然崩溃也一定能显示出来。
        CrashGuard.pendingReport?.let { report -> showCrashReportDialog(report) }

        enableEdgeToEdge()
        OfflineCache.init(applicationContext)
        setContent {
            val context = LocalContext.current
            val store = remember { TuxingStore(context) }
            TuxingApp(store)
        }
    }

    private fun showCrashReportDialog(report: String) {
        try {
            val density = resources.displayMetrics.density
            val pad = (14 * density).toInt()
            val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val dialogTheme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert
            else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert

            val textView = TextView(this).apply {
                text = report
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setTextIsSelectable(true)
                setPadding(pad, pad, pad, pad)
            }
            val scroll = ScrollView(this).apply {
                addView(textView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            val container = FrameLayout(this).apply {
                addView(scroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, (280 * density).toInt()))
            }

            val dialog = AlertDialog.Builder(this, dialogTheme)
                .setTitle("上次崩溃日志（可复制）")
                .setMessage("检测到上一次运行发生了崩溃。请点「复制日志」把下面内容发给开发者，方便定位问题。本次启动已自动进入安全模式（关闭实时折射特效，退回磨砂材质）。")
                .setView(container)
                .setPositiveButton("复制日志", null)
                .setNegativeButton("关闭并进入", null)
                .create()

            dialog.setOnShowListener {
                val positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE) as android.widget.Button
                positive.setOnClickListener {
                    copyToClipboard(report)
                    positive.text = "已复制 ✓"
                }
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener {
                    CrashGuard.consumePending(this)
                    dialog.dismiss()
                }
            }
            dialog.setOnDismissListener {
                CrashGuard.consumePending(this)
            }
            dialog.show()
        } catch (_: Throwable) {
            // 弹窗失败不能影响正常启动
            CrashGuard.consumePending(this)
        }
    }

    private fun copyToClipboard(text: String) {
        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("途行 崩溃日志", text))
        } catch (_: Throwable) {
        }
    }
}
