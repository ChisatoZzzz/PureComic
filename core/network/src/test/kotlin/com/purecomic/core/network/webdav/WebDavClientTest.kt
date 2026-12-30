package com.purecomic.core.network.webdav

import kotlinx.coroutines.test.runTest
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WebDavClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: WebDavClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = WebDavClient(OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun testConnectionUsesPropfindWithBasicAuthAndFallsBackToMkcolOn404() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(201))
        val cfg = WebDavConfig(server.url("/dav/purecomic").toString(), "alice", "secret")

        val result = client.testConnection(cfg)
        assertTrue(result.isSuccess)

        val expectedAuth = Credentials.basic("alice", "secret", Charsets.UTF_8)
        val propReq = server.takeRequest()
        assertEquals("PROPFIND", propReq.method)
        assertEquals(expectedAuth, propReq.getHeader("Authorization"))
        assertEquals("0", propReq.getHeader("Depth"))

        val mkcolReq = server.takeRequest()
        assertEquals("MKCOL", mkcolReq.method)
        assertEquals(expectedAuth, mkcolReq.getHeader("Authorization"))
    }

    @Test
    fun uploadAndDownloadBackupSendBasicAuthAndPayload() = runTest {
        server.enqueue(MockResponse().setResponseCode(201)) // MKCOL
        server.enqueue(MockResponse().setResponseCode(204)) // PUT
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}""")) // GET

        val cfg = WebDavConfig(server.url("/dav/").toString(), "bob", "pass123")
        val payload = """{"format":"purecomic-backup","version":1}"""
        val uploadRes = client.uploadBackup(cfg, payload)
        assertTrue(uploadRes.isSuccess)

        val expectedAuth = Credentials.basic("bob", "pass123", Charsets.UTF_8)
        assertEquals("MKCOL", server.takeRequest().method)
        val putReq = server.takeRequest()
        assertEquals("PUT", putReq.method)
        assertEquals("/dav/purecomic_backup.json", putReq.path)
        assertEquals(expectedAuth, putReq.getHeader("Authorization"))
        assertEquals(payload, putReq.body.readUtf8())

        val downloadRes = client.downloadBackup(cfg)
        assertTrue(downloadRes.isSuccess)
        assertEquals("""{"ok":true}""", downloadRes.getOrNull())
        val getReq = server.takeRequest()
        assertEquals("GET", getReq.method)
        assertEquals("/dav/purecomic_backup.json", getReq.path)
        assertEquals(expectedAuth, getReq.getHeader("Authorization"))
    }
}
