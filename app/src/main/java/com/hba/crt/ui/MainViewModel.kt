package com.hba.crt.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hba.crt.data.DomainHistoryEntry
import com.hba.crt.data.DomainHistoryRepository
import com.hba.crt.data.SharedPrefsDomainHistoryStore
import com.hba.crt.engine.Analyzer
import com.hba.crt.engine.AnalyzerOutcome
import com.hba.crt.engine.NetworkConnectivityChecker
import com.hba.crt.model.AnalysisProgress
import com.hba.crt.model.AnalysisResult
import com.hba.crt.updater.ApkDownloadOutcome
import com.hba.crt.updater.ApkDownloader
import com.hba.crt.updater.ApkVerificationOutcome
import com.hba.crt.updater.ApkVerifier
import com.hba.crt.updater.GitHubReleaseChecker
import com.hba.crt.updater.GitHubReleaseInfo
import com.hba.crt.updater.ReleaseCheckOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed interface UpdateFlowState {
    data object Idle : UpdateFlowState

    data class UpdateAvailable(
        val installedVersion: String,
        val release: GitHubReleaseInfo
    ) : UpdateFlowState

    data class Downloading(
        val release: GitHubReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateFlowState

    data class Verifying(
        val release: GitHubReleaseInfo
    ) : UpdateFlowState

    data class ReadyToInstall(
        val release: GitHubReleaseInfo,
        val apkFile: File,
        val sha256Hex: String
    ) : UpdateFlowState

    data class Error(
        val message: String,
        val technicalDetail: String? = null
    ) : UpdateFlowState
}

data class MainUiState(
    val inputText: String = "",
    val isAnalyzing: Boolean = false,
    val progress: AnalysisProgress? = null,
    val result: AnalysisResult? = null,
    val errorMessageFa: String? = null,
    val errorDetail: String? = null,
    val showAboutDialog: Boolean = false,
    val domainHistory: List<DomainHistoryEntry> = emptyList(),
    val showClearHistoryConfirm: Boolean = false,
    val isCheckingUpdate: Boolean = false,
    val updateCheckStatusMessage: String? = null,
    val updateCheckStatusIsError: Boolean = false,
    val updateFlowState: UpdateFlowState = UpdateFlowState.Idle,
    val showUnknownSourcesPermissionDialog: Boolean = false
)

class AndroidConnectivityChecker(private val context: Context) : NetworkConnectivityChecker {
    override fun isNetworkAvailable(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }
}

class MainViewModel @JvmOverloads constructor(
    application: Application,
    private val connectivityChecker: NetworkConnectivityChecker = AndroidConnectivityChecker(
        application.applicationContext
    ),
    private val analyzer: Analyzer = Analyzer(connectivityChecker = connectivityChecker),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val historyRepository: DomainHistoryRepository = SharedPrefsDomainHistoryStore(
        application.applicationContext
    ),
    private val releaseChecker: GitHubReleaseChecker = GitHubReleaseChecker(),
    private val apkDownloader: ApkDownloader = ApkDownloader(),
    private val apkVerifier: ApkVerifier = ApkVerifier(),
    private val autoCheckUpdatesOnStart: Boolean = true
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        MainUiState(domainHistory = historyRepository.loadHistory())
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    private var updateCheckJob: Job? = null
    private var downloadJob: Job? = null
    private var dismissedReleaseTagInSession: String? = null

    init {
        if (autoCheckUpdatesOnStart) {
            checkForUpdates(isManual = false)
        }
    }

    fun onInputChanged(newValue: String) {
        _uiState.update { it.copy(inputText = newValue) }
    }

    fun clearInput() {
        _uiState.update { it.copy(inputText = "", errorMessageFa = null, errorDetail = null) }
    }

    fun setAboutVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                showAboutDialog = visible,
                updateCheckStatusMessage = if (!visible) null else it.updateCheckStatusMessage,
                updateCheckStatusIsError = if (!visible) false else it.updateCheckStatusIsError
            )
        }
    }

    fun refreshHistory() {
        _uiState.update { it.copy(domainHistory = historyRepository.loadHistory()) }
    }

    fun selectHistoryDomain(domain: String, analyzeImmediately: Boolean = false) {
        _uiState.update {
            it.copy(
                inputText = domain,
                errorMessageFa = null,
                errorDetail = null
            )
        }
        if (analyzeImmediately) {
            startAnalysis()
        }
    }

    fun requestClearHistory() {
        if (_uiState.value.domainHistory.isNotEmpty()) {
            _uiState.update { it.copy(showClearHistoryConfirm = true) }
        }
    }

    fun dismissClearHistory() {
        _uiState.update { it.copy(showClearHistoryConfirm = false) }
    }

    fun confirmClearHistory() {
        val updated = historyRepository.clearHistory()
        _uiState.update {
            it.copy(
                domainHistory = updated,
                showClearHistoryConfirm = false
            )
        }
    }

    fun checkForUpdates(isManual: Boolean) {
        if (_uiState.value.isCheckingUpdate) return
        if (!isManual && !connectivityChecker.isNetworkAvailable()) {
            return
        }

        if (isManual) {
            _uiState.update {
                it.copy(
                    isCheckingUpdate = true,
                    updateCheckStatusMessage = null,
                    updateCheckStatusIsError = false
                )
            }
        } else {
            _uiState.update { it.copy(isCheckingUpdate = true) }
        }

        updateCheckJob?.cancel()
        updateCheckJob = viewModelScope.launch(ioDispatcher) {
            try {
                val outcome = releaseChecker.checkLatestRelease()
                when (outcome) {
                    is ReleaseCheckOutcome.UpdateAvailable -> {
                        val suppressedInSession = !isManual &&
                            outcome.release.tagName == dismissedReleaseTagInSession
                        _uiState.update { state ->
                            if (suppressedInSession) {
                                state.copy(isCheckingUpdate = false)
                            } else {
                                state.copy(
                                    isCheckingUpdate = false,
                                    showAboutDialog = false,
                                    updateCheckStatusMessage = null,
                                    updateCheckStatusIsError = false,
                                    updateFlowState = UpdateFlowState.UpdateAvailable(
                                        installedVersion = outcome.installedVersion,
                                        release = outcome.release
                                    )
                                )
                            }
                        }
                    }

                    is ReleaseCheckOutcome.UpToDate -> {
                        _uiState.update { state ->
                            state.copy(
                                isCheckingUpdate = false,
                                updateCheckStatusMessage = if (isManual) {
                                    "You are using the latest version."
                                } else {
                                    state.updateCheckStatusMessage
                                },
                                updateCheckStatusIsError = false
                            )
                        }
                    }

                    is ReleaseCheckOutcome.Error -> {
                        _uiState.update { state ->
                            state.copy(
                                isCheckingUpdate = false,
                                updateCheckStatusMessage = if (isManual) outcome.message else state.updateCheckStatusMessage,
                                updateCheckStatusIsError = if (isManual) true else state.updateCheckStatusIsError
                            )
                        }
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isCheckingUpdate = false) }
            } catch (e: Exception) {
                _uiState.update { state ->
                    state.copy(
                        isCheckingUpdate = false,
                        updateCheckStatusMessage = if (isManual) {
                            "خطا در بررسی نسخه جدید: ${e.message ?: "نامشخص"}"
                        } else {
                            state.updateCheckStatusMessage
                        },
                        updateCheckStatusIsError = if (isManual) true else state.updateCheckStatusIsError
                    )
                }
            }
        }
    }

    fun dismissUpdateNotificationLater() {
        val current = _uiState.value.updateFlowState
        if (current is UpdateFlowState.UpdateAvailable) {
            dismissedReleaseTagInSession = current.release.tagName
        }
        _uiState.update {
            it.copy(
                updateFlowState = UpdateFlowState.Idle,
                showUnknownSourcesPermissionDialog = false
            )
        }
    }

    fun startUpdateDownload() {
        val available = _uiState.value.updateFlowState as? UpdateFlowState.UpdateAvailable ?: return
        if (downloadJob?.isActive == true) return

        val release = available.release
        _uiState.update {
            it.copy(
                updateFlowState = UpdateFlowState.Downloading(
                    release = release,
                    downloadedBytes = 0L,
                    totalBytes = release.apkAsset.sizeBytes
                )
            )
        }

        downloadJob = viewModelScope.launch(ioDispatcher) {
            try {
                when (
                    val downloadOutcome = apkDownloader.downloadApk(
                        context = getApplication(),
                        release = release,
                        onProgress = { downloaded, total ->
                            _uiState.update { state ->
                                if (state.updateFlowState is UpdateFlowState.Downloading) {
                                    state.copy(
                                        updateFlowState = UpdateFlowState.Downloading(
                                            release = release,
                                            downloadedBytes = downloaded,
                                            totalBytes = total
                                        )
                                    )
                                } else {
                                    state
                                }
                            }
                        }
                    )
                ) {
                    is ApkDownloadOutcome.Success -> {
                        _uiState.update {
                            it.copy(updateFlowState = UpdateFlowState.Verifying(release))
                        }
                        when (val verification = apkVerifier.verify(getApplication(), downloadOutcome.apkFile)) {
                            is ApkVerificationOutcome.Verified -> {
                                _uiState.update {
                                    it.copy(
                                        updateFlowState = UpdateFlowState.ReadyToInstall(
                                            release = release,
                                            apkFile = downloadOutcome.apkFile,
                                            sha256Hex = downloadOutcome.sha256Hex
                                        )
                                    )
                                }
                            }

                            is ApkVerificationOutcome.Rejected -> {
                                downloadOutcome.apkFile.delete()
                                _uiState.update {
                                    it.copy(
                                        updateFlowState = UpdateFlowState.Error(
                                            message = verification.reason,
                                            technicalDetail = verification.technicalDetail
                                        )
                                    )
                                }
                            }
                        }
                    }

                    is ApkDownloadOutcome.Error -> {
                        _uiState.update {
                            it.copy(
                                updateFlowState = UpdateFlowState.Error(
                                    message = downloadOutcome.message,
                                    technicalDetail = downloadOutcome.technicalDetail
                                )
                            )
                        }
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        updateFlowState = UpdateFlowState.Idle,
                        showUnknownSourcesPermissionDialog = false
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        updateFlowState = UpdateFlowState.Error(
                            message = "خطای غیرمنتظره هنگام آماده‌سازی فایل به‌روزرسانی.",
                            technicalDetail = e.message
                        )
                    )
                }
            }
        }
    }

    fun cancelUpdateDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _uiState.update {
            it.copy(
                updateFlowState = UpdateFlowState.Idle,
                showUnknownSourcesPermissionDialog = false
            )
        }
    }

    fun dismissUpdateFlow() {
        _uiState.update {
            it.copy(
                updateFlowState = UpdateFlowState.Idle,
                showUnknownSourcesPermissionDialog = false
            )
        }
    }

    fun setUnknownSourcesDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showUnknownSourcesPermissionDialog = visible) }
    }

    fun startAnalysis() {
        // Enforce single analysis task at a time; ignore duplicate taps while active
        if (_uiState.value.isAnalyzing || activeJob?.isActive == true) {
            return
        }

        val currentInput = _uiState.value.inputText
        _uiState.update {
            it.copy(
                isAnalyzing = true,
                progress = AnalysisProgress(1, 6, "آماده‌سازی تحلیل..."),
                errorMessageFa = null,
                errorDetail = null
            )
        }

        activeJob = viewModelScope.launch(ioDispatcher) {
            try {
                val outcome = analyzer.analyze(currentInput) { prog ->
                    _uiState.update { state ->
                        if (state.isAnalyzing) state.copy(progress = prog) else state
                    }
                }
                when (outcome) {
                    is AnalyzerOutcome.Success -> {
                        val endpoint = outcome.result.endpoint
                        val historyKey = if (endpoint.port == 443) {
                            endpoint.normalizedHost
                        } else {
                            endpoint.displayAuthority
                        }
                        val updatedHistory = historyRepository.recordDomain(
                            domain = historyKey,
                            timestampMillis = outcome.result.analyzedAtMillis
                        )
                        _uiState.update {
                            it.copy(
                                isAnalyzing = false,
                                progress = null,
                                result = outcome.result,
                                domainHistory = updatedHistory,
                                errorMessageFa = null,
                                errorDetail = null
                            )
                        }
                    }
                    is AnalyzerOutcome.Error -> {
                        _uiState.update {
                            it.copy(
                                isAnalyzing = false,
                                progress = null,
                                errorMessageFa = outcome.messageFa,
                                errorDetail = outcome.technicalDetail
                            )
                        }
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        progress = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        progress = null,
                        errorMessageFa = "خطای غیرمنتظره هنگام اجرای تحلیل رخ داد.",
                        errorDetail = e.message
                    )
                }
            }
        }
    }

    fun cancelAnalysis() {
        activeJob?.cancel()
        activeJob = null
        _uiState.update {
            it.copy(
                isAnalyzing = false,
                progress = null,
                errorMessageFa = "تحلیل توسط کاربر لغو شد.",
                errorDetail = null
            )
        }
    }

    override fun onCleared() {
        activeJob?.cancel()
        updateCheckJob?.cancel()
        downloadJob?.cancel()
        super.onCleared()
    }
}
