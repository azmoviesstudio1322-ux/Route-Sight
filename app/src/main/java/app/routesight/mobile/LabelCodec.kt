package app.routesight.mobile

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.MultiFormatWriter
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer

/**
 * Offline barcode and QR handling (ZXing core, no network, no Play services).
 * Pure JVM code so it can be unit tested without a device.
 */
object LabelCodec {
    private val formats = listOf(BarcodeFormat.QR_CODE, BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.DATA_MATRIX, BarcodeFormat.EAN_13)
    private val hints: Map<DecodeHintType, Any> = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.POSSIBLE_FORMATS to formats)

    /** Minimal matrix: one cell per module. 1D codes come back one row high. */
    fun encode(text: String, format: BarcodeFormat): BitMatrix =
        MultiFormatWriter().encode(text, format, 1, 1, mapOf(EncodeHintType.MARGIN to if (format == BarcodeFormat.QR_CODE) 2 else 10))

    /** Reads the first QR code or barcode in an ARGB pixel buffer, or null. */
    fun decode(width: Int, height: Int, argb: IntArray): String? {
        val source = RGBLuminanceSource(width, height, argb)
        for (binarizer in listOf(HybridBinarizer(source), GlobalHistogramBinarizer(source))) {
            try { return MultiFormatReader().decode(BinaryBitmap(binarizer), hints).text } catch (e: ReaderException) { /* try next */ }
        }
        return null
    }

    /**
     * Decodes a camera frame's brightness (Y) plane. [rowStride] may exceed [width].
     * With [tryRotated], a 90°-rotated copy is also tried, for barcodes held sideways to the sensor.
     */
    fun decodeLuminance(y: ByteArray, rowStride: Int, width: Int, height: Int, tryRotated: Boolean): String? {
        fun read(data: ByteArray, stride: Int, w: Int, h: Int): String? {
            val source = PlanarYUVLuminanceSource(data, stride, h, 0, 0, w, h, false)
            for (binarizer in listOf(HybridBinarizer(source), GlobalHistogramBinarizer(source))) {
                try { return MultiFormatReader().decode(BinaryBitmap(binarizer), hints).text } catch (e: ReaderException) { /* next */ }
            }
            return null
        }
        if (y.size < (height - 1) * rowStride + width) return null
        read(y, rowStride, width, height)?.let { return it }
        if (!tryRotated) return null
        return read(rotate90(y, rowStride, width, height), height, height, width)
    }

    /** Clockwise 90° rotation of a width×height luminance block into a compact height×width array. */
    fun rotate90(y: ByteArray, rowStride: Int, width: Int, height: Int): ByteArray {
        val out = ByteArray(width * height)
        for (row in 0 until height) for (col in 0 until width) out[col * height + (height - 1 - row)] = y[row * rowStride + col]
        return out
    }

    /** Renders a matrix to black-on-white ARGB pixels; 1D codes are stretched to [rows] modules high. */
    fun pixels(matrix: BitMatrix, scale: Int, rows: Int = matrix.height): Triple<Int, Int, IntArray> {
        val w = matrix.width * scale; val h = (if (matrix.height == 1) rows else matrix.height) * scale
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val my = if (matrix.height == 1) 0 else y / scale
            out[y * w + x] = if (matrix.get(x / scale, my)) 0xff000000.toInt() else 0xffffffff.toInt()
        }
        return Triple(w, h, out)
    }

    /** True when a scanned value names this transfer (labels may carry a "RS:" prefix). */
    fun matchesTransfer(scanned: String, jobId: String): Boolean =
        scanned.trim().removePrefix("RS:").equals(jobId, ignoreCase = true)
}
