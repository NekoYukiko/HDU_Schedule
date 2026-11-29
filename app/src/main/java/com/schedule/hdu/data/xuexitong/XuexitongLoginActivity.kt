package com.schedule.hdu.data.xuexitong

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * 学习通登录 WebView。
 *
 * 用户在官方登录页自己输入账号密码或扫码，本 Activity 不读取、不保存密码，
 * 只把登录成功后的 Cookie（含 `_uid`）存到本机，供 [XuexitongHomeworkSource] 只读拉取作业。
 */
class XuexitongLoginActivity : Activity() {

    private lateinit var webView: WebView
    private var captured = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 12, 12, 12)
            setBackgroundColor(Color.WHITE)
        }
        bar.addView(
            TextView(this).apply {
                text = "学习通登录（可扫码）"
                textSize = 18f
                setTextColor(Color.rgb(32, 36, 42))
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        bar.addView(
            Button(this).apply {
                text = "取消"
                setOnClickListener { finish() }
            }
        )
        root.addView(bar)
        root.addView(
            View(this).apply { setBackgroundColor(Color.rgb(228, 231, 235)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
        )

        webView = WebView(this)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            // 学习通网页在窄屏上有自己的缩放方案，这里跟随页面，避免登录框被挤出屏幕。
            useWideViewPort = true
            loadWithOverviewMode = true
            userAgentString = WEB_USER_AGENT
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                if (captured) return
                if (url.contains("chaoxing.com") && !url.contains("passport") && !url.contains("login")) {
                    tryCapture()
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: android.webkit.WebResourceRequest
            ): Boolean {
                val url = request.url.toString()
                // 只允许 http/https 留在 WebView 内，其它 scheme 直接拦掉，避免把登录态带出去。
                return !(url.startsWith("http://") || url.startsWith("https://"))
            }
        }

        root.addView(
            webView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        setContentView(root)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        webView.loadUrl(LOGIN_URL)
    }

    private fun tryCapture() {
        val cookie = collectCookies()
        val uid = UID_PATTERN.find(cookie)?.groupValues?.getOrNull(1)?.trim()
        if (!uid.isNullOrBlank() && cookie.length > 10) {
            captured = true
            XuexitongAuth.save(this, cookie, uid)
            setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_LOGGED_IN, true))
            finish()
            return
        }
        // 某些 WebView 版本不把非根路径 cookie 交给 getCookie，再用页面 JS 兜一次。
        webView.evaluateJavascript(
            "(function(){return document.cookie||'';})()"
        ) { raw ->
            if (captured) return@evaluateJavascript
            val jsCookie = raw?.trim()?.trim('"') ?: return@evaluateJavascript
            val value = if (jsCookie.length > cookie.length) jsCookie else cookie
            val jsUid = UID_PATTERN.find(value)?.groupValues?.getOrNull(1)?.trim()
            if (!jsUid.isNullOrBlank()) {
                captured = true
                XuexitongAuth.save(this, value, jsUid)
                setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_LOGGED_IN, true))
                finish()
            }
        }
    }

    private fun collectCookies(): String {
        val hosts = listOf(
            "https://i.chaoxing.com",
            "https://mooc1.chaoxing.com",
            "https://passport2.chaoxing.com",
            "https://mooc1-api.chaoxing.com"
        )
        val seen = LinkedHashMap<String, String>()
        hosts.forEach { host ->
            val raw = CookieManager.getInstance().getCookie(host) ?: return@forEach
            raw.split(';').forEach { pair ->
                val trimmed = pair.trim()
                if (trimmed.isEmpty()) return@forEach
                val eq = trimmed.indexOf('=')
                if (eq <= 0) return@forEach
                val key = trimmed.substring(0, eq)
                if (!seen.containsKey(key)) seen[key] = trimmed
            }
        }
        return seen.values.joinToString("; ")
    }

    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }

    companion object {
        private const val LOGIN_URL =
            "https://passport2.chaoxing.com/login?fid=&refer=https%3A%2F%2Fi.chaoxing.com"
        private val UID_PATTERN = Regex("""(?:^|;\s*)_uid=(\d+)""")
        const val EXTRA_LOGGED_IN = "xuexitong_logged_in"

        /**
         * 用桌面版 Chrome UA 而不是 App 内置 UA：登录页在移动 UA 下会强制跳转 App 下载页。
         * 这里只是让网页版正常显示，不是伪造客户端；拉数据接口会另外带学生端 UA。
         */
        const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    }
}
