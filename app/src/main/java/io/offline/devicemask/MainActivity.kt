package io.offline.devicemask

import android.app.Activity
import android.os.Bundle
import android.graphics.Typeface
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private lateinit var targets: EditText
    private lateinit var carrier: EditText
    private lateinit var country: EditText
    private lateinit var ssid: EditText
    private lateinit var enabled: CheckBox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("offline_mask_settings", MODE_PRIVATE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(24))
            setBackgroundColor(0xFFF5F6F8.toInt())
        }
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)

        root.addView(TextView(this).apply {
            text = "Offline Device Mask"
            textSize = 25f; setTextColor(0xFF172033.toInt()); typeface = Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "离线设备信息测试模块 · LSPosed / Android 16"
            textSize = 13f; setTextColor(0xFF657086.toInt()); setPadding(0, dp(6), 0, dp(18))
        })
        enabled = CheckBox(this).apply { text = "启用伪装（仅对下方列出的应用生效）"; isChecked = prefs.getBoolean("enabled", false) }
        root.addView(enabled)
        targets = field(root, "目标应用包名（逗号分隔）", "例如：com.example.myapp\n必须同时在 LSPosed 中勾选这些应用")
        targets.setText(prefs.getString("targets", ""))
        carrier = field(root, "运营商显示名称", "例如：Test Carrier")
        carrier.setText(prefs.getString("carrier_name", ""))
        country = field(root, "运营商国家代码（两位）", "例如：de、us、gb")
        country.setText(prefs.getString("country_iso", ""))
        ssid = field(root, "Wi-Fi SSID 显示值", "例如：Offline-Test-WiFi")
        ssid.setText(prefs.getString("wifi_ssid", ""))

        root.addView(TextView(this).apply {
            text = "说明：第一版仅覆盖运营商名称/国家代码和 Wi-Fi SSID 等非唯一展示字段。不会修改 IMEI、IMSI、序列号、Android ID、MAC/BSSID、GPS 或真实 SIM/硬件信息，也不用于绕过账号、试用、设备封禁或风控。"
            textSize = 12f; setTextColor(0xFF7A4A16.toInt()); setPadding(0, dp(12), 0, dp(12))
        })
        root.addView(Button(this).apply {
            text = "保存本地配置"
            setOnClickListener {
                ConfigStore.save(this@MainActivity, targets.text.toString(), carrier.text.toString(), country.text.toString(), ssid.text.toString(), enabled.isChecked)
                Toast.makeText(this@MainActivity, "已保存。请在 LSPosed 中勾选目标应用并强制停止后重开。", Toast.LENGTH_LONG).show()
            }
        }, ViewGroup.LayoutParams(-1, dp(52)))
        root.addView(TextView(this).apply {
            text = "无账号 · 无激活 · 无试用 · 无统计 · 无网络请求\n项目版本 0.1.0（开发预览）"
            textSize = 12f; setTextColor(0xFF657086.toInt()); setPadding(0, dp(18), 0, 0)
        })
    }

    private fun field(parent: LinearLayout, label: String, hintText: String): EditText {
        parent.addView(TextView(this).apply {
            text = label; textSize = 14f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF263248.toInt()); setPadding(0, dp(14), 0, dp(6))
        })
        return EditText(this).apply {
            hint = hintText; textSize = 14f; minLines = 1; setSingleLine(false)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(0xFFFFFFFF.toInt())
            parent.addView(this, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }
}
