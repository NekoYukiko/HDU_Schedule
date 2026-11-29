package com.schedule.hdu.data.xuexitong

import android.content.Context

/**
 * 学习通登录态：只保存 WebView 里登录成功后拿到的 Cookie 串和用户 id。
 *
 * 不保存账号密码，不做加密以外的任何外发；`allowBackup=false` 保证不随云备份离开本机。
 * Cookie 与当前账号绑定，换号登录会整体覆盖。
 */
object XuexitongAuth {
    private const val PREFS = "xuexitong_auth"
    private const val KEY_COOKIE = "cookie"
    private const val KEY_UID = "uid"
    private const val KEY_SAVED_AT = "saved_at"

    data class Session(
        val cookie: String,
        val uid: String,
        val savedAt: Long
    )

    fun load(context: Context): Session? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cookie = prefs.getString(KEY_COOKIE, null)?.takeIf { it.isNotBlank() } ?: return null
        val uid = prefs.getString(KEY_UID, null)?.takeIf { it.isNotBlank() } ?: return null
        return Session(cookie, uid, prefs.getLong(KEY_SAVED_AT, 0L))
    }

    fun isLoggedIn(context: Context): Boolean = load(context) != null

    fun save(context: Context, cookie: String, uid: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_COOKIE, cookie)
            .putString(KEY_UID, uid)
            .putLong(KEY_SAVED_AT, System.currentTimeMillis())
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    /** 登录态可能过期：接口返回登录页/未登录时用它作废本地状态。 */
    fun invalidate(context: Context) {
        clear(context)
    }

    /**
     * 从系统 WebView 的 Cookie 仓库里把登录态捞回来。
     *
     * 场景：用户已经登录成功、但某次接口失败把本地状态清了。
     * WebView 自己的 Cookie 还在，直接复用，省得再扫一次码。
     */
    fun recoverFromWebView(context: Context): Boolean {
        val manager = runCatching { android.webkit.CookieManager.getInstance() }.getOrNull()
            ?: return false
        val cookies = listOf(
            "https://i.chaoxing.com",
            "https://mooc1.chaoxing.com",
            "https://mooc1-api.chaoxing.com",
            "https://passport2.chaoxing.com"
        ).mapNotNull { host ->
            runCatching { manager.getCookie(host) }.getOrNull()
        }.joinToString("; ")
        if (cookies.isBlank()) return false
        val uid = Regex("""(?:^|;\s*)_uid=(\d+)""")
            .find(cookies)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return false
        save(context, cookies, uid)
        return true
    }
}
