package com.elvora.farmmanager.data.cloud

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class DriveBackupFile(
    val id: String,
    val name: String,
    val modifiedTime: String = "",
    val sizeBytes: Long = 0L,
)

private data class DriveListResponse(
    val files: List<DriveFileDto> = emptyList(),
)

private data class DriveFileDto(
    val id: String = "",
    val name: String = "",
    @SerializedName("modifiedTime") val modifiedTime: String = "",
    val size: String? = null,
)

/**
 * Lightweight Google Drive v3 REST client scoped exclusively to the hidden appDataFolder.
 * Zero heavy google-api-services-drive / Guava dependencies.
 */
object GoogleDriveBackupClient {
    private val gson = Gson()
    internal var apiBaseUrl: String = "https://www.googleapis.com"

    suspend fun listBackups(accessToken: String): Result<List<DriveBackupFile>> = withContext(Dispatchers.IO) {
        try {
            val query = URLEncoder.encode("name contains 'elvora_backup' and trashed = false", "UTF-8")
            val fields = URLEncoder.encode("files(id,name,modifiedTime,size)", "UTF-8")
            val orderBy = URLEncoder.encode("modifiedTime desc", "UTF-8")
            val url = URL("$apiBaseUrl/drive/v3/files?spaces=appDataFolder&q=$query&fields=$fields&orderBy=$orderBy")

            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            val code = conn.responseCode
            val body = readResponse(conn, code)
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Drive list failed (HTTP $code): ${body.take(180)}"))
            }
            val parsed = gson.fromJson(body, DriveListResponse::class.java) ?: DriveListResponse()
            Result.success(
                parsed.files.map {
                    DriveBackupFile(
                        id = it.id,
                        name = it.name,
                        modifiedTime = it.modifiedTime,
                        sizeBytes = it.size?.toLongOrNull() ?: 0L,
                    )
                },
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadBackup(
        accessToken: String,
        fileName: String,
        jsonContent: String,
    ): Result<DriveBackupFile> = withContext(Dispatchers.IO) {
        try {
            val boundary = "ElvoraBoundary_${System.currentTimeMillis()}"
            val payloadBytes = buildMultipartBody(boundary, fileName, jsonContent)
            val url = URL("$apiBaseUrl/upload/drive/v3/files?uploadType=multipart&fields=id,name,modifiedTime,size")

            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $accessToken")
                setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
                setFixedLengthStreamingMode(payloadBytes.size)
            }
            conn.outputStream.use { it.write(payloadBytes) }

            val code = conn.responseCode
            val body = readResponse(conn, code)
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Drive upload failed (HTTP $code): ${body.take(180)}"))
            }
            val dto = gson.fromJson(body, DriveFileDto::class.java)
            Result.success(
                DriveBackupFile(
                    id = dto.id,
                    name = dto.name.ifBlank { fileName },
                    modifiedTime = dto.modifiedTime,
                    sizeBytes = dto.size?.toLongOrNull() ?: jsonContent.toByteArray(Charsets.UTF_8).size.toLong(),
                ),
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadBackupJson(accessToken: String, fileId: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = URL("$apiBaseUrl/drive/v3/files/${URLEncoder.encode(fileId, "UTF-8")}?alt=media")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            val code = conn.responseCode
            val body = readResponse(conn, code)
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Drive download failed (HTTP $code): ${body.take(180)}"))
            }
            Result.success(body)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteBackup(accessToken: String, fileId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val url = URL("$apiBaseUrl/drive/v3/files/${URLEncoder.encode(fileId, "UTF-8")}")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            val code = conn.responseCode
            if (code !in 200..299 && code != 204) {
                val body = readResponse(conn, code)
                return@withContext Result.failure(IllegalStateException("Drive delete failed (HTTP $code): ${body.take(180)}"))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun buildMultipartBody(
        boundary: String,
        fileName: String,
        jsonContent: String,
    ): ByteArray {
        val metadata = gson.toJson(
            mapOf(
                "name" to fileName,
                "parents" to listOf("appDataFolder"),
                "mimeType" to "application/json",
            ),
        )
        val out = ByteArrayOutputStream()
        val head = buildString {
            append("--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadata)
            append("\r\n--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(jsonContent)
            append("\r\n--$boundary--\r\n")
        }
        out.write(head.toByteArray(Charsets.UTF_8))
        return out.toByteArray()
    }

    private fun readResponse(conn: HttpURLConnection, code: Int): String {
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        return stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
    }
}
