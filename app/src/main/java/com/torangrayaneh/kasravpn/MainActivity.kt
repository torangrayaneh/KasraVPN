package com.torangrayaneh.kasravpn

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.widget.*
import android.content.Intent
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
            text = "KASRA VPN"; textSize = 27f; setTextColor(gold)
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "شبکه سرورهای عمومی"; textSize = 14f
            setTextColor(Color.LTGRAY); gravity = Gravity.CENTER
            setPadding(0, 4, 0, 18)
        }
        status = TextView(this).apply {
            text = "در حال آماده‌سازی..."; setTextColor(gold)
            textSize = 14f; gravity = Gravity.CENTER; setPadding(8, 14, 8, 14)
        }
        refresh = Button(this).apply {
            text = "به‌روزرسانی فهرست سرورها"
            setOnClickListener { loadServers() }
        }
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(title); root.addView(subtitle); root.addView(status)
        root.addView(refresh); root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(TextView(this).apply {
            text = "سرورها متعلق به اشخاص ثالث هستند؛ امنیت و پایداری تضمین نمی‌شود."
            setTextColor(Color.GRAY); textSize = 11f; gravity = Gravity.CENTER
            setPadding(4, 12, 4, 4)
        })
        setContentView(root)
    }

    private fun loadServers() {
        refresh.isEnabled = false
        status.text = "در حال دریافت فهرست سرورها از منابع جایگزین..."
        worker.execute {
            var lastError = "هیچ داده‌ای از منابع دریافت نشد."
            var parsed: List<VpnServer> = emptyList()
            val sources = listOf(
                "https://www.vpngate.net/api/iphone/",
                "https://vpngate.net/api/iphone/"
            )
            for (source in sources) {
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(source).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 20000
                        readTimeout = 25000
                        requestMethod = "GET"
                        setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) KasraVPN/0.2")
                        setRequestProperty("Accept", "text/plain,*/*")
                        instanceFollowRedirects = true
                    }
                    val code = conn.responseCode
                    if (code != HttpURLConnection.HTTP_OK) {
                        lastError = "پاسخ منبع $source: HTTP $code"
                        continue
                    }
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    if (body.isBlank()) {
                        lastError = "منبع $source پاسخ خالی فرستاد."
                        continue
                    }
                    parsed = parseServers(body)
                    if (parsed.isNotEmpty()) break
                    lastError = "پاسخ دریافت شد اما قالب فهرست سرورها قابل تشخیص نبود."
                } catch (e: Exception) {
                    lastError = when (e) {
                        is java.net.SocketTimeoutException -> "مهلت پاسخ سرور تمام شد."
                        is java.net.UnknownHostException -> "آدرس سرور پیدا نشد؛ DNS یا اینترنت را بررسی کنید."
                        else -> "خطای ارتباط: ${e.localizedMessage ?: e.javaClass.simpleName}"
                    }
                } finally {
                    conn?.disconnect()
                }
            }
            runOnUiThread {
                servers = parsed
                renderServers(parsed)
                status.text = if (parsed.isEmpty()) "دریافت ناموفق: $lastError" else "${parsed.size} سرور دریافت شد."
                refresh.isEnabled = true
            }
        }
    }

    private fun parseCsvLine(line: String): List<String> {
        val fields = mutableListOf<String>()
        val value = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> {
                    value.append('"'); i++
                }
                ch == '"' -> quoted = !quoted
                ch == ',' && !quoted -> {
                    fields.add(value.toString()); value.setLength(0)
                }
                else -> value.append(ch)
            }
            i++
        }
        fields.add(value.toString())
        return fields
    }

    private fun parseServers(csv: String): List<VpnServer> {
        return csv.lineSequence()
            .filter { it.isNotBlank() && !it.trimStart().startsWith("*") && !it.trimStart().startsWith("#") }
            .mapNotNull { line ->
                val c = parseCsvLine(line)
                if (c.size < 15) return@mapNotNull null
                try {
                    val config = String(Base64.decode(c[14].trim(), Base64.DEFAULT), Charsets.UTF_8)
                    if (!config.contains("<ca>") || !config.contains("remote ")) return@mapNotNull null
                    val ip = c[1].trim()
                    if (ip.isBlank()) return@mapNotNull null
                    VpnServer(
                        c[0].trim(), ip, c[3].trim(),
                        c[4].trim().toLongOrNull() ?: 0L,
                        c[5].trim(), c[6].trim(), config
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
                lp.setMargins(0, 7, 0, 7); layoutParams = lp
            }
            val name = TextView(this).apply {
                text = "${server.country}  •  ${server.ip}"; textSize = 16f
                typeface = Typeface.DEFAULT_BOLD; setTextColor(gold)
            }
            val detail = TextView(this).apply {
                text = "پینگ: ${server.ping} ms    سرعت اعلامی: ${formatSpeed(server.speed)}"
                textSize = 12f; setTextColor(Color.LTGRAY); setPadding(0, 5, 0, 8)
            }
            val choose = Button(this).apply {
                text = "انتخاب و دریافت فایل اتصال"
                setOnClickListener {
                    status.text = "سرور ${server.country} انتخاب شد؛ فایل تنظیمات را ذخیره کنید."
                    saveConfig(server)
                }
            }
            card.addView(name); card.addView(detail); card.addView(choose)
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
            } catch (_: Exception) { status.text = "ذخیره فایل انجام نشد." }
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
