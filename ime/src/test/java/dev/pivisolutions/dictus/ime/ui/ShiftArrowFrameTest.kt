package dev.pivisolutions.dictus.ime.ui

import dev.pivisolutions.dictus.ime.R
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The shift arrow of the iOS light keyboard (#498, Pierre's device test on 2026-12-09): at rest it
 * is the outline of the arrow drawn while shift or caps lock is on, the same width, height and
 * place, as iOS draws `shift` and `shift.fill` (KeyView.setupShift). The outline's path is the
 * filled arrow moved in by half the stroke, so its mitered stroke's outer edge must fall back on
 * the filled arrow, vertex for vertex.
 */
class ShiftArrowFrameTest {

    private data class Vector(val attrs: Map<String, String>, val points: List<Pair<Double, Double>>)

    private fun drawable(name: String): Vector {
        val xml = File("src/main/res/drawable/$name.xml").readText()
        val attrs = Regex("""android:(\w+)="([^"]*)"""").findAll(xml).associate { it.groupValues[1] to it.groupValues[2] }
        return Vector(attrs, polygon(attrs.getValue("pathData")))
    }

    // The commands these two arrows use: M and L absolute, h and v relative, z.
    private fun polygon(path: String): List<Pair<Double, Double>> {
        val points = mutableListOf<Pair<Double, Double>>()
        var x = 0.0
        var y = 0.0
        for (match in Regex("""([MLhvzZ])([^MLhvzZ]*)""").findAll(path)) {
            val numbers = match.groupValues[2].split(',', ' ').filter { it.isNotBlank() }.map { it.toDouble() }
            when (match.groupValues[1]) {
                "M", "L" -> { x = numbers[0]; y = numbers[1] }
                "h" -> x += numbers[0]
                "v" -> y += numbers[0]
                else -> continue
            }
            points += x to y
        }
        return points
    }

    // Each vertex of the polygon moved out by [d]: where its two edges, each moved out by [d],
    // meet, which is where a mitered stroke of width 2d puts its outer corner.
    private fun outset(points: List<Pair<Double, Double>>, d: Double): List<Pair<Double, Double>> {
        val n = points.size
        val area = (0 until n).sumOf { i ->
            val (x1, y1) = points[i]
            val (x2, y2) = points[(i + 1) % n]
            x1 * y2 - x2 * y1
        }
        val sign = if (area > 0) 1.0 else -1.0
        fun line(i: Int): Triple<Double, Double, Double> {
            val (x1, y1) = points[i]
            val (x2, y2) = points[(i + 1) % n]
            val length = Math.hypot(x2 - x1, y2 - y1)
            val nx = sign * (y2 - y1) / length
            val ny = sign * -(x2 - x1) / length
            return Triple(nx, ny, nx * x1 + ny * y1 + d)
        }
        return (0 until n).map { i ->
            val (a1, b1, c1) = line((i - 1 + n) % n)
            val (a2, b2, c2) = line(i)
            val det = a1 * b2 - a2 * b1
            ((c1 * b2 - c2 * b1) / det) to ((a1 * c2 - a2 * c1) / det)
        }
    }

    @Test
    fun `at rest and on, the shift arrow has the same frame`() {
        val filled = drawable("ic_shift_filled")
        val outline = drawable("ic_shift_outline")
        for (attr in listOf("width", "height", "viewportWidth", "viewportHeight")) {
            assertEquals(attr, filled.attrs[attr], outline.attrs[attr])
        }
        val strokeEdge = outset(outline.points, outline.attrs.getValue("strokeWidth").toDouble() / 2)
        assertEquals(filled.points.size, strokeEdge.size)
        for ((expected, actual) in filled.points.zip(strokeEdge)) {
            assertEquals(expected.first, actual.first, 1e-3)
            assertEquals(expected.second, actual.second, 1e-3)
        }
        // Width and height of what is drawn: 18 x 16.5 viewport units in both states.
        fun size(points: List<Pair<Double, Double>>) =
            (points.maxOf { it.first } - points.minOf { it.first }) to (points.maxOf { it.second } - points.minOf { it.second })
        assertEquals(18.0, size(strokeEdge).first, 1e-3)
        assertEquals(16.5, size(strokeEdge).second, 1e-3)
        assertEquals(size(filled.points).first, size(strokeEdge).first, 1e-3)
        assertEquals(size(filled.points).second, size(strokeEdge).second, 1e-3)
    }

    @Test
    fun `at rest the outline has no fill and a mitered stroke, on the arrow is filled`() {
        val outline = drawable("ic_shift_outline").attrs
        assertEquals("#00000000", outline["fillColor"])
        assertEquals("miter", outline["strokeLineJoin"])
        assertEquals(R.drawable.ic_shift_outline, shiftGlyphIcon(isShifted = false))
        assertEquals(R.drawable.ic_shift_filled, shiftGlyphIcon(isShifted = true))
    }
}
