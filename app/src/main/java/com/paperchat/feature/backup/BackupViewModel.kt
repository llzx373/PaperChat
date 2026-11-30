package com.paperchat.feature.backup

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.paperchat.AppContainer
import com.paperchat.data.backup.BackupPreview
import com.paperchat.data.backup.BackupRestoreMode
import com.paperchat.data.backup.BackupService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class BackupOperation {
    EXPORT,
    INSPECT,
    RESTORE,
}

data class BackupUiState(
    val operation: BackupOperation? = null,
    val preview: BackupPreview? = null,
    val notice: String? = null,
)

class BackupViewModel(
    private val context: Context,
    private val service: BackupService,
) : ViewModel() {
    private val _state = MutableStateFlow(BackupUiState())
    val state = _state.asStateFlow()
    private var pendingRestoreUri: Uri? = null

    fun export(uri: Uri) {
        if (_state.value.operation != null) return
        viewModelScope.launch {
            _state.update { it.copy(operation = BackupOperation.EXPORT, notice = null) }
            runCatching {
                context.contentResolver.openOutputStream(uri, "wt")?.use { service.exportTo(it) }
                    ?: throw IllegalStateException("无法打开备份目标")
            }.onSuccess { result ->
                val skipped = result.skippedAttachmentCount
                val names = result.skippedFileNames.joinToString("、")
                val notice = if (skipped > 0) {
                    "备份已完成，已跳过 $skipped 个缺失附件" +
                        if (names.isNotBlank()) "：$names" else ""
                } else {
                    "备份已完成，不包含 API Key"
                }
                _state.update { it.copy(operation = null, notice = notice) }
            }.onFailure { error ->
                _state.update {
                    it.copy(operation = null, notice = error.message ?: "备份失败")
                }
            }
        }
    }

    fun inspect(uri: Uri) {
        if (_state.value.operation != null) return
        viewModelScope.launch {
            _state.update { it.copy(operation = BackupOperation.INSPECT, notice = null) }
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { service.inspect(it) }
                    ?: throw IllegalStateException("无法打开备份文件")
            }.onSuccess { preview ->
                pendingRestoreUri = uri
                _state.update { it.copy(operation = null, preview = preview) }
            }.onFailure { error ->
                pendingRestoreUri = null
                _state.update {
                    it.copy(operation = null, preview = null, notice = error.message ?: "备份读取失败")
                }
            }
        }
    }

    fun restore(mode: BackupRestoreMode, onRestored: () -> Unit) {
        val uri = pendingRestoreUri ?: return
        if (_state.value.operation != null) return
        viewModelScope.launch {
            _state.update { it.copy(operation = BackupOperation.RESTORE, notice = null) }
            try {
                val result = context.contentResolver.openInputStream(uri)?.use {
                    service.restore(it, mode)
                } ?: throw IllegalStateException("无法重新打开备份文件")
                pendingRestoreUri = null
                onRestored()
                _state.update {
                    it.copy(
                        operation = null,
                        preview = null,
                        notice = "已恢复 ${result.conversationCount} 个会话；请检查并重新填写 API Key",
                    )
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: Exception) {
                _state.update { it.copy(operation = null, notice = error.message ?: "恢复失败") }
            }
        }
    }

    fun dismissPreview() {
        if (_state.value.operation != null) return
        pendingRestoreUri = null
        _state.update { it.copy(preview = null) }
    }

    fun clearNotice() {
        _state.update { it.copy(notice = null) }
    }

    companion object {
        fun factory(context: Context, container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                BackupViewModel(
                    context = context.applicationContext,
                    service = container.backupService,
                )
            }
        }
    }
}
