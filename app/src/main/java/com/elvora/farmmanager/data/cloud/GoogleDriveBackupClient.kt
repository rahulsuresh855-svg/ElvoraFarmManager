package com.elvora.farmmanager.data.cloud

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class DriveBackupFile(
    val id: String,
    val name: String,
    val modifiedTime: String = "",
    val sizeBytes: Long = 0L,
)

private data class DriveListResponse(
    @SerializedName("files") val files: List<DriveFileDto>? = null,
    @SerializedName("nextPageToken") val nextPageToken: String? = null,
)

private data class DriveFileDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("modifiedTime") val modifiedTime: String? = null,
    @SerializedName("size") val size: String? = null,
)

class DriveUnauthorizedException(message: String) : IllegalStateException(message)

/**
 * Lightweight Google Drive v3 REST client scoped exclusively to the hidden appDataFolder.
 * Zero heavy google-api-services-drive / Guava dependencies.
 */
object GoogleDriveBackupClient {
    private val gson = Gson()
    internal var apiBaseUrl: String = "https://www.googleapis.com"
    private const val MAX_LIST_PAGES = 5

    suspend fun listBackups(accessToken: String): Result<List<DriveBackupFile>> = withContext(Dispatchers.IO) {
        val allFiles = mutableListOf<DriveBackupFile>()
        var pageToken: String? = null
        var pagesFetched = 0

        try {
            val query = URLEncoder.encode("name contains 'elvora_backup' and trashed = false", "UTF-8")
            val fields = URLEncoder.encode("nextPageToken,files(id,name,modifiedTime,size)", "UTF-8")
            val orderBy = URLEncoder.encode("modifiedTime desc", "UTF-8")

            do {
                var conn: HttpURLConnection? = null
                try {
                    val tokenParam = pageToken?.takeIf { it.isNotBlank() }?.let {
                        "&pageToken=${URLEncoder.encode(it, "UTF-8")}"
                    }.orEmpty()
                    val url = URL(
                        "$apiBaseUrl/drive/v3/files?spaces=appDataFolder&pageSize=100" +
                            "&q=$query&fields=$fields&orderBy=$orderBy$tokenParam",
                    )

                    conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 15_000
                        readTimeout = 20_000
                        setRequestProperty("Authorization", "Bearer $accessToken")
                    }
                    val code = conn.responseCode
                    val body = readResponse(conn, code)
                    if (code !in 200..299) {
                        return@withContext Result.failure(toHttpException("Drive list failed", code, body))
                    }
                    val parsed = gson.fromJson(body, DriveListResponse::class.java) ?: DriveListResponse()
                    parsed.files.orEmpty().forEach { dto ->
                        val id = dto.id.orEmpty()
                        if (id.isNotBlank()) {
                            allFiles += DriveBackupFile(
                                id = id,
                                name = dto.name.orEmpty(),
                                modifiedTime = dto.modifiedTime.orEmpty(),
                                sizeBytes = dto.size?.toLongOrNull() ?: 0L,
                            )
                        }
                    }
                    pageToken = parsed.nextPageToken
                    pagesFetched++
                } finally {
                    conn?.disconnect()
                }
            } while (!pageToken.isNullOrBlank() && pagesFetched < MAX_LIST_PAGES)

            Result.success(allFiles)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadBackup(
        accessToken: String,
        fileName: String,
        jsonContent: String,
    ): Result<DriveBackupFile> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val boundary = "ElvoraBoundary_${UUID.randomUUID()}"
            val jsonBytes = jsonContent.toByteArray(Charsets.UTF_8)
            val url = URL("$apiBaseUrl/upload/drive/v3/files?uploadType=multipart&fields=id,name,modifiedTime,size")

            val metadataHeader = (
                "--$boundary\r\n" +
                    "Content-Type: application/json; charset=UTF-8\r\n\r\n" +
                    buildMetadataJson(fileName) +
                    "\r\n--$boundary\r\n" +
                    "Content-Type: application/json; charset=UTF-8\r\n\r\n"
                ).toByteArray(Charsets.UTF_8)
            val footer = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
            val totalLength = metadataHeader.size.toLong() + jsonBytes.size.toLong() + footer.size.toLong()

            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $accessToken")
                setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
                setFixedLengthStreamingMode(totalLength)
            }
            conn.outputStream.use { out ->
                out.write(metadataHeader)
                out.write(jsonBytes)
                out.write(footer)
            }

            val code = conn.responseCode
            val body = readResponse(conn, code)
            if (code !in 200..299) {
                return@withContext Result.failure(toHttpException("Drive upload failed", code, body))
            }
            val dto = gson.fromJson(body, DriveFileDto::class.java) ?: DriveFileDto()
            Result.success(
                DriveBackupFile(
                    id = dto.id.orEmpty(),
                    name = dto.name?.takeIf { it.isNotBlank() } ?: fileName,
                    modifiedTime = dto.modifiedTime.orEmpty(),
                    sizeBytes = dto.size?.toLongOrNull() ?: jsonBytes.size.toLong(),
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadBackupJson(accessToken: String, fileId: String): Result<String> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL("$apiBaseUrl/drive/v3/files/${URLEncoder.encode(fileId, "UTF-8")}?alt=media")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            val code = conn.responseCode
            val body = readResponse(conn, code)
            if (code !in 200..299) {
                return@withContext Result.failure(toHttpException("Drive download failed", code, body))
            }
            Result.success(body)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun deleteBackup(accessToken: String, fileId: String): Result<Unit> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL("$apiBaseUrl/drive/v3/files/${URLEncoder.encode(fileId, "UTF-8")}")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            val code = conn.responseCode
            if (code !in 200..299 && code != 204) {
                val body = readResponse(conn, code)
                return@withContext Result.failure(toHttpException("Drive delete failed", code, body))
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun buildMetadataJson(fileName: String): String = gson.toJson(
        mapOf(
            "name" to fileName,
            "parents" to listOf("appDataFolder"),
            "mimeType" to "application/json",
        ),
    )

    internal fun buildMultipartBody(
        boundary: String,
        fileName: String,
        jsonContent: String,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        writeMultipartBody(out, boundary, fileName, jsonContent)
        return out.toByteArray()
    }

    internal fun writeMultipartBody(
        out: OutputStream,
        boundary: String,
        fileName: String,
        jsonContent: String,
    ) {
        val head = "--$boundary\r\n" +
            "Content-Type: application/json; charset=UTF-8\r\n\r\n" +
            buildMetadataJson(fileName) +
            "\r\n--$boundary\r\n" +
            "Content-Type: application/json; charset=UTF-8\r\n\r\n"
        out.write(head.toByteArray(Charsets.UTF_8))
        out.write(jsonContent.toByteArray(Charsets.UTF_8))
        out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
    }

    private fun toHttpException(prefix: String, code: Int, body: String): Exception =
        if (code == 401) {
            DriveUnauthorizedException("Google Drive authorization expired. Reauthorizing your Google account...")
        } else {
            IllegalStateException("$prefix (HTTP $code): ${body.take(180)}")
        }

    private fun readResponse(conn: HttpURLConnection, code: Int): String {
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        return stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
    }
}
