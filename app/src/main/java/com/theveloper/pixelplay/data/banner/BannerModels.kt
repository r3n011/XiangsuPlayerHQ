package com.theveloper.pixelplay.data.banner

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 首页 Banner（与服务端 activity.js 的 BannerV2 对齐） */
@Serializable
data class BannerItem(
    @SerialName("id") val id: String,
    @SerialName("title") val title: String = "",
    @SerialName("subtitle") val subtitle: String = "",
    @SerialName("badge") val badge: String = "",
    @SerialName("kind") val kind: String = "card",
    @SerialName("cover") val cover: String = "",
    @SerialName("height") val height: Int = 180,
    @SerialName("dismissible") val dismissible: Boolean = true,
    @SerialName("dismissDays") val dismissDays: Int = 7,
    @SerialName("cardAction") val cardAction: String = "detail",
    @SerialName("actionPayload") val actionPayload: BannerActionPayload? = null,
    @SerialName("html") val html: String = "",
    @SerialName("detailHtml") val detailHtml: String? = null,
    @SerialName("songs") val songs: List<BannerSong> = emptyList(),
    @SerialName("songBlocks") val songBlocks: List<List<BannerSong>> = emptyList()
)

@Serializable
data class BannerActionPayload(
    @SerialName("year") val year: Int? = null,
    @SerialName("url") val url: String? = null
)

@Serializable
data class BannerSong(
    @SerialName("platform") val platform: String = "netease",
    @SerialName("id") val id: String = "",
    @SerialName("title") val title: String = "",
    @SerialName("artist") val artist: String = "",
    @SerialName("album") val album: String = "",
    @SerialName("cover") val cover: String = "",
    @SerialName("duration") val duration: Int = 0
)

@Serializable
data class BannerResponse(
    @SerialName("schema") val schema: Int = 1,
    @SerialName("updatedAt") val updatedAt: Long = 0,
    @SerialName("banners") val banners: List<BannerItem> = emptyList()
)
