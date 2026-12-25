package com.nguyennquan.rr2autofarmer.ui.records

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nguyennquan.rr2autofarmer.app.AppContainer
import com.nguyennquan.rr2autofarmer.automation.LogLevel
import com.nguyennquan.rr2autofarmer.database.LogRecord
import com.nguyennquan.rr2autofarmer.database.SessionRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Các phiên đã lưu và nhật ký. */
class RecordsViewModel(private val app: AppContainer) : ViewModel() {
    val sessions: StateFlow<List<SessionRecord>?> = app.history.latest(SESSIONS).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val onlyProblems = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val logs: StateFlow<List<LogRecord>?> = combine(app.log.latest(LINES), onlyProblems) { lines, filter ->
        if (filter) lines.filter { it.level == LogLevel.WARNING.name || it.level == LogLevel.ERROR.name } else lines
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun clearSessions() = viewModelScope.launch { app.history.clear() }

    fun clearLogs() = viewModelScope.launch { app.log.clear() }

    fun export(to: Uri, resolver: ContentResolver) = viewModelScope.launch {
        message.value = try {
            val text = app.log.export()
            withContext(Dispatchers.IO) { resolver.openOutputStream(to)?.use { it.write(text.toByteArray()) } ?: throw IOException("không mở được file") }
            "Đã lưu nhật ký."
        } catch (e: IOException) {
            "Không lưu được nhật ký: ${e.message}. Hãy thử chọn thư mục khác."
        }
    }

    private companion object {
        const val SESSIONS = 200
        const val LINES = 1_000
    }
}
