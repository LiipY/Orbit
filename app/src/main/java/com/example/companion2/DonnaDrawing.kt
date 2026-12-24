package com.example.companion2

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.sin

/**
 * Donna avatar (fork addition): a chibi character drawn with plain Compose shapes,
 * standing in for Orbit's holographic eyes.
 *
 * She is driven by the exact same state the eyes used, so every existing behaviour
 * keeps working: [opennessL]/[opennessR] blink, [lookX]/[lookY] follow your face,
 * [smile] smiles, [wink]/[winkLeft] wink, [shut] closes her eyes to sleep,
 * [talking] opens her mouth on each syllable, [squint] narrows her eyes when
 * thinking or dozing, and [brightness] dims her at night / while asleep.
 *
 * The look follows Felipe's approved reference
 * (personagens-3d/donna-bonequinha-3d-v3.webp): long wavy red hair, large blue
 * eyes, light freckles, white social shirt with rolled sleeves, black social
 * pants with a belt, a black watch on her left wrist and black loafers, no badge.
 *
 * Note: this is only the face. The brain behind her is still Gemini Live,
 * exactly as in the original Orbit — she is not Muse/Donna herself.
 */
fun DrawScope.drawDonna(
    center: Offset,
    height: Float,
    lookX: Float,
    lookY: Float,
    opennessL: Float,
    opennessR: Float,
    smile: Float,
    wink: Float,
    winkLeft: Float,
    shut: Float,
    squint: Float,
    talking: Float,
    brightness: Float,
    bounce: Float,
    time: Float
) {
    val a = (0.30f + 0.70f * brightness).coerceIn(0.15f, 1f)  // overall dimming
    fun c(hex: Long) = Color(hex).copy(alpha = a)

    val skin = c(0xFFFFDFC9)
    val skinShade = c(0xFFF3C6A5)
    val hair = c(0xFFB33A1E)
    val hairDark = c(0xFF8C2A12)
    val hairLight = c(0xFFD95B33)
    val shirt = c(0xFFF7F7F2)
    val shirtShade = c(0xFFDCDCD2)
    val pants = c(0xFF1C1C22)
    val black = c(0xFF101014)
    val irisBlue = c(0xFF2E7CD6)
    val blush = Color(0xFFFF9D8A).copy(alpha = 0.45f * a)

    // Gentle idle bob + the happy bounce when a smile arrives
    val bob = sin(time * 1.6f) * height * 0.006f - bounce * height * 0.02f
    val cx = center.x + lookX * height * 0.03f
    val cy = center.y + bob
    fun p(x: Float, y: Float) = Offset(cx + x * height, cy + y * height)
    fun s(w: Float, h: Float) = Size(w * height, h * height)
    fun oval(color: Color, x: Float, y: Float, w: Float, h: Float) =
        drawOval(color, topLeft = p(x - w / 2f, y - h / 2f), size = s(w, h))
    fun path(color: Color, block: Path.() -> Unit) =
        drawPath(Path().apply(block), color)
    fun line(color: Color, from: Offset, to: Offset, width: Float) =
        drawLine(color, from, to, strokeWidth = width * height, cap = StrokeCap.Round)

    // Soft shadow under her feet
    oval(Color.Black.copy(alpha = 0.35f * a), 0f, 0.495f, 0.42f, 0.045f)

    // ---- Back hair: long wavy mass behind the body, down to the hips ----
    for (side in listOf(-1f, 1f)) {
        path(if (side < 0) hairDark else hair) {
            moveTo(p(0.02f * side, -0.50f).x, p(0.02f * side, -0.50f).y)
            cubicTo(
                p(0.34f * side, -0.50f).x, p(0.34f * side, -0.50f).y,
                p(0.36f * side, -0.28f).x, p(0.36f * side, -0.28f).y,
                p(0.30f * side, -0.10f).x, p(0.30f * side, -0.10f).y
            )
            cubicTo(
                p(0.36f * side, 0.02f).x, p(0.36f * side, 0.02f).y,
                p(0.28f * side, 0.10f).x, p(0.28f * side, 0.10f).y,
                p(0.31f * side, 0.20f).x, p(0.31f * side, 0.20f).y
            )
            cubicTo(
                p(0.24f * side, 0.26f).x, p(0.24f * side, 0.26f).y,
                p(0.20f * side, 0.16f).x, p(0.20f * side, 0.16f).y,
                p(0.18f * side, 0.02f).x, p(0.18f * side, 0.02f).y
            )
            cubicTo(
                p(0.16f * side, -0.18f).x, p(0.16f * side, -0.18f).y,
                p(0.10f * side, -0.38f).x, p(0.10f * side, -0.38f).y,
                p(0.02f * side, -0.50f).x, p(0.02f * side, -0.50f).y
            )
            close()
        }
    }

    // ---- Legs: black social pants + loafers ----
    for (side in listOf(-1f, 1f)) {
        path(pants) {
            moveTo(p(0.015f * side, 0.16f).x, p(0.015f * side, 0.16f).y)
            lineTo(p(0.135f * side, 0.16f).x, p(0.135f * side, 0.16f).y)
            lineTo(p(0.125f * side, 0.44f).x, p(0.125f * side, 0.44f).y)
            lineTo(p(0.035f * side, 0.44f).x, p(0.035f * side, 0.44f).y)
            close()
        }
        // Loafer
        oval(black, 0.085f * side, 0.465f, 0.15f, 0.055f)
        oval(c(0xFF2A2A32), 0.085f * side, 0.452f, 0.13f, 0.03f)
    }

    // ---- Torso: white social shirt, belt ----
    path(shirt) {
        moveTo(p(-0.16f, -0.02f).x, p(-0.16f, -0.02f).y)
        cubicTo(p(-0.17f, 0.08f).x, p(-0.17f, 0.08f).y, p(-0.15f, 0.14f).x, p(-0.15f, 0.14f).y, p(-0.145f, 0.18f).x, p(-0.145f, 0.18f).y)
        lineTo(p(0.145f, 0.18f).x, p(0.145f, 0.18f).y)
        cubicTo(p(0.15f, 0.14f).x, p(0.15f, 0.14f).y, p(0.17f, 0.08f).x, p(0.17f, 0.08f).y, p(0.16f, -0.02f).x, p(0.16f, -0.02f).y)
        cubicTo(p(0.08f, -0.055f).x, p(0.08f, -0.055f).y, p(-0.08f, -0.055f).x, p(-0.08f, -0.055f).y, p(-0.16f, -0.02f).x, p(-0.16f, -0.02f).y)
        close()
    }
    // Shirt shading, buttons and collar
    line(shirtShade, p(0f, -0.01f), p(0f, 0.17f), 0.008f)
    for (i in 0..2) oval(shirtShade, 0f, 0.03f + i * 0.055f, 0.016f, 0.016f)
    path(shirtShade) {
        moveTo(p(-0.055f, -0.045f).x, p(-0.055f, -0.045f).y)
        lineTo(p(0f, 0.005f).x, p(0f, 0.005f).y)
        lineTo(p(0.055f, -0.045f).x, p(0.055f, -0.045f).y)
        lineTo(p(0.035f, -0.06f).x, p(0.035f, -0.06f).y)
        lineTo(p(-0.035f, -0.06f).x, p(-0.035f, -0.06f).y)
        close()
    }
    // Belt with buckle
    drawRoundRect(black, topLeft = p(-0.15f, 0.165f), size = s(0.30f, 0.035f), cornerRadius = CornerRadius(height * 0.012f))
    drawRoundRect(c(0xFFC9A227), topLeft = p(-0.028f, 0.170f), size = s(0.056f, 0.026f), cornerRadius = CornerRadius(height * 0.008f))

    // ---- Arms: rolled sleeves; her left hand (viewer's right) wears the watch ----
    // Right arm (viewer's left), hand on waist, confident pose
    line(shirt, p(-0.155f, 0.0f), p(-0.225f, 0.09f), 0.075f)
    line(skin, p(-0.225f, 0.09f), p(-0.155f, 0.155f), 0.055f)
    oval(skin, -0.15f, 0.16f, 0.06f, 0.05f)
    // Left arm (viewer's right), relaxed down
    line(shirt, p(0.155f, 0.0f), p(0.215f, 0.10f), 0.075f)
    line(skin, p(0.215f, 0.10f), p(0.225f, 0.20f), 0.055f)
    oval(skin, 0.228f, 0.215f, 0.055f, 0.065f)
    // Black watch on the left wrist
    oval(black, 0.222f, 0.185f, 0.075f, 0.045f)
    oval(c(0xFF3A4A5A), 0.222f, 0.185f, 0.045f, 0.045f)

    // ---- Neck and face ----
    drawRoundRect(skinShade, topLeft = p(-0.045f, -0.10f), size = s(0.09f, 0.09f), cornerRadius = CornerRadius(height * 0.03f))
    oval(skin, 0f, -0.27f, 0.50f, 0.46f)
    // Ears
    oval(skin, -0.25f, -0.26f, 0.07f, 0.10f)
    oval(skin, 0.25f, -0.26f, 0.07f, 0.10f)

    // ---- Front hair: fringe sweep + side strands framing the face ----
    path(hair) {
        moveTo(p(-0.27f, -0.30f).x, p(-0.27f, -0.30f).y)
        cubicTo(p(-0.28f, -0.52f).x, p(-0.28f, -0.52f).y, p(-0.10f, -0.56f).x, p(-0.10f, -0.56f).y, p(0.02f, -0.54f).x, p(0.02f, -0.54f).y)
        cubicTo(p(0.18f, -0.56f).x, p(0.18f, -0.56f).y, p(0.28f, -0.50f).x, p(0.28f, -0.50f).y, p(0.27f, -0.30f).x, p(0.27f, -0.30f).y)
        cubicTo(p(0.20f, -0.42f).x, p(0.20f, -0.42f).y, p(0.12f, -0.38f).x, p(0.12f, -0.38f).y, p(0.04f, -0.43f).x, p(0.04f, -0.43f).y)
        cubicTo(p(-0.06f, -0.37f).x, p(-0.06f, -0.37f).y, p(-0.16f, -0.44f).x, p(-0.16f, -0.44f).y, p(-0.27f, -0.30f).x, p(-0.27f, -0.30f).y)
        close()
    }
    for (side in listOf(-1f, 1f)) {
        path(if (side < 0) hair else hairDark) {
            moveTo(p(0.20f * side, -0.46f).x, p(0.20f * side, -0.46f).y)
            cubicTo(p(0.30f * side, -0.36f).x, p(0.30f * side, -0.36f).y, p(0.27f * side, -0.16f).x, p(0.27f * side, -0.16f).y, p(0.29f * side, -0.02f).x, p(0.29f * side, -0.02f).y)
            cubicTo(p(0.22f * side, 0.03f).x, p(0.22f * side, 0.03f).y, p(0.21f * side, -0.10f).x, p(0.21f * side, -0.10f).y, p(0.20f * side, -0.24f).x, p(0.20f * side, -0.24f).y)
            cubicTo(p(0.19f * side, -0.36f).x, p(0.19f * side, -0.36f).y, p(0.18f * side, -0.42f).x, p(0.18f * side, -0.42f).y, p(0.20f * side, -0.46f).x, p(0.20f * side, -0.46f).y)
            close()
        }
        // A lighter strand for shine
        line(hairLight, p(0.235f * side, -0.42f), p(0.25f * side, -0.18f), 0.018f)
    }
    line(hairLight, p(-0.14f, -0.50f), p(0.02f, -0.52f), 0.02f)

    // ---- Brows ----
    val browLift = smile * 0.012f
    for (side in listOf(-1f, 1f)) {
        val brow = Path().apply {
            moveTo(p(0.055f * side, -0.375f - browLift).x, p(0.055f * side, -0.375f - browLift).y)
            cubicTo(
                p(0.10f * side, -0.395f - browLift).x, p(0.10f * side, -0.395f - browLift).y,
                p(0.15f * side, -0.39f - browLift).x, p(0.15f * side, -0.39f - browLift).y,
                p(0.175f * side, -0.37f - browLift).x, p(0.175f * side, -0.37f - browLift).y
            )
        }
        drawPath(brow, hairDark, style = Stroke(height * 0.014f, cap = StrokeCap.Round))
    }

    // ---- Eyes: big blue, blink / wink / shut / smile-arch, gaze follows you ----
    for (side in listOf(-1f, 1f)) {
        val open = (if (side < 0) opennessL else opennessR) *
            (1f - 0.95f * (if (side < 0) winkLeft else wink)) *
            (1f - shut) * squint.coerceIn(0.25f, 1.15f)
        val ex = 0.115f * side
        val ey = -0.285f
        if (open < 0.16f || smile > 0.72f) {
            // Closed lid (blink, wink, sleep) or a happy ^ ^ arch
            val arch = if (smile > 0.72f && shut < 0.5f) -0.035f else 0.02f
            val lid = Path().apply {
                moveTo(p(ex - 0.055f, ey).x, p(ex - 0.055f, ey).y)
                cubicTo(
                    p(ex - 0.02f, ey + arch).x, p(ex - 0.02f, ey + arch).y,
                    p(ex + 0.02f, ey + arch).x, p(ex + 0.02f, ey + arch).y,
                    p(ex + 0.055f, ey).x, p(ex + 0.055f, ey).y
                )
            }
            drawPath(lid, c(0xFF4A2415), style = Stroke(height * 0.016f, cap = StrokeCap.Round))
        } else {
            val eh = 0.135f * open.coerceIn(0.16f, 1.1f)
            oval(Color.White.copy(alpha = a), ex, ey, 0.105f, eh)
            val gx = lookX.coerceIn(-1f, 1f) * 0.018f
            val gy = lookY.coerceIn(-1f, 1f) * 0.016f
            oval(irisBlue, ex + gx, ey + gy, 0.068f, (eh * 0.82f).coerceAtLeast(0.03f))
            oval(black, ex + gx, ey + gy, 0.034f, (eh * 0.5f).coerceAtLeast(0.018f))
            oval(Color.White.copy(alpha = 0.95f * a), ex + gx - 0.014f, ey + gy - eh * 0.22f, 0.022f, 0.022f)
            oval(Color.White.copy(alpha = 0.7f * a), ex + gx + 0.016f, ey + gy + eh * 0.18f, 0.012f, 0.012f)
            // Upper lash line
            val lash = Path().apply {
                moveTo(p(ex - 0.055f, ey - eh * 0.28f).x, p(ex - 0.055f, ey - eh * 0.28f).y)
                cubicTo(
                    p(ex - 0.02f, ey - eh * 0.58f).x, p(ex - 0.02f, ey - eh * 0.58f).y,
                    p(ex + 0.02f, ey - eh * 0.58f).x, p(ex + 0.02f, ey - eh * 0.58f).y,
                    p(ex + 0.055f, ey - eh * 0.28f).x, p(ex + 0.055f, ey - eh * 0.28f).y
                )
            }
            drawPath(lash, c(0xFF4A2415), style = Stroke(height * 0.015f, cap = StrokeCap.Round))
        }
    }

    // ---- Freckles, blush, nose ----
    val freckle = Color(0xFFC97B4A).copy(alpha = 0.65f * a)
    for ((fx, fy) in listOf(
        -0.13f to -0.205f, -0.095f to -0.19f, -0.06f to -0.205f,
        0.06f to -0.205f, 0.095f to -0.19f, 0.13f to -0.205f, 0f to -0.215f
    )) oval(freckle, fx, fy, 0.011f, 0.011f)
    oval(blush, -0.165f, -0.185f, 0.085f, 0.045f)
    oval(blush, 0.165f, -0.185f, 0.085f, 0.045f)
    line(skinShade, p(0.008f, -0.235f), p(-0.004f, -0.205f), 0.01f)

    // ---- Mouth: smile / talking / sleepy ----
    val talk = talking.coerceIn(0f, 1f) * (1f - shut)
    if (talk > 0.12f) {
        oval(c(0xFF8C3B34), 0f, -0.135f, 0.055f + 0.02f * smile, 0.02f + 0.055f * talk)
        oval(c(0xFFD97A6E), 0f, -0.12f, 0.035f, 0.018f + 0.02f * talk)
    } else {
        val w = 0.045f + 0.04f * smile
        val depth = 0.012f + 0.038f * smile - 0.01f * shut
        val mouth = Path().apply {
            moveTo(p(-w, -0.145f).x, p(-w, -0.145f).y)
            cubicTo(
                p(-w * 0.4f, -0.145f + depth).x, p(-w * 0.4f, -0.145f + depth).y,
                p(w * 0.4f, -0.145f + depth).x, p(w * 0.4f, -0.145f + depth).y,
                p(w, -0.145f).x, p(w, -0.145f).y
            )
        }
        drawPath(mouth, c(0xFFA34A3E), style = Stroke(height * 0.014f, cap = StrokeCap.Round))
    }

    // A tiny sparkle when she's happy
    if (smile > 0.55f && shut < 0.3f) {
        val tw = 0.5f + 0.5f * sin(time * 6f)
        val sp = p(0.30f, -0.42f)
        val r = height * 0.03f * tw * smile
        line(Color(0xFFFFE9A0).copy(alpha = a * smile), Offset(sp.x - r, sp.y), Offset(sp.x + r, sp.y), 0.01f)
        line(Color(0xFFFFE9A0).copy(alpha = a * smile), Offset(sp.x, sp.y - r), Offset(sp.x, sp.y + r), 0.01f)
    }
}
