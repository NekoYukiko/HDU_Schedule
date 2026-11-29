package com.schedule.hdu.data.xuexitong

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject

/**
 * 从学习通的「收件箱」里把作业通知抓成待办。
 *
 * 数据链（全部是学习通网页自己用的页面，只读 GET）：
 * 1. 打开学校泛雅空间首页，取出「收件箱」入口（带一次性 `s` 令牌）
 * 2. 收件箱列表里逐条找「作业:《课程》…」的通知，每条都带 `data-url`
 * 3. 打开该通知详情，里面有课程名称、作业名称、**开始时间**、**结束时间**
 * 4. 按 cyz 的要求：一条作业/考试只生成一条待办，时间是截止时间，标题用课程名
 *
 * 不交作业、不签到、不提交任何东西。
 */
class XuexitongSyncActivity : Activity() {

    private lateinit var webView: WebView
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    private var finished = false
    private var phase = Phase.SPACE
    private var inboxNavigated = false
    private var detailIndex = 0
    private val detailTargets = mutableListOf<Pair<String, String>>()
    private val detailResults = JSONArray()

    private enum class Phase { SPACE, INBOX, DETAIL }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 同步只作为后台 WebView 读取，不显示全屏页面，也不抢触摸和焦点。
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0f)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        )
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        val root = FrameLayout(this).apply { setBackgroundColor(Color.TRANSPARENT) }

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.userAgentString = XuexitongLoginActivity.WEB_USER_AGENT
            alpha = 0f
            isClickable = false
            isFocusable = false
        }
        root.addView(
            webView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }
        webView.addJavascriptInterface(Bridge(), BRIDGE_NAME)
        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(msg: android.webkit.ConsoleMessage): Boolean {
                Log.d(TAG, "console: ${msg.message()} @${msg.lineNumber()}")
                return true
            }

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message
            ): Boolean {
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                val popup = WebView(this@XuexitongSyncActivity).apply {
                    settings.javaScriptEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            v: WebView,
                            request: android.webkit.WebResourceRequest
                        ): Boolean {
                            val target = request.url.toString()
                            if (target.startsWith("http")) {
                                webView.loadUrl(target)
                                return true
                            }
                            return false
                        }
                    }
                }
                transport.webView = popup
                resultMsg.sendToTarget()
                return true
            }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                if (finished) return
                Log.d(TAG, "page finished [$phase]: $url")
                handler.removeCallbacks(watchdog)
                handler.postDelayed(watchdog, PAGE_TIMEOUT_MS)
                when (phase) {
                    Phase.SPACE -> handler.postDelayed({ inject(SCRIPT_INBOX_LINK) }, 800L)
                    Phase.INBOX -> {
                        inboxNavigated = true
                        handler.postDelayed({ inject(SCRIPT_TARGETS) }, 2_500L)
                    }
                    Phase.DETAIL -> handler.postDelayed({ inject(SCRIPT_PARSE_DETAIL) }, 2_500L)
                }
            }
        }

        setContentView(root)
        XuexitongSyncProgress.start("正在进入学习通空间…")
        loadSpace()
    }

    /**
     * 从收件箱行的文字里抠出通知时间，形如 `11-29(星期日) 08:13`。
     * 返回 `yyyy-MM-dd HH:mm`，解析不出来返回 null。
     */
    private fun noticeTimeOf(text: String): String {
        val match = Regex("""(\d{1,2})-(\d{1,2})\([^)]*\)\s*(\d{1,2}):(\d{2})""").find(text)
            ?: return ""
        val month = match.groupValues[1].toIntOrNull() ?: return ""
        val day = match.groupValues[2].toIntOrNull() ?: return ""
        val hour = match.groupValues[3].toIntOrNull() ?: return ""
        val minute = match.groupValues[4].toIntOrNull() ?: return ""
        val today = java.time.LocalDate.now()
        var year = today.year
        // 跨年：通知是 12 月、现在是 1 月这类情况，归到上一年。
        if (month - today.monthValue > 6) year -= 1
        return runCatching {
            java.time.LocalDateTime.of(year, month, day, hour, minute)
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        }.getOrDefault("")
    }

    private fun loadSpace() {
        phase = Phase.SPACE
        XuexitongSyncProgress.update("正在进入学习通空间…")
        webView.loadUrl("$HOST_SPACE/space/index?ws=1&t=${System.currentTimeMillis()}")
    }

    /** 逐条打开作业通知详情：详情页内容是 JS 渲染的，只能导航进去读，不能 fetch。 */
    private fun openNextDetail() {
        if (finished) return
        if (detailIndex >= detailTargets.size) {
            finishWithDetailRows(detailResults)
            return
        }
        phase = Phase.DETAIL
        XuexitongSyncProgress.update(
            "正在读取作业通知（${detailIndex + 1}/${detailTargets.size}）…",
            detailIndex + 1,
            detailTargets.size
        )
        webView.loadUrl(detailTargets[detailIndex].first)
    }

    private fun loadInbox(url: String) {
        phase = Phase.INBOX
        XuexitongSyncProgress.update("正在读取收件箱…")
        webView.loadUrl(url)
    }

    private fun finishWithDetailRows(rows: JSONArray) {
        if (finished) return
        if (rows.length() == 0) {
            finishWithError("收件箱里没有读到作业通知")
            return
        }
        finished = true
        handler.removeCallbacksAndMessages(null)
        XuexitongSyncProgress.finish()
        Log.d(TAG, "通知详情收集完成：${rows.length()} 条")
        setResult(RESULT_OK, Intent().putExtra(EXTRA_TASKS_JSON, rows.toString()))
        finish()
    }

    private fun finishWithError(message: String) {
        if (finished) return
        finished = true
        handler.removeCallbacksAndMessages(null)
        Log.w(TAG, "sync failed: $message")
        setResult(RESULT_CANCELED, Intent().putExtra(EXTRA_ERROR, message))
        XuexitongSyncProgress.finish()
        if (!isFinishing) finish()
    }

    private fun inject(script: String) {
        if (finished) return
        webView.evaluateJavascript(script) { result -> Log.d(TAG, "eval [$phase] -> $result") }
    }

    private val watchdog = object : Runnable {
        override fun run() {
            if (finished) return
            Log.d(TAG, "timeout in $phase")
            when (phase) {
                Phase.SPACE -> loadSpace()
                Phase.INBOX -> finishWithError("收件箱页面没有响应")
                Phase.DETAIL -> finishWithError("读取作业详情超时")
            }
        }
    }

    private inner class Bridge {
        @JavascriptInterface
        fun onResult(payload: String) {
            runOnUiThread { handlePayload(payload) }
        }
    }

    private fun handlePayload(payload: String) {
        if (finished) return
        Log.d(TAG, "payload: ${payload.take(3_000)}")
        val json = runCatching { JSONObject(payload) }.getOrNull()
        if (json == null) {
            finishWithError("学习通返回的数据不是 JSON")
            return
        }
        handler.removeCallbacks(watchdog)
        when (json.optString("mode")) {
            "inbox" -> {
                val url = json.optString("url")
                if (url.isBlank()) {
                    finishWithError("没有找到收件箱入口，可能需要重新登录")
                } else {
                    phase = Phase.INBOX
                    XuexitongSyncProgress.update("正在读取收件箱…")
                    inboxNavigated = false
                    // 上一步已经点了链接，正常会自己跳；万一没跳，4 秒后直接加载兜底。
                    handler.postDelayed({
                        if (!finished && phase == Phase.INBOX && !inboxNavigated) loadInbox(url)
                    }, 4_000L)
                }
            }
            "detail" -> finishWithDetailRows(json.optJSONArray("rows") ?: JSONArray())
            "targets" -> {
                val list = json.optJSONArray("list") ?: JSONArray()
                detailTargets.clear()
                for (i in 0 until list.length()) {
                    val item = list.optJSONObject(i) ?: continue
                    val url = item.optString("url")
                    if (url.isNotBlank()) detailTargets.add(url to item.optString("text"))
                }
                Log.d(TAG, "待读详情 ${detailTargets.size} 条")
                if (detailTargets.isEmpty()) {
                    finishWithError("收件箱里没有作业通知")
                } else {
                    detailIndex = 0
                    openNextDetail()
                }
            }
            "one" -> {
                val course = json.optString("course").trim()
                val hw = json.optString("hw").trim()
                var start = json.optString("start").trim()
                var end = json.optString("end").trim()
                // 考试通知的详情里往往没有「开始/结束时间」，退一步用通知本身的时间。
                // 这个时间通常已经过去，上层会按"过期不加"直接丢掉，这里只是尽量别丢数据。
                if (end.isBlank()) {
                    val fallback = noticeTimeOf(detailTargets.getOrNull(detailIndex)?.second.orEmpty())
                    if (fallback.isNotBlank()) end = fallback
                }
                Log.d(TAG, "detail[$detailIndex] course=$course hw=$hw start=$start end=$end")
                if (course.isNotBlank() || hw.isNotBlank()) {
                    detailResults.put(
                        JSONObject()
                            .put("course", course)
                            .put("hw", hw)
                            .put("start", start)
                            .put("end", end)
                            .put("exam", json.optBoolean("exam", false))
                    )
                }
                detailIndex++
                openNextDetail()
            }
            else -> Unit
        }
    }

    override fun onDestroy() {
        XuexitongSyncProgress.finish()
        handler.removeCallbacksAndMessages(null)
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface(BRIDGE_NAME)
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "XuexitongSync"
        private const val BRIDGE_NAME = "AndroidBridge"
        private const val HOST_SPACE = "https://i.mooc.chaoxing.com"
        private const val PAGE_TIMEOUT_MS = 20_000L
        const val EXTRA_TASKS_JSON = "xuexitong_tasks_json"
        const val EXTRA_ERROR = "xuexitong_sync_error"

        /** 第 1 步：在空间首页找「收件箱」入口（链接里带一次性令牌 s），并点进去。 */
        private val SCRIPT_INBOX_LINK = """
            (function(){
              function report(o){ try { AndroidBridge.onResult(JSON.stringify(o)); } catch(e) {} }
              try {
                var url = '';
                var target = null;
                var anchors = Array.prototype.slice.call(document.querySelectorAll('a[href]'));
                for (var i = 0; i < anchors.length; i++) {
                  var a = anchors[i];
                  var txt = (a.textContent || '').replace(/\s+/g, '');
                  var href = a.getAttribute('href') || '';
                  if (txt.indexOf('收件箱') >= 0 || href.indexOf('myNotice') >= 0) {
                    var m = href.match(/https?:\/\/[^'"]+myNotice[^'"]*/);
                    if (m) { url = m[0]; target = a; break; }
                    var m2 = href.match(/switchM\([^,]+,\s*'([^']+)'/);
                    if (m2) { url = m2[1]; target = a; break; }
                  }
                }
                // 点进去而不是直接 loadUrl：带上页面自己的来源，列表才会正常渲染。
                if (target) { try { target.click(); } catch (e) {} }
                report({mode:'inbox', url: url});
              } catch (e) { report({mode:'inbox', url:'', err:String(e)}); }
            })();
        """.trimIndent()

        /**
         * 第 2 步：在收件箱页上收集所有「作业」通知的详情地址。
         * 详情页的内容是 JS 渲染的，fetch 只能拿到空壳，所以只在这里收 URL，
         * 由 Kotlin 逐条导航进去读。
         */
        private val SCRIPT_TARGETS = """
            (function(){
              function report(o){ try { AndroidBridge.onResult(JSON.stringify(o)); } catch(e) {} }
              function clean(s){ return (s || '').replace(/\s+/g, ' ').trim(); }
              function sleep(ms){ return new Promise(function(r){ setTimeout(r, ms); }); }
              (async function(){
                try {
                  for (var k = 0; k < 24; k++) {
                    if (document.querySelectorAll('li[data-id], [data-url]').length > 0) break;
                    await sleep(500);
                  }
                  var rows = Array.prototype.slice.call(document.querySelectorAll('li[data-id], .dataBody_item'));
                  var list = [];
                  rows.forEach(function(li){
                    var text = clean(li.innerText);
                    // 作业和考试都收：这两类通知的详情页都带课程名与起止时间。
                    if (text.indexOf('作业') < 0 && text.indexOf('考试') < 0) return;
                    var holder = li.querySelector('[data-url]') || li;
                    var rel = holder.getAttribute('data-url') || '';
                    if (!rel) return;
                    if (rel.indexOf('http') !== 0) rel = 'https://notice.chaoxing.com' + rel;
                    list.push({url: rel, text: text.slice(0, 100)});
                  });
                  report({mode:'targets', count: list.length, list: list});
                } catch (e) { report({mode:'targets', err:String(e), list:[]}); }
              })();
            })();
        """.trimIndent()

        /** 第 3 步：在作业通知详情页上读出课程名、作业名、开始时间、结束时间。 */
        private val SCRIPT_PARSE_DETAIL = """
            (function(){
              function report(o){ try { AndroidBridge.onResult(JSON.stringify(o)); } catch(e) {} }
              function clean(s){ return (s || '').replace(/\s+/g, ' ').trim(); }
              try {
                var body = clean(document.body ? document.body.innerText : '');
                var course = (body.match(/课程名称[:：]\s*([^\s]{1,40})/) || [])[1] || '';
                var hw = (body.match(/(?:作业|考试)名称[:：]\s*([^\s]{1,60})/) || [])[1] || '';
                var start = (body.match(/开始时间[:：]\s*(\d{4}-\d{1,2}-\d{1,2}\s+\d{1,2}:\d{2})/) ||
                             body.match(/考试时间[:：]\s*(\d{4}-\d{1,2}-\d{1,2}\s+\d{1,2}:\d{2})/) || [])[1] || '';
                var end = (body.match(/(?:考试)?结束时间[:：]\s*(\d{4}-\d{1,2}-\d{1,2}\s+\d{1,2}:\d{2})/) ||
                           body.match(/截止时间[:：]\s*(\d{4}-\d{1,2}-\d{1,2}\s+\d{1,2}:\d{2})/) || [])[1] || '';
                var exam = /考试/.test(body.slice(0, 240));
                if (!course) {
                  // 有些通知只在标题的《》里写课程名
                  var m = body.match(/《([^》]{2,30})》/);
                  if (m) course = m[1];
                }
                report({
                  mode:'one', course: course, hw: hw, start: start, end: end,
                  exam: exam, len: body.length
                });
              } catch (e) { report({mode:'one', err:String(e), course:'', hw:''}); }
            })();
        """.trimIndent()
    }
}

