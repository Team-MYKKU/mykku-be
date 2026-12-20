package com.example.mykku.image

import java.awt.image.BufferedImage
import java.io.IOException
import java.util.Locale
import javax.imageio.ImageReadParam
import javax.imageio.ImageReader
import javax.imageio.ImageTypeSpecifier
import javax.imageio.metadata.IIOMetadata
import javax.imageio.spi.ImageReaderSpi
import javax.imageio.stream.ImageInputStream

class ThrowingReaderSpi(
    private val failures: Map<String, () -> Throwable>,
    private val probeFailures: Map<String, () -> RuntimeException> = emptyMap()
) : ImageReaderSpi(
    "mykku-test", "1.0", arrayOf("mykku-throwing"), arrayOf("mtr"), arrayOf("image/x-mykku-throwing"),
    ThrowingReader::class.java.name, arrayOf(ImageInputStream::class.java), null,
    false, null, null, null, null, false, null, null, null, null
) {

    override fun canDecodeInput(source: Any?): Boolean {
        val header = (source as? ImageInputStream)?.let(::headerOf)?.let { String(it, Charsets.US_ASCII) }
        probeFailures[header]?.let { throw it() }
        return failures.containsKey(header)
    }

    override fun createReaderInstance(extension: Any?): ImageReader = ThrowingReader(this)

    override fun getDescription(locale: Locale?): String = "정해진 예외를 던지는 테스트용 리더"

    fun failureOf(stream: ImageInputStream?): (() -> Throwable)? {
        val header = stream?.let(::headerOf) ?: return null
        return failures[String(header, Charsets.US_ASCII)]
    }

    private fun headerOf(stream: ImageInputStream): ByteArray? {
        val header = ByteArray(MAGIC_LENGTH)
        stream.mark()
        return try {
            stream.readFully(header)
            header
        } catch (e: IOException) {
            null
        } finally {
            stream.reset()
        }
    }

    private class ThrowingReader(spi: ThrowingReaderSpi) : ImageReader(spi) {
        override fun getNumImages(allowSearch: Boolean): Int = 1

        override fun getWidth(imageIndex: Int): Int = 1

        override fun getHeight(imageIndex: Int): Int = 1

        override fun getImageTypes(imageIndex: Int): Iterator<ImageTypeSpecifier> =
            emptyList<ImageTypeSpecifier>().iterator()

        override fun getStreamMetadata(): IIOMetadata? = null

        override fun getImageMetadata(imageIndex: Int): IIOMetadata? = null

        override fun read(imageIndex: Int, param: ImageReadParam?): BufferedImage {
            val failure = (originatingProvider as ThrowingReaderSpi).failureOf(input as ImageInputStream)
            throw checkNotNull(failure).invoke()
        }
    }

    companion object {
        private const val MAGIC_LENGTH = 12
        val RUNTIME_MAGIC: ByteArray = "MYKKU-RT-ERR".toByteArray(Charsets.US_ASCII)
        val ERROR_MAGIC: ByteArray = "MYKKU-ERROR!".toByteArray(Charsets.US_ASCII)
        val PROBE_MAGIC: ByteArray = "MYKKU-PROBE!".toByteArray(Charsets.US_ASCII)
        val NESTED_ERROR_MAGIC: ByteArray = "MYKKU-NESTED".toByteArray(Charsets.US_ASCII)
    }
}
