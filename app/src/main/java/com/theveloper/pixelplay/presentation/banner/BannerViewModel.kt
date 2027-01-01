package com.theveloper.pixelplay.presentation.banner

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.banner.BannerActionPayload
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

    /** 本地年度报告入口：不依赖服务端 Banner 接口，离线也一定展示当前年份的年度总结。 */
    private fun localAnnualReportBanner(): BannerItem {
        val year = java.time.Year.now().value
        return BannerItem(
            id = localAnnualReportBannerId(year),
            title = "${year} 年度听歌报告",
            subtitle = "回顾这一年的音乐旅程",
            badge = "年度总结",
            kind = "card",
            cardAction = "open_report",
            dismissible = false,
            actionPayload = BannerActionPayload(year = year),
        )
    }

    private val _banners = MutableStateFlow(listOf(localAnnualReportBanner()))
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
            val year = java.time.Year.now().value
            val server = runCatching { repository.fetch() }.getOrDefault(emptyList())
            val hasCurrentYearReport = server.any { item ->
                item.id.contains("report", ignoreCase = true) &&
                    (item.actionPayload?.year == year || item.title.contains(year.toString()))
            }
            // 服务端已下发当年报告就用服务端；否则在列表前面补本地入口，保证 2027 年度总结始终能进。
            _banners.value = if (hasCurrentYearReport) server else listOf(localAnnualReportBanner()) + server
        }
    }

    companion object {
        fun localAnnualReportBannerId(year: Int): String = "local_annual_report_$year"
    }
}
