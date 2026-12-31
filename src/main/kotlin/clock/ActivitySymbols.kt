package clock.probe

import android.graphics.Canvas
import androidx.core.graphics.withSave
import android.graphics.Paint
import androidx.core.graphics.PathParser

// Original outlines on a 32-unit grid. Parse once, including during the finish pulse.
private val outlines by lazy {
    mapOf(
        ActivityIcon.Shoes to (
            "M3 21 V13 Q3 11 5 11 Q9 16 13 8 L21 16 Q23 18 27 18 Q30 18 30 22 V23 Q30 25 28 25 H5 Q3 25 3 23 Z " +
            "M3 21 H29 M14 14 L16 12 M17 17 L19 15 M3 16 Q8 16 9 21"
        ),
        ActivityIcon.Swim to (
            "M3 21 Q6 18 9.5 21 T16 21 T22.5 21 T29 21 M3 27 Q6 24 9.5 27 T16 27 T22.5 27 T29 27 " +
            "M6 17 L15 11 L9 7 L3 11 M16 11 L20 16 M28 10 A4 4 0 1 1 20 10 A4 4 0 1 1 28 10 Z"
        ),
        ActivityIcon.Bed to (
            "M3 7 V26 M29 26 V18 Q29 13 24 13 H15 V19 M3 19 H29 M3 23 H29 " +
            "M12 13 A3 3 0 1 1 6 13 A3 3 0 1 1 12 13 Z M19 4 H24 L19 9 H24"
        ),
        ActivityIcon.Book to (
            "M16 9 Q11 5 3 7 V25 Q10 23 16 27 Q22 23 29 25 V7 Q21 5 16 9 V27 " +
            "M7 12 Q10 11.5 12 13 M7 17 Q10 16.5 12 18 M20 13 Q22 11.5 25 12 M20 18 Q22 16.5 25 17"
        ),
        ActivityIcon.Play to (
            "M3 17 H14 V28 H3 Z M18 17 H29 V28 H18 Z M9 13 L16 3 L23 13 Z " +
            "M21 23 H26 M23.5 20.5 V25.5 M10 22.5 A1.5 1.5 0 1 1 7 22.5 A1.5 1.5 0 1 1 10 22.5 Z"
        ),
        ActivityIcon.School to (
            "M12 6 Q12 1 16 1.5 Q20 1 20 6 M5 16 Q5 6 16 6 Q27 6 27 16 V26 Q27 29 24 29 H8 Q5 29 5 26 Z " +
            "M10 29 V20 Q10 18 12 18 H20 Q22 18 22 20 V29 M10 22 H22 M18 22 V24 M14 12 H18"
        ),
        ActivityIcon.Shower to (
            "M5 29 V9 Q5 3 11 3 H13 Q19 3 19 8 M11 15 A8 7 0 0 1 27 15 M9 15 H29 " +
            "M13 19 L12 22 M19 19 V22 M25 19 L26 22 M11 26 L10 29 M19 26 V29 M27 26 L28 29"
        ),
        ActivityIcon.Bath to (
            "M2 16 H30 M4 16 Q4 26 11 26 H21 Q28 26 28 16 M9 26 L7 29 M23 26 L25 29 " +
            "M6 16 V7 Q6 3 10 3 Q13 3 13 7 M10 8 H16 M11 12 V13 M15 12 V13 M20 16 Q20 11 24 12 Q27 12 27 16"
        ),
        ActivityIcon.Meal to (
            "M2 6 V12 Q2 16 5 16 Q8 16 8 12 V6 M5 6 V26 M29 26 V6 Q25 10 26 19 H29 " +
            "M23 16 A6.5 8 0 1 1 10 16 A6.5 8 0 1 1 23 16 Z"
        ),
        ActivityIcon.Music to (
            "M12 24 V8 L27 4 V20 M12 13 L27 9 M12 24 A4.5 3.5 0 1 1 3 24 A4.5 3.5 0 1 1 12 24 Z " +
            "M27 20 A4.5 3.5 0 1 1 18 20 A4.5 3.5 0 1 1 27 20 Z"
        ),
        ActivityIcon.Homework to (
            "M4 28 L6 20 L22 4 Q24 2 26 4 L28 6 Q30 8 28 10 L12 26 Z " +
            "M6 20 L12 26 M19 7 L25 13 M17 28 H29"
        ),
        ActivityIcon.Car to (
            "M3 23 V16 Q3 14 6 13 L9 6 H23 L26 13 Q29 14 29 16 V23 Z M6 13 H26 " +
            "M6 23 V26 H10 V23 M22 23 V26 H26 V23 M7 18 H10 M22 18 H25 M14 20 H18"
        )
    ).mapValues { PathParser.createPathFromPathData(it.value) }
}

private val outlinePaint by lazy {
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.65f
    }
}

internal fun Canvas.drawActivitySymbol(icon: ActivityIcon, x: Float, y: Float, size: Float, color: Int) {
    val scale = size / 36f
    withSave {
        translate(x - 16 * scale, y - 16 * scale)
        scale(scale, scale)
        outlinePaint.color = color
        drawPath(outlines.getValue(icon), outlinePaint)
    }
}
