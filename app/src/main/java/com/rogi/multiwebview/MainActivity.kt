package com.rogi.multiwebview

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.content.Intent
import android.content.pm.PackageManager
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
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.provider.MediaStore
import android.util.Base64
import android.view.animation.DecelerateInterpolator
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.ValueCallback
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
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.Authenticator
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.URL
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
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

/**
 * Provider file khusus hasil jepretan kamera untuk upload WebView.
 * Hanya melayani file di cacheDir/camera_uploads milik aplikasi sendiri,
 * supaya aplikasi kamera bisa menulis foto/video ke URI content:// tanpa
 * izin CAMERA dan tanpa FileProvider dari androidx.core (tidak ikut di
 * build manual). URI diberikan ke kamera dengan grant sementara, lalu URI
 * yang sama diserahkan ke WebView sebagai hasil file chooser.
 */
class UploadFileProvider : ContentProvider() {
    private fun fileFor(uri: Uri): File? {
        val ctx = context ?: return null
        val name = uri.lastPathSegment ?: return null
        if (name.contains("/") || name.contains("\\") || name.contains("..")) return null
        val dir = File(ctx.cacheDir, "camera_uploads")
        val f = File(dir, name)
        return try {
            if (f.canonicalPath.startsWith(dir.canonicalPath + File.separator)) f else null
        } catch (e: Exception) { null }
    }

    override fun onCreate(): Boolean = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val f = fileFor(uri) ?: return null
        val cols = projection?.toList() ?: listOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols.toTypedArray())
        val row = cols.map { col ->
            when (col) {
                OpenableColumns.DISPLAY_NAME -> f.name
                OpenableColumns.SIZE -> if (f.exists()) f.length() else 0L
                else -> null
            }
        }
        cursor.addRow(row.toTypedArray())
        return cursor
    }

    override fun getType(uri: Uri): String? {
        val ext = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase() ?: return null
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val f = fileFor(uri) ?: return null
        f.parentFile?.mkdirs()
        if (!f.exists()) f.createNewFile()
        val m = when {
            mode.contains("w") && mode.contains("r") ->
                ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE
            mode.contains("w") ->
                ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or
                    ParcelFileDescriptor.MODE_TRUNCATE
            else -> ParcelFileDescriptor.MODE_READ_ONLY
        }
        return ParcelFileDescriptor.open(f, m)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?,
                        selectionArgs: Array<out String>?): Int = 0
}

class MainActivity : Activity() {

    private val tabs = mutableListOf<TabItem>()
    // Pengumuman online: diambil dari JSON raw GitHub (diaktifkan setelah
    // announcement.json di-push; sebelum itu fallback pesan bawaan).
    private var announceId = "bawaan-1"
    private var announceTitle = "📣 Pengumuman"
    private var announceText = "Selamat datang di Multi AI! Nonton film gratis juga bisa di bot Telegram kami, klik tombol di bawah.\n\nNonton disini lengkap\nAnime, film horror, film action, drakor,dracin ada semua"
    private var announceLink = "https://t.me/Nontonfilmbioskopbot"
    private var announceLinkText = "✈  Buka Link"
    private var bubbleDot: View? = null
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
    // Download: id notifikasi berjalan + sesi blob yang sedang diterima.
    private val downloadSeq = AtomicInteger(2000)
    private val pendingBlobIds = mutableSetOf<String>()
    private val blobSessions = mutableMapOf<String, BlobSession>()
    // Batas laju download blob yang ditangkap hook klik di halaman.
    private val autoDownloadTimes = mutableListOf<Long>()
    // Upload file dari WebView (input type=file): callback situs yang sedang
    // menunggu hasil pilihan file, parameter accept/multiple dari situs, dan
    // file jepretan kamera bila pengguna memilih kamera di chooser.
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingFileParams: WebChromeClient.FileChooserParams? = null
    private val pendingCameraFiles = mutableListOf<Pair<File, Uri>>()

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
        checkUpdateSimple()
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

        // Menu info film gratis: pop-up gambar + tombol join bot Telegram
        val filmBtn = Button(this).apply {
            text = "🎬  Nonton Film Gratis"; textSize = 15f; setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#7C2D12"), Color.parseColor("#EA580C"))
            ).apply { cornerRadius = dp(14).toFloat() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50)
            ).apply { setMargins(dp(14), dp(2), dp(14), dp(6)) }
            minHeight = 0; minimumHeight = 0
            setOnClickListener { closeDrawer(); showFilmPopup() }
        }
        drawer.addView(filmBtn)

        val aboutBtn = TextView(this).apply {
            text = "ℹ  Tentang & cara pakai"; textSize = 14f
            setTextColor(Color.parseColor("#BFDBFE"))
            setPadding(dp(18), dp(14), dp(18), dp(18))
            setOnClickListener { closeDrawer(); showAbout() }
        }
        drawer.addView(aboutBtn)
        drawer.addView(socialFooter())
        root.addView(drawer)
        root.addView(filmBubble())

        setContentView(root)
        startGradientAnimation()
        refreshProfileList()
        fetchAnnouncement()
    }

    // Bubble bulat mengambang di dalam aplikasi: bisa digeser, klik membuka
    // pop-up Nonton Film Gratis. Posisi terakhir disimpan.
    private fun filmBubble(): FrameLayout {
        val prefs = getSharedPreferences("ui", Context.MODE_PRIVATE)
        val bubble = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(58), dp(58)).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                setMargins(0, 0, dp(16), dp(72))
            }
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#1D4ED8"), Color.parseColor("#0EA5E9"))
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(2), Color.parseColor("#7DD3FC"))
            }
            elevation = dp(10).toFloat()
            contentDescription = "Pengumuman"
            translationX = prefs.getFloat("bubble_tx", 0f)
            translationY = prefs.getFloat("bubble_ty", 0f)
        }
        bubble.addView(TextView(this).apply {
            text = "📣"; textSize = 24f; gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        })
        // Titik merah: tampil bila pengumuman belum dibaca
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#EF4444"))
                setStroke(dp(2), Color.WHITE)
            }
            layoutParams = FrameLayout.LayoutParams(dp(15), dp(15)).apply {
                gravity = Gravity.TOP or Gravity.END
                setMargins(0, dp(2), dp(2), 0)
            }
        }
        bubbleDot = dot
        bubble.addView(dot)
        // Tombol silang: menyembunyikan bubble hanya selama aplikasi ini
        // terbuka (tidak disimpan), jadi keluar lalu masuk lagi bubble
        // pengumuman muncul kembali.
        bubble.addView(TextView(this).apply {
            text = "✕"; textSize = 11f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#334155"))
                setStroke(dp(1), Color.WHITE)
            }
            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20)).apply {
                gravity = Gravity.TOP or Gravity.START
                setMargins(dp(1), dp(1), 0, 0)
            }
            contentDescription = "Sembunyikan pengumuman"
            isClickable = true
            setOnClickListener { bubble.visibility = View.GONE }
        })
        var downX = 0f; var downY = 0f; var startTx = 0f; var startTy = 0f; var moved = false
        bubble.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startTx = v.translationX; startTy = v.translationY; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (kotlin.math.abs(dx) > dp(8) || kotlin.math.abs(dy) > dp(8)) moved = true
                    if (moved) { v.translationX = startTx + dx; v.translationY = startTy + dy }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        prefs.edit().putFloat("bubble_tx", v.translationX)
                            .putFloat("bubble_ty", v.translationY).apply()
                    } else showAnnouncement()
                    true
                }
                else -> false
            }
        }
        return bubble
    }


    private fun fetchAnnouncement() {
        Thread {
            try {
                val conn = URL("https://raw.githubusercontent.com/henarimualimin/Apk-Multi-Manager-New/main/announcement.json")
                    .openConnection() as HttpURLConnection
                conn.connectTimeout = 8000; conn.readTimeout = 8000
                conn.setRequestProperty("Cache-Control", "no-cache")
                if (conn.responseCode == 200) {
                    val o = JSONObject(conn.inputStream.bufferedReader().readText())
                    if (o.optBoolean("active", true)) {
                        announceId = o.optString("id", announceId)
                        announceTitle = o.optString("title", announceTitle)
                        announceText = o.optString("text", announceText)
                        announceLink = o.optString("link", announceLink)
                        announceLinkText = o.optString("linkText", announceLinkText)
                    }
                }
            } catch (e: Exception) { /* offline / belum di-push: fallback bawaan */ }
            runOnUiThread {
                val seen = getSharedPreferences("ui", Context.MODE_PRIVATE)
                    .getString("announce_seen", "")
                bubbleDot?.visibility = if (seen == announceId) View.GONE else View.VISIBLE
            }
        }.start()
    }

    private fun showAnnouncement() {
        getSharedPreferences("ui", Context.MODE_PRIVATE).edit()
            .putString("announce_seen", announceId).apply()
        bubbleDot?.visibility = View.GONE
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#020617"))
            setPadding(dp(20), dp(18), dp(20), dp(14))
        }
        wrap.addView(TextView(this).apply {
            text = announceTitle; textSize = 19f; setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
        })
        wrap.addView(TextView(this).apply {
            text = announceText; textSize = 15f
            setTextColor(Color.parseColor("#E0F2FE"))
            gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(6))
        })
        val dialog = AlertDialog.Builder(this).setView(wrap).create()
        if (announceLink.isNotBlank()) wrap.addView(Button(this).apply {
            text = announceLinkText; textSize = 15f; setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#1D4ED8"), Color.parseColor("#0EA5E9")))
                .apply { cornerRadius = dp(14).toFloat() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50))
                .apply { setMargins(0, dp(10), 0, dp(8)) }
            minHeight = 0; minimumHeight = 0
            setOnClickListener {
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(announceLink))) }
                catch (e: Exception) { Toast.makeText(this@MainActivity,
                    "Tidak bisa membuka link", Toast.LENGTH_SHORT).show() }
            }
        })
        wrap.addView(Button(this).apply {
            text = "🎬  Nonton Film Gratis"; textSize = 15f; setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#7C2D12"), Color.parseColor("#EA580C")))
                .apply { cornerRadius = dp(14).toFloat() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50))
                .apply { setMargins(0, dp(2), 0, dp(8)) }
            minHeight = 0; minimumHeight = 0
            setOnClickListener { dialog.dismiss(); showFilmPopup() }
        })
        wrap.addView(Button(this).apply {
            text = "Tutup"; textSize = 14f; setTextColor(Color.parseColor("#BFDBFE"))
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
            minHeight = 0; minimumHeight = 0
            setOnClickListener { dialog.dismiss() }
        })
        dialog.show()
        fetchAnnouncement()
    }

    // Pop-up Nonton Film Gratis: gambar promo di dalam aplikasi + Join Bot.
    private fun showFilmPopup() {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#020617"))
            setPadding(dp(18), dp(16), dp(18), dp(14))
        }
        wrap.addView(TextView(this).apply {
            text = "🎬 Nonton Film Gratis"; textSize = 19f; setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
        })
        wrap.addView(TextView(this).apply {
            text = "Nonton disini lengkap\nAnime, film horror, film action, drakor,dracin ada semua"
            textSize = 13f; setTextColor(Color.parseColor("#BFDBFE"))
            gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(12))
        })
        val image = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(460))
            setBackgroundColor(Color.BLACK)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            contentDescription = "Nonton Film Gratis"
        }
        val resId = resources.getIdentifier("film_popup", "drawable", packageName)
        if (resId != 0) image.setImageResource(resId)
        wrap.addView(image)
        val joinBtn = Button(this).apply {
            text = "✈  Join Bot Nonton Film"; textSize = 15f; setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#0369A1"), Color.parseColor("#229ED9"))
            ).apply { cornerRadius = dp(14).toFloat() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50)
            ).apply { setMargins(0, dp(14), 0, dp(8)) }
            minHeight = 0; minimumHeight = 0
            setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://t.me/Nontonfilmbioskopbot")))
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "Tidak bisa membuka Telegram",
                        Toast.LENGTH_SHORT).show()
                }
            }
        }
        wrap.addView(joinBtn)
        val dialog = AlertDialog.Builder(this).setView(wrap).create()
        wrap.addView(Button(this).apply {
            text = "Tutup"; textSize = 14f; setTextColor(Color.parseColor("#BFDBFE"))
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
            minHeight = 0; minimumHeight = 0
            setOnClickListener { dialog.dismiss() }
        })
        dialog.show()
    }

    // Cek update sederhana: bandingkan tag release GitHub terbaru dengan versi
    // ini; bila lebih baru, tawarkan download APK Latest (install-over aman).
    private fun checkUpdateSimple() {
        Thread {
            try {
                val conn = URL(
                    "https://api.github.com/repos/henarimualimin/Apk-Multi-Manager-New/releases/latest"
                ).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000; conn.readTimeout = 8000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                if (conn.responseCode != 200) return@Thread
                val body = conn.inputStream.bufferedReader().readText()
                val tag = JSONObject(body).optString("tag_name").removePrefix("v").trim()
                fun parts(s: String) = s.split(".").map { it.filter { c -> c.isDigit() }
                    .toIntOrNull() ?: 0 }
                val latest = parts(tag); val current = parts("1.8.7")
                var newer = false
                for (i in 0 until maxOf(latest.size, current.size)) {
                    val a = latest.getOrElse(i) { 0 }; val b = current.getOrElse(i) { 0 }
                    if (a != b) { newer = a > b; break }
                }
                if (newer) runOnUiThread {
                    AlertDialog.Builder(this)
                        .setTitle("Update tersedia: v$tag")
                        .setMessage("Versi baru Multi AI WebView sudah rilis. " +
                            "Download lalu install menimpa versi lama, profil dan sesi login tetap aman.")
                        .setPositiveButton("Download Update") { _, _ ->
                            try {
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(
                                    "https://github.com/henarimualimin/Apk-Multi-Manager-New" +
                                    "/releases/latest/download/Multi-AI-WebView.apk")))
                            } catch (e: Exception) {}
                        }
                        .setNegativeButton("Nanti", null)
                        .show()
                }
            } catch (e: Exception) { /* diam saja bila offline */ }
        }.start()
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


    // ---------- Download media/file ----------
    // v1.8 tidak memasang DownloadListener sama sekali, jadi klik
    // simpan/download di situs (termasuk blob: dari Muse) tidak ditangani
    // apa pun dan file tidak pernah masuk HP. Sejak v1.8.1 semua jalur
    // download ditangani: http/https dengan cookie sesi profil ini,
    // blob: dibaca di halaman lalu dikirim per potongan ke aplikasi,
    // data: didekode, content: disalin. Hasilnya disimpan publik dan
    // didaftarkan ke MediaStore supaya video/gambar muncul di Galeri,
    // lengkap dengan notifikasi selesai yang bisa diketuk untuk membuka
    // file. Foldernya mengikuti koleksi MediaStore (v1.8.3): video ke
    // Movies, gambar ke Pictures, audio ke Music, file lain ke Download.
    // RELATIVE_PATH=Download ditolak untuk koleksi video/gambar/audio
    // ("Primary directory Download not allowed ... allowed directories
    // are [DCIM, Movies]"), jadi jangan disamakan lagi.
    //
    // v1.8.2: jalur blob v1.8.1 membaca ulang blob: dengan fetch() SETELAH
    // DownloadListener terpicu. Itu gagal "TypeError: Failed to fetch" di
    // Muse karena situs mencabut blob URL-nya (revokeObjectURL) sesaat
    // setelah klik download, jadi saat fetch jalan blob-nya sudah tidak
    // ada. Perbaikannya menangkap Blob-nya langsung: script document-start
    // di semua frame meng-hook URL.createObjectURL (Blob disimpan di
    // registry halaman, revoke ditunda) dan klik anchor download blob:
    // (termasuk a.click() programatis yang umum dipakai web app AI),
    // lalu Blob dikirim per potongan slice ke aplikasi saat itu juga,
    // sebelum sempat dicabut. DownloadListener tetap jadi jalur cadangan
    // dengan rantai registry -> XMLHttpRequest -> fetch -> FileReader.

    private class BlobSession(
        val file: File, var name: String, var mime: String,
        val out: FileOutputStream, val notifId: Int
    )

    /** Hasil simpan: Uri MediaStore (null di Android 8-9), folder tujuan
     *  yang ditampilkan ke pengguna, dan MIME efektif file-nya. */
    private data class SavedDownload(val uri: Uri?, val folder: String, val mime: String)

    /**
     * Jembatan JS khusus blob. Jalur DownloadListener hanya menerima id
     * yang didaftarkan aplikasi (begin). Jalur klik anchor di halaman
     * (beginAuto) membuat sesi sendiri, dibatasi laju supaya situs tidak
     * bisa membanjiri folder penyimpanan tanpa klik download yang wajar.
     */
    private inner class BlobBridge(private val tab: TabItem) {
        private fun startSession(id: String, name: String, mime: String): Boolean {
            synchronized(blobSessions) {
                return try {
                    val dir = File(cacheDir, "downloads").apply { mkdirs() }
                    val tmp = File(dir, "$id.part")
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    val base = name.ifBlank {
                        when {
                            mime.startsWith("video/") -> "video-$stamp"
                            mime.startsWith("image/") -> "gambar-$stamp"
                            mime.startsWith("audio/") -> "audio-$stamp"
                            else -> "download-$stamp"
                        }
                    }
                    val finalName = ensureExtension(sanitizeFileName(base), mime)
                    val notifId = downloadSeq.incrementAndGet()
                    blobSessions[id] = BlobSession(tmp, finalName, mime,
                        FileOutputStream(tmp), notifId)
                    notifyProgress(notifId, finalName, -1)
                    true
                } catch (e: Exception) { false }
            }
        }

        @JavascriptInterface
        fun begin(id: String, name: String, mime: String) {
            synchronized(blobSessions) { if (!pendingBlobIds.remove(id)) return }
            startSession(id, name, mime)
        }

        /** Dipanggil hook klik anchor download blob: di halaman. */
        @JavascriptInterface
        fun beginAuto(name: String, mime: String): String {
            val now = System.currentTimeMillis()
            synchronized(blobSessions) {
                autoDownloadTimes.removeAll { now - it > 10000 }
                if (autoDownloadTimes.size >= 5) return ""
                autoDownloadTimes.add(now)
            }
            ensureNotifyPermission()
            // Android 8-9 saja yang butuh izin penyimpanan untuk folder
            // folder publik. Android 10+ (termasuk Poco M3) memakai
            // MediaStore dan TIDAK butuh izin penyimpanan sama sekali,
            // jadi kegagalan fetch blob bukan soal izin.
            if (Build.VERSION.SDK_INT < 29 &&
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                    PackageManager.PERMISSION_GRANTED) {
                runOnUiThread {
                    try {
                        requestPermissions(
                            arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 78)
                    } catch (e: Exception) {}
                }
                toastUi("Izinkan penyimpanan dulu, lalu ulangi download-nya")
                return ""
            }
            val id = UUID.randomUUID().toString()
            if (!startSession(id, name, mime)) return ""
            val finalName = synchronized(blobSessions) { blobSessions[id]?.name } ?: name
            toastUi("Mengunduh $finalName …")
            return id
        }

        @JavascriptInterface
        fun chunk(id: String, base64: String) {
            synchronized(blobSessions) {
                val sess = blobSessions[id] ?: return
                try { sess.out.write(Base64.decode(base64, Base64.DEFAULT)) }
                catch (e: Exception) { /* potongan rusak: end akan gagal */ }
            }
        }

        @JavascriptInterface
        fun end(id: String) {
            val sess = synchronized(blobSessions) { blobSessions.remove(id) } ?: return
            Thread {
                try {
                    sess.out.flush(); sess.out.close()
                    if (sess.file.length() == 0L) throw Exception("file kosong")
                    val saved = saveToDownloads(sess.file, sess.name, sess.mime)
                    notifyDone(sess.notifId, sess.name, saved.mime, saved.uri, saved.folder)
                    toastUi("Tersimpan di ${saved.folder}: ${sess.name}")
                } catch (e: Exception) {
                    // Kegagalan tahap simpan dibedakan jelas dari kegagalan
                    // membaca blob di halaman, supaya tidak menyamar.
                    notifyError(sess.notifId, sess.name)
                    toastUi("Download gagal saat menyimpan file: ${e.message}")
                } finally { sess.file.delete() }
            }.start()
        }

        @JavascriptInterface
        fun fail(id: String, message: String) {
            synchronized(blobSessions) {
                pendingBlobIds.remove(id)
                blobSessions.remove(id)?.let {
                    try { it.out.close() } catch (e: Exception) {}
                    it.file.delete()
                    notifyError(it.notifId, it.name)
                }
            }
            // Pesan jelas, bukan error mentah browser.
            val clear = when {
                message.contains("Failed to fetch", ignoreCase = true) ||
                message.contains("blob", ignoreCase = true) ->
                    "file dari situs sudah dicabut sebelum sempat dibaca. " +
                    "Klik download lagi di situsnya, file-nya ditangkap langsung saat klik."
                else -> message
            }
            toastUi("Download gagal: $clear")
        }
    }

    private fun toastUi(msg: String) = runOnUiThread {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    private fun ensureNotifyPermission() {
        // Hanya Android 13+. Ditolak pun download tetap jalan, hanya
        // notifikasi progres/selesai yang tidak tampil.
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED) {
            runOnUiThread {
                try {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 77)
                } catch (e: Exception) {}
            }
        }
    }

    private fun notifyManager(): NotificationManager {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel("downloads") == null) {
            nm.createNotificationChannel(NotificationChannel(
                "downloads", "Download", NotificationManager.IMPORTANCE_LOW))
        }
        return nm
    }

    private fun notifyProgress(id: Int, name: String, percent: Int) {
        try {
            val b = Notification.Builder(this, "downloads")
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Mengunduh $name")
                .setContentText(if (percent >= 0) "$percent%" else "Mengunduh…")
                .setOngoing(true).setOnlyAlertOnce(true)
            if (percent >= 0) b.setProgress(100, percent, false)
            else b.setProgress(0, 0, true)
            notifyManager().notify(id, b.build())
        } catch (e: Exception) {}
    }

    private fun notifyDone(id: Int, name: String, mime: String, uri: Uri?, folder: String) {
        try {
            val b = Notification.Builder(this, "downloads")
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("Download selesai")
                .setContentText("$name · folder $folder")
                .setAutoCancel(true)
            if (uri != null && uri.scheme == "content") {
                val open = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime.ifEmpty { "*/*" })
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                b.setContentIntent(PendingIntent.getActivity(this, id, open,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
            notifyManager().notify(id, b.build())
        } catch (e: Exception) {}
    }

    private fun notifyError(id: Int, name: String) {
        try {
            notifyManager().notify(id, Notification.Builder(this, "downloads")
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle("Download gagal")
                .setContentText(name).setAutoCancel(true).build())
        } catch (e: Exception) {}
    }

    private fun sanitizeFileName(raw: String): String {
        var name = raw.trim().replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
        if (name.isEmpty() || name == "." || name == "..") name = "download"
        if (name.length > 120) {
            val dot = name.lastIndexOf('.')
            name = if (dot > 0) name.substring(0, 110) + name.substring(dot)
                   else name.substring(0, 120)
        }
        return name
    }

    private fun extensionForMime(mime: String): String {
        val m = mime.substringBefore(';').trim().lowercase(Locale.US)
        return when (m) {
            "video/mp4" -> "mp4"; "video/webm" -> "webm"; "video/quicktime" -> "mov"
            "image/jpeg" -> "jpg"; "image/png" -> "png"; "image/webp" -> "webp"
            "image/gif" -> "gif"; "audio/mpeg" -> "mp3"; "audio/wav", "audio/x-wav" -> "wav"
            "application/pdf" -> "pdf"; "application/zip" -> "zip"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(m) ?: ""
        }
    }

    private fun ensureExtension(name: String, mime: String): String {
        if (name.contains('.') && !name.endsWith('.')) return name
        val ext = extensionForMime(mime)
        return if (ext.isEmpty()) name else "${name.removeSuffix(".")}.$ext"
    }

    private fun fileNameFromDisposition(disposition: String?): String? {
        if (disposition.isNullOrEmpty()) return null
        Regex("filename\\*=(?:UTF-8'')?([^;]+)", RegexOption.IGNORE_CASE)
            .find(disposition)?.let {
                return try { URLDecoder.decode(it.groupValues[1].trim().trim('"'), "UTF-8") }
                       catch (e: Exception) { it.groupValues[1].trim().trim('"') }
            }
        Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE)
            .find(disposition)?.let { return it.groupValues[1].trim() }
        return null
    }

    private fun guessDownloadName(url: String, disposition: String?, mime: String?): String {
        val fromDisp = fileNameFromDisposition(disposition)
        if (!fromDisp.isNullOrEmpty()) return ensureExtension(sanitizeFileName(fromDisp), mime ?: "")
        val guessed = try { URLUtil.guessFileName(url, disposition, mime) } catch (e: Exception) { "" }
        val usable = guessed.isNotEmpty() && !guessed.startsWith("blob") &&
            guessed != "downloadfile.bin" && guessed.contains('.')
        if (usable) return ensureExtension(sanitizeFileName(guessed), mime ?: "")
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val kind = when {
            (mime ?: "").startsWith("video/") -> "video"
            (mime ?: "").startsWith("image/") -> "gambar"
            (mime ?: "").startsWith("audio/") -> "audio"
            else -> "download"
        }
        return ensureExtension("$kind-$stamp", mime ?: "")
    }

    /** Cookie milik profil ini (bukan profil lain) untuk URL tujuan. */
    private fun cookieFor(tab: TabItem, url: String): String? {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            try {
                ProfileStore.getInstance().getProfile("tab_${tab.id}")
                    ?.cookieManager?.getCookie(url)?.let { return it }
            } catch (e: Exception) {}
        }
        return try { CookieManager.getInstance().getCookie(url) } catch (e: Exception) { null }
    }

    /**
     * Hook blob yang dipasang sejak document-start di semua frame:
     * simpan Blob tiap URL.createObjectURL, tunda revokeObjectURL, dan
     * tangkap klik anchor download blob: (klik pengguna maupun
     * a.click() programatis) untuk mengirim Blob-nya langsung ke
     * aplikasi per potongan slice, sebelum situs mencabut blob URL-nya.
     * Inilah yang memperbaiki "Failed to fetch" saat download video Muse.
     */
    private val blobHookJs = """
        (function(){
          if (window.__mwHook) return; window.__mwHook = true;
          var blobs = {}; var order = [];
          window.__mwBlobs = blobs;
          try {
            var origCreate = URL.createObjectURL.bind(URL);
            URL.createObjectURL = function(o){
              var u = origCreate(o);
              try {
                if (o instanceof Blob) {
                  blobs[u] = o; order.push(u);
                  while (order.length > 20) {
                    var old = order.shift();
                    if (old !== u) delete blobs[old];
                  }
                }
              } catch(e){}
              return u;
            };
            var origRevoke = URL.revokeObjectURL.bind(URL);
            URL.revokeObjectURL = function(u){
              // Jangan cabut sekarang: download listener aplikasi membaca
              // sesudah klik. Registry tetap memegang Blob-nya; pencabutan
              // asli ditunda semenit supaya tidak bocor selamanya.
              setTimeout(function(){ try { origRevoke(u); } catch(e){} }, 60000);
            };
          } catch(e){}
          function sendBytes(id, buf){
            var bytes = new Uint8Array(buf); var s = '';
            for (var j = 0; j < bytes.length; j += 8192) {
              s += String.fromCharCode.apply(null, bytes.subarray(j, j + 8192));
            }
            AndroidDownloader.chunk(id, btoa(s));
          }
          function streamBlob(b, name, existingId){
            var id = existingId || AndroidDownloader.beginAuto(name || '', b.type || '');
            if (!id) return;
            var CH = 393216; var off = 0;
            function next(){
              if (off >= b.size) { AndroidDownloader.end(id); return; }
              var slice = b.slice(off, Math.min(off + CH, b.size)); off += CH;
              if (slice.arrayBuffer) {
                slice.arrayBuffer().then(function(buf){ sendBytes(id, buf); next(); })
                .catch(function(e){ readSlice(slice, e); });
              } else readSlice(slice, null);
            }
            function readSlice(slice, firstErr){
              var fr = new FileReader();
              fr.onload = function(){ sendBytes(id, fr.result); next(); };
              fr.onerror = function(){
                AndroidDownloader.fail(id, '' + (fr.error || firstErr || 'gagal membaca blob'));
              };
              fr.readAsArrayBuffer(slice);
            }
            next();
          }
          window.__mwStreamBlob = streamBlob;
          function tryIntercept(a){
            try {
              if (!a || !a.href || a.href.indexOf('blob:') !== 0) return false;
              var b = blobs[a.href];
              if (!b) return false; // biar jalur cadangan native yang menangani
              streamBlob(b, a.getAttribute('download') || '', null);
              return true;
            } catch(e){ return false; }
          }
          try {
            var origClick = HTMLAnchorElement.prototype.click;
            HTMLAnchorElement.prototype.click = function(){
              if (this.hasAttribute && this.hasAttribute('download') &&
                  tryIntercept(this)) return;
              return origClick.apply(this, arguments);
            };
          } catch(e){}
          try {
            document.addEventListener('click', function(ev){
              var a = (ev.target && ev.target.closest)
                ? ev.target.closest('a[download]') : null;
              if (a && tryIntercept(a)) {
                ev.preventDefault(); ev.stopPropagation();
              }
            }, true);
          } catch(e){}
        })();
    """.trimIndent()

    /** Pasang penanganan download + tahan-lama simpan gambar ke WebView. */
    @SuppressLint("SetJavaScriptEnabled")
    private fun setupDownloads(view: WebView, tab: TabItem) {
        view.addJavascriptInterface(BlobBridge(tab), "AndroidDownloader")
        // Hook blob sejak document-start di semua frame (termasuk iframe
        // beda origin tempat blob dibuat). WebView lama yang tidak
        // mendukung: hook yang sama disuntik di onPageFinished.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                WebViewCompat.addDocumentStartJavaScript(view, blobHookJs, setOf("*"))
            } catch (e: Exception) {}
        }
        view.setDownloadListener { url, userAgent, disposition, mime, _ ->
            handleDownload(tab, view, url, userAgent, disposition, mime)
        }
        view.setOnLongClickListener {
            val hit = view.hitTestResult
            val extra = hit.extra
            if ((hit.type == WebView.HitTestResult.IMAGE_TYPE ||
                 hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) &&
                !extra.isNullOrEmpty()) {
                AlertDialog.Builder(this)
                    .setTitle("Gambar")
                    .setItems(arrayOf("Simpan gambar ke Pictures", "Buka gambar")) { _, which ->
                        if (which == 0) handleDownload(tab, view, extra,
                            view.settings.userAgentString, null, null)
                        else view.loadUrl(extra)
                    }.show()
                true
            } else false
        }
    }

    private fun handleDownload(tab: TabItem, view: WebView, url: String,
                               userAgent: String?, disposition: String?, mime: String?) {
        ensureNotifyPermission()
        if (Build.VERSION.SDK_INT < 29 &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                PackageManager.PERMISSION_GRANTED) {
            try { requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 78) }
            catch (e: Exception) {}
            toastUi("Izinkan penyimpanan dulu, lalu ulangi download-nya")
            return
        }
        val name = guessDownloadName(url, disposition, mime)
        when {
            url.startsWith("blob:") -> downloadBlob(view, url, name, mime ?: "")
            url.startsWith("data:") -> Thread {
                val id = downloadSeq.incrementAndGet()
                try {
                    notifyProgress(id, name, -1)
                    val comma = url.indexOf(',')
                    if (comma < 0) throw Exception("data URL tidak valid")
                    val header = url.substring(5, comma)
                    val realMime = header.substringBefore(';')
                        .ifEmpty { mime ?: "application/octet-stream" }
                    val payload = url.substring(comma + 1)
                    val bytes = if (header.contains("base64"))
                        Base64.decode(payload, Base64.DEFAULT)
                    else URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
                    val dir = File(cacheDir, "downloads").apply { mkdirs() }
                    val tmp = File(dir, "data-${System.nanoTime()}.part")
                    tmp.writeBytes(bytes)
                    val finalName = ensureExtension(name, realMime)
                    val saved = saveToDownloads(tmp, finalName, realMime)
                    tmp.delete()
                    notifyDone(id, finalName, saved.mime, saved.uri, saved.folder)
                    toastUi("Tersimpan di ${saved.folder}: $finalName")
                } catch (e: Exception) {
                    notifyError(id, name); toastUi("Download gagal: ${e.message}")
                }
            }.start()
            url.startsWith("http://") || url.startsWith("https://") ->
                downloadHttp(tab, view.url, url, userAgent, name, mime ?: "")
            url.startsWith("content://") -> Thread {
                val id = downloadSeq.incrementAndGet()
                try {
                    notifyProgress(id, name, -1)
                    val realMime = contentResolver.getType(Uri.parse(url)) ?: mime ?: ""
                    val dir = File(cacheDir, "downloads").apply { mkdirs() }
                    val tmp = File(dir, "content-${System.nanoTime()}.part")
                    val input = contentResolver.openInputStream(Uri.parse(url))
                        ?: throw Exception("tidak bisa membaca file")
                    input.use { ins -> FileOutputStream(tmp).use { ins.copyTo(it) } }
                    val finalName = ensureExtension(name, realMime)
                    val saved = saveToDownloads(tmp, finalName, realMime)
                    tmp.delete()
                    notifyDone(id, finalName, saved.mime, saved.uri, saved.folder)
                    toastUi("Tersimpan di ${saved.folder}: $finalName")
                } catch (e: Exception) {
                    notifyError(id, name); toastUi("Download gagal: ${e.message}")
                }
            }.start()
            else -> toastUi("Jenis download ini belum didukung: ${url.take(40)}")
        }
    }

    /**
     * Jalur cadangan blob: (DownloadListener/shouldOverrideUrlLoading).
     * Rantai bacanya: Blob di registry hook -> XMLHttpRequest -> fetch.
     * fetch sendirian gagal "Failed to fetch" kalau situs sudah mencabut
     * blob URL-nya; registry hook memegang Blob aslinya jadi tetap bisa
     * dibaca, dan XHR sering berhasil di WebView saat fetch blob gagal.
     * Pengiriman per potongan slice + FileReader sebagai cadangan baca.
     */
    private fun downloadBlob(view: WebView, blobUrl: String, name: String, mime: String) {
        val id = UUID.randomUUID().toString()
        synchronized(blobSessions) { pendingBlobIds.add(id) }
        toastUi("Mengunduh $name …")
        val js = """
            (function(){
              var id=${JSONObject.quote(id)};
              var url=${JSONObject.quote(blobUrl)};
              var name=${JSONObject.quote(name)};
              var mime=${JSONObject.quote(mime)};
              function stream(b){
                if (!b) { failAll('blob kosong'); return; }
                if (window.__mwStreamBlob) {
                  AndroidDownloader.begin(id, name, b.type || mime);
                  window.__mwStreamBlob(b, name, id);
                  return;
                }
                AndroidDownloader.begin(id, name, b.type || mime);
                var CH=393216; var off=0;
                function send(buf){
                  var bytes=new Uint8Array(buf); var s='';
                  for(var j=0;j<bytes.length;j+=8192){
                    s+=String.fromCharCode.apply(null, bytes.subarray(j,j+8192));
                  }
                  AndroidDownloader.chunk(id, btoa(s));
                }
                function next(){
                  if(off>=b.size){ AndroidDownloader.end(id); return; }
                  var slice=b.slice(off, Math.min(off+CH,b.size)); off+=CH;
                  var fr=new FileReader();
                  fr.onload=function(){ send(fr.result); next(); };
                  fr.onerror=function(){ AndroidDownloader.fail(id, ''+(fr.error||'gagal membaca blob')); };
                  fr.readAsArrayBuffer(slice);
                }
                next();
              }
              function failAll(msg){ AndroidDownloader.fail(id, msg); }
              function viaFetch(){
                fetch(url).then(function(r){ return r.blob(); }).then(stream)
                .catch(function(e){ failAll(''+e); });
              }
              function viaXhr(){
                try {
                  var x=new XMLHttpRequest();
                  x.open('GET', url, true);
                  x.responseType='blob';
                  x.onload=function(){
                    if (x.response) stream(x.response); else viaFetch();
                  };
                  x.onerror=function(){ viaFetch(); };
                  x.send();
                } catch(e){ viaFetch(); }
              }
              var reg = window.__mwBlobs && window.__mwBlobs[url];
              if (reg) stream(reg); else viaXhr();
            })();
        """.trimIndent()
        view.evaluateJavascript(js, null)
    }

    private fun downloadHttp(tab: TabItem, referer: String?, startUrl: String,
                             userAgent: String?, startName: String, startMime: String) {
        val notifId = downloadSeq.incrementAndGet()
        toastUi("Mengunduh $startName …")
        Thread {
            var tmp: File? = null
            try {
                notifyProgress(notifId, startName, -1)
                var url = startUrl
                var name = startName
                var mime = startMime
                var conn: HttpURLConnection? = null
                var redirects = 0
                while (true) {
                    val px = parseProxy(tab.proxy)
                    conn = if (px != null) {
                        if (px.user.isNotEmpty()) {
                            Authenticator.setDefault(object : Authenticator() {
                                override fun getPasswordAuthentication(): PasswordAuthentication? =
                                    if (requestorType == RequestorType.PROXY &&
                                        requestingHost.equals(px.host, ignoreCase = true))
                                        PasswordAuthentication(px.user, px.pass.toCharArray())
                                    else null
                            })
                        }
                        URL(url).openConnection(
                            Proxy(Proxy.Type.HTTP, InetSocketAddress(px.host, px.port)))
                            as HttpURLConnection
                    } else URL(url).openConnection() as HttpURLConnection
                    conn.instanceFollowRedirects = false
                    conn.connectTimeout = 30000
                    conn.readTimeout = 60000
                    conn.setRequestProperty("User-Agent",
                        userAgent ?: "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 Chrome Mobile Safari/537.36")
                    conn.setRequestProperty("Accept", "*/*")
                    if (!referer.isNullOrEmpty())
                        conn.setRequestProperty("Referer", referer)
                    cookieFor(tab, url)?.let { conn.setRequestProperty("Cookie", it) }
                    val code = conn.responseCode
                    if (code in intArrayOf(301, 302, 303, 307, 308)) {
                        val loc = conn.getHeaderField("Location")
                            ?: throw Exception("redirect tanpa tujuan")
                        conn.disconnect()
                        if (++redirects > 8) throw Exception("terlalu banyak redirect")
                        url = URL(URL(url), loc).toString()
                        continue
                    }
                    if (code !in 200..299) throw Exception("server menjawab $code")
                    break
                }
                val c = conn!!
                val respMime = c.contentType?.substringBefore(';')?.trim() ?: ""
                if (respMime.isNotEmpty() && respMime != "application/octet-stream")
                    mime = respMime
                fileNameFromDisposition(c.getHeaderField("Content-Disposition"))?.let {
                    name = ensureExtension(sanitizeFileName(it), mime)
                }
                name = ensureExtension(name, mime)
                val total = c.contentLengthLong
                val dir = File(cacheDir, "downloads").apply { mkdirs() }
                tmp = File(dir, "http-${System.nanoTime()}.part")
                var done = 0L
                var lastPercent = -1
                c.inputStream.use { ins ->
                    FileOutputStream(tmp).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = ins.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n); done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct != lastPercent) {
                                    lastPercent = pct
                                    notifyProgress(notifId, name, pct)
                                }
                            }
                        }
                    }
                }
                c.disconnect()
                if (done == 0L) throw Exception("file kosong dari server")
                val saved = saveToDownloads(tmp, name, mime)
                notifyDone(notifId, name, saved.mime, saved.uri, saved.folder)
                toastUi("Tersimpan di ${saved.folder}: $name")
            } catch (e: Exception) {
                notifyError(notifId, startName)
                toastUi("Download gagal: ${e.message}")
            } finally { tmp?.delete() }
        }.start()
    }

    /**
     * Simpan file hasil download ke folder publik yang sesuai jenisnya.
     *
     * Android 10+: koleksi MediaStore dan RELATIVE_PATH harus sepasang —
     * video ke koleksi Video + Movies, gambar ke Images + Pictures,
     * audio ke Audio + Music, file lain ke Downloads + Download.
     * Memaksa RELATIVE_PATH=Download untuk koleksi video ditolak Android
     * ("Primary directory Download not allowed for
     * content://media/external/video/media; allowed directories are
     * [DCIM, Movies]") — itu error v1.8.2 saat menyimpan video Muse.
     * Video/gambar yang terdaftar di koleksinya langsung muncul di Galeri.
     *
     * Android 8-9: folder publik yang sama (Movies/Pictures/Music/
     * Download) + pindai media supaya muncul di Galeri.
     */
    private fun saveToDownloads(src: File, name: String, mime: String): SavedDownload {
        var realMime = mime.substringBefore(';').trim().lowercase(Locale.US)
        // MIME kosong/generik: tebak dari ekstensi nama file, supaya
        // mis. video .mp4 tanpa MIME tetap masuk koleksi Video/Movies,
        // bukan jatuh ke Downloads.
        if (realMime.isEmpty() || realMime == "application/octet-stream") {
            val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
            if (ext.isNotEmpty()) {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                    ?.let { realMime = it }
            }
        }
        if (realMime.isEmpty()) realMime = "application/octet-stream"

        // Folder tujuan per jenis file. Nilai Environment.DIRECTORY_*
        // adalah nama folder publiknya ("Movies", "Pictures", "Music",
        // "Download"), sekaligus label yang ditampilkan ke pengguna.
        val folder = when {
            realMime.startsWith("video/") -> Environment.DIRECTORY_MOVIES
            realMime.startsWith("image/") -> Environment.DIRECTORY_PICTURES
            realMime.startsWith("audio/") -> Environment.DIRECTORY_MUSIC
            else -> Environment.DIRECTORY_DOWNLOADS
        }

        if (Build.VERSION.SDK_INT >= 29) {
            val collection = when {
                realMime.startsWith("video/") -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                realMime.startsWith("image/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                realMime.startsWith("audio/") -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, realMime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(collection, values)
                ?: throw Exception("MediaStore menolak file")
            try {
                val out = contentResolver.openOutputStream(uri)
                    ?: throw Exception("tidak bisa menulis file")
                out.use { o -> FileInputStream(src).use { it.copyTo(o) } }
                values.clear(); values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
            } catch (e: Exception) {
                try { contentResolver.delete(uri, null, null) } catch (x: Exception) {}
                throw e
            }
            return SavedDownload(uri, folder, realMime)
        }
        // Android 8-9: folder publik per jenis + pindai media untuk Galeri.
        val dir = Environment.getExternalStoragePublicDirectory(folder)
        dir.mkdirs()
        var dest = File(dir, name)
        var i = 1
        while (dest.exists()) {
            val dot = name.lastIndexOf('.')
            dest = if (dot > 0) File(dir, "${name.substring(0, dot)} ($i)${name.substring(dot)}")
                   else File(dir, "$name ($i)")
            i++
        }
        FileInputStream(src).use { ins -> FileOutputStream(dest).use { ins.copyTo(it) } }
        MediaScannerConnection.scanFile(this, arrayOf(dest.absolutePath),
            arrayOf(realMime), null)
        return SavedDownload(null, folder, realMime)
    }

    // ---------- Upload file dari WebView ----------
    /**
     * Situs menekan input type=file. Di v1.8.3 tidak ada onShowFileChooser
     * sama sekali, jadi tombol upload/lampiran di situs tidak membuka
     * apa-apa. Di sini pilihan file dibuka untuk SEMUA bentuk file:
     * gambar, video, audio, dokumen, zip, dan tipe lain apa pun.
     * Accept types dari situs dihormati sebagai filter picker, tetapi tidak
     * pernah dipersempit dari yang situs minta; tanpa accept = semua file.
     */
    private fun showFileChooser(
        callback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams?
    ): Boolean {
        // Chooser lama yang belum selesai dibatalkan dengan benar dulu,
        // supaya input file di situs tidak menggantung.
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = callback
        pendingFileParams = params
        pendingCameraFiles.clear()
        // Izin penyimpanan hanya relevan di Android lama. Android 13+
        // memakai photo picker/SAF tanpa izin media; Android 10-12 picker
        // sistem juga bekerja tanpa izin, tetapi Rogi mengizinkan meminta
        // izin penyimpanan, jadi di Android <= 12 izin baca diminta sekali
        // di depan. Ditolak pun chooser tetap dibuka (picker tetap bisa
        // memilih file lewat SAF/galeri), upload tidak digagalkan izin.
        if (Build.VERSION.SDK_INT <= 32 &&
            checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) !=
                PackageManager.PERMISSION_GRANTED) {
            try {
                requestPermissions(
                    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 79)
                return true
            } catch (e: Exception) { /* lanjut buka chooser tanpa izin */ }
        }
        launchFileChooser()
        return true
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // Hasil izin penyimpanan untuk upload: apa pun jawabannya, chooser
        // tetap dibuka. Picker sistem tidak bergantung pada izin ini.
        if (requestCode == 79 && pendingFileCallback != null) launchFileChooser()
    }

    /** Normalisasi accept types situs menjadi daftar MIME picker. */
    private fun acceptMimes(params: WebChromeClient.FileChooserParams?): List<String> {
        val raw = params?.acceptTypes?.toList().orEmpty()
            .flatMap { it.split(",") }
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        if (raw.isEmpty() || raw.any { it == "*/*" || it == "*" }) return listOf("*/*")
        val mimes = mutableListOf<String>()
        for (item in raw) {
            when {
                item.contains("/") -> mimes.add(item)
                item.startsWith(".") -> {
                    val ext = item.removePrefix(".")
                    MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                        ?.let { mimes.add(it) }
                }
                else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(item)
                    ?.let { mimes.add(it) }
            }
        }
        // Accept yang tidak dikenal sama sekali (ekstensi langka) tidak
        // boleh mengunci pengguna: buka semua file, situs yang memvalidasi.
        return if (mimes.isEmpty()) listOf("*/*") else mimes.distinct()
    }

    private fun launchFileChooser() {
        val params = pendingFileParams
        val mimes = acceptMimes(params)
        val multiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        // Tipe utama intent: satu keluarga (image/*, video/*, audio/*) bila
        // semua accept sekeluarga, selain itu */* dengan EXTRA_MIME_TYPES.
        val families = mimes.map { it.substringBefore("/") }.distinct()
        val mainType = when {
            mimes == listOf("*/*") -> "*/*"
            families.size == 1 && families[0] != "*" -> "${families[0]}/*"
            else -> "*/*"
        }
        fun pickerIntent(action: String): Intent = Intent(action).apply {
            type = mainType
            if (action == Intent.ACTION_OPEN_DOCUMENT)
                addCategory(Intent.CATEGORY_OPENABLE)
            if (mimes != listOf("*/*") && mimes != listOf(mainType))
                putExtra(Intent.EXTRA_MIME_TYPES, mimes.toTypedArray())
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        // Intent galeri bawaan: ACTION_PICK langsung ke koleksi MediaStore.
        // Inilah intent yang ditangani Galeri MIUI/Poco, Google Photos, dan
        // galeri bawaan Android lain. Di v1.8.4 galeri hanya dititipkan
        // sebagai EXTRA_INITIAL_INTENTS di chooser ACTION_OPEN_DOCUMENT,
        // dan chooser MIUI mengabaikannya: yang muncul cuma File/folder
        // dan ZArchiver, galeri bawaan tidak terdeteksi sama sekali.
        fun galleryIntent(kind: String): Intent {
            val (uri, type) = when (kind) {
                "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "video/*"
                "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to "audio/*"
                else -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "image/*"
            }
            return Intent(Intent.ACTION_PICK).apply {
                setDataAndType(uri, type)
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        // Cadangan galeri bila ACTION_PICK tidak ada yang menangani:
        // ACTION_GET_CONTENT bertipe media murni (image/* dsb.), bukan */*,
        // supaya aplikasi galeri ikut terdeteksi, bukan cuma file manager.
        fun mediaContentIntent(type: String): Intent =
            Intent(Intent.ACTION_GET_CONTENT).apply {
                this.type = type
                addCategory(Intent.CATEGORY_OPENABLE)
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        val wantsImage = mimes.any { it == "*/*" || it.startsWith("image/") }
        val wantsVideo = mimes.any { it == "*/*" || it.startsWith("video/") }
        val wantsAudio = mimes.any { it == "*/*" || it.startsWith("audio/") }
        // Pemilih sumber di DALAM aplikasi, bukan chooser sistem: pilihan
        // Galeri/Foto bawaan selalu tampil sebagai pilihan pertama dan
        // tidak bergantung pada chooser MIUI yang menyembunyikannya.
        // Setiap pilihan meluncurkan intent-nya sendiri secara langsung.
        val options = mutableListOf<Pair<String, Pair<Intent, Intent?>>>()
        if (wantsImage) options.add(
            "🖼️ Galeri / Foto bawaan" to
                (galleryIntent("image") to mediaContentIntent("image/*")))
        if (wantsVideo) options.add(
            "🎬 Galeri / Video bawaan" to
                (galleryIntent("video") to mediaContentIntent("video/*")))
        if (wantsAudio) options.add(
            "🎵 Audio / Musik" to
                (galleryIntent("audio") to mediaContentIntent("audio/*")))
        options.add(
            "📁 File Manager / Semua file" to
                (pickerIntent(Intent.ACTION_OPEN_DOCUMENT) to
                    pickerIntent(Intent.ACTION_GET_CONTENT)))
        if (wantsImage) cameraCaptureIntent(video = false)?.let {
            options.add("📷 Kamera foto" to (it to null))
        }
        if (wantsVideo) cameraCaptureIntent(video = true)?.let {
            options.add("📹 Kamera video" to (it to null))
        }
        if (mimes.any { it.startsWith("audio/") }) {
            try {
                options.add("🎙️ Rekam audio" to
                    (Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION) to null))
            } catch (e: Exception) {}
        }
        if (options.size == 1) {
            launchUploadIntent(options[0].second.first, options[0].second.second)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Upload dari mana?")
            .setItems(options.map { it.first }.toTypedArray()) { _, which ->
                val chosen = options[which].second
                launchUploadIntent(chosen.first, chosen.second)
            }
            .setOnCancelListener {
                // Batal memilih sumber: callback wajib dijawab null supaya
                // tombol upload di situs bisa ditekan lagi.
                pendingFileCallback?.onReceiveValue(null)
                pendingFileCallback = null
                pendingFileParams = null
                pendingCameraFiles.clear()
            }
            .show()
    }

    /** Luncurkan intent pilihan upload; gagal -> cadangan -> batal bersih. */
    private fun launchUploadIntent(intent: Intent, fallback: Intent?) {
        try {
            startActivityForResult(intent, 1001)
        } catch (e: Exception) {
            if (fallback != null) {
                try {
                    startActivityForResult(fallback, 1001)
                    return
                } catch (e2: Exception) {}
            }
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            pendingFileParams = null
            pendingCameraFiles.clear()
            toastUi("Tidak ada aplikasi pemilih file di HP ini")
        }
    }

    /** Intent kamera (foto/video) menulis ke file cache lewat provider. */
    private fun cameraCaptureIntent(video: Boolean): Intent? {
        return try {
            val dir = File(cacheDir, "camera_uploads").apply { mkdirs() }
            val ext = if (video) "mp4" else "jpg"
            val file = File(dir, "upload-${System.currentTimeMillis()}.$ext")
            val uri = Uri.parse(
                "content://com.rogi.multiwebview.fileprovider/${file.name}")
            pendingCameraFiles.add(file to uri)
            Intent(if (video) MediaStore.ACTION_VIDEO_CAPTURE
                   else MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                // ClipData + grant supaya izin URI diteruskan chooser
                // ke aplikasi kamera yang dipilih pengguna.
                clipData = ClipData.newUri(contentResolver, "upload", uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (e: Exception) { null }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 1001) return
        val callback = pendingFileCallback ?: return
        val multiple = pendingFileParams?.mode ==
            WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        pendingFileCallback = null
        pendingFileParams = null
        val cameraFiles = pendingCameraFiles.toList()
        pendingCameraFiles.clear()

        val uris = mutableListOf<Uri>()
        if (resultCode == Activity.RESULT_OK) {
            val clip = data?.clipData
            if (clip != null) {
                for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uris.add(it) }
            }
            if (uris.isEmpty()) data?.data?.let { uris.add(it) }
            if (uris.isEmpty()) data?.dataString?.let {
                try { uris.add(Uri.parse(it)) } catch (e: Exception) {}
            }
            // Kamera sering kembali tanpa data; file jepretannya yang dipakai.
            if (uris.isEmpty()) {
                cameraFiles.firstOrNull { it.first.exists() && it.first.length() > 0 }
                    ?.let { uris.add(it.second) }
            }
        }
        // File kamera kosong (pengguna batal/tidak jadi memotret) dibersihkan.
        for ((f, u) in cameraFiles) {
            if (u !in uris && f.exists() && f.length() == 0L) {
                try { f.delete() } catch (e: Exception) {}
            }
        }
        if (uris.isEmpty()) {
            // Batal: callback wajib dijawab null supaya input file situs
            // bisa ditekan lagi, bukan menggantung selamanya.
            callback.onReceiveValue(null)
            return
        }
        // Izin baca URI dari picker dipertahankan selama aplikasi hidup;
        // WebView membaca file lewat URI content:// ini saat upload.
        for (uri in uris) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) { /* galeri/kamera: grant sementara cukup */ }
        }
        val result = if (multiple) uris.distinct() else listOf(uris.first())
        callback.onReceiveValue(result.toTypedArray())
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
            // Upload lampiran: WebView boleh membaca URI content:// hasil
            // pilihan file pengguna (galeri/file manager/kamera).
            allowFileAccess = true
            allowContentAccess = true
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
                if (url.startsWith("blob:") || url.startsWith("data:")) {
                    handleDownload(tab, view, url, view.settings.userAgentString, null, null)
                    return true
                }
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
                // Cadangan hook blob untuk WebView tanpa document-start
                // script; guard __mwHook mencegah pemasangan ganda.
                try { view.evaluateJavascript(blobHookJs, null) } catch (e: Exception) {}
            }
            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                if (tab.id == activeId) urlText.text = url
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams
            ): Boolean = showFileChooser(filePathCallback, fileChooserParams)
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
                child.settings.allowFileAccess = true
                child.settings.allowContentAccess = true
                child.settings.userAgentString = wv.settings.userAgentString
                CookieManager.getInstance().setAcceptThirdPartyCookies(child, true)
                setupDownloads(child, tab)
                val dialog = AlertDialog.Builder(this@MainActivity)
                    .setView(child).setNegativeButton("Tutup", null).create()
                child.webChromeClient = object : WebChromeClient() {
                    override fun onShowFileChooser(
                        webView: WebView,
                        filePathCallback: ValueCallback<Array<Uri>>,
                        fileChooserParams: FileChooserParams
                    ): Boolean = showFileChooser(filePathCallback, fileChooserParams)
                    override fun onCloseWindow(window: WebView) { dialog.dismiss() }
                }
                child.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                        val u = request.url.toString()
                        if (u.startsWith("blob:") || u.startsWith("data:")) {
                            handleDownload(tab, v, u, v.settings.userAgentString, null, null)
                            return true
                        }
                        return false
                    }
                    override fun onPageFinished(v: WebView, url: String) {
                        CookieManager.getInstance().flush()
                        try { v.evaluateJavascript(blobHookJs, null) } catch (e: Exception) {}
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
        setupDownloads(wv, tab)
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
