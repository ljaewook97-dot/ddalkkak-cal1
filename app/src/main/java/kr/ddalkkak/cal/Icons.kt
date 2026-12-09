package kr.ddalkkak.cal

import android.graphics.*

/** 위젯용 단색 아이콘 (흰색으로 그리고 위젯에서 색을 입힌다). 이모지 대신 같은 선 굵기로 통일 */
object Icons {
    private fun bm(w: Int = 48, h: Int = 48) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    private fun stroke(sw: Float = 3.6f) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = sw; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private fun fill() = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }

    private fun sun(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = stroke(); c.drawCircle(cx, cy, r, p)
        for (k in 0 until 8) { val a = k * Math.PI / 4; c.drawLine((cx + Math.cos(a) * (r + 5)).toFloat(), (cy + Math.sin(a) * (r + 5)).toFloat(), (cx + Math.cos(a) * (r + 9)).toFloat(), (cy + Math.sin(a) * (r + 9)).toFloat(), p) }
    }
    private fun cloud(c: Canvas, dx: Float = 0f, dy: Float = 0f, clear: Boolean = false) {
        val path = Path()
        path.moveTo(12f + dx, 34f + dy)
        path.cubicTo(5f + dx, 34f + dy, 5f + dx, 24f + dy, 13f + dx, 24f + dy)
        path.cubicTo(14f + dx, 14f + dy, 29f + dx, 12f + dy, 32f + dx, 21f + dy)
        path.cubicTo(41f + dx, 19f + dy, 44f + dx, 34f + dy, 36f + dx, 34f + dy)
        path.close()
        if (clear) c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
        c.drawPath(path, stroke())
    }

    fun weather(code: Int): Bitmap {
        val b = bm(); val c = Canvas(b)
        when (code) {
            0 -> sun(c, 24f, 24f, 8f)
            1, 2 -> { sun(c, 17f, 15f, 6f); cloud(c, 4f, 6f, true) }
            3 -> cloud(c, 0f, 2f)
            45, 48 -> { val p = stroke(); for (y in listOf(16f, 24f, 32f)) c.drawLine(9f, y, 39f, y, p) }
            71, 73, 75, 77, 85, 86 -> { cloud(c, 0f, -6f); val p = fill(); for (x in listOf(15f, 24f, 33f)) c.drawCircle(x, 39f, 2.4f, p) }
            95, 96, 99 -> { cloud(c, 0f, -6f); val p = stroke(); c.drawLine(25f, 30f, 20f, 38f, p); c.drawLine(20f, 38f, 27f, 38f, p); c.drawLine(27f, 38f, 22f, 45f, p) }
            51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> { cloud(c, 0f, -6f); val p = stroke(); for (x in listOf(16f, 24f, 32f)) c.drawLine(x, 34f, x - 3f, 42f, p) }
            else -> cloud(c, 0f, 2f)
        }
        return b
    }

    /** 물방울 (강수확률) */
    fun drop(): Bitmap {
        val b = bm(); val c = Canvas(b)
        val path = Path(); path.moveTo(24f, 7f); path.cubicTo(30f, 18f, 37f, 24f, 37f, 31f); path.cubicTo(37f, 39f, 31f, 43f, 24f, 43f); path.cubicTo(17f, 43f, 11f, 39f, 11f, 31f); path.cubicTo(11f, 24f, 18f, 18f, 24f, 7f); path.close()
        c.drawPath(path, stroke()); return b
    }

    /** 배터리: 잔량만큼 채우고, 충전 중이면 번개를 파낸다 */
    fun battery(pct: Int, charging: Boolean): Bitmap {
        val b = bm(52, 28); val c = Canvas(b)
        val p = stroke(3f)
        c.drawRoundRect(2f, 3f, 44f, 25f, 5f, 5f, p)
        c.drawRoundRect(45f, 10f, 50f, 18f, 2f, 2f, fill())
        val w = 36f * pct.coerceIn(0, 100) / 100f
        if (w > 0) c.drawRoundRect(6f, 7f, 6f + w, 21f, 2.5f, 2.5f, fill())
        if (charging) {
            val path = Path(); path.moveTo(26f, 4f); path.lineTo(17f, 15f); path.lineTo(23f, 15f); path.lineTo(20f, 24f); path.lineTo(30f, 12f); path.lineTo(24f, 12f); path.close()
            c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR); style = Paint.Style.FILL_AND_STROKE; strokeWidth = 4f })
            c.drawPath(path, fill())
        }
        return b
    }

    /** 켜고 끄는 스위치 모양 (색 포함) */
    fun toggle(on: Boolean, accent: Int, off: Int): Bitmap {
        val b = bm(72, 40); val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = if (on) accent else off
        c.drawRoundRect(2f, 4f, 70f, 36f, 16f, 16f, p)
        p.color = Color.WHITE
        c.drawCircle(if (on) 54f else 18f, 20f, 12f, p)
        return b
    }

    /** 둥근 배지 (예: D-1) */
    fun badge(text: String, bg: Int): Bitmap {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 26f; typeface = Typeface.DEFAULT_BOLD }
        val tw = tp.measureText(text)
        val b = bm((tw + 22).toInt(), 38); val c = Canvas(b)
        c.drawRoundRect(0f, 0f, b.width.toFloat(), 38f, 19f, 19f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg })
        c.drawText(text, 11f, 28f, tp)
        return b
    }

    fun strip(color: Int): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).also { it.setPixel(0, 0, color) }
}
