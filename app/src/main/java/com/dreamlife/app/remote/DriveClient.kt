package com.dreamlife.app.remote

import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** Thrown when a Drive request fails. [statusCode] is the HTTP status, if any. */
class DriveException(message: String, val statusCode: Int = 0, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * Minimal Google Drive API v3 client for the app's export file, using the REST
 * endpoint directly with an OAuth2 access token (drive.file scope — only files
 * created by this app are visible).
 *
 * The export is stored as a single file named [EXPORT_FILE_NAME]: upload overwrites
 * the existing file in place when present, otherwise creates it first.
 * [baseUrl] is injectable so tests can point at a MockWebServer.
 */
class DriveClient(
    private val http: OkHttpClient = OkHttpClient(),
    baseUrl: String = DEFAULT_BASE_URL,
    private val gson: Gson = Gson()
) {

    private val baseUrl = baseUrl.trimEnd('/')

    companion object {
        const val DEFAULT_BASE_URL = "https://www.googleapis.com"
        const val EXPORT_FILE_NAME = "dreamlife-export.json"
        private val JSON = "application/json".toMediaType()
    }

    private data class FileInfo(val id: String, val name: String? = null)
    private data class FileListResponse(val files: List<FileInfo>? = null)
    private data class CreateFileRequest(val name: String, val mimeType: String)
    private data class CreateFileResponse(val id: String)

    /** Uploads [json] as the export file, creating or overwriting it. */
    suspend fun uploadExport(accessToken: String, json: String) = withContext(Dispatchers.IO) {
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

    /** Downloads and returns the export file content. */
    suspend fun downloadExport(accessToken: String): String = withContext(Dispatchers.IO) {
        val fileId = findExportFileId(accessToken)
            ?: throw DriveException("No Dreamlife export found in this Drive account", 404)
        val url = "$baseUrl/drive/v3/files/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        execute(request, "download export")
    }

    private fun findExportFileId(accessToken: String): String? {
        val url = driveFilesUrl().newBuilder()
            .addQueryParameter("q", "name='$EXPORT_FILE_NAME' and trashed=false")
            .addQueryParameter("spaces", "drive")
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

    private fun createExportFile(accessToken: String): String {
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

    /** Executes the request and returns the response body, mapping failures to [DriveException]. */
    private fun execute(request: Request, operation: String): String {
        try {
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw DriveException(
                        "Drive $operation failed (HTTP ${response.code}): ${body.take(200)}",
                        response.code
                    )
                }
                return body
            }
        } catch (e: IOException) {
            throw DriveException("Drive $operation failed: network error", cause = e)
        }
    }
}
