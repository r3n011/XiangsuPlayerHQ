package com.theveloper.pixelplay.data.ai.ondevice.depth

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** 景深开关矩阵：允许计算 = 景深开 && 有静态封面 && !(动态封面开 && 命中动态封面) */
class DepthPolicyTest {

    private fun inputs(
        depthEnabled: Boolean = true,
        canvasEnabled: Boolean = false,
        canvas: CanvasLookup = CanvasLookup.DISABLED,
        hasStaticCover: Boolean = true,
        modelReady: Boolean = true,
        depthCached: Boolean = false,
        computing: Boolean = false,
    ) = DepthInputs(
        depthEnabled = depthEnabled,
        canvasEnabled = canvasEnabled,
        canvas = canvas,
        hasStaticCover = hasStaticCover,
        modelReady = modelReady,
        depthCached = depthCached,
        computing = computing,
    )

    @Test
    fun `depth disabled always skips regardless of every other input`() {
        val canvases = CanvasLookup.values().toList()
        for (canvas in canvases) for (canvasEnabled in listOf(false, true)) for (cached in listOf(false, true)) {
            for (computing in listOf(false, true)) for (modelReady in listOf(false, true)) {
                assertEquals(
                    DepthDecision.SKIP,
                    decideDepth(
                        inputs(
                            depthEnabled = false,
                            canvasEnabled = canvasEnabled,
                            canvas = canvas,
                            depthCached = cached,
                            computing = computing,
                            modelReady = modelReady,
                        )
                    ),
                    "canvas=$canvas canvasEnabled=$canvasEnabled cached=$cached computing=$computing model=$modelReady",
                )
            }
        }
    }

    @Test
    fun `no static cover skips`() {
        assertEquals(DepthDecision.SKIP, decideDepth(inputs(hasStaticCover = false)))
        assertEquals(
            DepthDecision.SKIP,
            decideDepth(inputs(hasStaticCover = false, canvasEnabled = true, canvas = CanvasLookup.PENDING)),
        )
    }

    @Test
    fun `canvas pending waits instead of computing`() {
        assertEquals(
            DepthDecision.WAIT,
            decideDepth(inputs(canvasEnabled = true, canvas = CanvasLookup.PENDING)),
        )
        // 等结果优先于「已有缓存」：命中了就不该再挂景深
        assertEquals(
            DepthDecision.WAIT,
            decideDepth(inputs(canvasEnabled = true, canvas = CanvasLookup.PENDING, depthCached = true)),
        )
    }

    @Test
    fun `canvas hit skips even when a depth map is cached`() {
        assertEquals(DepthDecision.SKIP, decideDepth(inputs(canvasEnabled = true, canvas = CanvasLookup.HIT)))
        assertEquals(
            DepthDecision.SKIP,
            decideDepth(inputs(canvasEnabled = true, canvas = CanvasLookup.HIT, depthCached = true)),
        )
    }

    @Test
    fun `canvas miss or disabled computes`() {
        assertEquals(
            DepthDecision.COMPUTE,
            decideDepth(inputs(canvasEnabled = true, canvas = CanvasLookup.MISS)),
        )
        assertEquals(
            DepthDecision.COMPUTE,
            decideDepth(inputs(canvasEnabled = false, canvas = CanvasLookup.DISABLED)),
        )
        // 开关关着时即使残留旧的 HIT 状态也不影响
        assertEquals(
            DepthDecision.COMPUTE,
            decideDepth(inputs(canvasEnabled = false, canvas = CanvasLookup.HIT)),
        )
    }

    @Test
    fun `cached depth is used without needing the model`() {
        assertEquals(DepthDecision.USE_CACHE, decideDepth(inputs(depthCached = true)))
        assertEquals(
            DepthDecision.USE_CACHE,
            decideDepth(inputs(depthCached = true, modelReady = false)),
        )
    }

    @Test
    fun `missing model or already computing skips`() {
        assertEquals(DepthDecision.SKIP, decideDepth(inputs(modelReady = false)))
        assertEquals(DepthDecision.SKIP, decideDepth(inputs(computing = true)))
    }

    @Test
    fun `full switch matrix keeps the gate formula`() {
        val canvases = listOf(CanvasLookup.DISABLED, CanvasLookup.PENDING, CanvasLookup.HIT, CanvasLookup.MISS)
        for (depthEnabled in listOf(false, true)) for (canvasEnabled in listOf(false, true)) {
            for (canvas in canvases) for (hasCover in listOf(false, true)) {
                for (cached in listOf(false, true)) {
                    val expected = when {
                        !depthEnabled || !hasCover -> DepthDecision.SKIP
                        canvasEnabled && canvas == CanvasLookup.PENDING -> DepthDecision.WAIT
                        canvasEnabled && canvas == CanvasLookup.HIT -> DepthDecision.SKIP
                        cached -> DepthDecision.USE_CACHE
                        else -> DepthDecision.COMPUTE
                    }
                    assertEquals(
                        expected,
                        decideDepth(inputs(depthEnabled, canvasEnabled, canvas, hasCover, depthCached = cached)),
                        "depth=$depthEnabled canvasEnabled=$canvasEnabled canvas=$canvas cover=$hasCover cached=$cached",
                    )
                }
            }
        }
    }
}
