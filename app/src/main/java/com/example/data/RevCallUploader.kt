package com.example.data

import android.content.Context
import android.net.Uri
import com.example.model.RevCallEndpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class UploadResult {
    data class Success(
        val responseCode: Int,
        val message: String,
        val isLostRevenue: Boolean = false,
        val summary: String = "",
        val followUpMessage: String = ""
    ) : UploadResult()

    data class Ignored(val responseCode: Int, val reason: String) : UploadResult()
    data class RetryableError(val responseCode: Int?, val errorMessage: String) : UploadResult()
    data class FatalError(val responseCode: Int?, val errorMessage: String) : UploadResult()
}

sealed class AgentTelemetryResult {
    data class Sent(val responseCode: Int) : AgentTelemetryResult()
    data class RetryableFailure(val responseCode: Int?, val errorMessage: String) : AgentTelemetryResult()
    data class FatalFailure(val responseCode: Int?, val errorMessage: String) : AgentTelemetryResult()
}

class RevCallUploader(private val context: Context) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val telemetryClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    suspend fun uploadFromSource(
        serverUrl: String,
        apiKey: String,
        deviceId: String,
        companyName: String,
        managerName: String = "",
        phone: String,
        contactName: String = "",
        sourceUriOrPath: String,
        isContentUri: Boolean,
        fileName: String,
        mimeType: String,
        expectedSize: Long
    ): UploadResult = withContext(Dispatchers.IO) {
        val trimmedUrl = serverUrl.trim()
        if (!trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) {
            return@withContext UploadResult.FatalError(null, "Некорректный URL сервера")
        }

        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext UploadResult.FatalError(null, "API-ключ не указан в настройках")
        }

        val resolvedMime = AudioFolderScanner.resolveMimeType(fileName, mimeType)
        val mediaType = resolvedMime.toMediaTypeOrNull() ?: "audio/mp4".toMediaTypeOrNull()

        var tempStagedFile: File? = null
        try {
            val fileToUpload: File = if (isContentUri) {
                val uri = Uri.parse(sourceUriOrPath)
                val staged = File.createTempFile("revcall_upload_", ".audio", context.cacheDir)
                tempStagedFile = staged
                val openedStream = runCatching {
                    context.contentResolver.openInputStream(uri)
                }.getOrNull() ?: return@withContext UploadResult.FatalError(
                    null,
                    "Нет доступа к файлу: $fileName"
                )
                openedStream.use { input ->
                    staged.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                if (!staged.exists() || staged.length() == 0L) {
                    return@withContext UploadResult.FatalError(
                        null,
                        "Файл пуст или ещё записывается: $fileName"
                    )
                }
                staged
            } else {
                val localFile = File(
                    if (sourceUriOrPath.startsWith("file://")) {
                        Uri.parse(sourceUriOrPath).path.orEmpty()
                    } else {
                        sourceUriOrPath
                    }
                )
                if (!localFile.exists() || !localFile.canRead() || localFile.length() == 0L) {
                    return@withContext UploadResult.FatalError(
                        null,
                        "Файл недоступен или пуст: $fileName"
                    )
                }
                localFile
            }

            executeMultipartRequest(
                serverUrl = trimmedUrl,
                apiKey = trimmedKey,
                deviceId = deviceId.trim(),
                companyName = companyName.trim(),
                managerName = managerName.trim(),
                phone = phone.trim(),
                contactName = contactName.trim(),
                fileName = fileName,
                fileRequestBody = fileToUpload.asRequestBody(mediaType)
            )
        } finally {
            runCatching { tempStagedFile?.delete() }
        }
    }

    suspend fun sendAgentStatus(
        uploadServerUrl: String,
        apiKey: String,
        deviceId: String,
        companyName: String,
        managerName: String,
        event: String
    ): AgentTelemetryResult = withContext(Dispatchers.IO) {
        val statusUrl = RevCallEndpoints.resolveAgentStatusUrl(uploadServerUrl)
        val payload = JSONObject().apply {
            put("device_id", deviceId.trim())
            put("company_name", companyName.trim())
            put("manager_name", managerName.trim())
            put("event", event.trim())
        }
        executeTelemetryJsonPost(
            targetUrl = statusUrl,
            apiKey = apiKey.trim(),
            payload = payload
        )
    }

    suspend fun sendAgentHeartbeat(
        uploadServerUrl: String,
        apiKey: String,
        deviceId: String,
        companyName: String,
        managerName: String
    ): AgentTelemetryResult = withContext(Dispatchers.IO) {
        val heartbeatUrl = RevCallEndpoints.resolveAgentHeartbeatUrl(uploadServerUrl)
        val payload = JSONObject().apply {
            put("device_id", deviceId.trim())
            put("company_name", companyName.trim())
            put("manager_name", managerName.trim())
        }
        executeTelemetryJsonPost(
            targetUrl = heartbeatUrl,
            apiKey = apiKey.trim(),
            payload = payload
        )
    }

    private fun executeTelemetryJsonPost(
        targetUrl: String,
        apiKey: String,
        payload: JSONObject
    ): AgentTelemetryResult {
        return try {
            val requestBody = payload.toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())

            val requestBuilder = Request.Builder()
                .url(targetUrl)
                .post(requestBody)

            if (apiKey.isNotEmpty()) {
                requestBuilder
                    .addHeader("x-api-key", apiKey)
                    .addHeader("Authorization", "Bearer $apiKey")
            }

            telemetryClient.newCall(requestBuilder.build()).execute().use { response ->
                val code = response.code
                if (response.isSuccessful) {
                    AgentTelemetryResult.Sent(code)
                } else if (code == 408 || code == 429 || code in 500..599) {
                    AgentTelemetryResult.RetryableFailure(code, "HTTP $code")
                } else {
                    AgentTelemetryResult.FatalFailure(code, "HTTP $code")
                }
            }
        } catch (e: IOException) {
            AgentTelemetryResult.RetryableFailure(null, e.localizedMessage ?: "Network error")
        } catch (e: Exception) {
            AgentTelemetryResult.FatalFailure(null, e.localizedMessage ?: "Request failed")
        }
    }

    private fun executeMultipartRequest(
        serverUrl: String,
        apiKey: String,
        deviceId: String,
        companyName: String,
        managerName: String,
        phone: String,
        contactName: String,
        fileName: String,
        fileRequestBody: RequestBody
    ): UploadResult {
        return try {
            val multipartBuilder = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", fileName, fileRequestBody)
                .addFormDataPart("api_key", apiKey)

            if (deviceId.isNotBlank()) {
                multipartBuilder.addFormDataPart("device_id", deviceId)
            }
            if (companyName.isNotBlank()) {
                multipartBuilder.addFormDataPart("company_name", companyName)
            }
            if (managerName.isNotBlank()) {
                multipartBuilder.addFormDataPart("manager_name", managerName)
            }
            if (phone.isNotBlank()) {
                multipartBuilder.addFormDataPart("phone", phone)
                multipartBuilder.addFormDataPart("phone_number", phone)
            }
            if (contactName.isNotBlank()) {
                multipartBuilder.addFormDataPart("contact_name", contactName)
            }

            val request = Request.Builder()
                .url(serverUrl)
                .addHeader("x-api-key", apiKey)
                .addHeader("Authorization", "Bearer $apiKey")
                .post(multipartBuilder.build())
                .build()

            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty().trim()
                parseServerResponse(
                    statusCode = response.code,
                    isOk = response.isSuccessful,
                    statusMessage = response.message,
                    rawText = text
                )
            }
        } catch (e: IOException) {
            val msg = e.localizedMessage?.take(120) ?: "Нет соединения с сервером"
            UploadResult.RetryableError(null, "Ошибка сети: $msg")
        } catch (e: Exception) {
            val msg = e.localizedMessage?.take(120) ?: "Ошибка отправки"
            UploadResult.FatalError(null, msg)
        }
    }

    companion object {
        internal fun parseServerResponse(
            statusCode: Int,
            isOk: Boolean,
            statusMessage: String,
            rawText: String
        ): UploadResult {
            val trimmed = rawText.trim()
            val parsedJson: JSONObject? = if (trimmed.isNotEmpty()) {
                try {
                    JSONTokener(trimmed).nextValue() as? JSONObject
                } catch (_: JSONException) {
                    null
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }

            if (isOk) {
                val isMarkedIgnored = parsedJson != null && (
                    parsedJson.optBoolean("ignored", false) ||
                        (parsedJson.has("is_business_call") && !parsedJson.optBoolean("is_business_call", true))
                    )
                if (isMarkedIgnored && parsedJson != null) {
                    val reason = parsedJson.optString("reason").takeIf { it.isNotBlank() }
                        ?: parsedJson.optString("ignore_reason").takeIf { it.isNotBlank() }
                        ?: "Не относится к работе компании"
                    return UploadResult.Ignored(
                        responseCode = statusCode,
                        reason = reason.take(120)
                    )
                }
                val isLostRevenue = parsedJson?.optBoolean("is_lost_revenue", false) ?: false
                val summary = parsedJson?.optString("summary").orEmpty().trim()
                val followUpMessage = parsedJson?.optString("follow_up_message").orEmpty().trim()
                return UploadResult.Success(
                    responseCode = statusCode,
                    message = "Рабочий • Оценен ИИ",
                    isLostRevenue = isLostRevenue,
                    summary = summary,
                    followUpMessage = followUpMessage
                )
            }

            return when (statusCode) {
                401 -> UploadResult.FatalError(
                    responseCode = 401,
                    errorMessage = "Неверный API-ключ или аккаунт отключен"
                )
                402 -> UploadResult.FatalError(
                    responseCode = 402,
                    errorMessage = "Лимит звонков по тарифу исчерпан"
                )
                429, 500, 503 -> {
                    val detail = extractDetail(parsedJson, trimmed, statusMessage)
                    UploadResult.RetryableError(
                        responseCode = statusCode,
                        errorMessage = "Сервер $statusCode (повтор): $detail"
                    )
                }
                else -> {
                    val detail = extractDetail(parsedJson, trimmed, statusMessage)
                    UploadResult.FatalError(
                        responseCode = statusCode,
                        errorMessage = "HTTP $statusCode: $detail"
                    )
                }
            }
        }

        private fun extractDetail(
            parsedJson: JSONObject?,
            trimmedText: String,
            statusMessage: String
        ): String {
            if (parsedJson != null) {
                val jsonError = parsedJson.optString("error").takeIf { it.isNotBlank() }
                    ?: parsedJson.optString("message").takeIf { it.isNotBlank() }
                if (jsonError != null) return jsonError.take(120)
            }
            return trimmedText.take(120).ifEmpty { statusMessage.ifBlank { "Ошибка сервера" } }
        }
    }
}
