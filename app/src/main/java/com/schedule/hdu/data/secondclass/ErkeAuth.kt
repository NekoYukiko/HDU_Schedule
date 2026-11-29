package com.schedule.hdu.data.secondclass

import android.content.Context

/**
 * 二课登录态只保存在本机 SharedPreferences。
 * 这里存的是学校系统签发的个人 JWT，不是账号密码；不会上传。
 */
object ErkeAuth {
    private const val PREFS = "erke_auth"
    private const val KEY_TOKEN = "admin_token"

    fun token(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TOKEN, null)
            ?.takeIf { it.length > 100 }

    fun isLoggedIn(context: Context): Boolean = token(context) != null

    fun save(context: Context, token: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TOKEN, token)
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_TOKEN)
            .apply()
    }
}
