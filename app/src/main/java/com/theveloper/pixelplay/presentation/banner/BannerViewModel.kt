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

    private val _banners = MutableStateFlow<List<BannerItem>>(emptyList())
    val banners: StateFlow<List<BannerItem>> = _banners.asStateFlow()

    init {
        refresh()
    }

    /**
     * ⚡ Banner 显隐统一由「自定义首页」的排序/开关控制，不再记忆单张关闭。
     *     旧实现会按服务端 dismissDays 在本地记忆被关闭的卡片（用户误关后
     *     几天内都看不到），现按用户要求移除该机制；此前被误关的卡片会随
     *     服务端数据直接重新出现。
     */
    fun refresh() {
        viewModelScope.launch {
            // 双保险：任何网络异常都折叠成空列表，Banner 整块隐藏，不让首页崩。
            _banners.value = runCatching { repository.fetch() }.getOrDefault(emptyList())
        }
    }
}
