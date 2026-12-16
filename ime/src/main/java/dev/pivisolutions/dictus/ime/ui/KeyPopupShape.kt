package dev.pivisolutions.dictus.ime.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** A point a key popup's outline turns at, rounded by an arc of [radius] tangent to both sides. */
internal data class OutlineCorner(val x: Float, val y: Float, val radius: Float)

/**
 * The preview bubble and its tail onto the held key, in the popup's px, clockwise from the top
 * centre: iOS's regular bubble (getdictus/dictus-ios develop, KeyOverlayView.swift:158-177). The
 * bubble is [bubbleWidth] by [bubbleHeight] with [bubbleRadius] top corners. Below it the outline
 * narrows to the key, [keyLeft] to [keyLeft] + [keyWidth], over [tailRadius] down, its turns
 * rounded by [tailRadius], then runs down to [keyBottom] with the key's [keyRadius] corners. A key
 * at the screen edge sits under the bubble's side, not its centre: that side narrows by what is
 * left between them, as iOS does.
 */
internal fun keyPreviewOutline(
    bubbleWidth: Float,
    bubbleHeight: Float,
    keyLeft: Float,
    keyWidth: Float,
    keyBottom: Float,
    bubbleRadius: Float,
    tailRadius: Float,
    keyRadius: Float,
): List<OutlineCorner> {
    val keyRight = keyLeft + keyWidth
    val keyTop = bubbleHeight + tailRadius
    return listOf(
        OutlineCorner(bubbleWidth / 2, 0f, 0f),
        OutlineCorner(bubbleWidth, 0f, bubbleRadius),
        OutlineCorner(bubbleWidth, bubbleHeight, tailRadius),
        OutlineCorner(keyRight, keyTop, tailRadius),
        OutlineCorner(keyRight, keyBottom, keyRadius),
        OutlineCorner(keyLeft, keyBottom, keyRadius),
        OutlineCorner(keyLeft, keyTop, tailRadius),
        OutlineCorner(0f, bubbleHeight, tailRadius),
        OutlineCorner(0f, 0f, bubbleRadius),
        OutlineCorner(bubbleWidth / 2, 0f, 0f),
    )
}

/**
 * The accent strip and its tail onto the held key, in the popup's px, clockwise from the top
 * centre: iOS's wide overlay (getdictus/dictus-ios develop, KeyOverlayView.swift:178-211). The
 * strip is [stripWidth] by [stripHeight] with [stripRadius] corners. From its bottom the outline
 * runs straight down the key's sides, [keyLeft] to [keyLeft] + [keyWidth], to [keyBottom], turning
 * into them by [tailRadius] and round the key's [keyRadius] corners. A strip corner the key ends
 * too close to for both turns is square, as iOS squares the one at the screen edge, and the turn
 * into the key is no rounder than the room beside it. A key past the strip's side (the screen keeps
 * the strip 4 dp in) is cut at it.
 */
internal fun accentStripOutline(
    stripWidth: Float,
    stripHeight: Float,
    keyLeft: Float,
    keyWidth: Float,
    keyBottom: Float,
    stripRadius: Float,
    tailRadius: Float,
    keyRadius: Float,
): List<OutlineCorner> {
    val left = keyLeft.coerceIn(0f, stripWidth)
    val right = (keyLeft + keyWidth).coerceIn(left, stripWidth)
    val leftRoom = left
    val rightRoom = stripWidth - right
    fun cornerRadius(room: Float) = if (room < stripRadius + tailRadius) 0f else stripRadius
    return listOf(
        OutlineCorner(stripWidth / 2, 0f, 0f),
        OutlineCorner(stripWidth, 0f, stripRadius),
        OutlineCorner(stripWidth, stripHeight, cornerRadius(rightRoom)),
        OutlineCorner(right, stripHeight, minOf(tailRadius, rightRoom)),
        OutlineCorner(right, keyBottom, keyRadius),
        OutlineCorner(left, keyBottom, keyRadius),
        OutlineCorner(left, stripHeight, minOf(tailRadius, leftRoom)),
        OutlineCorner(0f, stripHeight, cornerRadius(leftRoom)),
        OutlineCorner(0f, 0f, stripRadius),
        OutlineCorner(stripWidth / 2, 0f, 0f),
    )
}

/**
 * The path through [corners], each turn an arc tangent to its two sides, as Core Graphics
 * `addArc(tangent1End:tangent2End:radius:)` draws iOS's overlay (KeyOverlayView.swift:120-131).
 */
internal fun outlinePath(corners: List<OutlineCorner>): Path {
    val path = Path()
    var current = Offset(corners.first().x, corners.first().y)
    path.moveTo(current.x, current.y)
    for (i in 1 until corners.size - 1) {
        current = path.tangentArc(current, corners[i], corners[i + 1])
    }
    path.close()
    return path
}

/** Adds a line toward [corner] and the arc that turns it toward [next]; returns where it ends. */
private fun Path.tangentArc(from: Offset, corner: OutlineCorner, next: OutlineCorner): Offset {
    val p = Offset(corner.x, corner.y)
    val toFrom = (from - p).unit()
    val toNext = (Offset(next.x, next.y) - p).unit()
    val cos = (toFrom.x * toNext.x + toFrom.y * toNext.y).coerceIn(-1f, 1f)
    val angle = acos(cos)
    if (toFrom == Offset.Zero || toNext == Offset.Zero || corner.radius <= 0f || abs(sin(angle)) < 1e-4f) {
        lineTo(p.x, p.y)
        return p
    }
    val reach = corner.radius / tan(angle / 2)
    val start = p + toFrom * reach
    val end = p + toNext * reach
    val centre = p + (toFrom + toNext).unit() * (corner.radius / sin(angle / 2))
    lineTo(start.x, start.y)
    val startDeg = Math.toDegrees(atan2(start.y - centre.y, start.x - centre.x).toDouble()).toFloat()
    val endDeg = Math.toDegrees(atan2(end.y - centre.y, end.x - centre.x).toDouble()).toFloat()
    var sweep = endDeg - startDeg
    if (sweep > 180f) sweep -= 360f
    if (sweep < -180f) sweep += 360f
    arcTo(Rect(centre, corner.radius), startDeg, sweep, forceMoveTo = false)
    return end
}

private fun Offset.unit(): Offset {
    val length = sqrt(x * x + y * y)
    return if (length == 0f) Offset.Zero else this / length
}

/**
 * The left of a key at [keyLeftPx], [keyWidthPx] wide, in its preview [previewWidthPx] wide: the
 * preview is centred on the key and kept on a screen [screenWidthPx] wide ([keyPopupLeftPx]).
 */
internal fun previewKeyLeftPx(keyLeftPx: Int, keyWidthPx: Int, previewWidthPx: Int, screenWidthPx: Int): Int =
    keyLeftPx - keyPopupLeftPx(keyLeftPx, keyWidthPx, previewWidthPx, screenWidthPx, 0)

/**
 * A popup's outline through the corners [outline] gives for its laid out size, the preview's
 * ([keyPreviewOutline]) or the accent strip's ([accentStripOutline]). Not mirrored in a
 * right-to-left layout: the held key is placed in the window's px.
 */
internal class KeyPopupShape(private val outline: (Size) -> List<OutlineCorner>) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(outlinePath(outline(size)))
}
