package com.quietnext.android.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.roundToInt

enum class FieldType(val labelZh: String, val labelEn: String) {
    TEXT("文本", "Text"),
    NUMBER("数字", "Number"),
    SELECT("单选", "Select"),
    MULTI_SELECT("多选", "Multi-select"),
    DATE("日期", "Date"),
    CHECKBOX("复选框", "Checkbox"),
    PERSON("人员", "Person"),
    LINK("链接", "Link"),
    RATING("评分", "Rating"),
}

data class SelectOption(
    val id: String,
    val name: String,
    val colorIndex: Int = 0,
)

data class TableField(
    val id: String,
    val name: String,
    val type: FieldType,
    val options: List<SelectOption> = emptyList(),
)

data class TableRecord(
    val id: String,
    val values: Map<String, String>,
    val colorIndex: Int = -1,
    val createdAt: Long = System.currentTimeMillis(),
)

data class TableFilter(
    val fieldId: String,
    val operator: String = "CONTAINS",
    val value: String = "",
)

data class TableSort(
    val fieldId: String,
    val descending: Boolean = false,
)

data class MultiTableModel(
    val title: String = "",
    val fields: List<TableField> = emptyList(),
    val records: List<TableRecord> = emptyList(),
    val view: String = "table",
    val groupByFieldId: String? = null,
    val kanbanFieldId: String? = null,
    val timelineStartFieldId: String? = null,
    val timelineEndFieldId: String? = null,
    val filters: List<TableFilter> = emptyList(),
    val sorts: List<TableSort> = emptyList(),
)

object TableCodec {
    const val ROW_COLOR_COUNT = 8

    fun decode(json: String): MultiTableModel {
        if (json.isBlank()) return MultiTableModel()
        return runCatching {
            val obj = JSONObject(json)
            val fieldsArray = obj.optJSONArray("fields") ?: JSONArray()
            val fields = buildList {
                for (i in 0 until fieldsArray.length()) {
                    val f = fieldsArray.getJSONObject(i)
                    val optionsArray = f.optJSONArray("options") ?: JSONArray()
                    val options = buildList {
                        for (j in 0 until optionsArray.length()) {
                            val o = optionsArray.getJSONObject(j)
                            add(
                                SelectOption(
                                    id = o.optString("id"),
                                    name = o.optString("name"),
                                    colorIndex = o.optInt("colorIndex", 0),
                                ),
                            )
                        }
                    }
                    add(
                        TableField(
                            id = f.optString("id"),
                            name = f.optString("name"),
                            type = runCatching { FieldType.valueOf(f.optString("type")) }.getOrDefault(FieldType.TEXT),
                            options = options,
                        ),
                    )
                }
            }
            val recordsArray = obj.optJSONArray("records") ?: JSONArray()
            val records = buildList {
                for (i in 0 until recordsArray.length()) {
                    val r = recordsArray.getJSONObject(i)
                    val valuesObj = r.optJSONObject("values") ?: JSONObject()
                    val values = buildMap {
                        val keys = valuesObj.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            put(key, valuesObj.optString(key, ""))
                        }
                    }
                    add(
                        TableRecord(
                            id = r.optString("id"),
                            values = values,
                            colorIndex = r.optInt("colorIndex", -1),
                            createdAt = r.optLong("createdAt", System.currentTimeMillis()),
                        ),
                    )
                }
            }
            val filtersArray = obj.optJSONArray("filters") ?: JSONArray()
            val filters = buildList {
                for (i in 0 until filtersArray.length()) {
                    val f = filtersArray.getJSONObject(i)
                    add(TableFilter(f.optString("fieldId"), f.optString("operator", "CONTAINS"), f.optString("value", "")))
                }
            }
            val sortsArray = obj.optJSONArray("sorts") ?: JSONArray()
            val sorts = buildList {
                for (i in 0 until sortsArray.length()) {
                    val s = sortsArray.getJSONObject(i)
                    add(TableSort(s.optString("fieldId"), s.optBoolean("descending", false)))
                }
            }
            MultiTableModel(
                title = obj.optString("title", ""),
                fields = fields,
                records = records,
                view = obj.optString("view", "table"),
                groupByFieldId = obj.optString("groupByFieldId").ifBlank { null },
                kanbanFieldId = obj.optString("kanbanFieldId").ifBlank { null },
                timelineStartFieldId = obj.optString("timelineStartFieldId").ifBlank { null },
                timelineEndFieldId = obj.optString("timelineEndFieldId").ifBlank { null },
                filters = filters,
                sorts = sorts,
            )
        }.getOrElse { MultiTableModel() }
    }

    fun encode(model: MultiTableModel): String {
        val obj = JSONObject()
        obj.put("version", 1)
        obj.put("title", model.title)
        obj.put("view", model.view)
        obj.put("groupByFieldId", model.groupByFieldId ?: "")
        obj.put("kanbanFieldId", model.kanbanFieldId ?: "")
        obj.put("timelineStartFieldId", model.timelineStartFieldId ?: "")
        obj.put("timelineEndFieldId", model.timelineEndFieldId ?: "")
        obj.put(
            "fields",
            JSONArray().apply {
                model.fields.forEach { field ->
                    put(
                        JSONObject().apply {
                            put("id", field.id)
                            put("name", field.name)
                            put("type", field.type.name)
                            put(
                                "options",
                                JSONArray().apply {
                                    field.options.forEach { option ->
                                        put(
                                            JSONObject().apply {
                                                put("id", option.id)
                                                put("name", option.name)
                                                put("colorIndex", option.colorIndex)
                                            },
                                        )
                                    }
                                },
                            )
                        },
                    )
                }
            },
        )
        obj.put(
            "records",
            JSONArray().apply {
                model.records.forEach { record ->
                    put(
                        JSONObject().apply {
                            put("id", record.id)
                            put("colorIndex", record.colorIndex)
                            put("createdAt", record.createdAt)
                            put(
                                "values",
                                JSONObject().apply {
                                    record.values.forEach { (key, value) -> put(key, value) }
                                },
                            )
                        },
                    )
                }
            },
        )
        obj.put(
            "filters",
            JSONArray().apply {
                model.filters.forEach { filter ->
                    put(
                        JSONObject().apply {
                            put("fieldId", filter.fieldId)
                            put("operator", filter.operator)
                            put("value", filter.value)
                        },
                    )
                }
            },
        )
        obj.put(
            "sorts",
            JSONArray().apply {
                model.sorts.forEach { sort ->
                    put(
                        JSONObject().apply {
                            put("fieldId", sort.fieldId)
                            put("descending", sort.descending)
                        },
                    )
                }
            },
        )
        return obj.toString()
    }

    fun newTableModel(title: String): MultiTableModel {
        val fields = listOf(
            TableField("f_name", "名称", FieldType.TEXT),
            TableField(
                "f_status",
                "状态",
                FieldType.SELECT,
                listOf(
                    SelectOption("status_todo", "待处理", 0),
                    SelectOption("status_doing", "进行中", 1),
                    SelectOption("status_done", "已完成", 2),
                ),
            ),
            TableField("f_date", "日期", FieldType.DATE),
            TableField("f_number", "数值", FieldType.NUMBER),
            TableField("f_check", "完成", FieldType.CHECKBOX),
        )
        val records = listOf(
            TableRecord(
                "r_1",
                mapOf(
                    "f_name" to "第一个记录",
                    "f_status" to "status_todo",
                    "f_date" to LocalDate.now().toString(),
                    "f_number" to "1",
                    "f_check" to "false",
                ),
            ),
        )
        return MultiTableModel(
            title = title,
            fields = fields,
            records = records,
            view = "table",
        )
    }

    fun optionName(field: TableField, value: String): String =
        field.options.firstOrNull { it.id == value }?.name ?: value

    fun displayValue(field: TableField, record: TableRecord): String {
        val raw = record.values[field.id].orEmpty()
        return when (field.type) {
            FieldType.SELECT -> optionName(field, raw)
            FieldType.MULTI_SELECT -> raw.split(",").filter { it.isNotBlank() }
                .map { optionName(field, it) }.joinToString("、")
            FieldType.CHECKBOX -> if (raw == "true") "✓" else "—"
            FieldType.RATING -> if (raw.isBlank()) "" else "★".repeat(raw.toIntOrNull()?.coerceIn(0, 5) ?: 0)
            FieldType.DATE -> raw
            else -> raw
        }
    }

    fun filteredAndSorted(model: MultiTableModel): List<TableRecord> {
        val fieldsById = model.fields.associateBy { it.id }
        var records = model.records.filter { record ->
            model.filters.all { filter ->
                val field = fieldsById[filter.fieldId] ?: return@all true
                val value = record.values[field.id].orEmpty()
                targetValue(field, filter.value).let { target ->
                    when (filter.operator) {
                        "CONTAINS" -> value.contains(target, ignoreCase = true)
                        "NOT_CONTAINS" -> !value.contains(target, ignoreCase = true)
                        "EQUALS" -> compareEquals(field, value, target)
                        "NOT_EQUALS" -> !compareEquals(field, value, target)
                        "IS_EMPTY" -> value.isBlank()
                        "IS_NOT_EMPTY" -> value.isNotBlank()
                        "GT" -> value.toDoubleOrNull()?.let { n -> target.toDoubleOrNull()?.let { n > it } } ?: (value > target)
                        "LT" -> value.toDoubleOrNull()?.let { n -> target.toDoubleOrNull()?.let { n < it } } ?: (value < target)
                        "IS_CHECKED" -> value == "true"
                        "IS_UNCHECKED" -> value != "true"
                        else -> true
                    }
                }
            }
        }
        if (model.sorts.isNotEmpty()) {
            records = records.sortedWith { a, b ->
                for (sort in model.sorts) {
                    val field = fieldsById[sort.fieldId] ?: continue
                    val result = compareField(field, a.values[field.id].orEmpty(), b.values[field.id].orEmpty())
                    if (result != 0) return@sortedWith if (sort.descending) -result else result
                }
                0
            }
        }
        return records
    }

    private fun targetValue(field: TableField, target: String): String {
        return if (field.type == FieldType.SELECT || field.type == FieldType.MULTI_SELECT) {
            field.options.firstOrNull { it.name.equals(target, ignoreCase = true) || it.id == target }?.id ?: target
        } else {
            target
        }
    }

    private fun compareEquals(field: TableField, value: String, target: String): Boolean {
        return when (field.type) {
            FieldType.MULTI_SELECT -> value.split(",").any { it == target || it == value }
            FieldType.NUMBER -> value.toDoubleOrNull() == target.toDoubleOrNull() && value.isNotBlank()
            FieldType.CHECKBOX -> value == target
            else -> value.equals(target, ignoreCase = true)
        }
    }

    private fun compareField(field: TableField, a: String, b: String): Int {
        return when (field.type) {
            FieldType.NUMBER, FieldType.RATING -> {
                val na = a.toDoubleOrNull() ?: Double.NEGATIVE_INFINITY
                val nb = b.toDoubleOrNull() ?: Double.NEGATIVE_INFINITY
                na.compareTo(nb)
            }
            FieldType.DATE -> a.compareTo(b)
            FieldType.CHECKBOX -> a.compareTo(b)
            FieldType.SELECT -> {
                val ia = field.options.indexOfFirst { it.id == a }
                val ib = field.options.indexOfFirst { it.id == b }
                ia.compareTo(ib)
            }
            else -> a.lowercase().compareTo(b.lowercase())
        }
    }

    fun groups(model: MultiTableModel, records: List<TableRecord>): List<Pair<String, List<TableRecord>>> {
        val groupField = model.fields.firstOrNull { it.id == model.groupByFieldId }
            ?: model.fields.firstOrNull { it.id == model.kanbanFieldId }
            ?: return listOf("" to records)
        if (groupField.type == FieldType.SELECT || groupField.type == FieldType.MULTI_SELECT) {
            val known = groupField.options.map { option ->
                option.name to records.filter { record ->
                    val raw = record.values[groupField.id].orEmpty()
                    if (groupField.type == FieldType.SELECT) raw == option.id else raw.split(",").contains(option.id)
                }
            }.filter { it.second.isNotEmpty() }
            val knownIds = groupField.options.map { it.id }.toSet()
            val empty = records.filter {
                val raw = it.values[groupField.id].orEmpty()
                raw.isBlank() || raw.split(",").none { id -> id in knownIds }
            }
            return known + if (empty.isNotEmpty()) listOf("未分组" to empty) else emptyList()
        }
        return records.groupBy { record ->
            val raw = record.values[groupField.id].orEmpty()
            if (raw.isBlank()) "未分组" else raw
        }.map { it.key to it.value }
    }

    fun stats(field: TableField, records: List<TableRecord>): String {
        val values = records.map { it.values[field.id].orEmpty() }.filter { it.isNotBlank() }
        if (values.isEmpty()) return ""
        if (field.type == FieldType.NUMBER) {
            val numbers = values.mapNotNull { it.toDoubleOrNull() }
            if (numbers.isEmpty()) return "计数 ${values.size}"
            val sum = numbers.sum()
            val avg = sum / numbers.size
            return "求和 ${formatNumber(sum)} · 平均 ${formatNumber(avg)} · 计数 ${numbers.size}"
        }
        if (field.type == FieldType.CHECKBOX) {
            val done = values.count { it == "true" }
            return "完成 $done / ${values.size}"
        }
        return "计数 ${values.size}"
    }

    private fun formatNumber(value: Double): String {
        return if (value == value.roundToInt().toDouble()) value.roundToInt().toString()
        else String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
    }

    fun toCsv(model: MultiTableModel, records: List<TableRecord> = model.records): String {
        val header = model.fields.joinToString(",") { csvEscape(it.name) }
        val rows = records.map { record ->
            model.fields.joinToString(",") { field -> csvEscape(csvCell(field, record)) }
        }
        return (listOf(header) + rows).joinToString("\r\n")
    }

    private fun csvCell(field: TableField, record: TableRecord): String {
        val raw = record.values[field.id].orEmpty()
        return when (field.type) {
            FieldType.SELECT -> optionName(field, raw)
            FieldType.MULTI_SELECT -> raw.split(",").filter { it.isNotBlank() }
                .map { optionName(field, it) }.joinToString(";")
            FieldType.CHECKBOX -> raw
            FieldType.RATING -> raw
            else -> raw
        }
    }

    private fun csvEscape(value: String): String {
        return if (value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
    }

    fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        val source = text.removePrefix("\uFEFF")
        while (i < source.length) {
            val ch = source[i]
            when {
                inQuotes && ch == '"' && i + 1 < source.length && source[i + 1] == '"' -> {
                    cell.append('"')
                    i++
                }
                ch == '"' -> inQuotes = !inQuotes
                !inQuotes && ch == ',' -> {
                    row.add(cell.toString())
                    cell.clear()
                }
                !inQuotes && (ch == '\n' || ch == '\r') -> {
                    if (ch == '\r' && i + 1 < source.length && source[i + 1] == '\n') i++
                    row.add(cell.toString())
                    cell.clear()
                    if (row.any { it.isNotBlank() } || row.size > 1) rows.add(row)
                    row = mutableListOf()
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString())
            if (row.any { it.isNotBlank() } || row.size > 1) rows.add(row)
        }
        return rows
    }

    fun fromCsv(csv: String, title: String): MultiTableModel {
        val rows = parseCsv(csv)
        if (rows.isEmpty()) return newTableModel(title)
        val headers = rows.first()
        val dataRows = rows.drop(1)
        val fields = headers.mapIndexed { index, header ->
            val column = dataRows.mapNotNull { it.getOrNull(index)?.trim() }.filter { it.isNotBlank() }
            val type = detectType(column)
            TableField(
                id = "f_${index}_${java.util.UUID.randomUUID().toString().take(6)}",
                name = header.ifBlank { "列 ${index + 1}" },
                type = type,
            )
        }
        val records = dataRows.mapIndexed { rowIndex, row ->
            TableRecord(
                id = "r_${rowIndex}_${java.util.UUID.randomUUID().toString().take(6)}",
                values = fields.mapIndexed { fieldIndex, field ->
                    field.id to (row.getOrNull(fieldIndex)?.trim().orEmpty())
                }.toMap(),
            )
        }
        return MultiTableModel(title = title, fields = fields, records = records, view = "table")
    }

    private fun detectType(values: List<String>): FieldType {
        if (values.isEmpty()) return FieldType.TEXT
        if (values.all { it.equals("true", true) || it.equals("false", true) || it == "✓" }) return FieldType.CHECKBOX
        if (values.all { it.toDoubleOrNull() != null }) return FieldType.NUMBER
        if (values.all { runCatching { LocalDate.parse(it) }.isSuccess }) return FieldType.DATE
        return FieldType.TEXT
    }
}
