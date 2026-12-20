package com.hba.crt.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hba.crt.BuildConfig
import com.hba.crt.data.DomainHistoryEntry
import com.hba.crt.data.DomainHistoryRepository
import com.hba.crt.data.SharedPrefsDomainHistoryStore
import com.hba.crt.engine.Analyzer
import com.hba.crt.engine.AnalyzerOutcome
import com.hba.crt.engine.NetworkConnectivityChecker
import com.hba.crt.model.AnalysisProgress
import com.hba.crt.model.AnalysisResult
import com.hba.crt.updater.ApkDownloader
import com.hba.crt.updater.ApkVerifier
import com.hba.crt.updater.ChannelUpdateCheckResult
import com.hba.crt.updater.DistributionChannel
import com.hba.crt.updater.DistributionChannelDetector
import com.hba.crt.updater.GitHubDownloadAndVerifyResult
import com.hba.crt.updater.GitHubReleaseChecker
import com.hba.crt.updater.GitHubReleaseInfo
import com.hba.crt.updater.GitHubUpdateProvider
import com.hba.crt.updater.UpdateManager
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

    data class StoreUpdateAvailable(
        val channel: DistributionChannel,
        val installedVersion: String,
        val installedVersionCode: Long,
        val availableVersionCode: Long?,
        val storeTitle: String,
        val message: String,
        val supportsInAppFlow: Boolean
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
    val distributionChannel: DistributionChannel = DistributionChannel.fromBuildConfigValue(BuildConfig.DISTRIBUTION_CHANNEL),
    val isCheckingUpdate: Boolean = false,
    val updateCheckStatusMessage: String? = null,
    val updateCheckStatusIsError: Boolean = false,
    val updateCheckStatusActionLabel: String? = null,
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
    releaseChecker: GitHubReleaseChecker = GitHubReleaseChecker(),
    apkDownloader: ApkDownloader = ApkDownloader(),
    apkVerifier: ApkVerifier = ApkVerifier(),
    private val updateManager: UpdateManager = UpdateManager(
        channelDetector = DistributionChannelDetector(),
        gitHubProvider = GitHubUpdateProvider(
            releaseChecker = releaseChecker,
            apkDownloader = apkDownloader,
            apkVerifier = apkVerifier
        )
    ),
    private val autoCheckUpdatesOnStart: Boolean = true
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        MainUiState(
            domainHistory = historyRepository.loadHistory(),
            distributionChannel = updateManager.resolveChannel(application).effectiveChannel
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    private var updateCheckJob: Job? = null
    private var downloadJob: Job? = null
    private var dismissedReleaseTagInSession: String? = null
    private var dismissedStoreUpdateVersionInSession: Long? = null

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
                updateCheckStatusIsError = if (!visible) false else it.updateCheckStatusIsError,
                updateCheckStatusActionLabel = if (!visible) null else it.updateCheckStatusActionLabel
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

        val resolved = updateManager.resolveChannel(getApplication())
        if (isManual) {
            _uiState.update {
                it.copy(
                    distributionChannel = resolved.effectiveChannel,
                    isCheckingUpdate = true,
                    updateCheckStatusMessage = null,
                    updateCheckStatusIsError = false,
                    updateCheckStatusActionLabel = null
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    distributionChannel = resolved.effectiveChannel,
                    isCheckingUpdate = true
                )
            }
        }

        updateCheckJob?.cancel()
        updateCheckJob = viewModelScope.launch(ioDispatcher) {
            try {
                val managerResult = updateManager.checkForUpdates(getApplication(), isManual)
                val effectiveChannel = managerResult.resolution.effectiveChannel

                when (val outcome = managerResult.outcome) {
                    is ChannelUpdateCheckResult.GitHubUpdateAvailable -> {
                        if (effectiveChannel != DistributionChannel.GITHUB) {
                            _uiState.update { it.copy(isCheckingUpdate = false) }
                            return@launch
                        }
                        val suppressedInSession = !isManual &&
                            outcome.release.tagName == dismissedReleaseTagInSession
                        _uiState.update { state ->
                            if (suppressedInSession) {
                                state.copy(
                                    distributionChannel = effectiveChannel,
                                    isCheckingUpdate = false
                                )
                            } else {
                                state.copy(
                                    distributionChannel = effectiveChannel,
                                    isCheckingUpdate = false,
                                    showAboutDialog = false,
                                    updateCheckStatusMessage = null,
                                    updateCheckStatusIsError = false,
                                    updateCheckStatusActionLabel = null,
                                    updateFlowState = UpdateFlowState.UpdateAvailable(
                                        installedVersion = outcome.installedVersion,
                                        release = outcome.release
                                    )
                                )
                            }
                        }
                    }

                    is ChannelUpdateCheckResult.StoreUpdateAvailable -> {
                        if (outcome.channel != effectiveChannel || effectiveChannel == DistributionChannel.GITHUB) {
                            _uiState.update { it.copy(isCheckingUpdate = false) }
                            return@launch
                        }
                        val suppressedInSession = !isManual &&
                            outcome.availableVersionCode != null &&
                            outcome.availableVersionCode == dismissedStoreUpdateVersionInSession
                        _uiState.update { state ->
                            if (suppressedInSession) {
                                state.copy(
                                    distributionChannel = effectiveChannel,
                                    isCheckingUpdate = false
                                )
                            } else {
                                state.copy(
                                    distributionChannel = effectiveChannel,
                                    isCheckingUpdate = false,
                                    showAboutDialog = false,
                                    updateCheckStatusMessage = null,
                                    updateCheckStatusIsError = false,
                                    updateCheckStatusActionLabel = null,
                                    updateFlowState = UpdateFlowState.StoreUpdateAvailable(
                                        channel = outcome.channel,
                                        installedVersion = outcome.installedVersion,
                                        installedVersionCode = outcome.installedVersionCode,
                                        availableVersionCode = outcome.availableVersionCode,
                                        storeTitle = outcome.storeTitle,
                                        message = outcome.message,
                                        supportsInAppFlow = outcome.supportsInAppFlow
                                    )
                                )
                            }
                        }
                    }

                    is ChannelUpdateCheckResult.UpToDate -> {
                        _uiState.update { state ->
                            state.copy(
                                distributionChannel = effectiveChannel,
                                isCheckingUpdate = false,
                                updateCheckStatusMessage = if (isManual) outcome.message else state.updateCheckStatusMessage,
                                updateCheckStatusIsError = if (isManual) false else state.updateCheckStatusIsError,
                                updateCheckStatusActionLabel = if (isManual) null else state.updateCheckStatusActionLabel
                            )
                        }
                    }

                    is ChannelUpdateCheckResult.StoreManagedInfo -> {
                        _uiState.update { state ->
                            state.copy(
                                distributionChannel = effectiveChannel,
                                isCheckingUpdate = false,
                                updateCheckStatusMessage = if (isManual) outcome.message else state.updateCheckStatusMessage,
                                updateCheckStatusIsError = if (isManual) false else state.updateCheckStatusIsError,
                                updateCheckStatusActionLabel = if (isManual) outcome.actionLabel else state.updateCheckStatusActionLabel
                            )
                        }
                    }

                    is ChannelUpdateCheckResult.Error -> {
                        _uiState.update { state ->
                            state.copy(
                                distributionChannel = effectiveChannel,
                                isCheckingUpdate = false,
                                updateCheckStatusMessage = if (isManual) outcome.message else state.updateCheckStatusMessage,
                                updateCheckStatusIsError = if (isManual) true else state.updateCheckStatusIsError,
                                updateCheckStatusActionLabel = if (isManual) null else state.updateCheckStatusActionLabel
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
                        updateCheckStatusIsError = if (isManual) true else state.updateCheckStatusIsError,
                        updateCheckStatusActionLabel = if (isManual) null else state.updateCheckStatusActionLabel
                    )
                }
            }
        }
    }

    fun dismissUpdateNotificationLater() {
        when (val current = _uiState.value.updateFlowState) {
            is UpdateFlowState.UpdateAvailable -> {
                dismissedReleaseTagInSession = current.release.tagName
            }
            is UpdateFlowState.StoreUpdateAvailable -> {
                dismissedStoreUpdateVersionInSession = current.availableVersionCode
            }
            else -> Unit
        }
        _uiState.update {
            it.copy(
                updateFlowState = UpdateFlowState.Idle,
                showUnknownSourcesPermissionDialog = false
            )
        }
    }

    fun startUpdateDownload() {
        if (!BuildConfig.CAN_INSTALL_APKS) return
        val available = _uiState.value.updateFlowState as? UpdateFlowState.UpdateAvailable ?: return
        if (downloadJob?.isActive == true) return

        val resolvedChannel = updateManager.resolveChannel(getApplication()).effectiveChannel
        if (resolvedChannel != DistributionChannel.GITHUB) {
            _uiState.update {
                it.copy(
                    updateFlowState = UpdateFlowState.Error(
                        message = "دانلود مستقیم APK فقط برای نسخه GitHub مجاز است."
                    )
                )
            }
            return
        }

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
                    val result = updateManager.downloadAndVerifyGitHubUpdate(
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
                        },
                        onVerifying = {
                            _uiState.update {
                                it.copy(updateFlowState = UpdateFlowState.Verifying(release))
                            }
                        }
                    )
                ) {
                    is GitHubDownloadAndVerifyResult.Verified -> {
                        _uiState.update {
                            it.copy(
                                updateFlowState = UpdateFlowState.ReadyToInstall(
                                    release = release,
                                    apkFile = result.apkFile,
                                    sha256Hex = result.sha256Hex
                                )
                            )
                        }
                    }

                    is GitHubDownloadAndVerifyResult.Failed -> {
                        _uiState.update {
                            it.copy(
                                updateFlowState = UpdateFlowState.Error(
                                    message = result.message,
                                    technicalDetail = result.technicalDetail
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

    fun launchPlayInAppUpdateIfSupported(
        context: Context,
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ): Boolean {
        return updateManager.launchStoreInAppUpdateIfSupported(context, launcher)
    }

    fun openStoreUpdateDestination(context: Context): Boolean {
        return updateManager.openUpdateDestination(context)
    }

    fun isGitHubDirectInstallPermitted(): Boolean {
        return BuildConfig.CAN_INSTALL_APKS &&
            updateManager.resolveChannel(getApplication()).effectiveChannel == DistributionChannel.GITHUB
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
        if (visible && !isGitHubDirectInstallPermitted()) {
            _uiState.update { it.copy(showUnknownSourcesPermissionDialog = false) }
            return
        }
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
