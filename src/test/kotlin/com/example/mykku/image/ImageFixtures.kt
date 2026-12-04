package com.example.mykku.image

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.Base64
import java.util.zip.CRC32
import javax.imageio.ImageIO

object ImageFixtures {

    const val WIDTH = 10
    const val HEIGHT = 20
    val PNG_SIGNATURE: ByteArray = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    val LOSSLESS_WEBP_1X1: ByteArray = Base64.getDecoder().decode("UklGRhoAAABXRUJQVlA4TA0AAAAvAAAAEAcQERGIiP4HAA==")
    private const val IEND_CHUNK_LENGTH = 12
    private const val TRUNCATED_JPEG_LENGTH = 20

    fun encoded(format: String, type: Int = BufferedImage.TYPE_INT_RGB): ByteArray {
        val output = ByteArrayOutputStream()
        check(ImageIO.write(BufferedImage(WIDTH, HEIGHT, type), format, output)) { "$format 인코더가 없다" }
        return output.toByteArray()
    }

    fun wbmp(): ByteArray = encoded("wbmp", BufferedImage.TYPE_BYTE_BINARY)

    fun truncatedPng(): ByteArray = encoded("png").let { it.copyOf(it.size / 2) }

    fun corruptedJpeg(): ByteArray = encoded("jpeg").copyOf(TRUNCATED_JPEG_LENGTH)

    fun pngHtmlPolyglot(): ByteArray = encoded("png") + "<html><script>alert(1)</script></html>".toByteArray()

    fun pngWithBrokenZtxt(): ByteArray {
        val png = encoded("png")
        val iendStart = png.size - IEND_CHUNK_LENGTH
        val keywordAndMethod = "Comment".toByteArray() + byteArrayOf(0, 0)
        val brokenDeflate = byteArrayOf(0x78, 0x9C.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x00, 0x13)
        return png.copyOfRange(0, iendStart) + chunk("zTXt", keywordAndMethod + brokenDeflate) +
            png.copyOfRange(iendStart, png.size)
    }

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply { update(typeBytes); update(data) }.value.toInt()
        return ByteBuffer.allocate(4).putInt(data.size).array() + typeBytes + data +
            ByteBuffer.allocate(4).putInt(crc).array()
    }
}
