package com.theveloper.pixelplay.data.ai.ondevice

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession

/**
 * 从 `OrtSession.Result` 里取第 0 个输出张量的 float 数据与形状。
 *
 * ONNX Runtime Android 1.32 的 Java API 里，`Result.get(0).value` 返回的是
 * `OnnxValue.getValue()` 展开后的 Java 多维数组（FLOAT 张量 → `float[][][]` / `float[][]`），
 * 而不是 `OnnxTensor` 对象 —— 直接 `as OnnxTensor` 会抛
 * `ClassCastException: float[][][] cannot be cast to ai.onnxruntime.OnnxTensor`。
 * 这里两种形态都兼容：是 OnnxTensor 就按 buffer 读，是数组就按维度展平。
 */
internal fun OrtSession.Result.firstTensorAsFloats(): Pair<FloatArray, LongArray> {
    val first: Any? = get(0).value
    if (first is OnnxTensor) {
        val shape = first.info.shape
        var size = 1L
        for (dim in shape) size *= dim
        val values = FloatArray(size.toInt())
        first.floatBuffer.get(values)
        return values to shape
    }
    if (first is Float) {
        return floatArrayOf(first) to longArrayOf(1)
    }
    if (first is Array<*> || first is FloatArray || first is DoubleArray) {
        val dims = mutableListOf<Long>()
        var cursor: Any? = first
        while (true) {
            when (cursor) {
                is Array<*> -> {
                    dims += cursor.size.toLong()
                    cursor = cursor.firstOrNull()
                }
                is FloatArray -> {
                    dims += cursor.size.toLong()
                    break
                }
                is DoubleArray -> {
                    dims += cursor.size.toLong()
                    break
                }
                else -> break
            }
        }
        var expected = 1
        for (dim in dims) expected *= dim.toInt().coerceAtLeast(1)
        val out = FloatList(expected.coerceAtLeast(16))
        flattenInto(first, out)
        return out.toArray() to dims.toLongArray()
    }
    throw IllegalStateException("unexpected ONNX output type: ${first?.javaClass?.name}")
}

private class FloatList(initialCapacity: Int) {
    private var data = FloatArray(initialCapacity)
    private var size = 0

    fun add(value: Float) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = value
    }

    fun toArray(): FloatArray = if (size == data.size) data else data.copyOf(size)
}

private fun flattenInto(node: Any?, out: FloatList) {
    when (node) {
        null -> Unit
        is Array<*> -> for (item in node) flattenInto(item, out)
        is FloatArray -> for (item in node) out.add(item)
        is DoubleArray -> for (item in node) out.add(item.toFloat())
        is Float -> out.add(node)
        is Number -> out.add(node.toFloat())
        else -> Unit
    }
}
