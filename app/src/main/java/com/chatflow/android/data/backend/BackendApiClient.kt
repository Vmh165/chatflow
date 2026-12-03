package com.chatflow.android.data.backend

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class BackendApiClient(
    baseUrl: String,
    accessToken: () -> String?,
    client: OkHttpClient = OkHttpClient(),
    private val onUnauthorized: (() -> Unit)? = null,
) {
    private val base: HttpUrl = baseUrl.toHttpUrl()
    private val client = client.newBuilder()
        .addInterceptor(AuthInterceptor(accessToken))
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(35, TimeUnit.SECONDS)
        .build()

    constructor(baseUrl: String, sessions: BackendSessionStore, onUnauthorized: (() -> Unit)? = null) :
        this(baseUrl, sessions::accessToken, onUnauthorized = onUnauthorized)

    fun get(path: String, query: Map<String, String?> = emptyMap()): JSONObject = execute("GET", path, query, null)
    fun post(path: String, json: JSONObject): JSONObject = execute("POST", path, emptyMap(), json)
    fun post(path: String): JSONObject = execute("POST", path, emptyMap(), null)
    fun patch(path: String, json: JSONObject): JSONObject = execute("PATCH", path, emptyMap(), json)
    fun delete(path: String): JSONObject = execute("DELETE", path, emptyMap(), null)

    fun patchMultipart(path: String, fieldName: String, fileName: String, mediaType: String, bytes: ByteArray) {
        require(fieldName.isNotBlank() && fileName.isNotBlank() && bytes.isNotEmpty())
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(fieldName, fileName, bytes.toRequestBody(mediaType.toMediaType()))
            .build()
        val request = Request.Builder()
            .url(buildUrl(path, emptyMap()))
            .header("Accept", "application/json")
            .patch(body)
            .build()
        executeRaw(request)
    }

    fun postMultipart(
        path: String,
        fieldName: String,
        fileName: String,
        mediaType: String,
        bytes: ByteArray,
        formFields: Map<String, String> = emptyMap(),
    ): JSONObject {
        require(fieldName.isNotBlank() && fileName.isNotBlank() && bytes.isNotEmpty())
        val builder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(fieldName, fileName, bytes.toRequestBody(mediaType.toMediaType()))
        formFields.forEach { (key, value) ->
            builder.addFormDataPart(key, value)
        }
        val request = Request.Builder()
            .url(buildUrl(path, emptyMap()))
            .header("Accept", "application/json")
            .post(builder.build())
            .build()
        val payload = executeRaw(request).bytes.toString(Charsets.UTF_8)
        return parseObjectOrNull(payload) ?: JSONObject()
    }

    fun getBytes(path: String): BackendBinaryResponse {
        val request = Request.Builder()
            .url(buildUrl(path, emptyMap()))
            .header("Accept", "*/*")
            .get()
            .build()
        return executeRaw(request, MAX_BINARY_RESPONSE_BYTES)
    }

    fun getBytesFromSameOriginUrl(resourceUrl: String, expectedPathPrefix: List<String> = emptyList()): BackendBinaryResponse {
        val resolved = base.resolve(resourceUrl)
            ?: throw BackendContractException("Backend avatar URL is invalid.")
        if (resolved.scheme != base.scheme || resolved.host != base.host || resolved.port != base.port ||
            resolved.username.isNotEmpty() || resolved.password.isNotEmpty()
        ) {
            throw BackendContractException("Backend avatar URL does not match the configured API host.")
        }
        val segments = resolved.pathSegments
        if (expectedPathPrefix.isNotEmpty()) {
            val matchesPrefix = segments.size >= expectedPathPrefix.size && segments.take(expectedPathPrefix.size) == expectedPathPrefix
            val isKnownResource = segments.firstOrNull() in setOf("api", "uploads", "static", "attachments", "files")
            if (!matchesPrefix && !isKnownResource) {
                throw BackendContractException("Backend avatar URL does not match the authenticated avatar route.")
            }
        }
        val request = Request.Builder()
            .url(resolved)
            .header("Accept", "image/jpeg,image/png,image/gif,image/webp,*/*")
            .get()
            .build()
        return executeRaw(request, MAX_BINARY_RESPONSE_BYTES)
    }

    /**
     * Authenticated download of attachments/files from the backend with Bearer token.
     */
    fun getAttachmentBytes(resourceUrl: String): BackendBinaryResponse {
        val resolved = base.resolve(resourceUrl)
            ?: throw BackendContractException("Backend resource URL is invalid.")
        if (resolved.scheme != base.scheme || resolved.host != base.host || resolved.port != base.port) {
            throw BackendContractException("Backend resource URL does not match the configured API host.")
        }
        val request = Request.Builder()
            .url(resolved)
            .get()
            .build()
        return executeRaw(request)
    }

    private fun execute(method: String, path: String, query: Map<String, String?>, json: JSONObject?): JSONObject {
        val body = json?.toString()?.toRequestBody(JSON_MEDIA_TYPE)
        val requestBody = when {
            method == "GET" || method == "DELETE" -> null
            body != null -> body
            else -> ByteArray(0).toRequestBody()
        }
        val request = Request.Builder()
            .url(buildUrl(path, query))
            .header("Accept", "application/json")
            .apply { if (body != null) header("Content-Type", "application/json") }
            .method(method, requestBody)
            .build()

        val payload = executeRaw(request).bytes.toString(Charsets.UTF_8)
        return parseObjectOrNull(payload) ?: throw BackendContractException("Backend response must be a JSON object.")
    }

    private fun buildUrl(path: String, query: Map<String, String?>): HttpUrl {
        val pathPart = path.substringBefore('?').trim('/')
        val queryPart = if (path.contains('?')) path.substringAfter('?') else null
        val urlBuilder = base.newBuilder().addPathSegments(pathPart)
        if (queryPart != null) {
            queryPart.split('&').forEach { param ->
                val eqIdx = param.indexOf('=')
                if (eqIdx > 0) {
                    val k = param.substring(0, eqIdx)
                    val v = param.substring(eqIdx + 1)
                    urlBuilder.addQueryParameter(k, v)
                } else if (param.isNotBlank()) {
                    urlBuilder.addQueryParameter(param, "")
                }
            }
        }
        query.forEach { (key, value) -> if (value != null) urlBuilder.addQueryParameter(key, value) }
        return urlBuilder.build()
    }

    private fun executeRaw(request: Request, maxResponseBytes: Int? = null): BackendBinaryResponse {
        try {
            android.util.Log.d("ChatFlowApi", "--> ${request.method} ${request.url}")
            client.newCall(request).execute().use { response ->
                android.util.Log.d("ChatFlowApi", "<-- [${response.code}] ${request.method} ${request.url}")
                val body = response.body
                val bytes = if (body == null) byteArrayOf() else if (maxResponseBytes == null) body.bytes() else {
                    val output = ByteArrayOutputStream()
                    val input = body.byteStream()
                    val buffer = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > maxResponseBytes) {
                            throw BackendContractException("Backend binary response exceeds the allowed size.")
                        }
                        output.write(buffer, 0, read)
                    }
                    output.toByteArray()
                }
                if (!response.isSuccessful) {
                    if (response.code == 401) {
                        onUnauthorized?.invoke()
                    }
                    val errorPayload = bytes.toString(Charsets.UTF_8)
                    android.util.Log.e("ChatFlowApi", "<-- FAIL [${response.code}] ${request.url} body=$errorPayload")
                    val error = parseError(errorPayload)
                    throw BackendAuthException(
                        code = error?.optString("code")?.takeIf { it.isNotBlank() && it != "null" } ?: "HTTP_${response.code}",
                        httpStatus = response.code,
                        message = error?.optString("message")?.takeIf { it.isNotBlank() && it != "null" }
                            ?: "Backend request failed with HTTP ${response.code}.",
                        kind = BackendErrorKind.fromStatus(response.code),
                    )
                }
                return BackendBinaryResponse(bytes, body?.contentType()?.toString())
            }
        } catch (failure: BackendAuthException) {
            throw failure
        } catch (failure: BackendContractException) {
            throw failure
        } catch (failure: IOException) {
            throw BackendNetworkException(failure)
        }
    }

    private fun parseObjectOrNull(payload: String): JSONObject? =
        try { if (payload.isBlank()) JSONObject() else JSONObject(payload) } catch (_: Exception) { null }

    private fun parseError(payload: String): JSONObject? = parseObjectOrNull(payload)

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val MAX_BINARY_RESPONSE_BYTES = 5 * 1024 * 1024
    }
}

internal data class BackendBinaryResponse(val bytes: ByteArray, val contentType: String?)

enum class BackendErrorKind {
    AUTHENTICATION, NOT_FOUND, RATE_LIMIT, VALIDATION, BUSINESS, HTTP;

    companion object {
        fun fromStatus(status: Int) = when (status) {
            401, 403 -> AUTHENTICATION
            404 -> NOT_FOUND
            409 -> BUSINESS
            400, 422 -> VALIDATION
            429 -> RATE_LIMIT
            else -> HTTP
        }
    }
}

class BackendAuthException(
    val code: String,
    val httpStatus: Int,
    message: String,
    val kind: BackendErrorKind = BackendErrorKind.fromStatus(httpStatus),
) : IOException(message)

class BackendNetworkException(cause: IOException) : IOException("Không thể kết nối backend.", cause)

class BackendContractException(message: String) : IOException(message)
