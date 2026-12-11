package ir.hba.crt.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ir.hba.crt.data.DomainHistoryEntry
import ir.hba.crt.data.DomainHistoryRepository
import ir.hba.crt.data.SharedPrefsDomainHistoryStore
import ir.hba.crt.engine.Analyzer
import ir.hba.crt.engine.AnalyzerOutcome
import ir.hba.crt.engine.NetworkConnectivityChecker
import ir.hba.crt.model.AnalysisProgress
import ir.hba.crt.model.AnalysisResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val inputText: String = "",
    val isAnalyzing: Boolean = false,
    val progress: AnalysisProgress? = null,
    val result: AnalysisResult? = null,
    val errorMessageFa: String? = null,
    val errorDetail: String? = null,
    val showAboutDialog: Boolean = false,
    val domainHistory: List<DomainHistoryEntry> = emptyList(),
    val showClearHistoryConfirm: Boolean = false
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
    private val analyzer: Analyzer = Analyzer(
        connectivityChecker = AndroidConnectivityChecker(application.applicationContext)
    ),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val historyRepository: DomainHistoryRepository = SharedPrefsDomainHistoryStore(
        application.applicationContext
    )
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        MainUiState(domainHistory = historyRepository.loadHistory())
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null

    fun onInputChanged(newValue: String) {
        _uiState.update { it.copy(inputText = newValue) }
    }

    fun clearInput() {
        _uiState.update { it.copy(inputText = "", errorMessageFa = null, errorDetail = null) }
    }

    fun setAboutVisible(visible: Boolean) {
        _uiState.update { it.copy(showAboutDialog = visible) }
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
        super.onCleared()
    }
}
