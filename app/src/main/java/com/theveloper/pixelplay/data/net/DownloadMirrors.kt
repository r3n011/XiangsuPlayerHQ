package com.theveloper.pixelplay.data.net

/**
 * 下载加速镜像的**唯一**来源。
 *
 * 软件主要用户在国内，GitHub / Hugging Face 不套加速站几乎没法用，所以凡是走这两家的下载
 * （APK、音源市场、字体、日文分词引擎、端侧 AI 模型）都从这里取镜像：
 * 镜像按顺序优先，列表末尾自动追加官方原地址兜底。
 *
 * 这里以前在四个文件里各抄一份，增删镜像要改四处；现在只改这里。
 */
object DownloadMirrors {

    /** GitHub 代理前缀型镜像：把原始 `https://github.com/...` 链接整体拼在前缀之后 */
    val githubPrefixes: List<String> = listOf(
        "https://ghproxy.net/",
        "https://mirror.ghproxy.com/",
        "https://gh-proxy.com/",
        "https://ghproxy.homeboyc.cn/",
        "https://github.akams.cn/"
    )

    private const val HF_OFFICIAL = "https://huggingface.co/"
    private const val HF_MIRROR = "https://hf-mirror.com/"

    /** 给 GitHub 原始链接生成「镜像优先 + 官方兜底」的候选；非 GitHub 链接原样返回 */
    fun githubCandidates(url: String): List<String> =
        if (url.startsWith("https://github.com/")) {
            githubPrefixes.map { it + url } + url
        } else {
            listOf(url)
        }

    /** 给 Hugging Face 链接生成「hf-mirror 优先 + 官方兜底」的候选；非 HF 链接原样返回 */
    fun huggingFaceCandidates(url: String): List<String> =
        if (url.startsWith(HF_OFFICIAL)) {
            listOf(HF_MIRROR + url.removePrefix(HF_OFFICIAL), url)
        } else {
            listOf(url)
        }

    /** 模型 / 字体等任意 https 链接：按域名挑对应的加速方式 */
    fun candidates(url: String): List<String> = when {
        url.startsWith("https://github.com/") -> githubCandidates(url)
        url.startsWith(HF_OFFICIAL) -> huggingFaceCandidates(url)
        else -> listOf(url)
    }
}
