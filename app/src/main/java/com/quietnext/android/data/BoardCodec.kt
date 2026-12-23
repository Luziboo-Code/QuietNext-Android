package com.quietnext.android.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class BoardElementType(val excalidraw: String) {
    RECTANGLE("rectangle"),
    DIAMOND("diamond"),
    ELLIPSE("ellipse"),
    ARROW("arrow"),
    LINE("line"),
    FREEDRAW("freedraw"),
    TEXT("text"),
    STICKY("rectangle"),
    SECTION("frame"),
    IMAGE("image"),
}

data class BoardElement(
    val id: String = newId(),
    val type: BoardElementType = BoardElementType.RECTANGLE,
    val x: Float = 0f,
    val y: Float = 0f,
    val width: Float = 160f,
    val height: Float = 104f,
    val text: String = "",
    val strokeColor: Int = 0xFF1F2329.toInt(),
    val backgroundColor: Int = 0x00000000,
    val strokeWidth: Float = 2f,
    val fontSize: Float = 20f,
    val points: List<Float> = emptyList(),
    val opacity: Float = 1f,
    val seed: Int = (System.currentTimeMillis() and 0x7fffffff).toInt(),
    val assetName: String = "",
    val isSticky: Boolean = false,
) {
    fun left(): Float = if (type == BoardElementType.FREEDRAW || type == BoardElementType.LINE || type == BoardElementType.ARROW) {
        val xs = points.filterIndexed { index, _ -> index % 2 == 0 }
        if (xs.isEmpty()) x else x + xs.minOrNull()!!
    } else x

    fun top(): Float = if (type == BoardElementType.FREEDRAW || type == BoardElementType.LINE || type == BoardElementType.ARROW) {
        val ys = points.filterIndexed { index, _ -> index % 2 == 1 }
        if (ys.isEmpty()) y else y + ys.minOrNull()!!
    } else y

    fun right(): Float = left() + width
    fun bottom(): Float = top() + height

    fun contains(px: Float, py: Float, tolerance: Float = 10f): Boolean {
        return px >= left() - tolerance && px <= right() + tolerance &&
            py >= top() - tolerance && py <= bottom() + tolerance
    }

    fun moved(dx: Float, dy: Float): BoardElement = copy(x = x + dx, y = y + dy)

    fun resized(newWidth: Float, newHeight: Float): BoardElement =
        copy(width = max(16f, newWidth), height = max(16f, newHeight))

    companion object {
        fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(20)
    }
}

data class BoardModel(
    val elements: List<BoardElement> = emptyList(),
    val viewBackgroundColor: Int = 0xFFFFFFFF.toInt(),
    val zoom: Float = 1f,
    val scrollX: Float = 0f,
    val scrollY: Float = 0f,
)

object BoardCodec {
    fun encode(model: BoardModel): String {
        val obj = JSONObject()
        obj.put("version", 1)
        obj.put("viewBackgroundColor", colorHex(model.viewBackgroundColor))
        obj.put("zoom", model.zoom)
        obj.put("scrollX", model.scrollX)
        obj.put("scrollY", model.scrollY)
        obj.put(
            "elements",
            JSONArray().apply {
                model.elements.forEach { element -> put(encodeElement(element)) }
            },
        )
        return obj.toString()
    }

    private fun encodeElement(e: BoardElement): JSONObject {
        return JSONObject().apply {
            put("id", e.id)
            put("type", e.type.name)
            put("x", e.x.toDouble())
            put("y", e.y.toDouble())
            put("width", e.width.toDouble())
            put("height", e.height.toDouble())
            put("text", e.text)
            put("strokeColor", colorHex(e.strokeColor))
            put("backgroundColor", colorHex(e.backgroundColor))
            put("strokeWidth", e.strokeWidth.toDouble())
            put("fontSize", e.fontSize.toDouble())
            put("opacity", e.opacity.toDouble())
            put("assetName", e.assetName)
            put("isSticky", e.isSticky)
            put("seed", e.seed)
            put(
                "points",
                JSONArray().apply {
                    e.points.forEach { put(it.toDouble()) }
                },
            )
        }
    }

    fun decode(json: String): BoardModel {
        if (json.isBlank()) return BoardModel()
        return runCatching {
            val obj = JSONObject(json)
            if (obj.optString("type") == "excalidraw") return fromExcalidraw(obj.toString())
            val array = obj.optJSONArray("elements") ?: JSONArray()
            val elements = buildList {
                for (i in 0 until array.length()) add(decodeElement(array.getJSONObject(i)))
            }
            BoardModel(
                elements = elements,
                viewBackgroundColor = parseColor(obj.optString("viewBackgroundColor", "#FFFFFFFF")),
                zoom = obj.optDouble("zoom", 1.0).toFloat().takeIf { it.isFinite() && it > 0f } ?: 1f,
                scrollX = obj.optDouble("scrollX", 0.0).toFloat(),
                scrollY = obj.optDouble("scrollY", 0.0).toFloat(),
            )
        }.getOrElse { BoardModel() }
    }

    private fun decodeElement(obj: JSONObject): BoardElement {
        val typeName = obj.optString("type", "RECTANGLE")
        val type = runCatching { BoardElementType.valueOf(typeName) }.getOrElse {
            runCatching { BoardElementType.entries.first { it.excalidraw == typeName.lowercase() } }.getOrDefault(BoardElementType.RECTANGLE)
        }
        val pointsArray = obj.optJSONArray("points") ?: JSONArray()
        val points = buildList {
            for (i in 0 until pointsArray.length()) add(pointsArray.optDouble(i, 0.0).toFloat())
        }
        return BoardElement(
            id = obj.optString("id").ifBlank { BoardElement.newId() },
            type = type,
            x = obj.optDouble("x", 0.0).toFloat(),
            y = obj.optDouble("y", 0.0).toFloat(),
            width = obj.optDouble("width", 160.0).toFloat(),
            height = obj.optDouble("height", 104.0).toFloat(),
            text = obj.optString("text", ""),
            strokeColor = parseColor(obj.optString("strokeColor", "#FF1F2329")),
            backgroundColor = parseColor(obj.optString("backgroundColor", "#00000000")),
            strokeWidth = obj.optDouble("strokeWidth", 2.0).toFloat(),
            fontSize = obj.optDouble("fontSize", 20.0).toFloat(),
            points = points,
            opacity = obj.optDouble("opacity", 1.0).toFloat(),
            seed = obj.optInt("seed", 0),
            assetName = obj.optString("assetName", "")
                .ifBlank { obj.optJSONObject("customData")?.optString("assetName", "") ?: "" },
            isSticky = obj.optBoolean("isSticky", false) ||
                (obj.optJSONObject("customData")?.optBoolean("sticky", false) ?: false),
        )
    }

    fun toExcalidraw(model: BoardModel): String {
        val obj = JSONObject()
        obj.put("type", "excalidraw")
        obj.put("version", 2)
        obj.put("source", "QuietNext Android")
        obj.put(
            "elements",
            JSONArray().apply {
                model.elements.forEach { e ->
                    put(
                        JSONObject().apply {
                            put("id", e.id)
                            put("type", e.type.excalidraw)
                            put("x", e.x.toDouble())
                            put("y", e.y.toDouble())
                            put("width", e.width.toDouble())
                            put("height", e.height.toDouble())
                            put("angle", 0.0)
                            put("strokeColor", colorHex(e.strokeColor))
                            put("backgroundColor", colorHex(e.backgroundColor))
                            put("fillStyle", "solid")
                            put("strokeWidth", e.strokeWidth.toDouble())
                            put("strokeStyle", "solid")
                            put("roughness", 0)
                            put("opacity", (e.opacity * 100).toDouble())
                            put("seed", e.seed)
                            put("version", 1)
                            put("versionNonce", e.seed)
                            put("isDeleted", false)
                            put("groupIds", JSONArray())
                            put("boundElements", JSONObject.NULL)
                            put("updated", System.currentTimeMillis())
                            put("link", JSONObject.NULL)
                            put("locked", false)
                            if (e.type == BoardElementType.TEXT || e.isSticky || e.type == BoardElementType.STICKY) {
                                put("text", e.text)
                                put("fontSize", e.fontSize.toDouble())
                                put("fontFamily", 1)
                                put("textAlign", "left")
                                put("verticalAlign", "middle")
                                put("containerId", JSONObject.NULL)
                                put("originalText", e.text)
                                put("lineHeight", 1.25)
                            }
                            if (e.points.isNotEmpty()) {
                                val pts = JSONArray()
                                for (i in 0 until e.points.size step 2) {
                                    pts.put(
                                        JSONArray().apply {
                                            put(e.points[i].toDouble())
                                            put(if (i + 1 < e.points.size) e.points[i + 1].toDouble() else 0.0)
                                        },
                                    )
                                }
                                put("points", pts)
                                put("lastCommittedPoint", JSONObject.NULL)
                                put("startBinding", JSONObject.NULL)
                                put("endBinding", JSONObject.NULL)
                                put("startArrowhead", JSONObject.NULL)
                                put("endArrowhead", if (e.type == BoardElementType.ARROW) "arrow" else JSONObject.NULL)
                            }
                            if (e.type == BoardElementType.IMAGE) {
                                put("status", "saved")
                                put("fileId", e.assetName)
                                put(
                                    "customData",
                                    JSONObject().apply {
                                        put("assetName", e.assetName)
                                    },
                                )
                            }
                            if (e.isSticky || e.type == BoardElementType.STICKY) {
                                put(
                                    "customData",
                                    JSONObject().apply {
                                        put("sticky", true)
                                        put("assetName", e.assetName)
                                    },
                                )
                            }
                        },
                    )
                }
            },
        )
        obj.put(
            "appState",
            JSONObject().apply {
                put("viewBackgroundColor", colorHex(model.viewBackgroundColor))
                put("gridSize", 20)
                put("zoom", model.zoom.toDouble())
                put("scrollX", model.scrollX.toDouble())
                put("scrollY", model.scrollY.toDouble())
            },
        )
        obj.put("files", JSONObject())
        return obj.toString()
    }

    fun fromExcalidraw(raw: String): BoardModel {
        val obj = JSONObject(raw)
        if (obj.optString("type") != "excalidraw" && !obj.has("elements")) {
            return decode(raw)
        }
        val elementsArray = obj.optJSONArray("elements") ?: JSONArray()
        val elements = buildList {
            for (i in 0 until elementsArray.length()) {
                val e = elementsArray.optJSONObject(i) ?: continue
                if (e.optBoolean("isDeleted", false)) continue
                val rawType = e.optString("type", "rectangle")
                val type = when (rawType) {
                    "rectangle" -> if (e.optJSONObject("customData")?.optBoolean("sticky", false) == true) BoardElementType.STICKY else BoardElementType.RECTANGLE
                    "diamond" -> BoardElementType.DIAMOND
                    "ellipse" -> BoardElementType.ELLIPSE
                    "arrow" -> BoardElementType.ARROW
                    "line" -> BoardElementType.LINE
                    "freedraw" -> BoardElementType.FREEDRAW
                    "text" -> BoardElementType.TEXT
                    "frame" -> BoardElementType.SECTION
                    "image" -> BoardElementType.IMAGE
                    else -> BoardElementType.RECTANGLE
                }
                val pointsArray = e.optJSONArray("points") ?: JSONArray()
                val points = buildList {
                    for (j in 0 until pointsArray.length()) {
                        val pair = pointsArray.optJSONArray(j) ?: continue
                        add(pair.optDouble(0, 0.0).toFloat())
                        add(pair.optDouble(1, 0.0).toFloat())
                    }
                }
                val opacity = e.optDouble("opacity", 100.0).toFloat() / 100f
                add(
                    BoardElement(
                        id = e.optString("id").ifBlank { BoardElement.newId() },
                        type = type,
                        x = e.optDouble("x", 0.0).toFloat(),
                        y = e.optDouble("y", 0.0).toFloat(),
                        width = e.optDouble("width", 160.0).toFloat().let { if (it < 1f) 160f else it },
                        height = e.optDouble("height", 104.0).toFloat().let { if (it < 1f) 104f else it },
                        text = e.optString("text", ""),
                        strokeColor = parseColor(e.optString("strokeColor", "#FF1F2329")),
                        backgroundColor = parseColor(e.optString("backgroundColor", "#00000000")),
                        strokeWidth = e.optDouble("strokeWidth", 2.0).toFloat(),
                        fontSize = e.optDouble("fontSize", 20.0).toFloat(),
                        points = points,
                        opacity = opacity.coerceIn(0f, 1f),
                        seed = e.optInt("seed", 0),
                        assetName = e.optJSONObject("customData")?.optString("assetName", "")
                            ?: e.optString("fileId", ""),
                        isSticky = type == BoardElementType.STICKY,
                    ),
                )
            }
        }
        val app = obj.optJSONObject("appState") ?: JSONObject()
        return BoardModel(
            elements = elements,
            viewBackgroundColor = parseColor(app.optString("viewBackgroundColor", "#FFFFFFFF")),
            zoom = app.optDouble("zoom", 1.0).toFloat().coerceIn(0.1f, 8f),
            scrollX = app.optDouble("scrollX", 0.0).toFloat(),
            scrollY = app.optDouble("scrollY", 0.0).toFloat(),
        )
    }

    fun colorHex(color: Int): String {
        return String.format("#%08X", color)
    }

    fun parseColor(value: String): Int {
        val clean = value.trim().removePrefix("#")
        return runCatching {
            when (clean.length) {
                6 -> (0xFF000000.toInt()) or clean.toLong(16).toInt()
                8 -> clean.toLong(16).toInt()
                3 -> {
                    val expanded = buildString {
                        clean.forEach { append(it).append(it) }
                    }
                    (0xFF000000.toInt()) or expanded.toLong(16).toInt()
                }
                else -> 0xFF1F2329.toInt()
            }
        }.getOrDefault(0xFF1F2329.toInt())
    }

    fun boundingBox(element: BoardElement): FloatArray {
        val left = element.left()
        val top = element.top()
        return floatArrayOf(left, top, element.right() - left, element.bottom() - top)
    }

    fun arrowEnd(element: BoardElement): Pair<Float, Float> {
        if (element.points.size < 4) return (element.x + element.width) to (element.y + element.height)
        return (element.x + element.points[element.points.size - 2]) to (element.y + element.points[element.points.size - 1])
    }

    fun distance(x1: Float, y1: Float, x2: Float, y2: Float): Float = hypot(x2 - x1, y2 - y1)

    fun normalizeRect(x1: Float, y1: Float, x2: Float, y2: Float): FloatArray =
        floatArrayOf(min(x1, x2), min(y1, y2), abs(x2 - x1), abs(y2 - y1))
}
