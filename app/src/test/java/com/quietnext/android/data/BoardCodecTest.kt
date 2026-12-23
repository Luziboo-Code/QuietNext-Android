package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardCodecTest {
    @Test
    fun boardRoundTrip() {
        val model = BoardModel(
            elements = listOf(
                BoardElement(
                    id = "a",
                    type = BoardElementType.RECTANGLE,
                    x = 10f,
                    y = 20f,
                    width = 100f,
                    height = 80f,
                    text = "方块",
                    backgroundColor = 0xFFFFE27A.toInt(),
                ),
                BoardElement(
                    id = "b",
                    type = BoardElementType.ARROW,
                    x = 10f,
                    y = 20f,
                    width = 50f,
                    height = 50f,
                    points = listOf(0f, 0f, 50f, 50f),
                ),
            ),
            zoom = 1.25f,
        )
        val decoded = BoardCodec.decode(BoardCodec.encode(model))
        assertEquals(2, decoded.elements.size)
        assertEquals("方块", decoded.elements[0].text)
        assertEquals(1.25f, decoded.zoom)
    }

    @Test
    fun excalidrawExportIsInteroperable() {
        val model = BoardModel(
            elements = listOf(
                BoardElement(id = "one", type = BoardElementType.ELLIPSE, x = 1f, y = 2f, width = 60f, height = 40f),
                BoardElement(id = "two", type = BoardElementType.TEXT, x = 0f, y = 0f, width = 80f, height = 30f, text = "你好"),
            ),
        )
        val raw = BoardCodec.toExcalidraw(model)
        assertTrue(raw.contains("\"type\":\"excalidraw\""))
        val decoded = BoardCodec.fromExcalidraw(raw)
        assertEquals(2, decoded.elements.size)
        assertEquals(BoardElementType.ELLIPSE, decoded.elements[0].type)
        assertEquals("你好", decoded.elements[1].text)
    }
}
