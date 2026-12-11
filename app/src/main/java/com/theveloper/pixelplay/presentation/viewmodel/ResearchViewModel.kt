package com.theveloper.pixelplay.presentation.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.data.research.ResearchApiException
import com.theveloper.pixelplay.data.research.ResearchKeyLookupResponse
import com.theveloper.pixelplay.data.research.ResearchLegalDocument
import com.theveloper.pixelplay.data.research.ResearchLegalSummary
import com.theveloper.pixelplay.data.research.ResearchNoticePage
import com.theveloper.pixelplay.data.research.ResearchNoticeSummary
import com.theveloper.pixelplay.data.research.ResearchRepository
import com.theveloper.pixelplay.data.research.toUserMessage
import com.theveloper.pixelplay.data.research.ResearchUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import timber.log.Timber
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 听歌数据研究计划 · 活动页 / 协议页 / 公告页共用 ViewModel。
 */
@HiltViewModel
class ResearchViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val repository: ResearchRepository,
    userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    val uiState: StateFlow<ResearchUiState> = repository.uiState

    val wifiOnlyFlow: StateFlow<Boolean> =
        userPreferencesRepository.researchWifiOnlyFlow
            .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _notices = MutableStateFlow<ResearchNoticePage?>(null)
    val notices: StateFlow<ResearchNoticePage?> = _notices.asStateFlow()

    private val _noticesLoading = MutableStateFlow(false)
    val noticesLoading: StateFlow<Boolean> = _noticesLoading.asStateFlow()

    private val _noticesOffline = MutableStateFlow(false)
    val noticesOffline: StateFlow<Boolean> = _noticesOffline.asStateFlow()

    private val _legalAgreement = MutableStateFlow<ResearchLegalDocument?>(null)
    val legalAgreement: StateFlow<ResearchLegalDocument?> = _legalAgreement.asStateFlow()

    private val _legalPrivacy = MutableStateFlow<ResearchLegalDocument?>(null)
    val legalPrivacy: StateFlow<ResearchLegalDocument?> = _legalPrivacy.asStateFlow()

    private val _legalLoading = MutableStateFlow(false)
    val legalLoading: StateFlow<Boolean> = _legalLoading.asStateFlow()

    /** 协议全文加载失败（网络异常且无本地缓存）：界面显示重试入口 */
    private val _legalLoadFailed = MutableStateFlow(false)
    val legalLoadFailed: StateFlow<Boolean> = _legalLoadFailed.asStateFlow()

    /** 屏幕诊断行：实时显示协议拉取状态（加载中 / 已加载字数 / 失败原因） */
    private val _legalDiag = MutableStateFlow("")
    val legalDiag: StateFlow<String> = _legalDiag.asStateFlow()

    init {
        refresh()
    }

    fun refresh() = viewModelScope.launch { repository.refresh() }

    /** 关闭一次性提示（额度变更 / 密钥恢复） */
    fun dismissNotice() = repository.dismissNotice()

    /** 后四位找回：成功返回密钥信息，失败返回可读原因；email 可选，用于同名密钥二次筛选 */
    fun lookupKey(suffix: String, email: String? = null, onResult: (ResearchKeyLookupResponse?, String?) -> Unit) =
        viewModelScope.launch {
            try {
                onResult(repository.lookupLicenseKey(suffix, email), null)
            } catch (error: ResearchApiException) {
                onResult(null, error.toUserMessage())
            } catch (error: Exception) {
                onResult(null, error.message ?: "网络错误")
            }
        }

    /** 采纳找回的密钥（会重新注册并轮换签名密钥） */
    fun adoptKey(licenseKey: String, onResult: (Boolean) -> Unit) =
        viewModelScope.launch { onResult(repository.adoptLicenseKey(licenseKey)) }

    /** 保存联系邮箱（可选、不验证） */
    fun updateEmail(value: String, onResult: (Boolean) -> Unit) =
        viewModelScope.launch { onResult(repository.updateEmail(value)) }

    /** 进入协议页：拉两份全文（网络优先 / 缓存兜底）。任何异常都落到失败态，绝不静默空白 */
    fun loadLegalDocuments() = viewModelScope.launch {
        _legalLoading.value = true
        _legalLoadFailed.value = false
        try {
            _legalDiag.value = "正在拉取协议摘要…"
            repository.loadLegalSummary()
            _legalDiag.value = "拉取活动用户协议…"
            _legalAgreement.value = repository.loadLegalDocument("agreement")
            _legalDiag.value = "拉取隐私条款…（协议 ${_legalAgreement.value?.content?.length ?: 0} 字）"
            _legalPrivacy.value = repository.loadLegalDocument("privacy")
            val failed = _legalAgreement.value == null || _legalPrivacy.value == null
            _legalLoadFailed.value = failed
            val sources = repository.lastLegalSource.value
            val preciseError = repository.lastLegalError.value
            _legalDiag.value = if (failed) {
                "加载失败：" + (preciseError ?: "网络异常且无本地缓存")
            } else {
                // 兜底成功也要显示服务端拉取的失败原因，便于定位 App 内网络问题
                val errSuffix = preciseError?.let { "，服务端失败: $it" } ?: ""
                "已加载：协议 ${_legalAgreement.value?.content?.length ?: 0} 字（${sources["agreement"]}$errSuffix）/ " +
                    "隐私 ${_legalPrivacy.value?.content?.length ?: 0} 字（${sources["privacy"]}）"
            }
            Timber.tag("ResearchVM").d("legal diag: %s", _legalDiag.value)
        } catch (t: Throwable) {
            Timber.tag("ResearchVM").w(t, "loadLegalDocuments unexpected error")
            _legalLoadFailed.value = true
            _legalDiag.value = "加载异常：" + (t.message ?: t.javaClass.simpleName)
        } finally {
            _legalLoading.value = false
        }
    }

    /** 同意并注册；返回是否成功（失败时 uiState.enrollErrorCode / uploadError 有提示，协议页保持打开） */
    fun consentAndEnroll(onResult: (Boolean) -> Unit) = viewModelScope.launch {
        val ok = repository.consentAndEnroll()
        onResult(ok)
    }

    /** 拉取注册验证码（加入前弹窗：题目 + 3 个选项） */
    fun requestCaptcha() = viewModelScope.launch { repository.requestCaptcha() }

    /** 记录验证码答案与设备名，等待同意协议后提交 enroll */
    fun confirmCaptcha(answer: String, deviceName: String) =
        repository.confirmCaptcha(answer, deviceName)

    /** 取消验证（关闭弹窗） */
    fun cancelCaptcha() = repository.cancelCaptcha()

    /** 修改设备名（失败时 UI 保留旧值并提示） */
    fun updateDeviceName(value: String, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        onResult(repository.updateDeviceName(value))
    }

    /** 解冻：管理员发放的解冻码 */
    fun unfreeze(code: String, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        onResult(repository.unfreeze(code))
    }

    /** 关闭解冻弹窗时清掉错误提示 */
    fun clearUnfreezeError() = repository.clearUnfreezeError()

    fun uploadNow(onResult: (Boolean) -> Unit = {}) = viewModelScope.launch {
        val ok = repository.uploadNow()
        onResult(ok)
    }

    fun setAutoDaily(enabled: Boolean) = viewModelScope.launch { repository.setAutoDaily(enabled) }

    fun setWifiOnly(enabled: Boolean) = viewModelScope.launch { repository.setWifiOnly(enabled) }

    fun setPlaintextEnabled(enabled: Boolean) =
        viewModelScope.launch { repository.setPlaintextEnabled(enabled) }

    fun withdraw(onResult: (Boolean) -> Unit) = viewModelScope.launch {
        onResult(repository.withdraw())
    }

    fun exportRecords(uri: android.net.Uri, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        runCatching {
            appContext.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(repository.exportRawJson().toByteArray(Charsets.UTF_8))
            } ?: error("cannot open output")
        }.onSuccess { onResult(true) }.onFailure { onResult(false) }
    }

    /** 公告列表：首页 / 加载更多 */
    fun loadNotices(cursor: String? = null) = viewModelScope.launch {
        _noticesLoading.value = true
        val page = repository.loadNoticesPage(cursor)
        if (cursor == null) {
            _notices.value = page
        } else {
            val current = _notices.value
            _notices.value = current?.copy(
                notices = current.notices + page.notices,
                nextCursor = page.nextCursor,
                total = page.total
            )
        }
        _noticesOffline.value = page.notices.isEmpty() && cursor == null
        _noticesLoading.value = false
    }

    fun markNoticeRead(notice: ResearchNoticeSummary) =
        viewModelScope.launch { repository.markNoticeRead(notice.id) }
}
