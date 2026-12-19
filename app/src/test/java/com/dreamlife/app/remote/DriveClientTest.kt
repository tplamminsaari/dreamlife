package com.dreamlife.app.remote

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class DriveClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: DriveClient

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = DriveClient(baseUrl = server.url("/").toString())
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun upload_createsFileWhenNoneExists() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"files":[]}"""))                       // query
        server.enqueue(MockResponse().setBody("""{"id":"file123"}"""))                  // create
        server.enqueue(MockResponse().setBody("""{"id":"file123"}"""))                  // upload

        client.uploadExport("token-abc", """{"version":1}""")

        val query = server.takeRequest()
        assertEquals("GET", query.method)
        assertEquals("Bearer token-abc", query.getHeader("Authorization"))
        assertEquals("name='dreamlife-export.json' and trashed=false", query.requestUrl?.queryParameter("q"))
        assertEquals("drive", query.requestUrl?.queryParameter("spaces"))
        assertEquals("modifiedTime desc", query.requestUrl?.queryParameter("orderBy"))

        val create = server.takeRequest()
        assertEquals("POST", create.method)
        assertEquals("/drive/v3/files", create.path)
        assertTrue(create.body.readUtf8().contains("dreamlife-export.json"))

        val upload = server.takeRequest()
        assertEquals("PATCH", upload.method)
        assertEquals("/upload/drive/v3/files/file123?uploadType=media", upload.path)
        assertEquals("""{"version":1}""", upload.body.readUtf8())
        assertEquals("Bearer token-abc", upload.getHeader("Authorization"))
    }

    @Test
    fun upload_overwritesExistingFileWithoutCreate() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"files":[{"id":"existing1","name":"dreamlife-export.json"}]}"""))
        server.enqueue(MockResponse().setBody("""{"id":"existing1"}"""))

        client.uploadExport("token-abc", "{}")

        server.takeRequest() // query
        val upload = server.takeRequest()
        assertEquals("PATCH", upload.method)
        assertEquals("/upload/drive/v3/files/existing1?uploadType=media", upload.path)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun download_returnsFileContent() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"files":[{"id":"file123"}]}"""))
        server.enqueue(MockResponse().setBody("""{"version":1,"exportedAt":5}"""))

        val json = client.downloadExport("token-abc")

        assertEquals("""{"version":1,"exportedAt":5}""", json)
        val query = server.takeRequest()
        assertEquals("GET", query.method)
        val download = server.takeRequest()
        assertEquals("/drive/v3/files/file123?alt=media", download.path)
        assertEquals("Bearer token-abc", download.getHeader("Authorization"))
    }

    @Test
    fun download_noExportFile_throws404() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"files":[]}"""))

        val e = assertThrows(DriveException::class.java) {
            runBlocking { client.downloadExport("token-abc") }
        }
        assertEquals(404, e.statusCode)
    }

    @Test
    fun httpError_throwsDriveExceptionWithStatus() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}"""))

        val e = assertThrows(DriveException::class.java) {
            runBlocking { client.downloadExport("bad-token") }
        }
        assertEquals(401, e.statusCode)
        assertTrue(e.message!!.contains("401"))
        assertEquals("""{"error":"unauthorized"}""", e.responseBody)
    }
}
