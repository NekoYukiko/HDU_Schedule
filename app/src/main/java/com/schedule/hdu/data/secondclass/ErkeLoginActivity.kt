package com.schedule.hdu.data.secondclass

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
 * 学校统一身份认证 WebView。
 *
 * 用户在学校官方 CAS 页面输入学号/密码；本 Activity 不读取、不保存密码。
 * 登录成功后从 erke.hdu.edu.cn 的 Cookie 中读取 Admin-Token（httpOnly=false），
 * 保存到本机后结束，由二课数据源用 authorization 请求头调用接口。
 */
class ErkeLoginActivity : Activity() {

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
                text = "二课登录"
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
            View(
                this
            ).apply { setBackgroundColor(Color.rgb(228, 231, 235)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
        )

        webView = WebView(this)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                if (captured) return
                if (url.startsWith("https://erke.hdu.edu.cn")) {
                    tryCapture()
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: android.webkit.WebResourceRequest
            ): Boolean {
                val url = request.url.toString()
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    return false
                }
                // 微信/短信等外部 scheme 不在本流程中使用，避免把登录态带出 WebView。
                return true
            }
        }

        root.addView(
            webView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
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
        webView.loadUrl(CAS_LOGIN_URL)
    }

    private fun tryCapture() {
        val cookies = listOf(
            "https://erke.hdu.edu.cn",
            "https://erke.hdu.edu.cn/index",
            "https://erke.hdu.edu.cn/prod-api"
        ).mapNotNull { CookieManager.getInstance().getCookie(it) }
            .joinToString(";")
        val token = Regex("""(?:^|;\s*)Admin-Token=([^;]+)""")
            .find(cookies)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
        if (token != null && token.length > 100) {
            captured = true
            ErkeAuth.save(this, token)
            setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_TOKEN_SAVED, true))
            finish()
            return
        }
        // 有些 WebView 版本不会把 httpOnly=false 的非根路径 cookie 放进 getCookie，
        // 再用页面 JS 读取一次 document.cookie 作为兼容。
        webView.evaluateJavascript(
            "(function(){var m=document.cookie.match(/(?:^|; )Admin-Token=([^;]+)/);return m?m[1]:'';})()"
        ) { raw ->
            val value = raw
                ?.trim()
                ?.trim('"')
                ?.takeIf { it.length > 100 }
                ?: return@evaluateJavascript
            if (!captured) {
                captured = true
                ErkeAuth.save(this, value)
                setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_TOKEN_SAVED, true))
                finish()
            }
        }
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
        private const val CAS_LOGIN_URL =
            "https://cas.hdu.edu.cn/cas/login?service=https%3A%2F%2Ferke.hdu.edu.cn%2Fprod-api%2F"
        const val EXTRA_TOKEN_SAVED = "token_saved"
    }
}
