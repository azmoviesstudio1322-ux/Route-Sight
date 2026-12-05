package app.routesight.mobile

import java.nio.ByteBuffer
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * On-device product recognition. Pure Kotlin (no Android types) so it is unit tested on the JVM.
 *
 * A photo is reduced to a [SIZE]×[SIZE] ARGB image and described by three complementary cues:
 *  - colour: HSV histogram (12 hues × 2 saturations × 2 brightness levels + 4 grey levels), tolerant of framing,
 *  - shape: Sobel edge-orientation histogram in a 2×2 grid, which separates products with similar colours,
 *  - layout: a 64-bit difference hash of the brightness pattern.
 * Similarity blends the three. A product can hold several reference photos; it scores as its best one.
 */
object ProductVision {
    const val SIZE = 64
    private const val COLOR = 52
    private const val EDGE = 32
    private const val HASH = 64
    const val LENGTH = COLOR + EDGE + HASH

    fun features(argb: IntArray, w: Int, h: Int): FloatArray {
        require(argb.size == w * h && w >= 9 && h >= 8)
        val out = FloatArray(LENGTH)
        val gray = FloatArray(w * h)
        val hsv = FloatArray(3)
        for (i in argb.indices) {
            val p = argb[i]
            val r = (p shr 16 and 255) / 255f; val g = (p shr 8 and 255) / 255f; val b = (p and 255) / 255f
            gray[i] = .299f * r + .587f * g + .114f * b
            toHsv(r, g, b, hsv)
            val bin = if (hsv[1] < .2f || hsv[2] < .15f) 48 + min(3, (hsv[2] * 4).toInt())
            else ((((hsv[0] + 15f) / 30f).toInt() % 12) * 4) + (if (hsv[1] < .55f) 0 else 2) + (if (hsv[2] < .6f) 0 else 1)
            out[bin] += 1f
        }
        normalise(out, 0, COLOR)
        val smooth = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f; var n = 0
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h) { s += gray[yy * w + xx]; n++ }
            }
            smooth[y * w + x] = s / n
        }
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            fun v(dx: Int, dy: Int) = smooth[(y + dy) * w + x + dx]
            val gx = (v(1, -1) + 2 * v(1, 0) + v(1, 1)) - (v(-1, -1) + 2 * v(-1, 0) + v(-1, 1))
            val gy = (v(-1, 1) + 2 * v(0, 1) + v(1, 1)) - (v(-1, -1) + 2 * v(0, -1) + v(1, -1))
            val mag = sqrt(gx * gx + gy * gy)
            if (mag < .2f) continue
            var angle = atan2(gy, gx).toDouble()
            if (angle < 0) angle += Math.PI
            // Orientation is circular (0 and π are the same edge), so bins are centred and wrap.
            val bin = ((angle / Math.PI * 8 + .5).toInt()) % 8
            val cell = (if (x >= w / 2) 1 else 0) + (if (y >= h / 2) 2 else 0)
            out[COLOR + cell * 8 + bin] += mag
        }
        normalise(out, COLOR, EDGE)
        // dHash on a 9×8 box-averaged brightness grid.
        val grid = FloatArray(72)
        for (gyi in 0 until 8) for (gxi in 0 until 9) {
            val x0 = gxi * w / 9; val x1 = max(x0 + 1, (gxi + 1) * w / 9)
            val y0 = gyi * h / 8; val y1 = max(y0 + 1, (gyi + 1) * h / 8)
            var s = 0f
            for (yy in y0 until y1) for (xx in x0 until x1) s += smooth[yy * w + xx]
            grid[gyi * 9 + gxi] = s / ((x1 - x0) * (y1 - y0))
        }
        for (gyi in 0 until 8) for (gxi in 0 until 8) out[COLOR + EDGE + gyi * 8 + gxi] = (grid[gyi * 9 + gxi + 1] - grid[gyi * 9 + gxi]).let { d ->
            // Three-state hash: flat neighbours stay 0 instead of taking a random bit from noise.
            if (d > .03f) 1f else if (d < -.03f) -1f else 0f
        }
        return out
    }

    /** Colour, shape and layout agreement, each 0..1. */
    fun parts(a: FloatArray, b: FloatArray): Triple<Float, Float, Float> {
        var color = 0f
        for (i in 0 until COLOR) color += min(a[i], b[i])
        var ea = 0f; var eb = 0f; var edge = 0f
        for (i in COLOR until COLOR + EDGE) { ea += a[i]; eb += b[i]; edge += min(a[i], b[i]) }
        if (ea == 0f && eb == 0f) edge = 1f
        var same = 0
        for (i in COLOR + EDGE until LENGTH) if (a[i] == b[i]) same++
        val hash = same / HASH.toFloat()
        // Rescale so weak agreement does not earn layout credit.
        val layout = ((hash - .4f) / .6f).coerceIn(0f, 1f)
        return Triple(color, edge, layout)
    }

    /** 0–100. Identical photos score 100. */
    fun similarity(a: FloatArray, b: FloatArray): Int {
        if (a.size != LENGTH || b.size != LENGTH) return 0
        val (color, edge, layout) = parts(a, b)
        return (100 * (.5f * color + .3f * edge + .2f * layout)).toInt().coerceIn(0, 100)
    }

    fun toBytes(f: FloatArray): ByteArray = ByteBuffer.allocate(f.size * 4).apply { f.forEach { putFloat(it) } }.array()
    fun fromBytes(b: ByteArray): FloatArray { val bb = ByteBuffer.wrap(b); return FloatArray(b.size / 4) { bb.float } }

    /** Plain-language label for a score shown to operators. */
    fun verdict(score: Int) = when {
        score >= 80 -> "Strong match"
        score >= 62 -> "Possible match"
        else -> "Weak match"
    }

    private fun normalise(v: FloatArray, from: Int, len: Int) {
        var s = 0f
        for (i in from until from + len) s += v[i]
        if (s > 0f) for (i in from until from + len) v[i] /= s
    }

    private fun toHsv(r: Float, g: Float, b: Float, out: FloatArray) {
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b)); val d = mx - mn
        val h = when {
            d == 0f -> 0f
            mx == r -> 60f * (((g - b) / d) % 6f)
            mx == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        out[0] = if (h < 0) h + 360f else h
        out[1] = if (mx == 0f) 0f else d / mx
        out[2] = mx
    }
}
