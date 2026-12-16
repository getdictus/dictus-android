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
 * Whether an accent strip [stripWidth] wide is drawn as iOS's wide overlay rather than its regular
 * bubble: when it is at least two key cells ([keyCellWidth], the key and its gap) wide, as iOS
 * (getdictus/dictus-ios develop, KeyOverlayView.swift:145, `shouldShowRegularBubble`).
 */
internal fun isWideAccentStrip(stripWidth: Float, keyCellWidth: Float): Boolean = stripWidth >= 2 * keyCellWidth

/**
 * The accent strip and its tail onto the held key, in the popup's px, clockwise from the top
 * centre. The strip runs [stripLeft] to [stripLeft] + [stripWidth], [stripHeight] tall with
 * [stripRadius] top corners; the key runs [keyLeft] to [keyLeft] + [keyWidth], [keyTop] to
 * [keyBottom], with [keyRadius] corners. The popup spans both: a key may be wider than its strip,
 * or reach past its side into the screen inset.
 *
 * A [wide] strip is iOS's wide overlay (KeyOverlayView.swift:178-211): from its bottom the outline
 * turns into the key's sides by [tailRadius] and runs straight down them; a strip corner the key
 * ends too close to for both turns is square, as iOS squares the one at the screen edge, and the
 * turn into the key is no rounder than the room beside it. Otherwise it is iOS's regular bubble
 * (:158-177), the preview's shape ([keyPreviewOutline]): below the strip the outline goes to the
 * key's sides over [tailRadius], turns rounded by [tailRadius]. A side where the key reaches past
 * the strip runs along the strip's bottom out to the key's side, then down it: its turns are
 * capped by the room out there and by the gap down to the key's top plus the key's corner,
 * so the path encloses the rounded key and none of it shows (#561 review).
 */
internal fun accentStripOutline(
    stripLeft: Float,
    stripWidth: Float,
    stripHeight: Float,
    keyLeft: Float,
    keyWidth: Float,
    keyTop: Float,
    keyBottom: Float,
    wide: Boolean,
    stripRadius: Float,
    tailRadius: Float,
    keyRadius: Float,
): List<OutlineCorner> {
    val stripRight = stripLeft + stripWidth
    val keyRight = keyLeft + keyWidth
    // The strip's bottom corner on one side and the key's top corner below it.
    fun side(stripX: Float, keyX: Float, room: Float): Pair<OutlineCorner, OutlineCorner> = when {
        room < 0f -> {
            val outer = minOf(tailRadius, -room, keyTop - stripHeight + keyRadius)
            OutlineCorner(stripX, stripHeight, minOf(tailRadius, -room - outer)) to OutlineCorner(keyX, stripHeight, outer)
        }
        wide -> OutlineCorner(stripX, stripHeight, if (room < stripRadius + tailRadius) 0f else stripRadius) to
            OutlineCorner(keyX, stripHeight, minOf(tailRadius, room))
        else -> OutlineCorner(stripX, stripHeight, tailRadius) to OutlineCorner(keyX, stripHeight + tailRadius, tailRadius)
    }
    val (rightStrip, rightKey) = side(stripRight, keyRight, stripRight - keyRight)
    val (leftStrip, leftKey) = side(stripLeft, keyLeft, keyLeft - stripLeft)
    val topCentre = OutlineCorner(stripLeft + stripWidth / 2, 0f, 0f)
    return listOf(
        topCentre,
        OutlineCorner(stripRight, 0f, stripRadius),
        rightStrip,
        rightKey,
        OutlineCorner(keyRight, keyBottom, keyRadius),
        OutlineCorner(keyLeft, keyBottom, keyRadius),
        leftKey,
        leftStrip,
        OutlineCorner(stripLeft, 0f, stripRadius),
        topCentre,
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
