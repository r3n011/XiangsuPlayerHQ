package com.theveloper.pixelplay.ui.glancewidget

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/** 「正在播放 + 下一首」4x2 小组件的宿主。 */
class NextUpWidget4x2Receiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextUpWidget4x2()
}
