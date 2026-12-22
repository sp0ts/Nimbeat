package app.nimbeat.library.tidal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.nimbeat.library.Library
import app.nimbeat.library.MemoryCredentials
import app.nimbeat.library.db.TidalQualityRef
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.ByteBuffer
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
class TidalAudioQualityTest {
    @Test fun requestedQualityKeepsRevisionsAndCachedVariantsSeparate() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val library = Library(context, "prueba", MemoryCredentials())
        val ref = TidalQualityRef(1, "42", "rev")
        val hiRes = TidalAudioFormat(TidalQuality.HI_RES, "FLAC", 96_000, 24, 800)
        val cd = TidalAudioFormat(TidalQuality.LOSSLESS, "FLAC", 44_100, 16, 600)
        val prefs = context.getSharedPreferences("tidal-audio", Context.MODE_PRIVATE)
        val wifi = TidalQuality.HI_RES
        val mobile = TidalQuality.LOSSLESS
        try {
            assertEquals(TidalStreamQuality(wifi, null), library.tidal.audioFor(ref, wifi))
            prefs.edit().putString("1|42|rev|request:$wifi:$wifi", hiRes.toJson().toString())
                .putString("1|42|rev|request:$mobile:$mobile", cd.toJson().toString())
                .putString("1|42|rev|cache:$wifi:flac", hiRes.toJson().toString()).apply()
            assertEquals(TidalStreamQuality(wifi, hiRes), library.tidal.audioFor(ref, wifi))
            assertEquals(TidalStreamQuality(mobile, cd), library.tidal.audioFor(ref, mobile))
            assertNull(library.tidal.audioFor(ref.copy(rev = "nueva"), wifi).actual)

            val name = library.streamCache.nameOf("tidal-audio|1|rev|42|$wifi", "flac")
            val cached = File(context.cacheDir, "stream/$name").apply {
                writeBytes(ByteArray(42))
                setLastModified(System.currentTimeMillis() - 60_000)
            }
            val stamp = cached.lastModified()
            assertEquals(TidalStreamQuality(mobile, hiRes), library.tidal.audioFor(ref, mobile))
            assertEquals(stamp, cached.lastModified())
            prefs.edit().remove("1|42|rev|cache:$wifi:flac").apply()
            assertEquals(TidalStreamQuality(mobile, null), library.tidal.audioFor(ref, mobile))
            cached.delete()
            assertEquals(TidalStreamQuality(mobile, cd), library.tidal.audioFor(ref, mobile))
        } finally {
            library.db.close()
        }
    }

    @Test fun absentManifestFieldsAreUnknown() {
        val manifest = """{"urls":["https://example.test/track"]}"""
        val stream = TStream.from(JSONObject().put("manifest", Base64.getEncoder().encodeToString(manifest.toByteArray())))
        assertEquals("", stream.audioCodec)
        assertEquals(0, stream.bitDepth)
        assertEquals(0, stream.sampleRate)
        assertNull(flacStreamInfo(ByteArray(42)))
    }

    @Test fun directFlacUsesStreamInfoAndMeasuredFileAverage() = runBlocking {
        val file = ByteArray(300_000)
        "fLaC".toByteArray().copyInto(file)
        file[4] = 0x80.toByte()
        file[7] = 34
        val samples = 96_000L * 3
        ByteBuffer.wrap(file, 18, 8).putLong((96_000L shl 44) or (1L shl 41) or (23L shl 36) or samples)
        MockWebServer().use { server ->
            server.enqueue(range(file, 42))
            val stream = TStream.Direct(server.url("/hi-res.flac").toString(), "flac", 0, 0, TidalQuality.HI_RES)
            val media = TidalMedia.prepare(OkHttpClient(), stream) { error("La URL no caduca") }
            assertEquals(TidalAudioFormat(TidalQuality.HI_RES, "FLAC", 96000, 24, 800), media.audioFormat)
            assertEquals("bytes=0-41", server.takeRequest().getHeader("Range"))
        }
    }

    @Test fun aacDoesNotInheritPcmBitsOrThePresetBitrate() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(range(ByteArray(120_000), 42))
            server.enqueue(range(ByteArray(120_000), 42))
            val stream = TStream.Direct(server.url("/track.m4a").toString(), "mp4a.40.2", 16, 44_100, TidalQuality.HIGH)
            val media = TidalMedia.prepare(OkHttpClient(), stream) { error("La URL no caduca") }
            assertEquals(TidalAudioFormat(TidalQuality.HIGH, "AAC", 44_100, 0, 0), media.audioFormat)
            val estimated = TidalMedia.prepare(OkHttpClient(), stream, durationMs = 4_000) { error("La URL no caduca") }
            assertEquals(TidalAudioFormat(TidalQuality.HIGH, "AAC", 44_100, 0, 240, estimatedAverage = true), estimated.audioFormat)
        }
    }

    @Test fun dashUsesTheTimelineAndBytesInsteadOfAdvertisedBandwidth() = runBlocking {
        MockWebServer().use { server ->
            val files = (1..3).associate { "/seg-$it.mp4" to fixture("seg-$it.mp4") } + ("/init.mp4" to fixture("init.mp4"))
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val file = files.getValue(request.path!!)
                    val end = request.getHeader("Range")?.substringAfterLast('-')?.toIntOrNull()
                    return if (end == null) MockResponse().setBody(Buffer().write(file)) else range(file, end + 1)
                }
            }
            val mpd = fixture("out.mpd").decodeToString()
                .replace("initialization=\"init.mp4\"", "initialization=\"${server.url("/init.mp4")}\"")
                .replace("media=\"seg-\$Number\$.mp4\"", "media=\"${server.url("/seg-")}\$Number\$.mp4\"")
            val stream = TStream.Dash(mpd, "flac", 24, 0, TidalQuality.HI_RES)
            val media = TidalMedia.prepare(OkHttpClient(), stream) { error("La URL no caduca") }
            val expected = TidalAudioFormat.averageKbps(media.size, 3.0)
            assertEquals(TidalAudioFormat(TidalQuality.HI_RES, "FLAC", 96_000, 24, expected), media.audioFormat)
        }
    }

    private fun range(file: ByteArray, length: Int) = MockResponse().setResponseCode(206)
        .setHeader("Content-Range", "bytes 0-${length - 1}/${file.size}")
        .setBody(Buffer().write(file, 0, length))

    private fun fixture(name: String) = javaClass.getResourceAsStream("/tidal-dash/$name")!!.use { it.readBytes() }
}
