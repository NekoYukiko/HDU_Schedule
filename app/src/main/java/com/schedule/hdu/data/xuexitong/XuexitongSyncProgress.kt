package com.schedule.hdu.data.xuexitong

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 学习通同步的轻量进度，供待办页在同步按钮那一行显示。
 * 不经过弹窗/全屏 Activity，不阻塞界面操作。
 */
object XuexitongSyncProgress {
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private val _current = MutableStateFlow(0)
    val current: StateFlow<Int> = _current.asStateFlow()

    private val _total = MutableStateFlow(0)
    val total: StateFlow<Int> = _total.asStateFlow()

    private val _label = MutableStateFlow("")
    val label: StateFlow<String> = _label.asStateFlow()

    fun start(text: String = "正在进入学习通空间…") {
        _active.value = true
        _current.value = 0
        _total.value = 0
        _label.value = text
    }

    fun update(text: String, current: Int = 0, total: Int = 0) {
        _active.value = true
        _current.value = current
        _total.value = total
        _label.value = text
    }

    fun finish() {
        _active.value = false
        _current.value = 0
        _total.value = 0
        _label.value = ""
    }
}
