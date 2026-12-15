package com.schedule.hdu.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.schedule.hdu.R
import com.schedule.hdu.data.HduHelpApi
import com.schedule.hdu.data.HduHelpMapper
import com.schedule.hdu.data.HduHelpSecondClassApi
import com.schedule.hdu.data.HduHelpSunrunApi
import com.schedule.hdu.data.HduHelpSyncApi
import com.schedule.hdu.data.HduHelpTokenStore
import com.schedule.hdu.data.SunrunCache
import com.schedule.hdu.data.RefreshRateLimiter
import com.schedule.hdu.data.TimetablePreferences
import com.schedule.hdu.data.TimetableStore
import com.schedule.hdu.data.UserDataCleaner
import com.schedule.hdu.data.ics.IcsFetchResult
import com.schedule.hdu.data.ics.IcsFetcher
import com.schedule.hdu.data.ics.IcsParseResult
import com.schedule.hdu.data.ics.IcsParser
import com.schedule.hdu.data.image.ImageCompressor
import com.schedule.hdu.data.secondclass.HduHelpSecondClassSource
import com.schedule.hdu.ui.widget.TodayTimetableWidgetProvider
import com.schedule.hdu.data.secondclass.SecondClassActivity
import com.schedule.hdu.data.secondclass.SecondClassQueryResult
import com.schedule.hdu.data.secondclass.SecondClassSlot
import com.schedule.hdu.data.screenshot.ActivityParseOutcome
import com.schedule.hdu.data.screenshot.OcrActivityImageParser
import com.schedule.hdu.data.screenshot.rules.ParsedSchedule
import com.schedule.hdu.data.xuexitong.HomeworkParser
import com.schedule.hdu.data.xuexitong.HomeworkSyncRecord
import com.schedule.hdu.data.xuexitong.XuexitongAuth
import com.schedule.hdu.model.*
import com.schedule.hdu.reminder.HomeworkReminderScheduler
import com.schedule.hdu.reminder.HomeworkAutoSyncScheduler
import com.schedule.hdu.reminder.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.math.cos
import kotlin.math.sin
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val PageBackground = Color(0xFFF6F7F9)
private val TextPrimary = Color(0xFF20242A)
private val TextSecondary = Color(0xFF6B7480)
private val DividerColor = Color(0xFFE4E7EB)
private val CobaltBlue = Color(0xFF0047AB)

private data class RefreshDiff(
    val added: List<String>,
    val removed: List<String>
)

/**
 * 把学习通收件箱的通知详情转成待办任务。
 *
 * 规则（cyz 定稿）：一条作业/考试只生成**一条**待办，标题写课程名，
 * 时间用截止时间；截止时间已经过去的一律不加（不补历史、不建"开始"条目）。
 */
private fun parseInboxTasks(body: String): List<HomeworkTask> {
    val array = runCatching { org.json.JSONArray(body) }.getOrNull() ?: return emptyList()
    val now = LocalDateTime.now()
    val result = mutableListOf<HomeworkTask>()
    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue
        val course = item.optString("course").trim().ifBlank { "学习通" }
        val hw = item.optString("hw").trim()
        val end = HomeworkParser.parseDeadline(item.optString("end")) ?: continue
        if (!end.isAfter(now)) continue
        val kind = if (item.optBoolean("exam", false)) HomeworkKind.EXAM else HomeworkKind.WORK
        result.add(
            HomeworkTask(
                externalId = "cxnotice:$course:$hw",
                // 标题就是课程名，courseName 留空避免合并时又被加上 "[课程]" 前缀。
                courseName = "",
                title = course,
                deadline = end,
                submitted = false,
                kind = kind
            )
        )
    }
    return result.distinctBy { it.externalId }
}

private fun filterSecondClassForWeek(
    activities: List<SecondClassActivity>,
    weekStart: LocalDate,
    term: Term,
    periods: List<Period>,
    occurrences: List<Occurrence>
): List<SecondClassActivity> {
    val weekEnd = weekStart.plusDays(6)
    return activities.filter { activity ->
        val start = activity.start ?: return@filter false
        val end = activity.end ?: return@filter false
        val date = start.toLocalDate()
        if (date.isBefore(weekStart) || date.isAfter(weekEnd) || !term.isInTerm(date)) {
            return@filter false
        }
        occurrences.none { occurrence ->
            val session = occurrence.session
            // occurrences 只按“这一周”过滤，没有按星期过滤；这里必须再限定到活动当天。
            val appliesOnDate = when (session.repeatType) {
                RepeatType.SINGLE -> session.date == date
                RepeatType.WEEKLY -> session.dayOfWeek == date.dayOfWeek.value
            }
            if (!appliesOnDate) return@none false
            val startPeriod = periods.firstOrNull { it.index == session.startPeriod }
                ?: return@none false
            val endPeriod = periods.firstOrNull { it.index == session.endPeriod }
                ?: return@none false
            val classStart = date.atTime(session.startTime ?: startPeriod.start)
            val classEnd = date.atTime(session.endTime ?: endPeriod.end)
            start < classEnd && end > classStart
        }
    }.sortedBy { it.start }
}

private fun buildSecondClassCourse(
    activity: SecondClassActivity,
    term: Term,
    periods: List<Period>
): Pair<Course, Session>? {
    val start = activity.start ?: return null
    val end = activity.end ?: return null
    val date = start.toLocalDate()
    if (!term.isInTerm(date)) return null
    val mapped = ScheduleTimeMapper.map(start.toLocalTime(), end.toLocalTime(), periods)
    val course = Course(
        id = 0,
        termId = term.id,
        name = activity.title,
        teacher = "",
        location = activity.location,
        color = SampleTimetable.colorFor(activity.title),
        isSample = false,
        note = "二课",
        reminderEnabled = false,
        reminderMinutes = 10,
        secondClassId = activity.id,
        secondClassJoined = activity.joined
    )
    val session = Session(
        id = 0,
        courseId = 0,
        repeatType = RepeatType.SINGLE,
        date = date,
        dayOfWeek = date.dayOfWeek.value,
        startPeriod = mapped.startPeriod,
        endPeriod = mapped.endPeriod,
        weeks = setOf(term.weekOf(date)),
        startTime = start.toLocalTime(),
        endTime = end.toLocalTime()
    )
    return course to session
}
private val BlockText = Color(0xFF343A42)
private val ConflictRed = Color(0xFFC0392B)
private val CampusConflictColor = Color(0xFFF57C00)
private val ConflictTint = Color(0xFFFFECEC)
private val LeftColumnWidth = 52.dp
private val PeriodHeight = 64.dp

private enum class SubscriptionMode { ADD, REFRESH }

private data class PendingSubscription(
    val mode: SubscriptionMode,
    val subscription: IcsSubscription?,
    val name: String,
    val url: String,
    val parse: IcsParseResult,
    val etag: String?,
    val lastModified: String?
)

@Composable
fun TimetableScreen() {
    val context = LocalContext.current
    val preferences = remember { TimetablePreferences(context) }
    val refreshLimiter = remember { RefreshRateLimiter(context) }
    val store = remember { TimetableStore(context, preferences) }
    var snapshot by remember { mutableStateOf(store.loadOrSeed()) }
    LaunchedEffect(Unit) {
        TodayTimetableWidgetProvider.refresh(context)
    }
    val term = snapshot.term
    val today = remember { LocalDate.now(ZoneId.of("Asia/Shanghai")) }
    val currentWeek = remember(term, today) { term.weekOf(today) }

    var selectedWeek by rememberSaveable { mutableIntStateOf(currentWeek) }
    var reminderRevision by remember { mutableIntStateOf(0) }
    val periods = remember {
        mutableStateListOf<Period>().apply {
            addAll(preferences.loadPeriods() ?: SampleTimetable.periods)
        }
    }
    var selectedCampus by remember { mutableStateOf(preferences.loadCampus()) }

    LaunchedEffect(term.id, term.firstMonday, term.totalWeeks) {
        selectedWeek = term.weekOf(today)
    }
    LaunchedEffect(snapshot, reminderRevision) {
        withContext(Dispatchers.IO) {
            ReminderScheduler.rescheduleAll(context, snapshot, periods.toList())
        }
    }

    var activePage by remember { mutableIntStateOf(1) }
    var sunrunResetVersion by remember { mutableIntStateOf(0) }
    var sunrunRefreshVersion by remember { mutableIntStateOf(0) }
    var showHduHelpTokenDialog by remember { mutableStateOf(false) }
    var hduHelpConfigured by remember { mutableStateOf(HduHelpTokenStore.hasToken(context)) }
    var hduHelpTesting by remember { mutableStateOf(false) }
    var hduHelpTestMessage by remember { mutableStateOf<String?>(null) }
    var hduHelpSchedulePreview by remember { mutableStateOf<List<com.schedule.hdu.data.HduHelpCourseDraft>?>(null) }
    var hduHelpCurrentWeek by remember { mutableStateOf<Int?>(null) }
    val settingsScope = rememberCoroutineScope()
    var showCampusMap by remember { mutableStateOf(false) }
    var showCheckIn by remember { mutableStateOf(false) }
    var showImportOptions by remember { mutableStateOf(false) }
    var showAddCourseMenu by remember { mutableStateOf(false) }
    var showSecondClass by remember { mutableStateOf(false) }
    var secondClassActivities by remember { mutableStateOf<List<SecondClassActivity>>(emptyList()) }
    var secondClassLoading by remember { mutableStateOf(false) }
    var secondClassError by remember { mutableStateOf<String?>(null) }
    var selectedSecondClass by remember { mutableStateOf<SecondClassActivity?>(null) }
    var selectedSecondClassGroup by remember { mutableStateOf<List<SecondClassActivity>?>(null) }
    var secondClassApplying by remember { mutableStateOf(false) }
    var secondClassDetailLoading by remember { mutableStateOf(false) }
    var secondClassApplyError by remember { mutableStateOf<String?>(null) }
    var secondClassDeleting by remember { mutableStateOf(false) }
    var secondClassDeleteError by remember { mutableStateOf<String?>(null) }
    var showTextImport by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { 4 })
    LaunchedEffect(pagerState.currentPage) {
        if (activePage == 1 || activePage == 2) {
            activePage = if (pagerState.currentPage == 0) 1 else 2
        }
    }
    var showPeriodEditor by remember { mutableStateOf(false) }
    var showEditor by remember { mutableStateOf(false) }
    var editorTarget by remember { mutableStateOf<CourseWithSessions?>(null) }
    var detailTarget by remember { mutableStateOf<CourseWithSessions?>(null) }
    var deleteTarget by remember { mutableStateOf<CourseWithSessions?>(null) }
    var conflictWarning by remember { mutableStateOf<List<ConflictInfo>>(emptyList()) }
    var conflictCourseName by remember { mutableStateOf("") }
    var conflictBannerExpanded by remember { mutableStateOf(false) }
    var conflictBannerClosed by remember { mutableStateOf(false) }
    var mutedConflictIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var icsPreview by remember { mutableStateOf<IcsParseResult?>(null) }
    var icsFileName by remember { mutableStateOf<String?>(null) }
    var icsLoading by remember { mutableStateOf(false) }
    var icsError by remember { mutableStateOf<String?>(null) }
    var importMessage by remember { mutableStateOf<String?>(null) }
    var pendingSubscription by remember { mutableStateOf<PendingSubscription?>(null) }
    var xuexitongLoggedIn by remember { mutableStateOf(XuexitongAuth.isLoggedIn(context)) }
    var xuexitongSyncing by remember { mutableStateOf(false) }
    var xuexitongSyncPreview by remember { mutableStateOf<List<HomeworkTask>?>(null) }
    var xuexitongSubmitted by remember { mutableIntStateOf(0) }
    var xuexitongNotice by remember { mutableStateOf<String?>(null) }
    var xuexitongLastSync by remember {
        mutableStateOf(
            HomeworkSyncRecord.load(context)?.let { record ->
                val stamp = Instant.ofEpochMilli(record.lastSyncAt)
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
                "$stamp · ${record.lastText}"
            }
        )
    }
    var showSubscriptions by remember { mutableStateOf(false) }
    var showAddSubscription by remember { mutableStateOf(false) }
    var deleteSubscriptionTarget by remember { mutableStateOf<IcsSubscription?>(null) }
    var subscriptionNotice by remember { mutableStateOf<String?>(null) }
    var autoRefreshing by remember { mutableStateOf(false) }
    var refreshRunning by remember { mutableStateOf(false) }
    var refreshDiff by remember { mutableStateOf<RefreshDiff?>(null) }
    var showTermManager by remember { mutableStateOf(false) }
    var showTermEditor by remember { mutableStateOf(false) }
    var termEditorTarget by remember { mutableStateOf<Term?>(null) }
    var showReminderSettings by remember { mutableStateOf(false) }
    var showCourseReminders by remember { mutableStateOf(false) }
    var homeworkSyncEnabled by remember { mutableStateOf(preferences.isHomeworkSyncEnabled()) }
    var homeworkSyncTime by remember { mutableStateOf(preferences.homeworkSyncTime()) }
    LaunchedEffect(homeworkSyncEnabled) {
        HomeworkAutoSyncScheduler.schedule(context)
    }
    var screenshotBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var screenshotBytes by remember { mutableStateOf<ByteArray?>(null) }
    var showImageConsent by remember { mutableStateOf(false) }
    var screenshotParsing by remember { mutableStateOf(false) }
    var screenshotPreview by remember { mutableStateOf<ParsedSchedule?>(null) }
    var screenshotFailureMessage by remember { mutableStateOf<String?>(null) }
    var showScreenshotPreview by remember { mutableStateOf(false) }
    var screenshotError by remember { mutableStateOf<String?>(null) }
    val activityParser = remember { OcrActivityImageParser() }
    val scope = rememberCoroutineScope()

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        reminderRevision++
    }

    val icsPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            icsLoading = true
            icsError = null
            val currentTerm = term
            val currentPeriods = periods.toList()
            scope.launch {
                val parsed = withContext(Dispatchers.IO) {
                    runCatching {
                        val name = icsDisplayName(context, uri)
                        val text = context.contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)
                            ?.use { it.readText() }
                            ?: error("无法读取文件")
                        name to IcsParser.parse(
                            text = text,
                            term = currentTerm,
                            periods = currentPeriods,
                            defaultZone = ZoneId.systemDefault()
                        )
                    }
                }
                icsLoading = false
                parsed.onSuccess { (name, result) ->
                    icsFileName = name
                    icsPreview = result
                }.onFailure {
                    icsError = it.message ?: "解析失败，请确认文件是 .ics"
                }
            }
        }
    }

    val screenshotPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            screenshotParsing = true
            screenshotError = null
            scope.launch {
                val compressed = withContext(Dispatchers.IO) {
                    runCatching { ImageCompressor.compress(context, uri) }
                }
                screenshotParsing = false
                compressed.onSuccess {
                    screenshotBitmap = it.bitmap
                    screenshotBytes = it.bytes
                    showImageConsent = true
                }.onFailure {
                    screenshotError = it.message ?: "图片处理失败"
                }
            }
        }
    }

    fun startScreenshotParsing() {
        val bitmap = screenshotBitmap ?: return
        screenshotParsing = true
        screenshotFailureMessage = null
        scope.launch {
            val outcome = try {
                withTimeout(30_000) {
                    activityParser.parse(
                        bitmap,
                        today,
                        ZoneId.of("Asia/Shanghai")
                    )
                }
            } catch (e: TimeoutCancellationException) {
                ActivityParseOutcome.Failure("", "本机 OCR 超时，请重试或手动填写")
            } catch (e: Exception) {
                ActivityParseOutcome.Failure(
                    "",
                    "本机 OCR 失败：${e.message ?: "无法识别这张图片"}"
                )
            }
            screenshotParsing = false
            when (outcome) {
                is ActivityParseOutcome.Success -> {
                    screenshotPreview = outcome.schedule
                    screenshotFailureMessage = null
                    showScreenshotPreview = true
                }
                is ActivityParseOutcome.Failure -> {
                    screenshotPreview = null
                    screenshotFailureMessage = outcome.message
                    showScreenshotPreview = true
                }
            }
        }
    }

    val weekStart = term.mondayOfWeek(selectedWeek)
    val currentTermCourses = snapshot.courses.filter { it.course.termId == term.id }
    val baseOccurrences = currentTermCourses.flatMap { item ->
        item.sessions
            .filter { selectedWeek in it.weeks }
            .map { Occurrence(item.course, it) }
    }
    val conflictPairs = findConflictPairs(baseOccurrences)
    val visibleConflictPairs = conflictPairs.filter {
        it.first.session.id !in mutedConflictIds && it.second.session.id !in mutedConflictIds
    }
    val conflictIds = conflictSessionIds(conflictPairs)
    val occurrences = baseOccurrences.map {
        if (it.session.id in conflictIds && it.session.id !in mutedConflictIds) {
            it.copy(isConflict = true)
        } else {
            it
        }
    }
    val visibleSecondClass = if (showSecondClass) {
        filterSecondClassForWeek(
            activities = secondClassActivities,
            weekStart = weekStart,
            term = term,
            periods = periods,
            occurrences = occurrences
        )
    } else {
        emptyList()
    }
    val currentWeekOccurrences = currentTermCourses.flatMap { item ->
        item.sessions
            .filter { currentWeek in it.weeks }
            .map { Occurrence(item.course, it) }
    }
    val todoBadge = snapshot.todos.count { it.date == today && !it.completed }
    val hasReminderCourses = currentTermCourses.any { it.course.reminderEnabled }
    val notificationsEnabled = ReminderScheduler.notificationsEnabled(context)
    val exactAlarmsEnabled = ReminderScheduler.canScheduleExact(context)
    val batteryIgnoring = ReminderScheduler.isIgnoringBatteryOptimizations(context)
    val reminderWarning = hasReminderCourses &&
        (!notificationsEnabled || !exactAlarmsEnabled || !batteryIgnoring)

    fun openAdd() {
        editorTarget = null
        showEditor = true
    }

    fun openEdit(item: CourseWithSessions) {
        editorTarget = item
        showEditor = true
    }

    fun warnIfNeeded(saved: CourseWithSessions) {
        val firstSession = saved.sessions.firstOrNull() ?: return
        val conflicts = findConflicts(saved.course, firstSession, currentTermCourses)
        if (conflicts.isNotEmpty()) {
            conflictCourseName = saved.course.name
            conflictWarning = conflicts
        }
    }

    fun beginAddSubscription(name: String, url: String) {
        subscriptionNotice = null
        showAddSubscription = false
        icsLoading = true
        icsError = null
        scope.launch {
            val fetched = withContext(Dispatchers.IO) {
                IcsFetcher.fetch(url, null, null)
            }
            icsLoading = false
            when (fetched) {
                is IcsFetchResult.Success -> {
                    val parsed = runCatching {
                        IcsParser.parse(
                            text = fetched.text,
                            term = term,
                            periods = periods.toList(),
                            defaultZone = ZoneId.systemDefault()
                        )
                    }.getOrNull()
                    if (parsed == null || parsed.drafts.isEmpty()) {
                        icsError = "没有解析到可导入的课程"
                    } else {
                        val displayName = name.ifBlank { url }
                        icsFileName = displayName
                        pendingSubscription = PendingSubscription(
                            mode = SubscriptionMode.ADD,
                            subscription = null,
                            name = name,
                            url = url,
                            parse = parsed,
                            etag = fetched.etag,
                            lastModified = fetched.lastModified
                        )
                        icsPreview = parsed
                    }
                }
                is IcsFetchResult.NotModified -> {
                    icsError = "服务器返回没有更新，请直接重试"
                }
                is IcsFetchResult.Failure -> {
                    icsError = fetched.message
                }
            }
        }
    }

    fun refreshSubscription(subscription: IcsSubscription) {
        subscriptionNotice = null
        showSubscriptions = false
        icsLoading = true
        icsError = null
        scope.launch {
            val fetched = withContext(Dispatchers.IO) {
                IcsFetcher.fetch(subscription.url, subscription.etag, subscription.lastModified)
            }
            icsLoading = false
            when (fetched) {
                is IcsFetchResult.Success -> {
                    val parsed = runCatching {
                        IcsParser.parse(
                            text = fetched.text,
                            term = term,
                            periods = periods.toList(),
                            defaultZone = ZoneId.systemDefault()
                        )
                    }.getOrNull()
                    if (parsed == null || parsed.drafts.isEmpty()) {
                        snapshot = store.markSubscriptionChecked(
                            current = snapshot,
                            subscription = subscription,
                            etag = fetched.etag,
                            lastModified = fetched.lastModified,
                            error = "没有可导入事件"
                        )
                        icsError = "《${subscription.name}》没有可导入的课程"
                    } else {
                        icsFileName = subscription.name
                        pendingSubscription = PendingSubscription(
                            mode = SubscriptionMode.REFRESH,
                            subscription = subscription,
                            name = subscription.name,
                            url = subscription.url,
                            parse = parsed,
                            etag = fetched.etag,
                            lastModified = fetched.lastModified
                        )
                        icsPreview = parsed
                    }
                }
                is IcsFetchResult.NotModified -> {
                    snapshot = store.markSubscriptionChecked(
                        current = snapshot,
                        subscription = subscription,
                        etag = fetched.etag,
                        lastModified = fetched.lastModified,
                        error = null
                    )
                    importMessage = "《${subscription.name}》没有更新"
                }
                is IcsFetchResult.Failure -> {
                    snapshot = store.markSubscriptionChecked(
                        current = snapshot,
                        subscription = subscription,
                        etag = subscription.etag,
                        lastModified = subscription.lastModified,
                        error = fetched.message,
                        advanceSchedule = false
                    )
                    icsError = "《${subscription.name}》刷新失败：${fetched.message}"
                }
            }
        }
    }

    fun refreshLatestSubscription() {
        subscriptionNotice = null
        if (autoRefreshing) {
            subscriptionNotice = "正在自动刷新订阅，请稍候"
            return
        }
        val subscription = snapshot.subscriptions.lastOrNull()
        if (subscription == null) {
            subscriptionNotice = "还没有订阅链接，请先通过“导入 → 订阅 .ics 链接”添加"
            return
        }
        refreshSubscription(subscription)
    }

    fun refreshAll() {
        if (refreshRunning) return
        if (!refreshLimiter.tryAcquire(RefreshRateLimiter.KEY_TIMETABLE)) {
            val wait = refreshLimiter.remainingSeconds(RefreshRateLimiter.KEY_TIMETABLE)
            subscriptionNotice = "课表刷新过于频繁，请 $wait 秒后再试"
            return
        }
        refreshRunning = true
        subscriptionNotice = null
        val added = mutableListOf<String>()
        val removed = mutableListOf<String>()
        val messages = mutableListOf<String>()
        scope.launch {
            var working = snapshot
            try {
                // 二课：拉取已参加活动，补充新活动、移除已消失的自动二课。
                if (hduHelpConfigured) {
                    when (val joined = withContext(Dispatchers.IO) {
                        HduHelpSecondClassSource(context).fetchJoinedActivities()
                    }) {
                        is SecondClassQueryResult.Success -> {
                            val joinedIds = joined.activities.map { it.id }.toSet()
                            val autoCourses = working.courses.filter {
                                it.course.secondClassJoined &&
                                    it.course.secondClassId != null
                            }
                            val missing = autoCourses.filter {
                                it.course.secondClassId !in joinedIds
                            }
                            if (missing.isNotEmpty()) {
                                working = store.deleteCourses(
                                    working,
                                    missing.map { it.course.id }.toSet()
                                )
                                removed.addAll(missing.map { it.course.name })
                            }
                            val scheduledIds = working.courses
                                .mapNotNull { it.course.secondClassId }
                                .toSet()
                            val nowDateTime = LocalDateTime.now()
                            joined.activities
                                .filter { it.id !in scheduledIds }
                                .filter { it.end?.isAfter(nowDateTime) == true }
                                .forEach { activity ->
                                    val draft = buildSecondClassCourse(activity, term, periods)
                                    if (draft != null) {
                                        working = store.addCourse(
                                            working,
                                            draft.first,
                                            draft.second
                                        )
                                        added.add(activity.title)
                                    }
                                }
                        }
                        is SecondClassQueryResult.Unavailable -> {
                            messages.add(joined.message)
                        }
                    }
                } else {
                    messages.add("未登录二课，已跳过二课同步")
                }

                // 订阅：只把新增/移除写入并展示；已存在课程的时间更新静默处理。
                val subscription = working.subscriptions.lastOrNull()
                if (subscription != null) {
                    when (val fetched = withContext(Dispatchers.IO) {
                        IcsFetcher.fetch(
                            subscription.url,
                            subscription.etag,
                            subscription.lastModified
                        )
                    }) {
                        is IcsFetchResult.Success -> {
                            val parsed = runCatching {
                                IcsParser.parse(
                                    text = fetched.text,
                                    term = term,
                                    periods = periods.toList(),
                                    defaultZone = ZoneId.systemDefault()
                                )
                            }.getOrNull()
                            val drafts = parsed?.drafts.orEmpty()
                            val existing = working.courses.filter {
                                it.course.subscriptionId == subscription.id
                            }
                            val existingUids = existing.mapNotNull { it.course.icsUid }.toSet()
                            val incomingUids = drafts.mapNotNull { it.course.icsUid }.toSet()
                            val removedCourses = existing.filter {
                                it.course.icsUid != null &&
                                    it.course.icsUid !in incomingUids
                            }
                            val newNames = drafts
                                .filter {
                                    val uid = it.course.icsUid
                                    uid == null || uid !in existingUids
                                }
                                .map { it.course.name }
                            if (newNames.isNotEmpty()) {
                                val write = store.importCourses(
                                    working,
                                    drafts.map { CourseWithSessions(it.course, it.sessions) }
                                )
                                working = write.snapshot
                                added.addAll(newNames)
                            }
                            if (removedCourses.isNotEmpty()) {
                                working = store.deleteCourses(
                                    working,
                                    removedCourses.map { it.course.id }.toSet()
                                )
                                removed.addAll(removedCourses.map { it.course.name })
                            }
                            working = store.markSubscriptionChecked(
                                current = working,
                                subscription = subscription,
                                etag = fetched.etag,
                                lastModified = fetched.lastModified,
                                error = null
                            )
                        }
                        is IcsFetchResult.NotModified -> {
                            working = store.markSubscriptionChecked(
                                current = working,
                                subscription = subscription,
                                etag = fetched.etag,
                                lastModified = fetched.lastModified,
                                error = null
                            )
                        }
                        is IcsFetchResult.Failure -> {
                            working = store.markSubscriptionChecked(
                                current = working,
                                subscription = subscription,
                                etag = subscription.etag,
                                lastModified = subscription.lastModified,
                                error = fetched.message,
                                advanceSchedule = false
                            )
                            messages.add("《${subscription.name}》刷新失败：${fetched.message}")
                        }
                    }
                }

                snapshot = working
                if (added.isEmpty() && removed.isEmpty()) {
                    subscriptionNotice = messages.ifEmpty {
                        listOf("刷新完成：没有新增或移除的课程")
                    }.joinToString("\n")
                } else {
                    refreshDiff = RefreshDiff(
                        added = added.distinct(),
                        removed = removed.distinct()
                    )
                }
            } catch (e: Exception) {
                subscriptionNotice = "刷新失败：${e.message ?: "未知错误"}"
            } finally {
                refreshRunning = false
            }
        }
    }

    fun loadSecondClass(force: Boolean) {
        if (!hduHelpConfigured || HduHelpTokenStore.load(context) == null) {
            secondClassActivities = emptyList()
            secondClassLoading = false
            secondClassError = "请先在设置里配置杭电助手令牌"
            return
        }
        if (force && !refreshLimiter.tryAcquire(RefreshRateLimiter.KEY_TIMETABLE)) {
            val wait = refreshLimiter.remainingSeconds(RefreshRateLimiter.KEY_TIMETABLE)
            subscriptionNotice = "课表刷新过于频繁，请 $wait 秒后再试"
            return
        }
        secondClassLoading = true
        secondClassError = null
        scope.launch {
            when (val result = withContext(Dispatchers.IO) {
                HduHelpSecondClassSource(context).fetchAvailableActivities()
            }) {
                is SecondClassQueryResult.Success -> {
                    secondClassActivities = result.activities
                    secondClassError = null
                }
                is SecondClassQueryResult.Unavailable -> {
                    secondClassActivities = emptyList()
                    secondClassError = result.message
                }
            }
            secondClassLoading = false
        }
    }

    fun openSecondClassDetail(activity: SecondClassActivity) {
        selectedSecondClass = activity
        secondClassApplyError = null
        val token = HduHelpTokenStore.load(context)
        if (token == null) {
            secondClassDetailLoading = false
            secondClassError = "请先在设置里配置杭电助手令牌"
            return
        }
        secondClassDetailLoading = true
        scope.launch {
            runCatching {
                HduHelpSecondClassApi.getDetail(token, activity.id)
            }.onSuccess { detail ->
                if (selectedSecondClass?.id == activity.id) {
                    selectedSecondClass = detail
                }
            }.onFailure { error ->
                secondClassError = "活动详情读取失败：${error.message ?: "未知错误"}"
            }
            secondClassDetailLoading = false
        }
    }

    fun isSubscriptionDue(subscription: IcsSubscription): Boolean {
        if (subscription.lastCheckedAt <= 0L) return true
        val last = Instant.ofEpochMilli(subscription.lastCheckedAt)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
        return !last.plusMonths(1).isAfter(today)
    }

    LaunchedEffect(Unit) {
        val due = snapshot.subscriptions.filter { isSubscriptionDue(it) }
        if (due.isEmpty()) return@LaunchedEffect
        autoRefreshing = true
        var working = snapshot
        val notices = mutableListOf<String>()
        due.forEach { subscription ->
            when (val fetched = withContext(Dispatchers.IO) {
                IcsFetcher.fetch(subscription.url, subscription.etag, subscription.lastModified)
            }) {
                is IcsFetchResult.Success -> {
                    val parsed = runCatching {
                        IcsParser.parse(
                            text = fetched.text,
                            term = working.term,
                            periods = periods.toList(),
                            defaultZone = ZoneId.systemDefault()
                        )
                    }.getOrNull()
                    if (parsed == null || parsed.drafts.isEmpty()) {
                        working = store.markSubscriptionChecked(
                            working, subscription, fetched.etag, fetched.lastModified,
                            error = "没有可导入事件"
                        )
                        notices.add("《${subscription.name}》没有可导入事件")
                    } else if (parsed.globalIssues.isNotEmpty()) {
                        working = store.markSubscriptionChecked(
                            working, subscription, fetched.etag, fetched.lastModified,
                            error = "有更新，但需要手动确认"
                        )
                        notices.add(
                            "《${subscription.name}》有更新但需要手动确认：" +
                                parsed.globalIssues.first()
                        )
                    } else {
                        val blockingIssue = parsed.drafts
                            .flatMap { it.issues }
                            .firstOrNull { issue ->
                                !issue.contains("未对齐节次") &&
                                    !issue.contains("未指定时区")
                            }
                        if (blockingIssue != null) {
                            working = store.markSubscriptionChecked(
                                working, subscription, fetched.etag, fetched.lastModified,
                                error = "有更新，但需要手动确认：$blockingIssue"
                            )
                            notices.add(
                                "《${subscription.name}》有更新但需要手动确认：$blockingIssue"
                            )
                        } else {
                            val warningCount = parsed.drafts.sumOf { it.issues.size }
                            val write = store.applySubscription(
                                current = working,
                                subscription = subscription,
                                drafts = parsed.drafts.map {
                                    CourseWithSessions(it.course, it.sessions)
                                },
                                etag = fetched.etag,
                                lastModified = fetched.lastModified
                            )
                            working = write.snapshot
                            notices.add(
                                "《${subscription.name}》自动刷新：新增 ${write.added}，更新 ${write.updated}" +
                                    if (warningCount > 0) "（$warningCount 条时间映射提示，可手动刷新查看）" else ""
                            )
                        }
                    }
                }
                is IcsFetchResult.NotModified -> {
                    working = store.markSubscriptionChecked(
                        working, subscription, fetched.etag, fetched.lastModified, error = null
                    )
                }
                is IcsFetchResult.Failure -> {
                    working = store.markSubscriptionChecked(
                        working, subscription, subscription.etag, subscription.lastModified,
                        error = fetched.message, advanceSchedule = false
                    )
                    notices.add("《${subscription.name}》刷新失败：${fetched.message}")
                }
            }
        }
        snapshot = working
        autoRefreshing = false
        if (notices.isNotEmpty()) {
            subscriptionNotice = notices.joinToString("\n")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBackground)
            .safeDrawingPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (activePage == 0) {
                    SunrunScreen(
                        campus = selectedCampus,
                        refreshVersion = sunrunRefreshVersion
                    )
                } else if (activePage == 3) {
                    SettingsScreen(
                        selectedCampus = selectedCampus,
                        onCampusChange = { campus ->
                            selectedCampus = campus
                            preferences.saveCampus(campus)
                        },
                        onEditPeriods = { showPeriodEditor = true },
                        onReminderSettings = { showReminderSettings = true },
                        onCourseReminders = { showCourseReminders = true },
                        homeworkSyncEnabled = homeworkSyncEnabled,
                        homeworkSyncTime = homeworkSyncTime,
                        onHomeworkSyncChange = { enabled ->
                            homeworkSyncEnabled = enabled
                            preferences.saveHomeworkSyncEnabled(enabled)
                        },
                        onHomeworkSyncTimeChange = { time ->
                            homeworkSyncTime = time
                            preferences.saveHomeworkSyncTime(time)
                            HomeworkAutoSyncScheduler.schedule(context)
                        },
                        hduHelpConfigured = hduHelpConfigured,
                        hduHelpTesting = hduHelpTesting,
                        hduHelpTestMessage = hduHelpTestMessage,
                        onConfigureHduHelp = { showHduHelpTokenDialog = true },
                        onTestHduHelp = {
                            val token = HduHelpTokenStore.load(context)
                            if (token == null) {
                                hduHelpTestMessage = "✗ 还没有配置令牌"
                            } else {
                                hduHelpTesting = true
                                hduHelpTestMessage = null
                                settingsScope.launch {
                                    val result = HduHelpApi.testToken(token)
                                    hduHelpTesting = false
                                    hduHelpTestMessage = (if (result.ok) "✓ " else "✗ ") + result.message
                                }
                            }
                        },
                        onClearHduHelpToken = {
                            HduHelpTokenStore.clear(context)
                            hduHelpConfigured = false
                            hduHelpTestMessage = null
                        },
                        onClearData = {
                            runCatching {
                                UserDataCleaner.clear(context, store)
                            }.onSuccess { cleared ->
                                snapshot = cleared
                                selectedWeek = cleared.term.weekOf(today)
                                selectedCampus = Campus.XIASHA
                                periods.clear()
                                periods.addAll(SampleTimetable.periods)
                                hduHelpConfigured = false
                                hduHelpTesting = false
                                hduHelpTestMessage = null
                                xuexitongLoggedIn = false
                                xuexitongLastSync = null
                                xuexitongSyncPreview = null
                                xuexitongSubmitted = 0
                                xuexitongNotice = null
                                secondClassActivities = emptyList()
                                secondClassError = null
                                secondClassLoading = false
                                selectedSecondClass = null
                                selectedSecondClassGroup = null
                                showSecondClass = false
                                sunrunResetVersion++
                                importMessage = "已清除课表、待办和登录状态"
                            }.onFailure { error ->
                                importMessage = "清除失败：${error.message ?: "未知错误"}"
                            }
                        }
                    )
                } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                if (page == 0) {
                    SunrunScreen(
                        campus = selectedCampus,
                        resetVersion = sunrunResetVersion,
                        refreshVersion = sunrunRefreshVersion
                    )
                } else if (page == 3) {
    SettingsScreen(
                            selectedCampus = selectedCampus,
                            onCampusChange = { campus ->
                                selectedCampus = campus
                                preferences.saveCampus(campus)
                            },
                            onEditPeriods = { showPeriodEditor = true },
                            onReminderSettings = { showReminderSettings = true },
                            onCourseReminders = { showCourseReminders = true },
                            homeworkSyncEnabled = homeworkSyncEnabled,
                            homeworkSyncTime = homeworkSyncTime,
                            onHomeworkSyncChange = { enabled ->
                                homeworkSyncEnabled = enabled
                                preferences.saveHomeworkSyncEnabled(enabled)
                            },
                            onHomeworkSyncTimeChange = { time ->
                                homeworkSyncTime = time
                                preferences.saveHomeworkSyncTime(time)
                                HomeworkAutoSyncScheduler.schedule(context)
                            },
                            hduHelpConfigured = hduHelpConfigured,
                            hduHelpTesting = hduHelpTesting,
                            hduHelpTestMessage = hduHelpTestMessage,
                            onConfigureHduHelp = { showHduHelpTokenDialog = true },
                            onTestHduHelp = {
                                val token = HduHelpTokenStore.load(context)
                                if (token == null) {
                                    hduHelpTestMessage = "✗ 还没有配置令牌"
                                } else {
                                    hduHelpTesting = true
                                    hduHelpTestMessage = null
                                    settingsScope.launch {
                                        val result = HduHelpApi.testToken(token)
                                        hduHelpTesting = false
                                        hduHelpTestMessage = (if (result.ok) "✓ " else "✗ ") + result.message
                                    }
                                }
                            },
                            onClearHduHelpToken = {
                                HduHelpTokenStore.clear(context)
                                hduHelpConfigured = false
                                hduHelpTestMessage = null
                            },
                            onClearData = {
                                runCatching {
                                    UserDataCleaner.clear(context, store)
                                }.onSuccess { cleared ->
                                    snapshot = cleared
                                    selectedWeek = cleared.term.weekOf(today)
                                    selectedCampus = Campus.XIASHA
                                    periods.clear()
                                    periods.addAll(SampleTimetable.periods)
                                    hduHelpConfigured = false
                                    hduHelpTesting = false
                                    hduHelpTestMessage = null
                                    xuexitongLoggedIn = false
                                    xuexitongLastSync = null
                                    xuexitongSyncPreview = null
                                    xuexitongSubmitted = 0
                                    xuexitongNotice = null
                                    secondClassActivities = emptyList()
                                    secondClassError = null
                                    secondClassLoading = false
                                    selectedSecondClass = null
                                    selectedSecondClassGroup = null
                                    showSecondClass = false
                                    sunrunResetVersion++
                                    homeworkSyncEnabled = preferences.isHomeworkSyncEnabled()
                                    homeworkSyncTime = preferences.homeworkSyncTime()
                                    HomeworkAutoSyncScheduler.schedule(context)
                                    importMessage = "已清除课表、待办和登录状态"
                                }.onFailure { error ->
                                    importMessage = "清除失败：${error.message ?: "未知错误"}"
                                }
                            }
                        )
                } else if (page == 1) {
                    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            TimetableHeader(
                term = term,
                selectedWeek = selectedWeek,
                currentWeek = currentWeek,
                weekStart = weekStart,
                onPrev = { selectedWeek = (selectedWeek - 1).coerceAtLeast(1) },
                onNext = { selectedWeek = (selectedWeek + 1).coerceAtMost(term.totalWeeks) },
                onTermClick = { showTermManager = true },
                onImport = { showImportOptions = true }
            )

            if (!term.isInTerm(today)) {
                SubscriptionStatusBanner(
                    text = "今天不在当前学期范围内，显示第 $selectedWeek 周",
                    onDismiss = null
                )
            }
            if (reminderWarning) {
                ReminderWarningBanner(onSettings = { showReminderSettings = true })
            }
            if (autoRefreshing) {
                SubscriptionStatusBanner(
                    text = "正在自动刷新订阅…",
                    onDismiss = null
                )
            }
            subscriptionNotice?.let { notice ->
                SubscriptionStatusBanner(
                    text = notice,
                    onDismiss = { subscriptionNotice = null }
                )
            }

            if (visibleConflictPairs.isNotEmpty() && !conflictBannerClosed) {
                ConflictBanner(
                    pairs = visibleConflictPairs,
                    periods = periods,
                    expanded = conflictBannerExpanded,
                    onToggleExpanded = { conflictBannerExpanded = !conflictBannerExpanded },
                    onClose = { conflictBannerClosed = true },
                    onJump = { pair ->
                        val session = pair.first.session
                        selectedWeek = session.weeks.firstOrNull() ?: selectedWeek
                    },
                    onKeep = { pair ->
                        mutedConflictIds = mutedConflictIds +
                            pair.first.session.id + pair.second.session.id
                    }
                )
            }

            if (showSecondClass) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("二课日程", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(
                                text = when {
                                    secondClassLoading -> "正在获取二课列表…"
                                    secondClassError != null -> secondClassError!!
                                    else -> "本周 ${visibleSecondClass.size} 个无冲突活动，点击虚线色块查看"
                                },
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!hduHelpConfigured) {
                            TextButton(onClick = { activePage = 3 }) {
                                Text("配置令牌", fontSize = 11.sp)
                            }
                        } else {
                            TextButton(onClick = { loadSecondClass(force = true) }) {
                                Text("刷新", fontSize = 11.sp)
                            }
                        }
                        TextButton(onClick = {
                            showSecondClass = false
                            selectedSecondClass = null
                        }) {
                            Text("退出", fontSize = 11.sp)
                        }
                    }
                }
            }

            WeekdayHeader(
                weekStart = weekStart,
                today = today,
                onRefresh = {
                    if (showSecondClass) loadSecondClass(force = true) else refreshAll()
                }
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (currentTermCourses.isEmpty() && !showSecondClass) {
                    EmptyTimetable(onAdd = { openAdd() })
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        TimetableGrid(
                            weekStart = weekStart,
                            today = today,
                            periods = periods,
                            occurrences = occurrences,
                            onCourseClick = { occurrence ->
                                detailTarget = snapshot.courses
                                    .firstOrNull { it.course.id == occurrence.course.id }
                            },
                            secondClassActivities = visibleSecondClass,
                            onSecondClassClick = { group ->
                                if (group.size == 1) {
                                    openSecondClassDetail(group.first())
                                } else {
                                    selectedSecondClassGroup = group
                                }
                            },
                            selectedCampus = selectedCampus
                        )
                        Spacer(Modifier.height(96.dp))
                    }

                    if (occurrences.isEmpty() && !showSecondClass) {
                        EmptyWeekCard(
                            onAdd = { openAdd() },
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(start = 20.dp, end = 20.dp, bottom = 100.dp),
            horizontalAlignment = Alignment.End
        ) {
            if (!showSecondClass) {
                AddActionButton(
                    text = "添加课程",
                    onClick = { showAddCourseMenu = true }
                )
            }
            if (selectedWeek != currentWeek && !showSecondClass) {
                Spacer(Modifier.height(8.dp))
                AddActionButton(
                    text = "回到本周",
                    onClick = { selectedWeek = currentWeek }
                )
            }
        }
                    }
                } else {
                        TodoScreen(
                            todos = snapshot.todos,
                            currentWeek = currentWeek,
                            term = term,
                            today = today,
                            onAddTodos = { drafts ->
                                snapshot = store.addTodos(snapshot, drafts)
                            },
                            onToggle = { todo ->
                                snapshot = store.toggleTodo(snapshot, todo.id)
                                HomeworkReminderScheduler.rescheduleAll(context, snapshot.todos)
                            },
                            onUpdateTodo = { edited ->
                                snapshot = store.updateTodo(snapshot, edited)
                                HomeworkReminderScheduler.rescheduleAll(context, snapshot.todos)
                            },
                            homeworkLoggedIn = hduHelpConfigured,
                            homeworkSyncEnabled = homeworkSyncEnabled,
                            homeworkSyncing = xuexitongSyncing,
                            homeworkLastSync = xuexitongLastSync,
                            onSyncHomework = {
                                if (!hduHelpConfigured) {
                                    activePage = 3
                                    xuexitongNotice = "请先在设置里配置杭电助手令牌"
                                } else {
                                    val token = HduHelpTokenStore.load(context)
                                    if (token == null) {
                                        activePage = 3
                                        xuexitongNotice = "请先在设置里配置杭电助手令牌"
                                    } else if (!refreshLimiter.tryAcquire(RefreshRateLimiter.KEY_XUEXITONG)) {
                                        val wait = refreshLimiter.remainingSeconds(
                                            RefreshRateLimiter.KEY_XUEXITONG
                                        )
                                        xuexitongNotice = "学习通同步过于频繁，请 $wait 秒后再试"
                                    } else {
                                        xuexitongSyncing = true
                                        settingsScope.launch {
                                            runCatching {
                                                HduHelpSyncApi.fetchHomework(token)
                                            }.onSuccess { payload ->
                                                val tasks = payload.items.mapNotNull { item ->
                                                    val deadline = item.deadline
                                                        ?: return@mapNotNull null
                                                    HomeworkTask(
                                                        externalId = if (item.id.isNotBlank()) {
                                                            "hduhelp:${item.id}"
                                                        } else {
                                                            "hduhelp:${item.courseName}:${item.title}:${item.deadline}"
                                                        },
                                                        courseName = item.courseName,
                                                        title = item.title,
                                                        deadline = deadline,
                                                        submitted = item.submitted
                                                    )
                                                }
                                                xuexitongSubmitted = tasks.count { it.submitted }
                                                val existingIds = snapshot.todos
                                                    .mapNotNull { it.externalId }
                                                    .toSet()
                                                val now = LocalDateTime.now()
                                                val newTasks = tasks
                                                    .filter {
                                                        !it.submitted &&
                                                            it.deadline.isAfter(now) &&
                                                            it.externalId !in existingIds
                                                    }
                                                    .distinctBy { it.externalId }
                                                if (tasks.isEmpty()) {
                                                    xuexitongNotice = "学习通没有返回带截止时间的作业"
                                                    val stamp = LocalDateTime.now()
                                                        .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
                                                    xuexitongLastSync = "$stamp · 没有变化"
                                                    HomeworkSyncRecord.save(context, "没有变化")
                                                } else if (newTasks.isEmpty()) {
                                                    xuexitongNotice = "没有新的未完成作业需要添加"
                                                    val stamp = LocalDateTime.now()
                                                        .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
                                                    xuexitongLastSync = "$stamp · 没有变化"
                                                    HomeworkSyncRecord.save(context, "没有变化")
                                                } else {
                                                    xuexitongSyncPreview = newTasks
                                                    if (!payload.complete) {
                                                        xuexitongNotice = "学习通列表可能不完整，请核对预览"
                                                    }
                                                }
                                            }.onFailure { error ->
                                                xuexitongNotice = "学习通读取失败：${error.message ?: "未知错误"}"
                                            }
                                            xuexitongSyncing = false
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
                }
                }
        }
        Box(modifier = Modifier.align(Alignment.BottomCenter)) {
            BottomNavBar(
                selectedIndex = pagerState.currentPage,
                todoBadge = todoBadge,
                onSelectCourse = {
                    activePage = 1
                    scope.launch { pagerState.animateScrollToPage(1) }
                },
                onSelectTodo = {
                    activePage = 2
                    scope.launch { pagerState.animateScrollToPage(2) }
                },
                onSunRun = { activePage = 1; scope.launch { pagerState.animateScrollToPage(0) } },
                onSettings = { activePage = 1; scope.launch { pagerState.animateScrollToPage(3) } },
                onMapClick = { showCampusMap = true },
                onCheckInClick = { showCheckIn = true }
            )
        }
    }

    if (showCampusMap) {
        CampusMapDialog(
            campus = selectedCampus,
            onDismiss = { showCampusMap = false }
        )
    }

    if (showCheckIn) {
        CheckInDialog(onDismiss = { showCheckIn = false })
    }

    xuexitongSyncPreview?.let { preview ->
        HomeworkSyncDialog(
            tasks = preview,
            submittedCount = xuexitongSubmitted,
            onDismiss = { xuexitongSyncPreview = null },
            onConfirm = { chosen ->
                val (updated, summary) = store.mergeHomework(snapshot, chosen)
                snapshot = updated
                HomeworkReminderScheduler.rescheduleAll(context, updated.todos)
                val text = summary.describe()
                HomeworkSyncRecord.save(context, text)
                val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
                xuexitongLastSync = "$stamp · $text"
                xuexitongNotice = "同步完成：$text"
                xuexitongSyncPreview = null
            }
        )
    }

    xuexitongNotice?.let { notice ->
        AlertDialog(
            onDismissRequest = { xuexitongNotice = null },
            title = { Text("同步结果", fontSize = 14.sp) },
            text = { Text(notice, fontSize = 12.sp) },
            confirmButton = {
                TextButton(onClick = { xuexitongNotice = null }) {
                    Text("知道了", fontSize = 12.sp)
                }
            }
        )
    }

    if (showTextImport) {
        TextImportDialog(
            term = term,
            periods = periods,
            today = today,
            onDismiss = { showTextImport = false },
            onSave = { course, session ->
                val updated = store.addCourse(snapshot, course, session)
                snapshot = updated
                val saved = updated.courses.maxByOrNull { it.course.id }
                showTextImport = false
                importMessage = "已加入课表：${course.name}"
                saved?.let { warnIfNeeded(it) }
            }
        )
    }

    selectedSecondClassGroup?.let { group ->
        SecondClassGroupDialog(
            activities = group,
            onSelect = { activity ->
                selectedSecondClassGroup = null
                openSecondClassDetail(activity)
            },
            onDismiss = { selectedSecondClassGroup = null }
        )
    }

    selectedSecondClass?.let { activity ->
        SecondClassDetailDialog(
            activity = activity,
            alreadyAdded = snapshot.courses.any {
                it.course.secondClassId == activity.id
            },
            applying = secondClassApplying,
            loading = secondClassDetailLoading,
            error = secondClassApplyError,
            onDismiss = { selectedSecondClass = null },
            onApply = {
                val token = HduHelpTokenStore.load(context)
                if (token == null) {
                    secondClassApplyError = "请先在设置里配置杭电助手令牌"
                } else {
                    secondClassApplying = true
                    secondClassApplyError = null
                    scope.launch {
                        runCatching {
                            HduHelpSecondClassApi.apply(token, activity.id)
                        }.onSuccess { result ->
                            if (result.ok) {
                                val joinedActivity = activity.copy(joined = true)
                                val draft = buildSecondClassCourse(joinedActivity, term, periods)
                                if (draft != null) {
                                    snapshot = store.addCourse(snapshot, draft.first, draft.second)
                                }
                                importMessage = "报名成功：${activity.title}"
                                selectedSecondClass = null
                            } else {
                                secondClassApplyError = result.message
                            }
                        }.onFailure { error ->
                            secondClassApplyError = "报名失败：${error.message ?: "未知错误"}"
                        }
                        secondClassApplying = false
                    }
                }
            }
        )
    }

    refreshDiff?.let { diff ->
        AlertDialog(
            onDismissRequest = { refreshDiff = null },
            title = { Text("刷新结果") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (diff.added.isNotEmpty()) {
                        Text("新增课程", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        diff.added.forEach {
                            Text("+ $it", fontSize = 12.sp, modifier = Modifier.padding(vertical = 2.dp))
                        }
                    }
                    if (diff.removed.isNotEmpty()) {
                        if (diff.added.isNotEmpty()) Spacer(Modifier.height(8.dp))
                        Text("移除课程", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        diff.removed.forEach {
                            Text("- $it", fontSize = 12.sp, modifier = Modifier.padding(vertical = 2.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { refreshDiff = null }) {
                    Text("知道了")
                }
            }
        )
    }

    if (showSubscriptions) {
        SubscriptionsDialog(
            subscriptions = snapshot.subscriptions,
            onAdd = {
                showSubscriptions = false
                showAddSubscription = true
            },
            onRefresh = { subscription -> refreshSubscription(subscription) },
            onDelete = { subscription ->
                showSubscriptions = false
                deleteSubscriptionTarget = subscription
            },
            onDismiss = { showSubscriptions = false }
        )
    }

    if (showAddSubscription) {
        val remembered = snapshot.subscriptions.lastOrNull()
        AddSubscriptionDialog(
            initialUrl = remembered?.url.orEmpty(),
            initialName = remembered?.name.orEmpty(),
            onDismiss = { showAddSubscription = false },
            onFetch = { name, url -> beginAddSubscription(name, url) }
        )
    }

    deleteSubscriptionTarget?.let { subscription ->
        AlertDialog(
            onDismissRequest = { deleteSubscriptionTarget = null },
            title = { Text("删除订阅？") },
            text = {
                Text("只删除订阅《${subscription.name}》，已导入的课程会保留，不会从课表中删除。")
            },
            confirmButton = {
                TextButton(onClick = {
                    snapshot = store.deleteSubscription(snapshot, subscription.id)
                    deleteSubscriptionTarget = null
                }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteSubscriptionTarget = null }) {
                    Text("取消")
                }
            }
        )
    }

    if (showImportOptions) {
        ImportOptionsDialog(
            onImportHduHelp = {
                showImportOptions = false
                if (!hduHelpConfigured) {
                    activePage = 3
                    importMessage = "请先在设置里配置杭电助手令牌"
                } else {
                    val token = HduHelpTokenStore.load(context)
                    if (token == null) {
                        activePage = 3
                        importMessage = "请先在设置里配置杭电助手令牌"
                    } else {
                        importMessage = "正在读取杭电助手课表…"
                        settingsScope.launch {
                            runCatching {
                                val payload = HduHelpSyncApi.fetchSchedule(token)
                                payload to HduHelpMapper.map(payload)
                            }.onSuccess { (payload, drafts) ->
                                if (drafts.isEmpty()) {
                                    importMessage = "杭电助手返回的课表为空"
                                } else {
                                    hduHelpCurrentWeek = payload.currentWeek
                                    hduHelpSchedulePreview = drafts
                                    importMessage = null
                                }
                            }.onFailure { error ->
                                importMessage = "课表读取失败：${error.message ?: "未知错误"}"
                            }
                        }
                    }
                }
            },
            onImportFile = {
                showImportOptions = false
                icsPicker.launch(
                    arrayOf(
                        "text/calendar",
                        "text/plain",
                        "application/octet-stream",
                        "*/*"
                    )
                )
            },
            onImportScreenshot = {
                showImportOptions = false
                screenshotPicker.launch(arrayOf("image/*"))
            },
            onImportText = {
                showImportOptions = false
                showTextImport = true
            },
            onSubscribe = {
                showImportOptions = false
                showSubscriptions = true
            },
            onDismiss = { showImportOptions = false }
        )
    }

    hduHelpSchedulePreview?.let { drafts ->
        AlertDialog(
            onDismissRequest = { hduHelpSchedulePreview = null },
            title = { Text("杭电助手课表") },
            text = {
                Column {
                    Text("读取到 ${drafts.size} 门课程。")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "确认后会替换当前学期里旧的杭电助手课程；" +
                            "手动添加、ICS 和二课课程会保留。",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        drafts.take(8).joinToString("、") { it.name } +
                            if (drafts.size > 8) " 等" else "",
                        fontSize = 11.sp,
                        color = TextPrimary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    var updated = store.replaceHduHelpCourses(
                        snapshot,
                        snapshot.term.id,
                        drafts
                    )
                    val currentWeek = hduHelpCurrentWeek
                    if (currentWeek != null && currentWeek in 1..30) {
                        val monday = today.with(
                            java.time.temporal.TemporalAdjusters.previousOrSame(
                                java.time.DayOfWeek.MONDAY
                            )
                        )
                        val firstMonday = monday.minusWeeks((currentWeek - 1).toLong())
                        val maxRemoteWeek = drafts
                            .flatMap { it.sessions }
                            .flatMap { it.weeks ?: emptySet() }
                            .maxOrNull() ?: 0
                        updated = store.updateTerm(
                            updated,
                            updated.term.copy(
                                firstMonday = firstMonday,
                                totalWeeks = maxOf(updated.term.totalWeeks, maxRemoteWeek, 20),
                                isSample = false
                            )
                        )
                    }
                    snapshot = updated
                    selectedWeek = updated.term.weekOf(today)
                    hduHelpSchedulePreview = null
                    hduHelpCurrentWeek = null
                    importMessage = if (currentWeek == null) {
                        "已导入杭电助手课表：${drafts.size} 门；未能读取当前周，请在学期管理里确认首周"
                    } else {
                        "已导入杭电助手课表：${drafts.size} 门"
                    }
                }) {
                    Text("导入")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    hduHelpSchedulePreview = null
                    hduHelpCurrentWeek = null
                }) {
                    Text("取消")
                }
            }
        )
    }

    if (showImageConsent) {
        val bmp = screenshotBitmap
        val bytes = screenshotBytes
        if (bmp != null && bytes != null) {
            ImageConsentDialog(
                bitmap = bmp,
                compressedBytes = bytes.size,
                onConfirm = {
                    showImageConsent = false
                    startScreenshotParsing()
                },
                onDismiss = {
                    showImageConsent = false
                    screenshotBitmap = null
                    screenshotBytes = null
                }
            )
        }
    }

    if (screenshotParsing) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("正在本机识别文字…", fontSize = 13.sp)
                }
            }
        }
    }

    screenshotError?.let { message ->
        AlertDialog(
            onDismissRequest = { screenshotError = null },
            title = { Text("图片处理失败") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { screenshotError = null }) {
                    Text("知道了")
                }
            }
        )
    }

    if (showScreenshotPreview) {
        val bmp = screenshotBitmap
        val bytes = screenshotBytes
        val parsed = screenshotPreview
        if (bmp != null && bytes != null && (parsed != null || screenshotFailureMessage != null)) {
            ScreenshotPreviewDialog(
                bitmap = bmp,
                compressedBytes = bytes.size,
                parsed = parsed,
                failureMessage = screenshotFailureMessage,
                term = term,
                periods = periods,
                onDismiss = {
                    showScreenshotPreview = false
                    screenshotPreview = null
                    screenshotFailureMessage = null
                    screenshotBitmap = null
                    screenshotBytes = null
                },
                onRetry = {
                    showScreenshotPreview = false
                    startScreenshotParsing()
                },
                onSave = { course, session ->
                    val updated = store.addCourse(snapshot, course, session)
                    snapshot = updated
                    val saved = updated.courses.maxByOrNull { it.course.id }
                    showScreenshotPreview = false
                    screenshotPreview = null
                    screenshotFailureMessage = null
                    screenshotBitmap = null
                    screenshotBytes = null
                    importMessage = "已加入课表：${course.name}"
                    saved?.let { warnIfNeeded(it) }
                }
            )
        }
    }

    if (showTermManager) {
        TermManagerDialog(
            terms = snapshot.terms,
            currentTermId = snapshot.currentTermId,
            today = today,
            onSelect = { selectedTerm ->
                snapshot = store.switchTerm(snapshot, selectedTerm.id)
                selectedWeek = selectedTerm.weekOf(today)
                showTermManager = false
            },
            onEdit = { selectedTerm ->
                showTermManager = false
                termEditorTarget = selectedTerm
                showTermEditor = true
            },
            onAdd = {
                showTermManager = false
                termEditorTarget = null
                showTermEditor = true
            },
            onDismiss = { showTermManager = false }
        )
    }

    if (showTermEditor) {
        val target = termEditorTarget
        TermEditorDialog(
            term = target,
            onDismiss = { showTermEditor = false },
            onSave = { name, firstMonday, totalWeeks ->
                if (target == null) {
                    val (updated, newTerm) = store.addTerm(
                        current = snapshot,
                        name = name,
                        firstMonday = firstMonday,
                        totalWeeks = totalWeeks
                    )
                    snapshot = updated
                    selectedWeek = newTerm.weekOf(today)
                } else {
                    val updatedTerm = target.copy(
                        name = name,
                        firstMonday = firstMonday,
                        totalWeeks = totalWeeks
                    )
                    snapshot = store.updateTerm(snapshot, updatedTerm)
                    selectedWeek = updatedTerm.weekOf(today)
                }
                showTermEditor = false
            }
        )
    }

    if (showReminderSettings) {
        ReminderSettingsDialog(
            notificationsEnabled = notificationsEnabled,
            exactAlarmsEnabled = exactAlarmsEnabled,
            batteryIgnoring = batteryIgnoring,
            hasReminders = hasReminderCourses,
            onRequestNotifications = {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    ReminderScheduler.openNotificationSettings(context)
                }
            },
            onOpenExactAlarmSettings = {
                ReminderScheduler.openExactAlarmSettings(context)
            },
            onOpenBatterySettings = {
                ReminderScheduler.openBatterySettings(context)
            },
            onReschedule = { reminderRevision++ },
            onTestNotification = { ReminderScheduler.showTestNotification(context) },
            onDismiss = { showReminderSettings = false }
        )
    }

    if (showCourseReminders) {
        CourseReminderDialog(
            courses = currentTermCourses,
            onDismiss = { showCourseReminders = false },
            onSave = { enabledIds ->
                snapshot = store.updateCourseReminders(snapshot, enabledIds)
                showCourseReminders = false
                reminderRevision++
            }
        )
    }

    if (showAddCourseMenu) {
        AddCourseMenuDialog(
            onCustom = {
                showAddCourseMenu = false
                openAdd()
            },
            onSecondClass = {
                showAddCourseMenu = false
                selectedWeek = currentWeek
                showSecondClass = true
                loadSecondClass(force = false)
            },
            onDismiss = { showAddCourseMenu = false }
        )
    }

    if (showHduHelpTokenDialog) {
        HduHelpTokenDialog(
            onDismiss = { showHduHelpTokenDialog = false },
            onSave = { token ->
                runCatching { HduHelpTokenStore.save(context, token) }
                    .onSuccess {
                        hduHelpConfigured = true
                        showHduHelpTokenDialog = false
                        hduHelpTesting = true
                        hduHelpTestMessage = null
                        settingsScope.launch {
                            val result = HduHelpApi.testToken(token)
                            hduHelpTesting = false
                            hduHelpTestMessage = (if (result.ok) "✓ " else "✗ ") + result.message

                            runCatching {
                                val payload = HduHelpSyncApi.fetchSchedule(token)
                                HduHelpMapper.map(payload)
                            }.onSuccess { drafts ->
                                if (drafts.isNotEmpty()) {
                                    snapshot = store.replaceHduHelpCourses(
                                        snapshot,
                                        snapshot.term.id,
                                        drafts
                                    )
                                    importMessage = "已自动导入杭电助手课表：${drafts.size} 门"
                                }
                            }.onFailure { error ->
                                importMessage = "课表自动导入失败：${error.message ?: "未知错误"}"
                            }

                            runCatching { HduHelpSunrunApi.fetch(token) }
                                .onSuccess { sunrun ->
                                    SunrunCache.save(context, sunrun)
                                }
                        }
                    }
                    .onFailure { error ->
                        showHduHelpTokenDialog = false
                        hduHelpTestMessage = "✗ 保存令牌失败：${error.message ?: "未知错误"}"
                    }
            }
        )
    }

    if (showEditor) {
        CourseEditorDialog(
            term = term,
            periods = periods,
            existing = editorTarget,
            onDismiss = { showEditor = false },
            onSave = { course, session ->
                val isNew = editorTarget == null
                val updated = if (isNew) {
                    store.addCourse(snapshot, course, session)
                } else {
                    store.updateCourse(snapshot, course, session)
                }
                snapshot = updated
                showEditor = false
                val saved = if (isNew) {
                    updated.courses.maxByOrNull { it.course.id }
                } else {
                    updated.courses.firstOrNull { it.course.id == course.id }
                }
                saved?.let { warnIfNeeded(it) }
            }
        )
    }

    detailTarget?.let { item ->
        CourseDetailDialog(
            item = item,
            periods = periods,
            campusConflict = CampusUtils.conflictsWith(item.course.location, selectedCampus),
            onDismiss = { detailTarget = null },
            onEdit = {
                detailTarget = null
                openEdit(item)
            },
            onDelete = {
                detailTarget = null
                secondClassDeleteError = null
                deleteTarget = item
            }
        )
    }

    deleteTarget?.let { item ->
        val secondClassId = item.course.secondClassId
        val now = LocalDateTime.now()
        val secondClassStarted = item.sessions.any { session ->
            val date = session.date ?: return@any false
            val start = session.startTime
                ?: periods.firstOrNull { it.index == session.startPeriod }?.start
                ?: return@any false
            !LocalDateTime.of(date, start).isAfter(now)
        }
        DeleteCourseDialog(
            item = item,
            periods = periods,
            secondClass = secondClassId != null,
            secondClassStarted = secondClassStarted,
            deleting = secondClassDeleting,
            error = secondClassDeleteError,
            onDismiss = {
                if (!secondClassDeleting) {
                    deleteTarget = null
                    secondClassDeleteError = null
                }
            },
            onConfirm = {
                if (secondClassId == null) {
                    snapshot = store.deleteCourse(snapshot, item.course.id)
                    deleteTarget = null
                } else if (secondClassStarted) {
                    snapshot = store.deleteCourse(snapshot, item.course.id)
                    deleteTarget = null
                    importMessage = "已删除已开始的二课日程（未取消报名）：${item.course.name}"
                } else {
                    val token = HduHelpTokenStore.load(context)
                    if (token == null) {
                        secondClassDeleteError = "请先在设置里配置杭电助手令牌"
                    } else {
                        secondClassDeleting = true
                        secondClassDeleteError = null
                        scope.launch {
                            runCatching {
                                HduHelpSecondClassApi.cancel(token, secondClassId)
                            }.onSuccess { result ->
                                if (result.ok) {
                                    snapshot = store.deleteCourse(snapshot, item.course.id)
                                    deleteTarget = null
                                    importMessage = "已取消报名并删除：${item.course.name}"
                                } else {
                                    secondClassDeleteError = result.message
                                }
                            }.onFailure { error ->
                                secondClassDeleteError = "取消报名失败：${error.message ?: "未知错误"}"
                            }
                            secondClassDeleting = false
                        }
                    }
                }
            }
        )
    }

    if (showPeriodEditor) {
        PeriodEditorDialog(
            periods = periods,
            onDismiss = { showPeriodEditor = false },
            onSave = { updated ->
                periods.clear()
                periods.addAll(updated)
                preferences.savePeriods(updated)
                showPeriodEditor = false
            }
        )
    }

    if (conflictWarning.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { conflictWarning = emptyList() },
            title = { Text("时间冲突") },
            text = {
                Column {
                    Text(
                        text = "《$conflictCourseName》已保存，但与以下课程时间重叠。两条安排都已保留，没有自动删除或覆盖。",
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    conflictWarning.take(5).forEach { conflict ->
                        Text(
                            text = "· 《${conflict.otherCourse.name}》 " +
                                "${SampleTimetable.weekdayLabels[conflict.otherSession.dayOfWeek - 1]} " +
                                conflict.otherSession.timeLabel(periods),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (conflictWarning.size > 5) {
                        Text(
                            text = "… 等 ${conflictWarning.size} 处",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { conflictWarning = emptyList() }) {
                    Text("知道了")
                }
            }
        )
    }

    if (icsLoading) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("正在解析 .ics…", fontSize = 13.sp)
                }
            }
        }
    }

    icsError?.let { message ->
        AlertDialog(
            onDismissRequest = { icsError = null },
            title = { Text("导入失败") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { icsError = null }) {
                    Text("知道了")
                }
            }
        )
    }

    icsPreview?.let { result ->
        IcsPreviewDialog(
            fileName = icsFileName,
            result = result,
            existingCourses = snapshot.courses,
            periods = periods,
            onDismiss = {
                icsPreview = null
                pendingSubscription = null
            },
            onConfirm = {
                val drafts = result.drafts.map {
                    CourseWithSessions(it.course, it.sessions)
                }
                val pending = pendingSubscription
                if (pending == null) {
                    // 手动导入新的 .ics 文件：先删除上一份手动导入的 ICS 课程，再写入新文件。
                    val oldIcsCourses = snapshot.courses.filter {
                        it.course.icsUid != null && it.course.subscriptionId == null
                    }
                    snapshot = store.deleteCourses(
                        snapshot,
                        oldIcsCourses.map { it.course.id }.toSet()
                    )
                    val write = store.importCourses(snapshot, drafts)
                    snapshot = write.snapshot
                    importMessage = "导入完成：新增 ${write.added} 门，更新 ${write.updated} 门" +
                        if (oldIcsCourses.isNotEmpty()) "；已移除旧的 ${oldIcsCourses.size} 门 ICS 课程。" else "。"
                } else {
                    when (pending.mode) {
                        SubscriptionMode.ADD -> {
                            val (withSubscription, subscription) = store.addSubscription(
                                current = snapshot,
                                name = pending.name,
                                url = pending.url
                            )
                            val write = store.applySubscription(
                                current = withSubscription,
                                subscription = subscription,
                                drafts = drafts,
                                etag = pending.etag,
                                lastModified = pending.lastModified
                            )
                            snapshot = write.snapshot
                            importMessage = "订阅《${subscription.name}》已添加：新增 ${write.added} 门，更新 ${write.updated} 门。冲突课程已保留。"
                        }
                        SubscriptionMode.REFRESH -> {
                            val subscription = pending.subscription
                            if (subscription == null) {
                                icsError = "订阅信息丢失，请重新刷新"
                            } else {
                                val write = store.applySubscription(
                                    current = snapshot,
                                    subscription = subscription,
                                    drafts = drafts,
                                    etag = pending.etag,
                                    lastModified = pending.lastModified
                                )
                                snapshot = write.snapshot
                                importMessage = "订阅《${subscription.name}》已刷新：新增 ${write.added} 门，更新 ${write.updated} 门。冲突课程已保留。"
                            }
                        }
                    }
                }
                pendingSubscription = null
                icsPreview = null
                icsFileName = null
            }
        )
    }

    importMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { importMessage = null },
            title = { Text("导入完成") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { importMessage = null }) {
                    Text("知道了")
                }
            }
        )
    }
}

private fun icsDisplayName(context: Context, uri: Uri): String? =
    context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
    )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }

@Composable
private fun TimetableHeader(
    term: Term,
    selectedWeek: Int,
    currentWeek: Int,
    weekStart: LocalDate,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onTermClick: () -> Unit,
    onImport: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().background(Color.White)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.hdu_logo),
                contentDescription = "杭州电子科技大学校徽",
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = CobaltBlue)) {
                        append("HDU")
                    }
                    append(" Schedule")
                },
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1
            )
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = onImport,
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) {
                Text("导入", fontSize = 12.sp)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.clickable(onClick = onTermClick),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = term.name,
                        fontSize = 12.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text("  ▾", fontSize = 11.sp, color = TextSecondary)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "第 $selectedWeek 周",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = weekRangeLabel(weekStart, 7),
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Text(
                    text = "共 ${term.totalWeeks} 周",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onPrev, enabled = selectedWeek > 1) {
                Text("‹ 上一周", fontSize = 13.sp)
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "$selectedWeek / ${term.totalWeeks}",
                fontSize = 11.sp,
                color = TextSecondary
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onNext, enabled = selectedWeek < term.totalWeeks) {
                Text("下一周 ›", fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun ReminderWarningBanner(onSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFFFF0E0))
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "有课程开启了提醒，但通知/精确闹钟/电池优化可能影响准时性",
            fontSize = 10.sp,
            lineHeight = 14.sp,
            color = Color(0xFF8A4B00),
            modifier = Modifier.weight(1f)
        )
        TextButton(
            onClick = onSettings,
            contentPadding = PaddingValues(horizontal = 8.dp)
        ) {
            Text("去设置", fontSize = 11.sp, color = Color(0xFF8A4B00))
        }
    }
}

@Composable
private fun SubscriptionStatusBanner(
    text: String,
    onDismiss: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.weight(1f)
        )
        if (onDismiss != null) {
            TextButton(
                onClick = onDismiss,
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Text("关闭", fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun ConflictBanner(
    pairs: List<ConflictPair>,
    periods: List<Period>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onClose: () -> Unit,
    onJump: (ConflictPair) -> Unit,
    onKeep: (ConflictPair) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ConflictTint)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "!",
                    fontSize = 12.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = ConflictRed
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "本周有 ${pairs.size} 处时间冲突，已保留全部课程",
                fontSize = 11.sp,
                color = ConflictRed,
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onToggleExpanded)
            )
            TextButton(onClick = onToggleExpanded, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text(if (expanded) "收起" else "展开", fontSize = 10.sp, color = ConflictRed)
            }
            TextButton(onClick = onClose, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text("×", fontSize = 16.sp, color = ConflictRed)
            }
        }
        val shown = if (expanded) pairs else pairs.take(2)
        shown.forEach { pair ->
            val session = pair.first.session
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onJump(pair) }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "· ${SampleTimetable.weekdayLabels[session.dayOfWeek - 1]} " +
                        session.timeLabel(periods) + "：" +
                        pair.first.course.name + " / " + pair.second.course.name,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = ConflictRed.copy(alpha = 0.9f),
                    modifier = Modifier.weight(1f),
                    maxLines = if (expanded) 3 else 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (expanded) {
                    TextButton(
                        onClick = { onKeep(pair) },
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text("保留并隐藏", fontSize = 9.sp, color = ConflictRed)
                    }
                }
            }
        }
        if (!expanded && pairs.size > 2) {
            Text(
                text = "… 还有 ${pairs.size - 2} 处",
                fontSize = 10.sp,
                color = ConflictRed.copy(alpha = 0.9f)
            )
        }
    }
}

@Composable
internal fun WeekdayHeader(
    weekStart: LocalDate,
    today: LocalDate,
    showTimeGutter: Boolean = true,
    onRefresh: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White)
            .padding(top = 2.dp)
    ) {
        if (showTimeGutter) {
            if (onRefresh != null) {
                Box(
                    modifier = Modifier
                        .width(LeftColumnWidth)
                        .height(58.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onRefresh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = "刷新",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            } else {
                Spacer(Modifier.width(LeftColumnWidth))
            }
        }
        for (dayIndex in 0 until 7) {
            val date = weekStart.plusDays(dayIndex.toLong())
            val isToday = date == today
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp)
                    .padding(horizontal = 1.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isToday) MaterialTheme.colorScheme.primaryContainer
                        else Color.Transparent
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = SampleTimetable.weekdayLabels[dayIndex],
                    fontSize = 9.sp,
                    color = if (isToday) MaterialTheme.colorScheme.primary else TextSecondary
                )
                Text(
                    text = date.dayOfMonth.toString(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isToday) MaterialTheme.colorScheme.primary else TextPrimary
                )
                Text(
                    text = if (isToday) "今天" else " ",
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(DividerColor)
    )
}

@Composable
internal fun TimetableGrid(
    weekStart: LocalDate,
    today: LocalDate,
    periods: List<Period>,
    occurrences: List<Occurrence>,
    onCourseClick: (Occurrence) -> Unit,
    secondClassMode: Boolean = false,
    selectedSlot: SecondClassSlot? = null,
    onFreeSlotClick: ((SecondClassSlot) -> Unit)? = null,
    secondClassActivities: List<SecondClassActivity> = emptyList(),
    onSecondClassClick: (List<SecondClassActivity>) -> Unit = {},
    selectedCampus: Campus = Campus.XIASHA
) {
    val gridHeight = PeriodHeight * periods.size.toFloat()
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(30_000)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(gridHeight)
            .drawBehind {
                val leftWidthPx = LeftColumnWidth.toPx()
                val rowHeightPx = PeriodHeight.toPx()
                val dayWidthPx = (size.width - leftWidthPx) / 7
                val stroke = 0.8.dp.toPx()

                for (row in 0..periods.size) {
                    val y = rowHeightPx * row
                    drawLine(
                        color = DividerColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = stroke
                    )
                }
                for (column in 0..7) {
                    val x = leftWidthPx + dayWidthPx * column
                    drawLine(
                        color = DividerColor,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = stroke
                    )
                }
            }
    ) {
        PeriodColumn(periods = periods)

        for (day in 1..7) {
            val date = weekStart.plusDays((day - 1).toLong())
            val dayOccurrences = occurrences.filter { it.session.dayOfWeek == day }
            DayColumn(
                date = date,
                today = today,
                now = now,
                periods = periods,
                occurrences = dayOccurrences,
                secondClassMode = secondClassMode,
                selectedSlot = selectedSlot,
                onFreeSlotClick = onFreeSlotClick,
                secondClassActivities = secondClassActivities.filter {
                    it.start?.toLocalDate() == date
                },
                onSecondClassClick = onSecondClassClick,
                selectedCampus = selectedCampus,
                onCourseClick = onCourseClick
            )
        }
    }
}

@Composable
private fun PeriodColumn(periods: List<Period>) {
    Column(
        modifier = Modifier
            .width(LeftColumnWidth)
            .fillMaxHeight()
    ) {
        periods.forEach { period ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PeriodHeight),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = period.startLabel(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 3.dp),
                    fontSize = 8.sp,
                    color = TextSecondary
                )
                Text(
                    text = period.index.toString(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary
                )
                Text(
                    text = period.endLabel(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 3.dp),
                    fontSize = 8.sp,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun RowScope.DayColumn(
    date: LocalDate,
    today: LocalDate,
    now: LocalTime,
    periods: List<Period>,
    occurrences: List<Occurrence>,
    secondClassMode: Boolean,
    selectedSlot: SecondClassSlot?,
    onFreeSlotClick: ((SecondClassSlot) -> Unit)?,
    secondClassActivities: List<SecondClassActivity>,
    onSecondClassClick: (List<SecondClassActivity>) -> Unit,
    selectedCampus: Campus,
    onCourseClick: (Occurrence) -> Unit
) {
    val isToday = date == today
    BoxWithConstraints(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .background(
                if (isToday) MaterialTheme.colorScheme.primary.copy(alpha = 0.035f)
                else Color.Transparent
            )
    ) {
        val layouts = layoutLanes(occurrences)
        val laneCount = layouts.firstOrNull()?.laneCount ?: 1
        val laneWidth = maxWidth / laneCount.toFloat()
        val secondClassClusters = clusterSecondClassActivities(secondClassActivities)
        if (secondClassMode) {
            val dayStart = periods.firstOrNull()?.start ?: return@BoxWithConstraints
            val dayEnd = periods.lastOrNull()?.end ?: return@BoxWithConstraints
            val occupied = mergeTimeRanges(
                occurrences.mapNotNull { occurrence ->
                    sessionTimeRange(occurrence.session, periods)
                }
            )

            periods.forEach { period ->
                val clipped = occupied
                    .mapNotNull { range ->
                        val start = maxOf(range.first, period.start)
                        val end = minOf(range.second, period.end)
                        if (end.isAfter(start)) start to end else null
                    }
                    .sortedBy { it.first }
                var cursor = period.start
                clipped.forEach { range ->
                    if (range.first.isAfter(cursor)) {
                        val end = minOf(range.first, period.end)
                        if (end.isAfter(cursor)) {
                            FreeTimeBlock(
                                day = date.dayOfWeek.value,
                                start = cursor,
                                end = end,
                                periods = periods,
                                selectedSlot = selectedSlot,
                                onFreeSlotClick = onFreeSlotClick
                            )
                        }
                    }
                    if (range.second.isAfter(cursor)) cursor = range.second
                }
                if (cursor.isBefore(period.end)) {
                    FreeTimeBlock(
                        day = date.dayOfWeek.value,
                        start = cursor,
                        end = period.end,
                        periods = periods,
                        selectedSlot = selectedSlot,
                        onFreeSlotClick = onFreeSlotClick
                    )
                }
            }

            layouts.forEach { layout ->
                val range = sessionTimeRange(layout.occurrence.session, periods)
                    ?: (dayStart to dayEnd)
                val top = timeY(range.first, periods)
                val bottom = timeY(range.second, periods)
                val blockHeight = (bottom - top).coerceAtLeast(12.dp)
                Box(
                    modifier = Modifier
                        .offset(
                            x = laneWidth * layout.lane.toFloat(),
                            y = top
                        )
                        .padding(start = 1.dp, end = 1.dp, top = 1.dp)
                        .width(laneWidth - 1.dp)
                        .height(blockHeight)
                        .clip(RoundedCornerShape(4.dp))
                        .background(layout.occurrence.course.color)
                ) {
                    if (blockHeight >= 18.dp) {
                        Text(
                            text = layout.occurrence.course.name,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 2.dp),
                            fontSize = 8.sp,
                            lineHeight = 9.sp,
                            color = BlockText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
        layouts.forEach { layout ->
            val session = layout.occurrence.session
            val partial = partialBlock(session, periods)
            if (partial != null) {
                DashedPeriodSlot(
                    color = layout.occurrence.course.color,
                    modifier = Modifier
                        .offset(
                            x = laneWidth * layout.lane.toFloat(),
                            y = partial.slotTop
                        )
                        .padding(start = 1.dp, end = 1.dp, top = 1.dp)
                        .width(laneWidth - 1.dp)
                        .height(partial.slotHeight)
                )
                CourseBlock(
                    occurrence = layout.occurrence,
                    narrow = laneCount > 1,
                    campusConflict = CampusUtils.conflictsWith(
                        layout.occurrence.course.location,
                        selectedCampus
                    ),
                    modifier = Modifier
                        .offset(
                            x = laneWidth * layout.lane.toFloat(),
                            y = partial.top
                        )
                        .padding(start = 1.dp, end = 1.dp, top = 1.dp)
                        .width(laneWidth - 1.dp)
                        .height(partial.height),
                    onClick = { onCourseClick(layout.occurrence) }
                )
            } else {
                val top = PeriodHeight * (session.startPeriod - 1).toFloat()
                val span = session.endPeriod - session.startPeriod + 1
                val blockHeight = PeriodHeight * span.toFloat() - 2.dp
                CourseBlock(
                    occurrence = layout.occurrence,
                    narrow = laneCount > 1,
                    campusConflict = CampusUtils.conflictsWith(
                        layout.occurrence.course.location,
                        selectedCampus
                    ),
                    modifier = Modifier
                        .offset(
                            x = laneWidth * layout.lane.toFloat(),
                            y = top
                        )
                        .padding(start = 1.dp, end = 1.dp, top = 1.dp)
                        .width(laneWidth - 1.dp)
                        .height(blockHeight),
                    onClick = { onCourseClick(layout.occurrence) }
                )
            }
        }
        }

        secondClassClusters.forEach { cluster ->
            val top = timeY(cluster.start.toLocalTime(), periods)
            val bottom = timeY(cluster.end.toLocalTime(), periods)
            val height = (bottom - top).coerceAtLeast(14.dp)
            val color = SampleTimetable.colorFor(cluster.activities.first().title)
            val dashColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
            Box(
                modifier = Modifier
                    .offset(y = top)
                    .padding(horizontal = 1.dp, vertical = 1.dp)
                    .fillMaxWidth()
                    .height(height)
                    .clip(RoundedCornerShape(6.dp))
                    .background(color.copy(alpha = 0.23f))
                    .drawBehind {
                        drawRoundRect(
                            color = dashColor,
                            cornerRadius = CornerRadius(6.dp.toPx()),
                            style = Stroke(
                                width = 2.4.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(9.dp.toPx(), 5.dp.toPx())
                                )
                            )
                        )
                    }
                    .clickable { onSecondClassClick(cluster.activities) }
            ) {
                val label = if (cluster.activities.size == 1) {
                    cluster.activities.first().title
                } else {
                    "${cluster.activities.size} 个二课活动"
                }
                Text(
                    text = label,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isToday) {
            currentTimeY(now, periods)?.let { y ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = y)
                        .height(1.5.dp)
                        .background(Color(0xFFE53935))
                )
            }
        }
    }
}

@Composable
private fun FreeTimeBlock(
    day: Int,
    start: LocalTime,
    end: LocalTime,
    periods: List<Period>,
    selectedSlot: SecondClassSlot?,
    onFreeSlotClick: ((SecondClassSlot) -> Unit)?
) {
    if (Duration.between(start, end).toMinutes() < 5) return
    val top = timeY(start, periods)
    val bottom = timeY(end, periods)
    val blockHeight = (bottom - top).coerceAtLeast(6.dp)
    val selected = selectedSlot?.let {
        it.day == day && it.start == start && it.end == end
    } == true
    Box(
        modifier = Modifier
            .offset(y = top)
            .fillMaxWidth()
            .height(blockHeight)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                } else {
                    Color.Transparent
                }
            )
            .then(
                if (selected) {
                    Modifier.border(
                        1.2.dp,
                        MaterialTheme.colorScheme.primary,
                        RoundedCornerShape(3.dp)
                    )
                } else {
                    Modifier
                }
            )
            .clickable {
                onFreeSlotClick?.invoke(SecondClassSlot(day, start, end))
            }
    )
}

private fun sessionTimeRange(session: Session, periods: List<Period>): Pair<LocalTime, LocalTime>? {
    val startPeriod = periods.firstOrNull { it.index == session.startPeriod } ?: return null
    val endPeriod = periods.firstOrNull { it.index == session.endPeriod } ?: return null
    val start = session.startTime ?: startPeriod.start
    val end = session.endTime ?: endPeriod.end
    return if (end.isAfter(start)) start to end else null
}

private fun timeY(time: LocalTime, periods: List<Period>): Dp {
    if (periods.isEmpty()) return 0.dp
    if (!time.isAfter(periods.first().start)) return 0.dp
    periods.forEach { period ->
        if (!time.isBefore(period.start) && !time.isAfter(period.end)) {
            val total = Duration.between(period.start, period.end).seconds.toFloat()
                .coerceAtLeast(1f)
            val fraction = Duration.between(period.start, time).seconds / total
            return PeriodHeight * (period.index - 1).toFloat() +
                PeriodHeight * fraction
        }
    }
    val next = periods.firstOrNull { it.start.isAfter(time) } ?: return PeriodHeight * periods.size
    return PeriodHeight * (next.index - 1).toFloat()
}

private fun mergeTimeRanges(
    ranges: List<Pair<LocalTime, LocalTime>>
): List<Pair<LocalTime, LocalTime>> {
    if (ranges.isEmpty()) return emptyList()
    val sorted = ranges.sortedBy { it.first }
    val result = mutableListOf<Pair<LocalTime, LocalTime>>()
    var start = sorted.first().first
    var end = sorted.first().second
    sorted.drop(1).forEach { range ->
        if (range.first.isAfter(end)) {
            result.add(start to end)
            start = range.first
            end = range.second
        } else if (range.second.isAfter(end)) {
            end = range.second
        }
    }
    result.add(start to end)
    return result
}

private data class PartialBlock(
    val top: androidx.compose.ui.unit.Dp,
    val height: androidx.compose.ui.unit.Dp,
    val slotTop: androidx.compose.ui.unit.Dp,
    val slotHeight: androidx.compose.ui.unit.Dp
)

private fun partialBlock(session: Session, periods: List<Period>): PartialBlock? {
    if (session.startPeriod != session.endPeriod) return null
    val start = session.startTime ?: return null
    val end = session.endTime ?: return null
    val period = periods.firstOrNull { it.index == session.startPeriod } ?: return null
    if (start.isBefore(period.start) || end.isAfter(period.end) || !end.isAfter(start)) {
        return null
    }
    val totalSeconds = Duration.between(period.start, period.end).seconds.toFloat()
    if (totalSeconds <= 0f) return null
    val startFraction = Duration.between(period.start, start).seconds / totalSeconds
    val endFraction = Duration.between(period.start, end).seconds / totalSeconds
    val slotTop = PeriodHeight * (period.index - 1).toFloat()
    val actualTop = slotTop + PeriodHeight * startFraction
    val actualHeight = (PeriodHeight * (endFraction - startFraction) - 2.dp)
        .coerceAtLeast(12.dp)
    return PartialBlock(
        top = actualTop,
        height = actualHeight,
        slotTop = slotTop,
        slotHeight = PeriodHeight - 2.dp
    )
}

private fun currentTimeY(now: LocalTime, periods: List<Period>): androidx.compose.ui.unit.Dp? {
    val current = periods.firstOrNull { !now.isBefore(it.start) && now.isBefore(it.end) }
    if (current != null) {
        val total = Duration.between(current.start, current.end).seconds.toFloat()
        if (total <= 0f) return null
        val fraction = Duration.between(current.start, now).seconds / total
        return PeriodHeight * (current.index - 1 + fraction)
    }
    val previous = periods.lastOrNull { !now.isBefore(it.end) } ?: return null
    val next = periods.firstOrNull { now.isBefore(it.start) } ?: return null
    return PeriodHeight * previous.index.toFloat()
}

@Composable
private fun DashedPeriodSlot(color: Color, modifier: Modifier) {
    Box(
        modifier = modifier.drawBehind {
            drawRoundRect(
                color = color.copy(alpha = 0.18f),
                cornerRadius = CornerRadius(7.dp.toPx()),
                style = androidx.compose.ui.graphics.drawscope.Fill
            )
            val dash = PathEffect.dashPathEffect(
                floatArrayOf(5.dp.toPx(), 4.dp.toPx())
            )
            drawRoundRect(
                color = color.copy(alpha = 0.75f),
                cornerRadius = CornerRadius(7.dp.toPx()),
                style = Stroke(width = 1.2.dp.toPx(), pathEffect = dash)
            )
            var y = 8.dp.toPx()
            while (y < size.height) {
                drawLine(
                    color = color.copy(alpha = 0.35f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dash
                )
                y += 9.dp.toPx()
            }
        }
    )
}

private data class LaneLayout(
    val occurrence: Occurrence,
    val lane: Int,
    val laneCount: Int
)

private data class SecondClassCluster(
    val activities: List<SecondClassActivity>,
    val start: LocalDateTime,
    val end: LocalDateTime
)

private fun clusterSecondClassActivities(
    activities: List<SecondClassActivity>
): List<SecondClassCluster> {
    val sorted = activities
        .filter { it.start != null && it.end != null }
        .sortedBy { it.start }
    if (sorted.isEmpty()) return emptyList()
    val result = mutableListOf<SecondClassCluster>()
    var current = mutableListOf<SecondClassActivity>()
    var clusterStart: LocalDateTime? = null
    var clusterEnd: LocalDateTime? = null

    fun flush() {
        val start = clusterStart
        val end = clusterEnd
        if (current.isNotEmpty() && start != null && end != null) {
            result.add(SecondClassCluster(current.toList(), start, end))
        }
        current = mutableListOf()
        clusterStart = null
        clusterEnd = null
    }

    sorted.forEach { activity ->
        val start = activity.start!!
        val end = activity.end!!
        if (clusterEnd != null && start.isBefore(clusterEnd!!)) {
            current.add(activity)
            if (end.isAfter(clusterEnd!!)) clusterEnd = end
        } else {
            flush()
            current.add(activity)
            clusterStart = start
            clusterEnd = end
        }
    }
    flush()
    return result
}

/** 同一天时间重叠的课程左右分栏，保证两条安排都能看到；绝不覆盖。 */
private fun layoutLanes(occurrences: List<Occurrence>): List<LaneLayout> {
    if (occurrences.isEmpty()) return emptyList()
    val sorted = occurrences.sortedWith(
        compareBy({ it.session.startPeriod }, { it.session.endPeriod })
    )
    val laneEnds = mutableListOf<Int>()
    val laneBySession = mutableMapOf<Long, Int>()
    sorted.forEach { occurrence ->
        val start = occurrence.session.startPeriod
        val end = occurrence.session.endPeriod
        val existing = laneEnds.indexOfFirst { it < start }
        val lane = if (existing == -1) {
            laneEnds.add(end)
            laneEnds.lastIndex
        } else {
            laneEnds[existing] = end
            existing
        }
        laneBySession[occurrence.session.id] = lane
    }
    val laneCount = laneEnds.size.coerceAtLeast(1)
    return sorted.map { occurrence ->
        LaneLayout(
            occurrence = occurrence,
            lane = laneBySession[occurrence.session.id] ?: 0,
            laneCount = laneCount
        )
    }
}

@Composable
private fun CourseBlock(
    occurrence: Occurrence,
    narrow: Boolean,
    campusConflict: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val course = occurrence.course
    val shape = RoundedCornerShape(7.dp)
    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .background(course.color)
            .then(
                when {
                    occurrence.isConflict -> Modifier.border(1.5.dp, ConflictRed, shape)
                    campusConflict -> Modifier.border(1.8.dp, CampusConflictColor, shape)
                    else -> Modifier
                }
            )
            .clickable(onClick = onClick)
    ) {
        val compact = maxHeight < 82.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (narrow) 1.dp else 3.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = course.name,
                fontSize = if (narrow) 8.sp else if (compact) 9.sp else 10.sp,
                lineHeight = if (narrow) 10.sp else if (compact) 11.sp else 12.sp,
                fontWeight = FontWeight.Medium,
                color = BlockText,
                textAlign = TextAlign.Center,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!narrow && course.teacher.isNotBlank()) {
                Text(
                    text = course.teacher,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    color = BlockText.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!narrow && course.location.isNotBlank()) {
                Text(
                    text = CampusUtils.displayLocation(course.location),
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    color = BlockText.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    maxLines = if (compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (occurrence.isConflict || campusConflict) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(
                        if (occurrence.isConflict) ConflictRed else CampusConflictColor
                    )
            )
        }
    }
}

@Composable
private fun EmptyTimetable(onAdd: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "课",
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = "还没有课程",
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "添加第一门课程，开始你的课表。",
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onAdd) {
            Text("添加课程")
        }
    }
}

@Composable
private fun EmptyWeekCard(
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.padding(24.dp),
        shape = RoundedCornerShape(16.dp),
        color = Color.White
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "本周没有课程",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "可以切换上一周/下一周，或现在添加一门课。",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onAdd) {
                Text("添加课程")
            }
        }
    }
}

@Composable
private fun SettingsDialog(
    selectedCampus: Campus,
    onCampusChange: (Campus) -> Unit,
    onEditPeriods: () -> Unit,
    onReminderSettings: () -> Unit,
    hduHelpConfigured: Boolean,
    hduHelpTesting: Boolean,
    hduHelpTestMessage: String?,
    onConfigureHduHelp: () -> Unit,
    onTestHduHelp: () -> Unit,
    onClearHduHelpToken: () -> Unit,
    onClearData: () -> Unit,
    onDismiss: () -> Unit
) {
    var showClearConfirm by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "我的校区",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Campus.values().forEach { campus ->
                        FilterChip(
                            selected = selectedCampus == campus,
                            onClick = { onCampusChange(campus) },
                            label = { Text(campus.label, fontSize = 12.sp) }
                        )
                    }
                }
                Text(
                    text = "地点与所选校区不一致时，课程色块会高亮提醒。",
                    fontSize = 10.sp,
                    color = TextSecondary
                )

                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(DividerColor)
                )
                Spacer(Modifier.height(8.dp))

                TextButton(
                    onClick = onEditPeriods,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "编辑作息时间",
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Start
                    )
                    Text("›")
                }

                TextButton(
                    onClick = onReminderSettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "提醒与权限",
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Start
                    )
                    Text("›")
                }

                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(DividerColor)
                )
                Spacer(Modifier.height(8.dp))

                Text(
                    text = "杭电助手 API 令牌",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (hduHelpConfigured) {
                        "已配置，仅本机加密保存"
                    } else {
                        "未配置，用于只读课表/学习通连接测试"
                    },
                    fontSize = 10.sp,
                    color = TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onConfigureHduHelp,
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text(if (hduHelpConfigured) "更换令牌" else "设置令牌", fontSize = 11.sp)
                    }
                    TextButton(
                        onClick = onTestHduHelp,
                        enabled = hduHelpConfigured && !hduHelpTesting,
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text(if (hduHelpTesting) "测试中…" else "测试连接", fontSize = 11.sp)
                    }
                    if (hduHelpConfigured) {
                        TextButton(
                            onClick = onClearHduHelpToken,
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) {
                            Text("清除令牌", fontSize = 11.sp, color = Color(0xFFD32F2F))
                        }
                    }
                }
                hduHelpTestMessage?.let { message ->
                    Text(
                        text = message,
                        fontSize = 10.sp,
                        color = if (message.startsWith("✓")) {
                            Color(0xFF2E7D32)
                        } else {
                            MaterialTheme.colorScheme.error
                        }
                    )
                }

                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(DividerColor)
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { showClearConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFD32F2F),
                        contentColor = Color.White
                    ),
                    elevation = ButtonDefaults.buttonElevation(
                        defaultElevation = 0.dp,
                        pressedElevation = 0.dp,
                        focusedElevation = 0.dp,
                        hoveredElevation = 0.dp,
                        disabledElevation = 0.dp
                    )
                ) {
                    Text("清除数据", fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("完成")
            }
        }
    )

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("确认清除数据？") },
            text = {
                Text(
                    "将删除本机保存的课表、待办、学习通/二课登录状态，以及校区、作息、提醒设置。\n" +
                        "校区恢复为下沙校区，作息恢复默认 13 节。此操作不可撤销。"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearData()
                    }
                ) {
                    Text("确认清除", color = Color(0xFFD32F2F))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }
}

private fun weekRangeLabel(start: LocalDate, dayCount: Int): String {
    val end = start.plusDays((dayCount - 1).toLong())
    return "${start.monthValue}月${start.dayOfMonth}日 — ${end.monthValue}月${end.dayOfMonth}日"
}
