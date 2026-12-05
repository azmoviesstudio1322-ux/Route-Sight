package app.routesight.mobile

import com.google.zxing.BarcodeFormat
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class ProductVisionTest {
    private fun img(f: (Int, Int) -> Int) = IntArray(64 * 64) { f(it % 64, it / 64) }
    private fun rgb(r: Int, g: Int, b: Int) = (0xff shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    private fun f(a: IntArray) = ProductVision.features(a, 64, 64)

    private val redLabel = img { x, y -> if (y in 24..38 && x in 8..56) rgb(240, 240, 240) else rgb(200, 30, 30) }

    @Test fun sameProductUnderDifferentLightScoresStrong() {
        val rnd = Random(7)
        val brighterShifted = img { x, y -> val n = rnd.nextInt(-12, 12)
            if (y in 26..40 && x in 10..58) rgb(255 + n, 250 + n, 250 + n) else rgb(225 + n, 50 + n, 45 + n) }
        assertEquals(100, ProductVision.similarity(f(redLabel), f(redLabel)))
        assertTrue(ProductVision.similarity(f(redLabel), f(brighterShifted)) >= 80)
    }
    @Test fun differentPackagingRanksBelowSameProduct() {
        val sameColourOtherShape = img { x, _ -> if (x % 12 < 5) rgb(240, 240, 240) else rgb(200, 30, 30) }
        val sameShapeOtherColour = img { x, y -> if (y in 24..38 && x in 8..56) rgb(240, 240, 240) else rgb(30, 60, 200) }
        val query = img { x, y -> if (y in 25..39 && x in 9..57) rgb(235, 235, 235) else rgb(210, 35, 35) }
        val same = ProductVision.similarity(f(query), f(redLabel))
        assertTrue(same > ProductVision.similarity(f(query), f(sameColourOtherShape)) + 20)
        assertTrue(same > ProductVision.similarity(f(query), f(sameShapeOtherColour)) + 20)
        assertTrue(ProductVision.similarity(f(query), f(sameShapeOtherColour)) < 62)
    }
    @Test fun featuresSurviveStorage() {
        val v = f(redLabel)
        assertArrayEquals(v, ProductVision.fromBytes(ProductVision.toBytes(v)), 0f)
        assertEquals(ProductVision.LENGTH, v.size)
    }
    @Test fun cameraFramesDecodeWithPaddingAndRotation() {
        // Simulate a camera Y plane: padded rows (rowStride > width) and a barcode held sideways.
        val (w, h, px) = LabelCodec.pixels(LabelCodec.encode("PK-1042", BarcodeFormat.CODE_128), 3, 40)
        val stride = w + 16
        val upright = ByteArray(stride * h) { 0x7f }
        for (y in 0 until h) for (x in 0 until w) upright[y * stride + x] = if (px[y * w + x] == 0xff000000.toInt()) 0 else 0xff.toByte()
        assertEquals("PK-1042", LabelCodec.decodeLuminance(upright, stride, w, h, tryRotated = false))
        val sideways = LabelCodec.rotate90(upright, stride, w, h)
        assertNull(LabelCodec.decodeLuminance(sideways, h, h, w, tryRotated = false))
        assertEquals("PK-1042", LabelCodec.decodeLuminance(sideways, h, h, w, tryRotated = true))
    }
    @Test fun verdictBands() {
        assertEquals("Strong match", ProductVision.verdict(91))
        assertEquals("Possible match", ProductVision.verdict(70))
        assertEquals("Weak match", ProductVision.verdict(40))
    }
}
