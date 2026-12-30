package com.purecomic.reader.ui.wifi

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.purecomic.reader.local.LocalComicManager
import com.purecomic.reader.wifi.LanIpResolver
import com.purecomic.reader.wifi.QrCodeGenerator
import com.purecomic.reader.wifi.UploadedComicNotice
import com.purecomic.reader.wifi.WifiUploadServer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WifiTransferUiState(
    val isRunning: Boolean = false,
    val url: String = "",
    val qrBitmap: Bitmap? = null,
    val errorMessage: String? = null,
    val uploadedList: List<UploadedComicNotice> = emptyList(),
)

class WifiTransferViewModel(
    private val localComicManager: LocalComicManager,
) : ViewModel() {
    private val _uiState = MutableStateFlow(WifiTransferUiState())
    val uiState: StateFlow<WifiTransferUiState> = _uiState.asStateFlow()

    private var server: WifiUploadServer? = null

    fun startServer() {
        if (server != null) return
        val ip = LanIpResolver.findLanIpv4()
        if (ip == null) {
            _uiState.update { it.copy(errorMessage = "未检测到局域网 IPv4 地址，请先连接 Wi-Fi") }
            return
        }
        var started: WifiUploadServer? = null
        var chosenPort = DEFAULT_PORT
        for (port in DEFAULT_PORT..(DEFAULT_PORT + 10)) {
            val candidate = WifiUploadServer(port) { tempFile, fileName ->
                val result = localComicManager.importArchiveFromFile(tempFile, fileName)
                val notice = UploadedComicNotice(result.title, result.chapterCount)
                viewModelScope.launch {
                    _uiState.update { it.copy(uploadedList = listOf(notice) + it.uploadedList) }
                }
                notice
            }
            val ok = runCatching { candidate.start(5_000, false) }.isSuccess
            if (ok) {
                started = candidate
                chosenPort = port
                break
            }
        }
        if (started == null) {
            _uiState.update { it.copy(errorMessage = "启动局域网服务失败：端口被占用") }
            return
        }
        server = started
        val url = "http://$ip:$chosenPort"
        _uiState.update {
            it.copy(
                isRunning = true,
                url = url,
                qrBitmap = QrCodeGenerator.generate(url, 512),
                errorMessage = null,
            )
        }
    }

    fun stopServer() {
        server?.stop()
        server = null
        _uiState.update { it.copy(isRunning = false) }
    }

    override fun onCleared() {
        stopServer()
        super.onCleared()
    }

    private companion object {
        const val DEFAULT_PORT = 8088
    }
}
