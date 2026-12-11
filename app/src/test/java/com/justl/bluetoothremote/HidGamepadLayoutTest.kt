package com.justl.bluetoothremote

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 手柄 HID 描述符与报告打包的一致性单测。
 *
 * 内联一个极简 HID item 解析器，在 JVM 上直接读取 Report 4 的真实声明，
 * 与 [HidReportBuilder.gamepadReport] 的实际打包结果对照，
 * 拦住「改了描述符忘了改打包」这类回归（本项目多次在轴/Hat/按钮位上踩过）。
 *
 * 注意：所有断言均按**当前方案**书写——10 字节、轴 X/Y/Z/Rz/Rx、Hat×3 冗余、
 * 按钮位分布 byte5/byte8/byte9。若将来切换到目标方案（8 字节 / X/Y/Rx/Ry /
 * Hat×1 / Guide→byte7），这些断言需同步更新，正是本测试的价值所在。
 */
class HidGamepadLayoutTest {

    private data class Field(val page: Int, val usage: Int, val bits: Int, val isConst: Boolean)

    /**
     * 解析 [desc] 中指定 Report ID 的所有 Input 字段。
     * reportCount > 1 时按 usage 列表展开为多个字段；usage 不足则重复最后一个。
     * 关键点：每个 main item（含 Collection / End Collection）之后清空 local items，
     * 否则会把 Collection 的 Usage(Game Pad) 误当成第一个字段的 usage。
     */
    private fun parseInputs(desc: ByteArray, targetReportId: Int): List<Field> {
        val out = mutableListOf<Field>()
        var page = 0
        var size = 0
        var count = 0
        var rid = 0
        val locals = mutableListOf<Int>()
        var usageMin = -1
        var i = 0
        while (i < desc.size) {
            val prefix = desc[i].toInt() and 0xFF
            i++
            val len = prefix and 0x03
            val type = (prefix shr 2) and 0x03
            val tag = (prefix shr 4) and 0x0F
            var value = 0
            repeat(len) { value = value or ((desc[i].toInt() and 0xFF) shl (8 * it)); i++ }
            when (type) {
                1 -> when (tag) { // Global
                    0 -> page = value       // Usage Page
                    7 -> size = value       // Report Size
                    8 -> rid = value        // Report ID
                    9 -> count = value      // Report Count
                }
                2 -> when (tag) { // Local
                    0 -> locals.add(value)  // Usage
                    1 -> usageMin = value   // Usage Minimum
                    2 -> if (usageMin >= 0) { // Usage Maximum → 展开区间
                        for (u in usageMin..value) locals.add(u)
                        usageMin = -1
                    }
                }
                0 -> { // Main: Input / Output / Feature / Collection / End Collection
                    if (tag == 8 && rid == targetReportId && size > 0) {
                        val isConst = (value and 0x01) != 0
                        repeat(count) { idx ->
                            val usage = if (locals.isEmpty()) -1 else locals[minOf(idx, locals.lastIndex)]
                            out.add(Field(page, usage, size, isConst))
                        }
                    }
                    locals.clear()
                    usageMin = -1
                }
            }
        }
        return out
    }

    private val report4 by lazy { parseInputs(HidConstants.HID_DESCRIPTOR, 4) }
    private val axes get() = report4.filter { !it.isConst && it.page == 0x01 && it.usage in 0x30..0x35 }

    @Test
    fun `report4 轴 usage 顺序为 X Y Z Rz Rx`() {
        assertEquals(listOf(0x30, 0x31, 0x32, 0x35, 0x33), axes.map { it.usage })
    }

    @Test
    fun `轴 usage 无重复`() {
        val usages = axes.map { it.usage }
        assertEquals(usages.size, usages.distinct().size)
    }

    @Test
    fun `report4 位宽 80bit 且报告 10 字节`() {
        assertEquals(80, report4.sumOf { it.bits })
        assertEquals(10, HidReportBuilder.gamepadReport(0).size)
    }

    @Test
    fun `Hat switch 声明恰好三处`() {
        assertEquals(3, report4.count { !it.isConst && it.page == 0x01 && it.usage == 0x39 })
    }

    @Test
    fun `按钮 usage 上限与按钮数常量一致`() {
        val maxUsage = report4.filter { !it.isConst && it.page == 0x09 }.maxOf { it.usage }
        assertEquals(HidConstants.GAMEPAD_BUTTON_COUNT, maxUsage)
    }

    @Test
    fun `padBit 落在正确的报告字节与位`() {
        for (bit in 0..16) {
            val r = HidReportBuilder.gamepadReport(1 shl bit)
            val (byteIdx, bitOff) = when {
                bit <= 7 -> 5 to bit
                bit <= 11 -> 8 to bit - 8
                else -> 9 to bit - 12
            }
            assertTrue("padBit $bit → byte$byteIdx bit$bitOff", (r[byteIdx].toInt() and 0xFF) and (1 shl bitOff) != 0)
        }
        assertTrue("padBit 最大值须小于按钮数常量", HidConstants.GAMEPAD_BUTTON_COUNT > 16)
    }

    @Test
    fun `摇杆值原样写入 byte0 到 byte3 且右摇杆两轴落在不同字节`() {
        val r = HidReportBuilder.gamepadReport(0, lx = 10, ly = 20, rx = 30, ry = 40)
        assertArrayEquals(byteArrayOf(10, 20, 30, 40), r.copyOfRange(0, 4))
        assertNotEquals(r[2], r[3])
        assertEquals(40.toByte(), r[7]) // byte7 是右摇杆 Y 副本（声明为 Rx）
    }

    @Test
    fun `居中 Hat 为 0x0F`() {
        assertEquals(0x0F, HidReportBuilder.gamepadReport(0)[4].toInt() and 0x0F)
    }
}
