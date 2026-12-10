package com.torangrayaneh.kasravpn

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.*
import android.content.Intent
import android.net.Uri
import android.util.Base64
import java.net.URL
import java.net.HttpURLConnection
import java.util.concurrent.Executors

data class VpnServer(
    val host: String, val ip: String, val ping: String,
    val speed: Long, val country: String, val countryCode: String,
    val config: String
)

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private lateinit var refresh: Button
    private var servers: List<VpnServer> = emptyList()
    private var selected: VpnServer? = null
    private val gold = Color.rgb(214, 174, 82)
    private val black = Color.rgb(15, 15, 17)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        loadServers()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 26, 22, 18)
            setBackgroundColor(black)
        }
        val title = TextView(this).apply {
            text = "KASRA VPN"
            textSize = 27f
            setTextColor(gold)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "شبکه سرورهای عمومی"
            textSize = 14f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 18)
        }
        status = TextView(this).apply {
            text = "در حال آماده‌سازی..."
            setTextColor(gold)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(8, 14, 8, 14)
        }
        refresh = Button(this).apply {
            text = "به‌روزرسانی فهرست سرورها"
            setOnClickListener { loadServers() }
        }
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(title)
        root.addView(subtitle)
        root.addView(status)
        root.addView(refresh)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val footer = TextView(this).apply {
            text = "سرورها متعلق به اشخاص ثالث هستند؛ امنیت و پایداری تضمین نمی‌شود."
            setTextColor(Color.GRAY)
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(4, 12, 4, 4)
        }
        root.addView(footer)
        setContentView(root)
    }

    private fun loadServers() {
        refresh.isEnabled = false
        status.text = "در حال دریافت سرورهای عمومی از VPN Gate..."
        worker.execute {
            try {
                val conn = (URL("https://www.vpngate.net/api/iphone/").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12000
                    readTimeout = 15000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "KasraVPN/0.1 Android")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val parsed = parseServers(body)
                runOnUiThread {
                    servers = parsed
                    renderServers(parsed)
                    status.text = if (parsed.isEmpty()) "سرور قابل استفاده‌ای پیدا نشد." else "${parsed.size} سرور عمومی دریافت شد"
                    refresh.isEnabled = true
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "خطا در دریافت فهرست؛ اتصال اینترنت را بررسی کنید."
                    refresh.isEnabled = true
                }
            }
        }
    }

    private fun parseServers(csv: String): List<VpnServer> {
        return csv.lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("*") && !it.startsWith("#") }
            .mapNotNull { line ->
                val c = line.split(",")
                if (c.size < 15) return@mapNotNull null
                try {
                    val config = String(Base64.decode(c[14].trim().trim('"'), Base64.DEFAULT))
                    if (!config.contains("<ca>") || !config.contains("remote ")) return@mapNotNull null
                    VpnServer(
                        c[0].trim('"'), c[1].trim('"'), c[3].trim('"'),
                        c[4].trim('"').toLongOrNull() ?: 0L,
                        c[5].trim('"'), c[6].trim('"'), config
                    )
                } catch (_: Exception) { null }
            }
            .sortedByDescending { it.speed }
            .take(40)
            .toList()
    }

    private fun renderServers(items: List<VpnServer>) {
        list.removeAllViews()
        items.forEach { server ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16, 12, 16, 12)
                setBackgroundColor(Color.rgb(31, 31, 34))
                val lp = LinearLayout.LayoutParams(-1, -2)
                lp.setMargins(0, 7, 0, 7)
                layoutParams = lp
            }
            val name = TextView(this).apply {
                text = "${server.country}  •  ${server.ip}"
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(gold)
            }
            val detail = TextView(this).apply {
                text = "پینگ: ${server.ping} ms    سرعت اعلامی: ${formatSpeed(server.speed)}"
                textSize = 12f
                setTextColor(Color.LTGRAY)
                setPadding(0, 5, 0, 8)
            }
            val choose = Button(this).apply {
                text = "انتخاب و دریافت فایل اتصال"
                setOnClickListener {
                    selected = server
                    status.text = "سرور ${server.country} انتخاب شد؛ فایل تنظیمات را ذخیره کنید."
                    saveConfig(server)
                }
            }
            card.addView(name)
            card.addView(detail)
            card.addView(choose)
            list.addView(card)
        }
    }

    private fun saveConfig(server: VpnServer) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/x-openvpn-profile"
            putExtra(Intent.EXTRA_TITLE, "KasraVPN-${server.countryCode}-${server.ip}.ovpn")
        }
        pendingConfig = server.config
        startActivityForResult(intent, SAVE_CONFIG)
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SAVE_CONFIG && resultCode == RESULT_OK && data?.data != null) {
            try {
                contentResolver.openOutputStream(data.data!!)?.bufferedWriter()?.use { it.write(pendingConfig) }
                status.text = "فایل تنظیمات ذخیره شد. برای اتصال، آن را در یک کلاینت OpenVPN معتبر وارد کنید."
            } catch (_: Exception) {
                status.text = "ذخیره فایل انجام نشد."
            }
        }
    }

    private fun formatSpeed(bytes: Long): String =
        if (bytes <= 0) "نامشخص" else String.format("%.1f MB/s", bytes / 1_000_000.0)

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val SAVE_CONFIG = 71
        private var pendingConfig: String = ""
    }
}
