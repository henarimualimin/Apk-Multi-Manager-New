package com.rogi.multiwebview

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.webkit.ProfileStore
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executor

data class TabItem(val id: String, var name: String, var url: String, val color: Int, var icon: String = "✦",
                   var on: Boolean = true, var lastUrl: String = "", var proxy: String = "")

/** Proxy HTTP per profil: host:port atau host:port:user:password. */
data class ProxySpec(val host: String, val port: Int, val user: String = "", val pass: String = "") {
    fun masked() = if (user.isEmpty()) "$host:$port" else "$host:$port:$user:••••"
}

fun parseProxy(raw: String): ProxySpec? {
    val t = raw.trim()
    if (t.isEmpty()) return null
    val parts = t.split(":", limit = 4)
    if (parts.size != 2 && parts.size != 4) return null
    val host = parts[0].trim()
    if (host.isEmpty() || host.contains(" ") || host.contains("/") || host.contains("@")) return null
    val port = parts[1].trim().toIntOrNull() ?: return null
    if (port !in 1..65535) return null
    if (parts.size == 4 && (parts[2].isEmpty() || parts[3].isEmpty())) return null
    return ProxySpec(host, port,
        if (parts.size == 4) parts[2] else "",
        if (parts.size == 4) parts[3] else "")
}

/** Token ikon khusus Muse; digambar sebagai drawable, bukan teks/emoji. */
const val MUSE_ICON = "__MUSE__"

/**
 * Ikon Muse gambar sendiri di kode: huruf M tegas bergradien putih-cyan
 * dengan bintang percik (spark) di tengah atas, di atas lingkaran biru
 * gelap bertepi cyan. Terbaca jelas di ukuran kecil profil/bar atas.
 */
class MuseIconDrawable : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val b = bounds
        val size = minOf(b.width(), b.height()).toFloat()
        if (size <= 0f) return
        val cx = b.exactCenterX(); val cy = b.exactCenterY()
        val r = size / 2f

        // Lingkaran dasar hitam-biru + tepi cyan
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
            Color.parseColor("#0B2A5B"), Color.parseColor("#020617"), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r * 0.96f, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.045f
        paint.color = Color.parseColor("#38BDF8")
        canvas.drawCircle(cx, cy, r * 0.93f, paint)

        // Huruf M: dua kaki + lembah tengah, ujung membulat, gradien putih -> cyan
        val left = cx - size * 0.27f; val right = cx + size * 0.27f
        val top = cy - size * 0.17f; val bottom = cy + size * 0.27f
        val m = Path().apply {
            moveTo(left, bottom)
            lineTo(left, top)
            lineTo(cx, cy + size * 0.03f)
            lineTo(right, top)
            lineTo(right, bottom)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = size * 0.115f
        paint.shader = LinearGradient(left, top, right, bottom,
            Color.WHITE, Color.parseColor("#22D3EE"), Shader.TileMode.CLAMP)
        paint.setShadowLayer(size * 0.05f, 0f, size * 0.02f, Color.parseColor("#8038BDF8"))
        canvas.drawPath(m, paint)
        paint.clearShadowLayer()
        paint.shader = null

        // Bintang percik empat sudut di atas lembah M
        val sx = cx; val sy = cy - size * 0.30f; val sr = size * 0.13f; val sw = sr * 0.30f
        val spark = Path().apply {
            moveTo(sx, sy - sr)
            quadTo(sx + sw, sy - sw, sx + sr, sy)
            quadTo(sx + sw, sy + sw, sx, sy + sr)
            quadTo(sx - sw, sy + sw, sx - sr, sy)
            quadTo(sx - sw, sy - sw, sx, sy - sr)
            close()
        }
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#FDE68A")
        paint.setShadowLayer(size * 0.06f, 0f, 0f, Color.parseColor("#CCF59E0B"))
        canvas.drawPath(spark, paint)
        paint.clearShadowLayer()
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    override fun getIntrinsicWidth(): Int = 96
    override fun getIntrinsicHeight(): Int = 96
}

/**
 * Sakelar ON/OFF gambar sendiri di canvas: ON hijau knob di kanan,
 * OFF merah knob di kiri, label ON/OFF di dalam track. Status langsung
 * kebaca dari warna + posisi knob. Klik menganimasikan knob dulu,
 * baru menjalankan aksi daya.
 */
class PowerSwitch(
    context: Context,
    private var isOn: Boolean,
    private val profileName: String,
    private val onToggle: () -> Unit
) : View(context) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density
    // 0 = OFF (knob kiri), 1 = ON (knob kanan)
    private var pos = if (isOn) 1f else 0f
    private var animating = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isClickable = true
        isFocusable = true
        contentDescription = if (isOn) "Sakelar $profileName ON, ketuk untuk mematikan"
                             else "Sakelar $profileName OFF, ketuk untuk menyalakan"
        setOnClickListener {
            if (animating) return@setOnClickListener
            animating = true
            val from = pos
            val to = if (isOn) 0f else 1f
            ValueAnimator.ofFloat(from, to).apply {
                duration = 200
                interpolator = DecelerateInterpolator()
                addUpdateListener { a ->
                    pos = a.animatedValue as Float
                    invalidate()
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        isOn = !isOn
                        animating = false
                        onToggle()
                    }
                })
                start()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        val trackH = dp(32f)
        val top = (h - trackH) / 2f
        val track = RectF(dp(1f), top, w - dp(1f), top + trackH)
        val radius = trackH / 2f

        // Track: gradien hijau saat ON, merah saat OFF, dicampur mengikuti animasi
        val eval = ArgbEvaluator()
        val c1 = eval.evaluate(pos, Color.parseColor("#991B1B"), Color.parseColor("#15803D")) as Int
        val c2 = eval.evaluate(pos, Color.parseColor("#EF4444"), Color.parseColor("#22C55E")) as Int
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(track.left, track.top, track.right, track.bottom,
            c1, c2, Shader.TileMode.CLAMP)
        paint.setShadowLayer(dp(5f), 0f, dp(2f),
            eval.evaluate(pos, Color.parseColor("#66EF4444"), Color.parseColor("#6622C55E")) as Int)
        canvas.drawRoundRect(track, radius, radius, paint)
        paint.clearShadowLayer()
        paint.shader = null

        // Garis tepi + kilau atas biar premium
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1f)
        paint.color = eval.evaluate(pos, Color.parseColor("#FCA5A5"), Color.parseColor("#86EFAC")) as Int
        canvas.drawRoundRect(track, radius, radius, paint)
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#2EFFFFFF")
        val gloss = RectF(track.left + dp(4f), track.top + dp(2.5f), track.right - dp(4f), track.top + trackH * 0.42f)
        canvas.drawRoundRect(gloss, radius, radius, paint)

        // Label ON di kiri / OFF di kanan, yang aktif terang
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = dp(10.5f)
        val baseline = h / 2f - (paint.descent() + paint.ascent()) / 2f
        paint.color = Color.argb((90 + 165 * pos).toInt(), 255, 255, 255)
        canvas.drawText("ON", track.left + dp(17f), baseline, paint)
        paint.color = Color.argb((255 - 165 * pos).toInt(), 255, 255, 255)
        canvas.drawText("OFF", track.right - dp(18f), baseline, paint)

        // Knob putih meluncur kiri<->kanan dengan simbol daya berwarna status
        val knobR = dp(13.5f)
        val knobCx = track.left + dp(16f) + pos * (track.width() - dp(32f))
        val knobCy = h / 2f
        paint.setShadowLayer(dp(4f), 0f, dp(2f), Color.parseColor("#80000000"))
        paint.color = Color.WHITE
        canvas.drawCircle(knobCx, knobCy, knobR, paint)
        paint.clearShadowLayer()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1f)
        paint.color = Color.parseColor("#CBD5E1")
        canvas.drawCircle(knobCx, knobCy, knobR, paint)

        // Simbol daya di knob: lingkaran terbuka + garis tegak
        paint.strokeWidth = dp(2.2f)
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = eval.evaluate(pos, Color.parseColor("#DC2626"), Color.parseColor("#16A34A")) as Int
        val arc = RectF(knobCx - dp(6f), knobCy - dp(5f), knobCx + dp(6f), knobCy + dp(7f))
        canvas.drawArc(arc, -55f, 290f, false, paint)
        canvas.drawLine(knobCx, knobCy - dp(8f), knobCx, knobCy - dp(1f), paint)
    }
}

class MainActivity : Activity() {

    private val tabs = mutableListOf<TabItem>()
    // Semua WebView profil yang pernah dibuka tetap hidup di map + container ini.
    // Pindah profil TIDAK membuat WebView baru dan TIDAK memuat ulang halaman:
    // yang dipilih ditampilkan (VISIBLE), sisanya disembunyikan (GONE).
    private val webViews = mutableMapOf<String, WebView>()
    private var activeId: String? = null
    // Proxy yang sedang terpasang di proses (ProxyController itu global per
    // proses, bukan per WebView): selalu proxy milik profil aktif.
    private var appliedProxyKey: String? = null
    // Profil yang proxy-nya diubah saat tidak aktif: dimuat ulang sekali
    // saat berikutnya dibuka, setelah proxy-nya dipasang.
    private val proxyDirty = mutableSetOf<String>()

    private lateinit var webContainer: FrameLayout
    private lateinit var profileList: LinearLayout
    private lateinit var drawer: LinearLayout
    private lateinit var drawerHeader: LinearLayout
    private lateinit var scrim: View
    private lateinit var topBar: LinearLayout
    private lateinit var activeIcon: TextView
    private lateinit var activeName: TextView
    private lateinit var urlText: TextView
    private lateinit var progress: ProgressBar
    private lateinit var offPlaceholder: TextView
    private var drawerOpen = false
    private var drawerWidth = 0
    private var gradientAnimator: ValueAnimator? = null

    // Palet aksen profil: nuansa biru/cyan/indigo di atas hitam
    private val palette = intArrayOf(
        Color.parseColor("#2563EB"), Color.parseColor("#0EA5E9"),
        Color.parseColor("#38BDF8"), Color.parseColor("#4F46E5"),
        Color.parseColor("#0284C7"), Color.parseColor("#60A5FA"),
        Color.parseColor("#1D4ED8"), Color.parseColor("#22D3EE")
    )

    // Preset cepat: Muse paling awal/paling kiri, lalu layanan lain seperti semula.
    // Deretannya bisa digeser horizontal; nama + URL bebas tetap bisa diisi manual.
    private val presets = listOf(
        "Muse" to "https://muse.ai",
        "ChatGPT" to "https://chatgpt.com",
        "Claude" to "https://claude.ai",
        "Gemini" to "https://gemini.google.com",
        "Grok" to "https://grok.com",
        "Perplexity" to "https://www.perplexity.ai",
        "DeepSeek" to "https://chat.deepseek.com"
    )
    private val presetIcons = mapOf(
        "Muse" to MUSE_ICON,
        "ChatGPT" to "◎",
        "Claude" to "✳",
        "Gemini" to "✦",
        "Grok" to "𝕏",
        "Perplexity" to "⬡",
        "DeepSeek" to "🐋"
    )
    private val iconChoices = listOf(
        MUSE_ICON, "✦", "◎", "✳", "𝕏", "⬡", "🤖", "🧠", "🔥", "⭐", "💬",
        "🚀", "🎯", "💡", "🌐", "⚡", "🦾", "👾", "🎨", "📚", "🔮",
        "🛰", "🧭", "💎", "🌙"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadTabs()
        if (tabs.isEmpty()) {
            // Instalasi baru mulai dengan Muse saja; profil lama pengguna
            // tidak pernah diubah oleh seeding ini.
            addTabData("Muse", "https://muse.ai", MUSE_ICON)
            saveTabs()
        }
        buildUi()
        selectTab(tabs.first().id)
    }

    // ---------- UI ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        // ===== Layar utama: bar tipis di atas + WebView full =====
        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }

        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52))
        }
        // Menu hamburger di KIRI: daftar profil hanya muncul saat ini ditekan
        topBar.addView(iconButton("☰", 22f) { openDrawer() })
        activeIcon = TextView(this).apply {
            textSize = 16f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { setMargins(dp(2), 0, dp(8), 0) }
            background = circleBg(Color.parseColor("#0A2547"), Color.parseColor("#2E7CF6"))
        }
        topBar.addView(activeIcon)
        val nameCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showGoToDialog() }
        }
        activeName = TextView(this).apply {
            textSize = 15f; setTextColor(Color.WHITE); maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        urlText = TextView(this).apply {
            textSize = 10.5f; setTextColor(Color.parseColor("#7FB3E8")); maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        }
        nameCol.addView(activeName); nameCol.addView(urlText)
        topBar.addView(nameCol)
        topBar.addView(iconButton("◀", 17f) { activeWeb()?.let { if (it.canGoBack()) it.goBack() } })
        topBar.addView(iconButton("⟳", 18f) { activeWeb()?.reload() })
        topBar.addView(iconButton("⋮", 20f) { showTabMenu() })
        main.addView(topBar)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(3))
        }
        main.addView(progress)

        webContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setBackgroundColor(Color.BLACK)
        }
        offPlaceholder = TextView(this).apply {
            text = "⏻\nSemua profil mati\nBuka menu ☰ lalu nyalakan profil"
            textSize = 16f; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#7FB3E8"))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        webContainer.addView(offPlaceholder)
        main.addView(webContainer)
        root.addView(main)

        // ===== Drawer kiri: daftar lengkap profil, bisa digeser ke bawah =====
        scrim = View(this).apply {
            setBackgroundColor(Color.parseColor("#B3000000"))
            visibility = View.GONE; alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            setOnClickListener { closeDrawer() }
        }
        root.addView(scrim)

        drawerWidth = minOf(dp(320), (resources.displayMetrics.widthPixels * 0.86f).toInt())
        drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(drawerWidth, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                gravity = Gravity.LEFT
            }
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#020617"), Color.parseColor("#000000"), Color.parseColor("#041E42"))
            )
            visibility = View.GONE
            translationX = -drawerWidth.toFloat()
            elevation = dp(16).toFloat()
        }
        drawerHeader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(12))
        }
        // Header panel: logo HM di kiri judul MULTI AI, di atas tombol Add Profile
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(ImageView(this).apply {
            setImageResource(resources.getIdentifier("logo_hm", "drawable", packageName))
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Logo HM"
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52)).apply {
                setMargins(0, 0, dp(12), 0)
            }
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.parseColor("#2E7CF6"))
            }
            clipToOutline = true
        })
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply {
            text = "MULTI AI"; textSize = 22f; setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); letterSpacing = 0.06f
        })
        titleCol.addView(TextView(this).apply {
            text = "Tiap profil sesi login terpisah"
            textSize = 12f; setTextColor(Color.parseColor("#93C5FD"))
            setPadding(0, dp(3), 0, 0)
        })
        titleRow.addView(titleCol)
        drawerHeader.addView(titleRow)
        drawer.addView(drawerHeader)

        val addBtn = Button(this).apply {
            text = "＋  Add Profile"; textSize = 15f; setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#1D4ED8"), Color.parseColor("#0EA5E9"))
            ).apply { cornerRadius = dp(14).toFloat() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50)
            ).apply { setMargins(dp(14), dp(4), dp(14), dp(10)) }
            minHeight = 0; minimumHeight = 0
            setOnClickListener { closeDrawer(); showAddDialog() }
        }
        drawer.addView(addBtn)

        // Daftar profil: scroll vertikal, aman walau profilnya banyak
        val listScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        profileList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(10), dp(10))
        }
        listScroll.addView(profileList)
        drawer.addView(listScroll)

        val aboutBtn = TextView(this).apply {
            text = "ℹ  Tentang & cara pakai"; textSize = 14f
            setTextColor(Color.parseColor("#BFDBFE"))
            setPadding(dp(18), dp(14), dp(18), dp(18))
            setOnClickListener { closeDrawer(); showAbout() }
        }
        drawer.addView(aboutBtn)
        drawer.addView(socialFooter())
        root.addView(drawer)

        setContentView(root)
        startGradientAnimation()
        refreshProfileList()
    }

    // Tanda pengenal Rogi: ikon sosmed sederhana buatan sendiri, teks pendek
    private fun socialFooter(): LinearLayout {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(2), dp(18), dp(16))
        }
        wrap.addView(TextView(this).apply {
            text = "Build by @henarimualimin"; textSize = 11f
            setTextColor(Color.parseColor("#5B84B8"))
            setPadding(0, 0, 0, dp(8))
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun social(glyph: String, label: String, bg: String, url: String): LinearLayout {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    catch (e: Exception) {
                        Toast.makeText(this@MainActivity, "Tidak bisa membuka link", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            col.addView(TextView(this).apply {
                text = glyph; textSize = 17f; gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(bg))
                    setStroke(dp(1), Color.parseColor("#2E7CF6"))
                }
            })
            col.addView(TextView(this).apply {
                text = label; textSize = 10.5f; gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#BFDBFE"))
                setPadding(0, dp(4), 0, 0)
            })
            return col
        }
        row.addView(social("f", "FB", "#1877F2", "https://www.facebook.com/share/18ooJxCM6Z/"))
        row.addView(social("</>", "GitHub", "#161B22", "https://github.com/henarimualimin"))
        row.addView(social("✈", "Telegram", "#229ED9", "https://t.me/airdropdiggerid"))
        wrap.addView(row)
        return wrap
    }

    // Saklar daya per profil. Mati = WebView dihentikan & dibebaskan dari RAM,
    // sesi login tetap tersimpan (bukan logout). Nyala lagi = dibuat & memuat
    // halaman terakhirnya. Profil lain tidak tersentuh.
    private fun togglePower(tab: TabItem) {
        if (tab.on) {
            tab.on = false
            webViews.remove(tab.id)?.let { wv ->
                tab.lastUrl = wv.url ?: tab.lastUrl
                wv.stopLoading()
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.destroy()
            }
            saveTabs()
            Toast.makeText(this, "${tab.name} dimatikan (sesi tetap tersimpan)", Toast.LENGTH_SHORT).show()
            if (activeId == tab.id) {
                val next = tabs.firstOrNull { it.on }
                if (next != null) selectTab(next.id) else showOffPlaceholder(tab)
            } else refreshProfileList()
        } else {
            tab.on = true
            saveTabs()
            selectTab(tab.id)
            Toast.makeText(this, "${tab.name} dinyalakan", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showOffPlaceholder(tab: TabItem) {
        activeId = tab.id
        for (view in webViews.values) view.visibility = View.GONE
        offPlaceholder.visibility = View.VISIBLE
        applyProfileIcon(activeIcon, tab.icon)
        activeName.text = tab.name
        urlText.text = "mati — ketuk profil di menu untuk menyalakan"
        progress.visibility = View.GONE
        refreshProfileList()
    }

    private fun circleBg(fill: Int, stroke: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL; setColor(fill); setStroke(dp(1), stroke)
    }

    /** Pasang ikon profil ke TextView lingkaran; Muse digambar khusus. */
    private fun applyProfileIcon(view: TextView, icon: String) {
        if (icon == MUSE_ICON) {
            view.text = ""
            view.contentDescription = "Ikon Muse"
            view.foreground = MuseIconDrawable()
        } else {
            view.text = icon
            view.contentDescription = null
            view.foreground = null
        }
    }

    private fun iconButton(label: String, size: Float, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label; textSize = size; setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat(); setColor(Color.parseColor("#0A1B33"))
                setStroke(dp(1), Color.parseColor("#164E8A"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(42)).apply { setMargins(dp(2), 0, dp(2), 0) }
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setPadding(0, 0, 0, 0)
            setOnClickListener { onClick() }
        }
    }

    private fun pillButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label; textSize = 13f; setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat(); setColor(Color.parseColor("#0A2547"))
                setStroke(dp(1), Color.parseColor("#2E7CF6"))
            }
            setPadding(dp(14), dp(6), dp(14), dp(6))
            minHeight = 0; minimumHeight = 0
            setOnClickListener { onClick() }
        }
    }

    // Gradien hitam-biru bergerak halus di bar atas + header drawer
    private fun startGradientAnimation() {
        val sets = arrayOf(
            intArrayOf(Color.parseColor("#000000"), Color.parseColor("#041E42"), Color.parseColor("#0A3D91")),
            intArrayOf(Color.parseColor("#020617"), Color.parseColor("#0A3D91"), Color.parseColor("#0369A1")),
            intArrayOf(Color.parseColor("#041E42"), Color.parseColor("#000000"), Color.parseColor("#1E40AF"))
        )
        var idx = 0
        fun next() {
            val from = sets[idx % sets.size]; val to = sets[(idx + 1) % sets.size]; idx++
            val eval = ArgbEvaluator()
            gradientAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 7000
                interpolator = DecelerateInterpolator()
                addUpdateListener { a ->
                    val f = a.animatedValue as Float
                    val colors = IntArray(3) { i -> eval.evaluate(f, from[i], to[i]) as Int }
                    topBar.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors)
                    drawerHeader.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors)
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) { next() }
                })
                start()
            }
        }
        next()
    }

    private fun openDrawer() {
        if (drawerOpen) return
        drawerOpen = true
        refreshProfileList()
        drawer.visibility = View.VISIBLE
        scrim.visibility = View.VISIBLE
        drawer.animate().translationX(0f).setDuration(240)
            .setInterpolator(DecelerateInterpolator()).start()
        scrim.animate().alpha(1f).setDuration(240).start()
    }

    private fun closeDrawer() {
        if (!drawerOpen) return
        drawerOpen = false
        drawer.animate().translationX(-drawerWidth.toFloat()).setDuration(220)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { if (!drawerOpen) drawer.visibility = View.GONE }.start()
        scrim.animate().alpha(0f).setDuration(220)
            .withEndAction { if (!drawerOpen) scrim.visibility = View.GONE }.start()
    }

    private fun refreshProfileList() {
        if (!::profileList.isInitialized) return
        profileList.removeAllViews()
        for (tab in tabs) {
            val active = tab.id == activeId
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(9), dp(4), dp(9))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(6)) }
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    if (active) {
                        colors = intArrayOf(Color.parseColor("#0A2A5E"), Color.parseColor("#061A38"))
                        orientation = GradientDrawable.Orientation.LEFT_RIGHT
                        setStroke(dp(1), Color.parseColor("#38BDF8"))
                    } else {
                        setColor(Color.parseColor("#050D1A"))
                        setStroke(dp(1), Color.parseColor("#12325E"))
                    }
                }
                setOnClickListener { selectTab(tab.id); closeDrawer() }
                setOnLongClickListener { showTabMenu(tab); true }
            }
            val icon = TextView(this).apply {
                textSize = 17f; gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { setMargins(0, 0, dp(11), 0) }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    colors = intArrayOf(tab.color, darken(tab.color))
                    orientation = GradientDrawable.Orientation.TL_BR
                    if (active) setStroke(dp(2), Color.parseColor("#7DD3FC"))
                }
            }
            applyProfileIcon(icon, tab.icon)
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(this).apply {
                text = tab.name; textSize = 15f; setTextColor(Color.WHITE); maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                typeface = Typeface.create(Typeface.DEFAULT, if (active) Typeface.BOLD else Typeface.NORMAL)
            })
            col.addView(TextView(this).apply {
                val px = parseProxy(tab.proxy)
                text = (if (tab.on) "● ON · Hidup · " else "○ OFF · Mati · ") + (Uri.parse(tab.url).host ?: tab.url) +
                    (if (px != null) " · 🌐 Proxy ${px.host}:${px.port}" else "")
                textSize = 11f
                setTextColor(if (tab.on) Color.parseColor("#4ADE80") else Color.parseColor("#F87171"))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            val power = PowerSwitch(this, tab.on, tab.name) { togglePower(tab) }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(66), dp(40)).apply {
                    setMargins(dp(4), 0, dp(2), 0)
                }
            }
            val more = TextView(this).apply {
                text = "⋮"; textSize = 20f; gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#93C5FD"))
                layoutParams = LinearLayout.LayoutParams(dp(32), dp(44))
                setOnClickListener { showTabMenu(tab) }
            }
            if (!tab.on) { icon.alpha = 0.45f; col.alpha = 0.55f }
            row.addView(icon); row.addView(col); row.addView(power); row.addView(more)
            profileList.addView(row)
        }
    }

    private fun darken(c: Int): Int {
        val f = 0.5f
        return Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())
    }

    // Pilihan ikon yang BISA DIGESER horizontal, pilihan aktif diberi ring biru
    private fun iconPicker(initial: String, onPick: (String) -> Unit): HorizontalScrollView {
        var chosen = initial
        val inner = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val cells = mutableMapOf<String, TextView>()
        fun paint() {
            for ((ic, cell) in cells) {
                cell.background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    if (ic == chosen) {
                        setColor(Color.parseColor("#0A2A5E"))
                        setStroke(dp(2), Color.parseColor("#38BDF8"))
                    } else {
                        setColor(Color.parseColor("#0A1B33"))
                        setStroke(dp(1), Color.parseColor("#164E8A"))
                    }
                }
            }
        }
        for (ic in iconChoices) {
            val cell = TextView(this).apply {
                textSize = 19f; gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply { setMargins(0, 0, dp(6), 0) }
                setOnClickListener { chosen = ic; paint(); onPick(ic) }
            }
            applyProfileIcon(cell, ic)
            cells[ic] = cell
            inner.addView(cell)
        }
        paint()
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(inner)
        }
    }

    // ---------- WebView ----------
    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(tab: TabItem): WebView {
        val wv = WebView(this)
        // Sesi terpisah per profil via multi-profile (Android WebView modern)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            try {
                val store = ProfileStore.getInstance()
                val profileName = "tab_${tab.id}"
                store.getOrCreateProfile(profileName)
                WebViewCompat.setProfile(wv, profileName)
            } catch (e: Exception) { /* fallback: cookie global */ }
        }
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            // UA Chrome Android standar (tanpa embel-embel WebView) supaya login resmi lancar
            userAgentString = "Mozilla/5.0 (Linux; Android 11; M2010J19CG) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (url.startsWith("http://") || url.startsWith("https://")) return false
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))); true
                } catch (e: Exception) { true }
            }
            override fun onReceivedHttpAuthRequest(view: WebView,
                    handler: android.webkit.HttpAuthHandler, host: String, realm: String) {
                // Tantangan auth dari proxy profil ini dijawab otomatis;
                // auth situs biasa tidak diisi dari kredensial proxy.
                val px = parseProxy(tab.proxy)
                if (px != null && px.user.isNotEmpty() && host.equals(px.host, ignoreCase = true)) {
                    handler.proceed(px.user, px.pass)
                } else handler.cancel()
            }
            override fun onPageFinished(view: WebView, url: String) {
                tab.lastUrl = url
                if (tab.id == activeId) urlText.text = url
                CookieManager.getInstance().flush()
            }
            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                if (tab.id == activeId) urlText.text = url
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (tab.id != activeId) return
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }
            override fun onCreateWindow(
                view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message
            ): Boolean {
                // Popup login OAuth: WebView anak dengan profil yang sama
                val child = WebView(this@MainActivity)
                if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                    try { WebViewCompat.setProfile(child, "tab_${tab.id}") } catch (e: Exception) {}
                }
                child.settings.javaScriptEnabled = true
                child.settings.domStorageEnabled = true
                child.settings.userAgentString = wv.settings.userAgentString
                CookieManager.getInstance().setAcceptThirdPartyCookies(child, true)
                val dialog = AlertDialog.Builder(this@MainActivity)
                    .setView(child).setNegativeButton("Tutup", null).create()
                child.webChromeClient = object : WebChromeClient() {
                    override fun onCloseWindow(window: WebView) { dialog.dismiss() }
                }
                child.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(v: WebView, url: String) {
                        CookieManager.getInstance().flush()
                    }
                }
                dialog.show()
                dialog.window?.setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                val transport = resultMsg.obj as WebView.WebViewTransport
                transport.webView = child
                resultMsg.sendToTarget()
                return true
            }
        }
        // loadUrl HANYA di sini: sekali saat WebView profil pertama kali dibuat.
        wv.loadUrl(tab.lastUrl.ifEmpty { tab.url })
        return wv
    }

    private fun activeTab() = tabs.firstOrNull { it.id == activeId }
    private fun activeWeb() = activeId?.let { webViews[it] }

    /**
     * Pasang proxy milik [tab] (atau lepas proxy bila kosong).
     *
     * Batas platform yang jujur: androidx.webkit ProxyController hanya bisa
     * mengatur proxy GLOBAL satu proses aplikasi, Android tidak menyediakan
     * proxy per WebView/per profil. Jadi proxy yang terpasang selalu milik
     * profil yang sedang aktif: saat pindah profil, proxy diganti/dilepas
     * mengikuti profil tujuan sebelum halamannya ditampilkan, sehingga tiap
     * profil yang sedang dibuka memakai proxy-nya sendiri dan setting antar
     * profil tidak bentrok. Halaman profil lain yang hidup di latar tidak
     * dimuat ulang; trafik latarnya (polling dsb.) mengikuti proxy profil
     * aktif selama ia di latar.
     */
    private fun applyProxyFor(tab: TabItem, after: () -> Unit = {}) {
        val key = tab.id + "|" + tab.proxy.trim()
        if (key == appliedProxyKey) { after(); return }
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            appliedProxyKey = key; after(); return
        }
        val exec = Executor { r -> runOnUiThread(r) }
        try {
            val px = parseProxy(tab.proxy)
            if (px == null) {
                ProxyController.getInstance().clearProxyOverride(exec) {
                    appliedProxyKey = key; after()
                }
            } else {
                val cfg = ProxyConfig.Builder()
                    .addProxyRule("http://${px.host}:${px.port}")
                    .build()
                ProxyController.getInstance().setProxyOverride(cfg, exec) {
                    appliedProxyKey = key; after()
                }
            }
        } catch (e: Exception) { appliedProxyKey = key; after() }
    }

    private fun selectTab(id: String) {
        activeId = id
        val tab = tabs.first { it.id == id }
        // Proxy mengikuti profil tujuan, dipasang sebelum ditampilkan.
        applyProxyFor(tab)
        // Profil mati yang dipilih otomatis dinyalakan
        if (!tab.on) { tab.on = true; saveTabs() }
        offPlaceholder.visibility = View.GONE
        // WebView dibuat sekali per profil lalu disimpan; pindah profil tidak
        // membuat ulang, tidak melepas dari container, dan tidak loadUrl/reload.
        val wv = webViews.getOrPut(id) { createWebView(tab) }
        if (wv.parent == null) {
            webContainer.addView(wv, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        for ((key, view) in webViews) {
            view.visibility = if (key == id) View.VISIBLE else View.GONE
        }
        wv.onResume()
        if (proxyDirty.remove(id)) wv.reload() // proxy baru saja diubah
        applyProfileIcon(activeIcon, tab.icon)
        activeName.text = tab.name
        urlText.text = wv.url ?: tab.url
        progress.visibility = View.GONE
        refreshProfileList()
    }

    // ---------- Menu & dialog ----------
    private fun showAddDialog() {
        // Add Profile = nama bebas + URL tujuan + ikon (bisa digeser), Done langsung masuk login
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val nameIn = EditText(this).apply { hint = "Nama profil (bebas, mis. Muse akun 1)" }
        val urlIn = EditText(this).apply {
            hint = "URL tujuan (mis. muse.ai)"
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        layout.addView(nameIn); layout.addView(urlIn)

        var chosenIcon = MUSE_ICON
        layout.addView(TextView(this).apply {
            text = "Preset cepat (tetap bisa ganti nama & URL bebas)"
            textSize = 12f; setPadding(0, dp(12), 0, dp(5))
        })
        val presetRow = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val presetInner = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((n, u) in presets) {
            val b = pillButton(n) {
                nameIn.setText(n); urlIn.setText(u.removePrefix("https://"))
                chosenIcon = presetIcons[n] ?: MUSE_ICON
            }
            if (n == "Muse") {
                val museIcon = MuseIconDrawable().apply {
                    setBounds(0, 0, dp(24), dp(24))
                }
                b.setCompoundDrawables(museIcon, null, null, null)
                b.compoundDrawablePadding = dp(8)
                b.contentDescription = "Preset Muse, muse.ai"
            }
            b.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, dp(6), 0) }
            presetInner.addView(b)
        }
        presetRow.addView(presetInner); layout.addView(presetRow)

        layout.addView(TextView(this).apply {
            text = "Ikon profil — geser untuk pilihan lain →"
            textSize = 12f; setPadding(0, dp(12), 0, dp(5))
        })
        layout.addView(iconPicker(chosenIcon) { chosenIcon = it })

        val scroll = ScrollView(this).apply { addView(layout) }
        AlertDialog.Builder(this).setTitle("Add Profile").setView(scroll)
            .setPositiveButton("Done") { _, _ ->
                var url = urlIn.text.toString().trim()
                if (url.isEmpty()) {
                    Toast.makeText(this, "URL tujuan wajib diisi", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (!url.startsWith("http")) url = "https://$url"
                val name = nameIn.text.toString().trim().ifEmpty { Uri.parse(url).host ?: "Profil" }
                val t = addTabData(name, url, chosenIcon); saveTabs()
                selectTab(t.id) // langsung menuju URL untuk login
            }
            .setNegativeButton("Batal", null).show()
    }

    private fun showTabMenu(tabIn: TabItem? = null) {
        val tab = tabIn ?: activeTab() ?: return
        val items = arrayOf(
            "Buka", "▶ Forward", "⟳ Refresh", "⌂ Halaman awal profil",
            "✎ Edit nama & ikon",
            "🌐 Proxy: " + (parseProxy(tab.proxy)?.masked() ?: "tanpa proxy"),
            if (tab.on) "OFF — Matikan profil (hemat RAM)" else "ON — Nyalakan profil",
            "🧹 Logout / bersihkan sesi", "🗑 Hapus agent")
        AlertDialog.Builder(this).setTitle(if (tab.icon == MUSE_ICON) "✦ ${tab.name}" else "${tab.icon} ${tab.name}").setItems(items) { _, w ->
            when (w) {
                0 -> { selectTab(tab.id); closeDrawer() }
                1 -> { selectTab(tab.id); closeDrawer(); activeWeb()?.let { if (it.canGoForward()) it.goForward() } }
                2 -> { selectTab(tab.id); closeDrawer(); activeWeb()?.reload() }
                3 -> { selectTab(tab.id); closeDrawer(); activeWeb()?.loadUrl(tab.url) }
                4 -> editDialog(tab)
                5 -> proxyDialog(tab)
                6 -> togglePower(tab)
                7 -> clearSession(tab)
                8 -> deleteTab(tab)
            }
        }.show()
    }

    private fun editDialog(tab: TabItem) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val input = EditText(this).apply { setText(tab.name); setSelection(tab.name.length) }
        layout.addView(input)
        layout.addView(TextView(this).apply {
            text = "Ikon profil — geser untuk pilihan lain →"
            textSize = 12f; setPadding(0, dp(12), 0, dp(5))
        })
        var chosenIcon = tab.icon
        layout.addView(iconPicker(tab.icon) { chosenIcon = it })
        AlertDialog.Builder(this).setTitle("Edit profil").setView(layout)
            .setPositiveButton("Simpan") { _, _ ->
                val n = input.text.toString().trim()
                if (n.isNotEmpty()) tab.name = n
                tab.icon = chosenIcon
                saveTabs(); refreshProfileList()
                if (tab.id == activeId) { activeName.text = tab.name; applyProfileIcon(activeIcon, tab.icon) }
            }.setNegativeButton("Batal", null).show()
    }

    private fun proxyDialog(tab: TabItem) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val input = EditText(this).apply {
            hint = "host:port  atau  host:port:user:password"
            // Password tidak ditampilkan penuh setelah tersimpan.
            setText(parseProxy(tab.proxy)?.masked() ?: "")
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        layout.addView(input)
        layout.addView(TextView(this).apply {
            text = "Kosongkan untuk tanpa proxy. Proxy ini hanya untuk profil \"${tab.name}\", " +
                "profil lain punya setting sendiri dan tidak bentrok.\n\n" +
                "Catatan: Android hanya menyediakan proxy global satu aplikasi, jadi proxy yang " +
                "terpasang selalu mengikuti profil yang sedang aktif dan otomatis diganti/dilepas " +
                "saat kamu pindah profil. Setelah disimpan, profil ini dimuat ulang supaya proxy berlaku."
            textSize = 12f; setPadding(0, dp(10), 0, 0)
        })
        AlertDialog.Builder(this).setTitle("🌐 Proxy — ${tab.name}").setView(layout)
            .setPositiveButton("Simpan") { _, _ ->
                val raw = input.text.toString().trim()
                // Teks bertopeng tidak diubah pengguna = proxy lama tetap.
                if (raw == (parseProxy(tab.proxy)?.masked() ?: "")) return@setPositiveButton
                if (raw.isNotEmpty() && parseProxy(raw) == null) {
                    Toast.makeText(this,
                        "Format proxy salah. Pakai host:port atau host:port:user:password",
                        Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                tab.proxy = raw; saveTabs(); refreshProfileList()
                val px = parseProxy(raw)
                Toast.makeText(this,
                    if (px == null) "Proxy ${tab.name} dimatikan"
                    else "Proxy ${tab.name}: ${px.masked()}",
                    Toast.LENGTH_SHORT).show()
                if (tab.id == activeId) {
                    // Pasang proxy baru lalu muat ulang profil ini saja.
                    appliedProxyKey = null
                    applyProxyFor(tab) { webViews[tab.id]?.reload() }
                } else if (webViews.containsKey(tab.id)) {
                    // Profil lain tidak di-refresh; profil ini dimuat ulang
                    // sekali saat berikutnya dibuka.
                    proxyDirty.add(tab.id)
                }
            }.setNegativeButton("Batal", null).show()
    }

    private fun clearSession(tab: TabItem) {
        AlertDialog.Builder(this)
            .setTitle("Logout ${tab.name}?")
            .setMessage("Cookie & storage profil ini dihapus sampai bersih, kamu logout dari profil ini saja. Profil lain tidak terpengaruh.")
            .setPositiveButton("Logout") { _, _ ->
                val wv = webViews[tab.id]
                if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                    try {
                        val profile = ProfileStore.getInstance().getProfile("tab_${tab.id}")
                        profile?.cookieManager?.removeAllCookies(null)
                        profile?.webStorage?.deleteAllData()
                    } catch (e: Exception) {}
                } else {
                    CookieManager.getInstance().removeAllCookies(null)
                    android.webkit.WebStorage.getInstance().deleteAllData()
                }
                tab.lastUrl = ""; saveTabs()
                wv?.clearCache(true); wv?.clearHistory()
                wv?.loadUrl(tab.url)
                Toast.makeText(this, "Sesi ${tab.name} dibersihkan", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Batal", null).show()
    }

    private fun deleteTab(tab: TabItem) {
        if (tabs.size <= 1) {
            Toast.makeText(this, "Minimal harus ada 1 profil", Toast.LENGTH_SHORT).show(); return
        }
        AlertDialog.Builder(this).setTitle("Hapus agent ${tab.name}?")
            .setMessage("Profil, data, dan sesi loginnya dihapus.")
            .setPositiveButton("Hapus") { _, _ ->
                webViews.remove(tab.id)?.let { wv ->
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    wv.destroy()
                }
                if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                    try { ProfileStore.getInstance().deleteProfile("tab_${tab.id}") } catch (e: Exception) {}
                }
                tabs.remove(tab); saveTabs()
                if (activeId == tab.id) selectTab(tabs.first().id) else refreshProfileList()
            }.setNegativeButton("Batal", null).show()
    }

    private fun showGoToDialog() {
        val input = EditText(this).apply {
            setText(activeWeb()?.url ?: ""); inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        AlertDialog.Builder(this).setTitle("Buka alamat").setView(input)
            .setPositiveButton("Buka") { _, _ ->
                var url = input.text.toString().trim()
                if (url.isEmpty()) return@setPositiveButton
                if (!url.contains(".") || url.contains(" ")) {
                    url = "https://www.google.com/search?q=" + Uri.encode(url)
                } else if (!url.startsWith("http")) url = "https://$url"
                activeWeb()?.loadUrl(url)
            }.setNegativeButton("Batal", null).show()
    }

    private fun showAbout() {
        AlertDialog.Builder(this).setTitle("Multi AI WebView")
            .setMessage(
                "• Tekan ☰ di kiri atas untuk membuka daftar profil. Layar utama WebView tampil full.\n" +
                "• Di panel menu, daftar profil bisa digeser ke bawah; tekan ＋ Add Profile, isi nama bebas + URL + ikon (ikon bisa digeser), lalu Done untuk langsung masuk login.\n" +
                "• Pindah profil tidak me-refresh halaman: tiap WebView tetap hidup, halaman dan posisi scroll-nya utuh.\n" +
                "• Tiap profil punya sesi terpisah (cookie & storage sendiri), jadi dua akun layanan yang sama tidak tercampur.\n" +
                "• Sakelar ON hijau / OFF merah di profil untuk menyalakan/mematikan profil: OFF membebaskan RAM, sesi login tetap tersimpan.\n" +
                "• Tombol ⋮ di profil untuk edit nama/ikon, proxy per profil (host:port atau host:port:user:password), logout/bersihkan sesi, atau hapus agent.\n" +
                "• Proxy tiap profil setting-nya sendiri; yang terpasang mengikuti profil aktif dan otomatis diganti saat pindah profil (batas Android: proxy global satu aplikasi).\n" +
                "• Bar atas: ◀ back, ⟳ refresh; ketuk nama/URL untuk buka alamat lain.\n\n" +
                "Catatan: ini WebView Android, bukan Chrome penuh. Sebagian layanan bisa membatasi login di WebView; " +
                "kalau login Google ditolak, coba login pakai email + password / kode email dari layanan tersebut."
            ).setPositiveButton("Oke", null).show()
    }

    // ---------- Data ----------
    private fun addTabData(name: String, url: String, icon: String = "✦"): TabItem {
        val color = palette[tabs.size % palette.size]
        val tab = TabItem(UUID.randomUUID().toString().take(8), name, url, color, icon)
        tabs.add(tab); return tab
    }

    private fun saveTabs() {
        val arr = JSONArray()
        for (t in tabs) arr.put(JSONObject().apply {
            put("id", t.id); put("name", t.name); put("url", t.url); put("color", t.color); put("icon", t.icon)
            put("on", t.on); put("lastUrl", t.lastUrl); put("proxy", t.proxy)
        })
        getSharedPreferences("tabs", Context.MODE_PRIVATE).edit().putString("list", arr.toString()).apply()
    }

    private fun loadTabs() {
        val s = getSharedPreferences("tabs", Context.MODE_PRIVATE).getString("list", null) ?: return
        try {
            val arr = JSONArray(s)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                tabs.add(TabItem(o.getString("id"), o.getString("name"), o.getString("url"),
                    o.optInt("color", palette[i % palette.size]), o.optString("icon", "✦"),
                    o.optBoolean("on", true), o.optString("lastUrl", ""), o.optString("proxy", "")))
            }
        } catch (e: Exception) { tabs.clear() }
    }

    // ---------- Lifecycle ----------
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (drawerOpen) { closeDrawer(); return }
        val wv = activeWeb()
        if (wv != null && wv.canGoBack()) wv.goBack() else super.onBackPressed()
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
        saveTabs()
        // WebView TIDAK di-pause/destroy saat aplikasi ke latar atau pindah
        // profil, supaya halaman tidak pernah ke-refresh sendiri.
    }

    override fun onResume() {
        super.onResume()
        // WebView aktif dilanjutkan apa adanya, tanpa reload.
        activeWeb()?.onResume()
    }

    override fun onDestroy() {
        gradientAnimator?.cancel()
        webViews.values.forEach { it.destroy() }
        super.onDestroy()
    }
}
