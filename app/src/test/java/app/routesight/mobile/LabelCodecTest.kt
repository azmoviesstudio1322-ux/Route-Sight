package app.routesight.mobile

import com.google.zxing.BarcodeFormat
import org.junit.Assert.*
import org.junit.Test

class LabelCodecTest {
    private fun roundTrip(text: String, format: BarcodeFormat): String? {
        val (w, h, px) = LabelCodec.pixels(LabelCodec.encode(text, format), scale = 4, rows = 30)
        return LabelCodec.decode(w, h, px)
    }
    @Test fun qrLabelsDecodeOffline() {
        assertEquals("PK-1042", roundTrip("PK-1042", BarcodeFormat.QR_CODE))
        val id = "TR-0daccf20-235f-4c80-b12a-af7443de8356"
        assertEquals(id, roundTrip(id, BarcodeFormat.QR_CODE))
    }
    @Test fun code128LabelsDecodeOffline() {
        assertEquals("PK-1043", roundTrip("PK-1043", BarcodeFormat.CODE_128))
        assertEquals("M05", roundTrip("M05", BarcodeFormat.CODE_128))
    }
    @Test fun blankImageHasNoCode() {
        assertNull(LabelCodec.decode(50, 50, IntArray(2500) { 0xffffffff.toInt() }))
    }
    @Test fun transferMatchingIgnoresCaseAndPrefix() {
        assertTrue(LabelCodec.matchesTransfer(" pk-1042 ", "PK-1042"))
        assertTrue(LabelCodec.matchesTransfer("RS:PK-1042", "PK-1042"))
        assertFalse(LabelCodec.matchesTransfer("PK-1043", "PK-1042"))
    }
    @Test fun photoSimilarityIsBoundedAndOrdered() {
        val a = ByteArray(192) { 10 }; val near = ByteArray(192) { 20 }; val far = ByteArray(192) { -56 } // 200 unsigned
        assertEquals(100, photoSimilarity(a, a))
        assertTrue(photoSimilarity(a, near) > photoSimilarity(a, far))
        assertEquals(0, photoSimilarity(a, far))
    }
}
