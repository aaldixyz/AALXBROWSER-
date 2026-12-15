package com.aalx.browser

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.google.android.material.button.MaterialButton
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var profileManager: ProfileManager
    private lateinit var activeProfile: BrowserProfile
    private lateinit var webView: WebView

    private lateinit var tvActiveProfile: TextView
    private lateinit var tvProxyBadge: TextView
    private lateinit var etUrl: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var btnDesktop: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        profileManager = ProfileManager(this)
        activeProfile = profileManager.getActiveProfile()

        // Isolasi folder data WebView per profil (harus dipanggil sebelum WebView dibuat)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                WebView.setDataDirectorySuffix(activeProfile.id)
            } catch (_: IllegalStateException) {
                // Sudah diinisialisasi di proses ini
            }
        }

        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvActiveProfile = findViewById(R.id.tvActiveProfile)
        tvProxyBadge = findViewById(R.id.tvProxyBadge)
        etUrl = findViewById(R.id.etUrl)
        progressBar = findViewById(R.id.progressBar)
        btnDesktop = findViewById(R.id.btnDesktop)

        val btnProfiles = findViewById<MaterialButton>(R.id.btnProfiles)
        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        val btnReload = findViewById<ImageButton>(R.id.btnReload)
        val btnWipe = findViewById<MaterialButton>(R.id.btnWipe)
        val webContainer = findViewById<FrameLayout>(R.id.webContainer)

        applyProxyIfConfigured(activeProfile.proxyHostPort)

        webView = WebView(this)
        webContainer.addView(
            webView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        setupWebView()
        updateHeaderUI()

        etUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                loadInputUrl(etUrl.text.toString())
                true
            } else {
                false
            }
        }

        btnBack.setOnClickListener {
            if (webView.canGoBack()) webView.goBack()
        }

        btnReload.setOnClickListener {
            webView.reload()
        }

        btnProfiles.setOnClickListener {
            showProfileDialog()
        }

        btnDesktop.setOnClickListener {
            val newMode = !activeProfile.desktopMode
            val newUa = if (newMode) ProfileManager.DEFAULT_DESKTOP_UA else ProfileManager.DEFAULT_MOBILE_UA
            activeProfile = activeProfile.copy(desktopMode = newMode, userAgent = newUa)
            profileManager.updateProfile(activeProfile)
            applyProfileSettingsToWebView()
            updateHeaderUI()
            webView.reload()
        }

        btnWipe.setOnClickListener {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            webView.clearCache(true)
            webView.clearHistory()
            Toast.makeText(this, "Data profil '${activeProfile.name}' dibersihkan", Toast.LENGTH_SHORT).show()
            webView.reload()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })

        // Halaman awal: cek IP & fingerprint browser langsung
        loadInputUrl("https://browserleaks.com/ip")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        applyProfileSettingsToWebView()

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                progressBar.visibility = View.VISIBLE
                if (url != null) etUrl.setText(url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressBar.visibility = View.GONE
                CookieManager.getInstance().flush()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.progress = newProgress
            }
        }
    }

    private fun applyProfileSettingsToWebView() {
        webView.settings.userAgentString = activeProfile.userAgent
        webView.settings.useWideViewPort = true
        webView.settings.loadWithOverviewMode = true
    }

    private fun applyProxyIfConfigured(proxyHostPort: String) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        val executor = Executors.newSingleThreadExecutor()
        if (proxyHostPort.isBlank()) {
            ProxyController.getInstance().clearProxyOverride(executor) {}
        } else {
            val proxyConfig = ProxyConfig.Builder()
                .addProxyRule(proxyHostPort)
                .build()
            ProxyController.getInstance().setProxyOverride(proxyConfig, executor) {}
        }
    }

    private fun updateHeaderUI() {
        tvActiveProfile.text = "Profil: ${activeProfile.name}"
        tvProxyBadge.text = if (activeProfile.proxyHostPort.isBlank()) {
            "Proxy: Direct (Off)"
        } else {
            "Proxy: ${activeProfile.proxyHostPort}"
        }
        btnDesktop.text = if (activeProfile.desktopMode) "Desktop: On" else "Desktop: Off"
    }

    private fun loadInputUrl(rawInput: String) {
        val input = rawInput.trim()
        if (input.isEmpty()) return
        val url = when {
            input.startsWith("http://") || input.startsWith("https://") -> input
            input.contains(".") && !input.contains(" ") -> "https://$input"
            else -> "https://www.google.com/search?q=${input.replace(" ", "+")}"
        }
        webView.loadUrl(url)
    }

    private fun showProfileDialog() {
        val profiles = profileManager.getProfiles()
        val names = profiles.map {
            val mark = if (it.id == activeProfile.id) "✓ " else ""
            val proxyTag = if (it.proxyHostPort.isNotBlank()) " [${it.proxyHostPort}]" else ""
            "$mark${it.name}$proxyTag"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Manajer Profil AALXBROWSER")
            .setItems(names) { _, which ->
                val selected = profiles[which]
                if (selected.id != activeProfile.id) {
                    switchProfileAndRestart(selected.id)
                }
            }
            .setPositiveButton("+ Profil Baru") { _, _ ->
                showCreateOrEditProfileDialog(null)
            }
            .setNeutralButton("Edit Profil Ini") { _, _ ->
                showCreateOrEditProfileDialog(activeProfile)
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun showCreateOrEditProfileDialog(existing: BrowserProfile?) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }

        val etName = EditText(this).apply {
            hint = "Nama Profil (misal: Akun 1)"
            setText(existing?.name ?: "")
        }
        val etProxy = EditText(this).apply {
            hint = "Proxy host:port (kosongkan jika tanpa proxy)"
            setText(existing?.proxyHostPort ?: "")
        }
        val etUa = EditText(this).apply {
            hint = "Custom User-Agent (opsional)"
            setText(existing?.userAgent ?: ProfileManager.DEFAULT_MOBILE_UA)
        }
        val cbDesktop = CheckBox(this).apply {
            text = "Mode Desktop"
            isChecked = existing?.desktopMode ?: false
        }

        layout.addView(etName)
        layout.addView(etProxy)
        layout.addView(etUa)
        layout.addView(cbDesktop)

        val builder = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Buat Profil Baru" else "Edit Profil")
            .setView(layout)
            .setPositiveButton("Simpan & Pakai") { _, _ ->
                val name = etName.text.toString()
                val proxy = etProxy.text.toString()
                val ua = etUa.text.toString()
                val desk = cbDesktop.isChecked

                if (existing == null) {
                    val created = profileManager.createProfile(name, ua, proxy, desk)
                    switchProfileAndRestart(created.id)
                } else {
                    val updated = existing.copy(
                        name = name.ifBlank { existing.name },
                        proxyHostPort = proxy.trim(),
                        userAgent = ua.ifBlank { existing.userAgent },
                        desktopMode = desk
                    )
                    profileManager.updateProfile(updated)
                    switchProfileAndRestart(updated.id)
                }
            }
            .setNegativeButton("Batal", null)

        if (existing != null && profileManager.getProfiles().size > 1) {
            builder.setNeutralButton("Hapus") { _, _ ->
                profileManager.deleteProfile(existing.id)
                switchProfileAndRestart(profileManager.getActiveProfileId())
            }
        }

        builder.show()
    }

    private fun switchProfileAndRestart(targetProfileId: String) {
        profileManager.setActiveProfileId(targetProfileId)
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(intent)
        Runtime.getRuntime().exit(0)
    }
}
