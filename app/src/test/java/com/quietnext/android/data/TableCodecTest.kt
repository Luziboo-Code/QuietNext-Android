package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TableCodecTest {
    private fun sample(): MultiTableModel = MultiTableModel(
        title = "项目",
        fields = listOf(
            TableField("name", "名称", FieldType.TEXT),
            TableField(
                "status",
                "状态",
                FieldType.SELECT,
                listOf(SelectOption("todo", "待处理"), SelectOption("done", "已完成")),
            ),
            TableField("num", "数量", FieldType.NUMBER),
        ),
        records = listOf(
            TableRecord("r1", mapOf("name" to "甲", "status" to "todo", "num" to "10"), colorIndex = 1),
            TableRecord("r2", mapOf("name" to "乙", "status" to "done", "num" to "25")),
        ),
    )

    @Test
    fun encodeDecodeRoundTrips() {
        val model = sample()
        assertEquals(model, TableCodec.decode(TableCodec.encode(model)))
    }

    @Test
    fun filtersSortsAndStats() {
        val model = sample().copy(
            filters = listOf(TableFilter("status", "EQUALS", "done")),
            sorts = listOf(TableSort("num", true)),
        )
        val filtered = TableCodec.filteredAndSorted(model)
        assertEquals(listOf("r2"), filtered.map { it.id })
        val stats = TableCodec.stats(model.fields[2], model.records)
        assertTrue(stats.contains("求和 35"))
        assertTrue(stats.contains("平均 17.5"))
    }

    @Test
    fun csvRoundTrip() {
        val model = sample()
        val csv = TableCodec.toCsv(model)
        assertTrue(csv.startsWith("名称,状态,数量"))
        val parsed = TableCodec.fromCsv(csv, "导入")
        assertEquals(2, parsed.records.size)
        assertEquals(FieldType.TEXT, parsed.fields[0].type)
        assertEquals("甲", parsed.records[0].values[parsed.fields[0].id])
    }

    @Test
    fun groupsBySelect() {
        val model = sample().copy(groupByFieldId = "status")
        val groups = TableCodec.groups(model, model.records)
        assertEquals(2, groups.size)
        assertEquals("待处理", groups[0].first)
    }
}
