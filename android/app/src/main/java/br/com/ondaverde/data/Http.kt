package br.com.ondaverde.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

object Http {
    val json = Json { ignoreUnknownKeys = true }
    private val JSON_TYPE = "application/json".toMediaType()

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun get(url: String): JsonElement = call(Request.Builder().url(url).build())

    suspend fun post(url: String, body: String): JsonElement =
        call(Request.Builder().url(url).post(body.toRequestBody(JSON_TYPE)).build())

    private suspend fun call(req: Request): JsonElement = withContext(Dispatchers.IO) {
        client.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}: ${text.take(200)}")
            json.parseToJsonElement(text)
        }
    }
}

// Atalhos para navegar em JSON sem criar dezenas de classes.
internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
internal val JsonElement?.str: String? get() = (this as? JsonPrimitive)?.contentOrNull
internal val JsonElement?.dbl: Double? get() = (this as? JsonPrimitive)?.doubleOrNull
internal val JsonElement?.obj: JsonObject? get() = this as? JsonObject
