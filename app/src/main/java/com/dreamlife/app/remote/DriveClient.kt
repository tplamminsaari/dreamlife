package com.dreamlife.app.remote

import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Thrown when a Drive request fails. [statusCode] is the HTTP status (0 for network
 * errors); [responseBody] holds the raw error body for logging — never show it to users.
 * [message] is safe to show to the user.
 */
open class DriveException(
    message: String,
    val statusCode: Int = 0,
    val responseBody: String? = null,
    cause: Throwable? = null
) : Exception(message, cause)

/** No export file exists in the user's Drive yet. */
class ExportNotFoundException :
    DriveException("No Dreamlife export found in this Drive account", 404)

/**
 * Minimal Google Drive API v3 client for the app's export file, using the REST
 * endpoint directly with an OAuth2 access token (drive.file scope — only files
 * created by this app are visible).
 *
 * The export is stored as a single file named [EXPORT_FILE_NAME]: upload overwrites
 * the most recently modified matching file when present, otherwise creates it first.
 * [baseUrl] is injectable so tests can point at a MockWebServer.
 */
class DriveClient(
    http: OkHttpClient? = null,
    baseUrl: String = DEFAULT_BASE_URL,
    private val gson: Gson = Gson()
) {

    private val http = http ?: OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val baseUrl = baseUrl.trimEnd('/')

    companion object {
        const val DEFAULT_BASE_URL = "https://www.googleapis.com"
        const val EXPORT_FILE_NAME = "dreamlife-export.json"

        /** Reject downloads larger than this to avoid OOM on crafted/huge files. */
        const val MAX_EXPORT_BYTES = 5L * 1024 * 1024
        const val HTTP_PAYLOAD_TOO_LARGE = 413

        private val JSON = "application/json".toMediaType()
    }

    private data class FileInfo(val id: String, val name: String? = null)
    private data class FileListResponse(val files: List<FileInfo>? = null)
    private data class CreateFileRequest(val name: String, val mimeType: String)
    private data class CreateFileResponse(val id: String)

    /** Uploads [json] as the export file, creating or overwriting it. */
    suspend fun uploadExport(accessToken: String, json: String) {
        val fileId = findExportFileId(accessToken) ?: createExportFile(accessToken)
        val url = "$baseUrl/upload/drive/v3/files/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("uploadType", "media")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .patch(json.toRequestBody(JSON))
            .build()
        execute(request, "upload export")
    }

    /** Downloads and returns the export file content (capped at [MAX_EXPORT_BYTES]). */
    suspend fun downloadExport(accessToken: String): String {
        val fileId = findExportFileId(accessToken) ?: throw ExportNotFoundException()
        val url = "$baseUrl/drive/v3/files/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return execute(request, "download export", MAX_EXPORT_BYTES)
    }

    private suspend fun findExportFileId(accessToken: String): String? {
        val url = driveFilesUrl().newBuilder()
            .addQueryParameter("q", "name='$EXPORT_FILE_NAME' and trashed=false")
            .addQueryParameter("spaces", "drive")
            .addQueryParameter("orderBy", "modifiedTime desc")
            .addQueryParameter("fields", "files(id,name)")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val response = execute(request, "list exports")
        return gson.fromJson(response, FileListResponse::class.java)?.files?.firstOrNull()?.id
    }

    private suspend fun createExportFile(accessToken: String): String {
        val metadata = gson.toJson(CreateFileRequest(EXPORT_FILE_NAME, "application/json"))
        val request = Request.Builder()
            .url(driveFilesUrl())
            .header("Authorization", "Bearer $accessToken")
            .post(metadata.toRequestBody(JSON))
            .build()
        val response = execute(request, "create export file")
        return gson.fromJson(response, CreateFileResponse::class.java)?.id
            ?: throw DriveException("Drive did not return a file id on create")
    }

    private fun driveFilesUrl(): HttpUrl =
        "$baseUrl/drive/v3/files".toHttpUrl()

    /**
     * Enqueues the request and awaits the response on [Dispatchers.IO]; cancelling the
     * coroutine cancels the in-flight call. Failures map to [DriveException] with a
     * user-safe message; the raw error body is kept in [DriveException.responseBody]
     * for logging only.
     */
    private suspend fun execute(
        request: Request,
        operation: String,
        maxResponseBytes: Long = Long.MAX_VALUE
    ): String = withContext(Dispatchers.IO) {
        val call = http.newCall(request)
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(
                            DriveException("Drive $operation failed: network error", cause = e)
                        )
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        val declaredSize = res.header("Content-Length")?.toLongOrNull()
                        if (declaredSize != null && declaredSize > maxResponseBytes) {
                            if (continuation.isActive) {
                                continuation.resumeWithException(
                                    DriveException("Drive $operation failed: response too large", HTTP_PAYLOAD_TOO_LARGE)
                                )
                            }
                            return@use
                        }
                        val body = res.body?.string().orEmpty()
                        if (body.length > maxResponseBytes) {
                            if (continuation.isActive) {
                                continuation.resumeWithException(
                                    DriveException("Drive $operation failed: response too large", HTTP_PAYLOAD_TOO_LARGE)
                                )
                            }
                        } else if (!res.isSuccessful) {
                            if (continuation.isActive) {
                                continuation.resumeWithException(
                                    DriveException(
                                        "Drive $operation failed (HTTP ${res.code})",
                                        res.code,
                                        body
                                    )
                                )
                            }
                        } else if (continuation.isActive) {
                            continuation.resume(body)
                        }
                    }
                }
            })
        }
    }
}
