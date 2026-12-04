package com.theveloper.pixelplay.presentation.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.soulseek.SoulseekClient
import com.theveloper.pixelplay.data.soulseek.SoulseekCredentialStore
import com.theveloper.pixelplay.data.soulseek.SoulseekShareManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SoulseekShareUiState(
    val enabled: Boolean = false,
    val consentAccepted: Boolean = false,
    val folderUri: String? = null,
    val folderName: String? = null,
    val folderCount: Int = 0,
    val fileCount: Int = 0,
    val indexing: Boolean = false,
    val metered: Boolean = false,
    val activeUploads: Int = 0,
    val hasAccount: Boolean = false,
    val guestUsername: String = "",
    val lastError: String? = null,
    val message: String? = null,
) {
    val canEnable: Boolean
        get() = consentAccepted && hasAccount && !folderUri.isNullOrBlank()
}

@HiltViewModel
class SoulseekShareViewModel @Inject constructor(
    private val shareManager: SoulseekShareManager,
    private val credentials: SoulseekCredentialStore,
    private val client: SoulseekClient,
) : ViewModel() {

    private val hasAccount = MutableStateFlow(credentials.accountCredentials() != null)
    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SoulseekShareUiState> = combine(
        shareManager.state, hasAccount, message,
    ) { state, account, msg ->
        SoulseekShareUiState(
            enabled = state.enabled,
            consentAccepted = state.consentAccepted,
            folderUri = state.folderUri,
            folderName = state.folderName,
            folderCount = state.folderCount,
            fileCount = state.fileCount,
            indexing = state.indexing,
            metered = state.metered,
            activeUploads = state.activeUploads,
            hasAccount = account,
            guestUsername = credentials.guestUsername(),
            lastError = state.lastError,
            message = msg,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        SoulseekShareUiState(
            hasAccount = credentials.accountCredentials() != null,
            guestUsername = credentials.guestUsername(),
        ),
    )

    fun acceptConsent() {
        shareManager.setConsentAccepted(true)
    }

    fun setSharedFolder(uri: Uri?) {
        shareManager.setSharedFolder(uri)
    }

    fun saveAccount(username: String, secret: String) {
        val user = username.trim()
        if (user.isBlank() || secret.isBlank()) {
            message.value = "account_invalid"
            return
        }
        credentials.setAccountCredentials(user, secret)
        hasAccount.value = true
        message.value = "account_saved"
        // 切换账号需要重新登录（共享必须使用真实账号）
        client.reconnect()
    }

    fun setEnabled(enabled: Boolean) {
        val error = shareManager.setEnabled(enabled)
        if (error != null) {
            message.value = error
            return
        }
        message.value = null
        if (enabled) {
            client.reconnect()
        } else {
            client.reconnect()
        }
    }

    fun clearMessage() {
        message.value = null
    }
}
