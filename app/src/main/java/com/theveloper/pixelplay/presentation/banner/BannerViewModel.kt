package com.theveloper.pixelplay.presentation.banner

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.banner.BannerItem
import com.theveloper.pixelplay.data.banner.BannerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BannerViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val repository: BannerRepository
) : ViewModel() {

    private val prefs = context.getSharedPreferences("home_banner", Context.MODE_PRIVATE)

    private val _banners = MutableStateFlow<List<BannerItem>>(emptyList())
    val banners: StateFlow<List<BannerItem>> = _banners.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val list = repository.fetch().filterNot { isDismissed(it) }
            _banners.value = list
        }
    }

    fun dismiss(item: BannerItem) {
        prefs.edit().putLong("dismiss_${item.id}", System.currentTimeMillis()).apply()
        _banners.value = _banners.value.filterNot { it.id == item.id }
    }

    private fun isDismissed(item: BannerItem): Boolean {
        val at = prefs.getLong("dismiss_${item.id}", 0L)
        if (at <= 0L) return false
        val days = item.dismissDays.coerceAtLeast(1)
        return System.currentTimeMillis() - at < days * 86400_000L
    }
}
