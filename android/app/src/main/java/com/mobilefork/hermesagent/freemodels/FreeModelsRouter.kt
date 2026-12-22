package com.mobilefork.hermesagent.freemodels

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.data.HermesNetworkPolicy
import com.mobilefork.hermesagent.privacy.RemoteProcessingConsentStore
import com.mobilefork.hermesagent.privacy.RemoteProcessingTarget
import com.mobilefork.hermesagent.ui.i18n.FreeWords
import fi.iki.elonen.NanoHTTPD
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Where a chat finds its provider: the base URL it is given, and the model to name. */
data class RuntimeTarget(val provider: String, val model: String, val baseUrl: String)

/**
 * A small server inside the app, on the phone itself, that answers as one model. It sends each request to the
 * first connected free service that can take it, and goes to the next when one is at its limit or fails. Both
 * the agent and the chats that skip the agent talk to it, so there is one place that knows the limits.
 */
object FreeModelsRouter {
    private const val HOST = "127.0.0.1"

    @Volatile private var server: Server? = null

    /** What to write for the agent runtime: the free provider is this server; any other passes through. */
    fun runtimeTarget(context: Context, provider: String, model: String, baseUrl: String): RuntimeTarget =
        if (provider.trim().lowercase() == FreeModels.PROVIDER) RuntimeTarget("custom", FreeModels.MODEL, address(context)) else RuntimeTarget(provider, model, baseUrl)

    /** Starts it when needed. The secret is part of the address: other apps on the phone can reach the port. */
    @Synchronized
    fun address(context: Context): String {
        val app = context.applicationContext
        server?.takeIf { it.isAlive }?.let { return it.address }
        val kept = FreeModels.saved(app, "server")
        val secret = kept?.optString("secret")?.takeIf { it.length >= 32 }
            ?: ByteArray(24).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        // The same address after a restart, so what is learned about it stays true.
        val started = listOf(kept?.optInt("port") ?: 0, 0).firstNotNullOfOrNull { port ->
            runCatching { Server(port, secret, FreeModelDispatch(app)).apply { start(NanoHTTPD.SOCKET_READ_TIMEOUT, true) } }.getOrNull()
        } ?: error("The free models could not be started")
        server = started
        FreeModels.save(app, "server", JSONObject().put("port", started.listeningPort).put("secret", secret))
        return started.address
    }

    @Synchronized
    internal fun stop() {
        server?.stop()
        server = null
    }

    private class Server(port: Int, private val secret: String, private val dispatch: FreeModelDispatch) : NanoHTTPD(HOST, port) {
        val address: String get() = "http://$HOST:$listeningPort/$secret/v1"

        // A compressed answer would arrive in one piece at the end.
        override fun useGzipWhenAccepted(r: Response?): Boolean = false

        override fun serve(session: IHTTPSession): Response {
            val path = session.uri.trimEnd('/')
            if (!path.startsWith("/$secret/v1")) return json(404, JSONObject().put("error", JSONObject().put("message", "Not found")))
            return when (path.removePrefix("/$secret/v1")) {
                "/models" -> json(200, JSONObject().put("object", "list").put("data", JSONArray().put(dispatch.described())))
                "/chat/completions" -> {
                    val body = runCatching { JSONObject(String(read(session), Charsets.UTF_8)) }.getOrNull()
                        ?: return json(400, JSONObject().put("error", JSONObject().put("message", "Invalid JSON")))
                    val answer = dispatch.answer(body)
                    val stream = answer.stream ?: return json(answer.code, answer.body)
                    newChunkedResponse(NanoHTTPD.Response.Status.OK, "text/event-stream", stream).apply { addHeader("Cache-Control", "no-cache") }
                }
                else -> json(404, JSONObject().put("error", JSONObject().put("message", "Not found")))
            }
        }

        /** NanoHTTPD's own reading of a body takes it for ASCII. */
        private fun read(session: IHTTPSession): ByteArray {
            val length = session.headers["content-length"]?.toIntOrNull()?.takeIf { it in 1..MAX_BODY } ?: return ByteArray(0)
            val body = ByteArray(length)
            var at = 0
            while (at < length) {
                val got = session.inputStream.read(body, at, length - at)
                if (got < 0) break
                at += got
            }
            return body
        }

        private fun json(code: Int, body: JSONObject): Response {
            val bytes = body.toString().toByteArray()
            val status = NanoHTTPD.Response.Status.lookup(code) ?: NanoHTTPD.Response.Status.INTERNAL_ERROR
            return newFixedLengthResponse(status, "application/json; charset=utf-8", ByteArrayInputStream(bytes), bytes.size.toLong())
        }

        private companion object {
            const val MAX_BODY = 40 * 1024 * 1024
        }
    }
}

internal class FreeModelAnswer(val code: Int, val body: JSONObject, val stream: InputStream? = null)

/** Chooses who answers a request, and remembers who is at their limit. */
internal class FreeModelDispatch(
    private val context: Context,
    private val base: (FreeService) -> String = FreeModelCatalog::apiBase,
    private val http: OkHttpClient = client,
    private val catalog: FreeModelCatalog = FreeModelCatalog(context, base),
    private val allowed: () -> Boolean = { mayAnswer(context) },
) {
    private val words get() = FreeWords(AppSettingsStore(context).load().languageTag)

    fun described(): JSONObject = JSONObject().put("id", FreeModels.MODEL).put("object", "model").put("owned_by", "hermes")
        .put("context_length", FreeModelCatalog.CONTEXT)

    fun answer(asked: JSONObject): FreeModelAnswer {
        if (!allowed()) return refusal(words.notAllowed)
        val services = FreeModels.connected(context)
        if (services.isEmpty()) return refusal(words.noneConnected)
        val request = FreeModelRequest(asked)
        var unsuited: FreeModelAnswer? = null
        var tooLarge = false
        for (service in services) {
            if (FreeModelRests.serviceUntil(service) > 0L) continue
            val fitting = catalog.models(service).filter(request::fits)
            if (fitting.isEmpty()) tooLarge = true
            for (model in fitting.filter { FreeModelRests.modelUntil(it) == 0L }.take(TRIES)) {
                when (val outcome = ask(model, request)) {
                    is Outcome.Answered -> {
                        FreeModels.answered(model)
                        return outcome.answer
                    }
                    is Outcome.Unsuited -> unsuited = outcome.answer
                    Outcome.Next -> Unit
                }
                if (FreeModelRests.serviceUntil(service) > 0L) break
            }
        }
        // The request itself was refused: the agent knows what to do with that, such as shortening the conversation.
        unsuited?.let { return it }
        val back = services.map { service ->
            maxOf(FreeModelRests.serviceUntil(service), catalog.models(service).filter(request::fits).minOfOrNull(FreeModelRests::modelUntil) ?: 0L)
        }.filter { it > 0L }.minOrNull()
        return refusal(if (back != null) words.allResting(clock(back)) else if (tooLarge) words.tooLarge else words.noneAnswered)
    }

    private sealed interface Outcome {
        class Answered(val answer: FreeModelAnswer) : Outcome
        /** This request, not the service, is what is wrong. */
        class Unsuited(val answer: FreeModelAnswer) : Outcome
        data object Next : Outcome
    }

    private fun ask(model: FreeModel, request: FreeModelRequest): Outcome {
        val call = Request.Builder().url(base(model.service) + "/chat/completions")
            .header("Authorization", "Bearer ${FreeModels.key(context, model.service)}")
            .apply {
                if (model.service == FreeService.OpenRouter) {
                    header("HTTP-Referer", "https://hermes-agent.nousresearch.com")
                    header("X-Title", "Hermes Agent")
                }
            }
            .post(request.bodyFor(model).toString().toRequestBody("application/json".toMediaType())).build()
        FreeModels.count(context, model.service)
        var response: Response? = null
        return try {
            response = http.newCall(call).execute()
            when {
                !response.isSuccessful -> failed(model, response.code, response.body.string(), response)
                request.stream -> streamed(model, response)
                else -> {
                    val text = response.body.string()
                    val body = runCatching { JSONObject(text) }.getOrNull()
                    if ((body?.optJSONArray("choices")?.length() ?: 0) > 0) Outcome.Answered(FreeModelAnswer(200, body!!))
                    else failed(model, body?.optJSONObject("error")?.optInt("code", 502) ?: 502, text, response)
                }
            }
        } catch (error: IOException) {
            response?.close()
            FreeModelRests.rest(model, soon(BUSY_MS))
            Outcome.Next
        }
    }

    /** Waits for the first words: until then another service can still take over without the chat noticing. */
    private fun streamed(model: FreeModel, response: Response): Outcome {
        val source = response.body.source()
        val head = Buffer()
        while (true) {
            val line = source.readUtf8Line() ?: break
            head.writeUtf8(line).writeUtf8("\n")
            if (!line.startsWith("data:")) continue
            val chunk = runCatching { JSONObject(line.removePrefix("data:").trim()) }.getOrNull() ?: break
            chunk.optJSONObject("error")?.let { return failed(model, it.optInt("code", 502), chunk.toString(), response) }
            if ((chunk.optJSONArray("choices")?.length() ?: 0) == 0) continue
            return Outcome.Answered(FreeModelAnswer(200, JSONObject(), object : InputStream() {
                private val rest = source.inputStream()
                override fun read(): Int = if (!head.exhausted()) head.readByte().toInt() and 0xff else rest.read()
                override fun read(into: ByteArray, offset: Int, length: Int): Int =
                    if (!head.exhausted()) head.read(into, offset, length) else rest.read(into, offset, length)
                override fun close() = response.close()
            }))
        }
        return failed(model, 502, "", response)
    }

    private fun failed(model: FreeModel, code: Int, text: String, response: Response): Outcome {
        response.close()
        val said = text.lowercase()
        when {
            code == 401 || "api key not valid" in said || "api_key_invalid" in said -> {
                FreeModels.problem(model.service, "key")
                restService(model.service, soon(KEY_MS))
            }
            // OpenRouter offers free models only to accounts that allow them in their privacy settings.
            code == 404 && "data policy" in said -> {
                FreeModels.problem(model.service, "privacy")
                restService(model.service, soon(BUSY_MS))
            }
            code == 404 || code == 410 -> FreeModelRests.rest(model, soon(GONE_MS))
            code == 402 -> restService(model.service, soon(KEY_MS))
            code == 429 -> limit(model, said, response)
            code == 403 -> FreeModelRests.rest(model, soon(KEY_MS))
            code in 400..499 && code != 408 -> {
                val error = runCatching { JSONObject(text) }.getOrNull()?.takeIf { it.has("error") }
                    ?: JSONObject().put("error", JSONObject().put("message", text.take(600)))
                return Outcome.Unsuited(FreeModelAnswer(code, error))
            }
            else -> FreeModelRests.rest(model, soon(BUSY_MS))
        }
        return Outcome.Next
    }

    private fun limit(model: FreeModel, said: String, response: Response) {
        val wait = response.header("Retry-After")?.toDoubleOrNull() ?: Regex("(?:retrydelay\"?:\\s*\"|retry in )([\\d.]+)s").find(said)?.groupValues?.get(1)?.toDoubleOrNull()
        val soon = soon(((wait ?: 0.0) * 1000).toLong().coerceIn(MINUTE_MS / 2, 24 * 3_600_000L))
        when (model.service) {
            FreeService.OpenRouter -> when {
                "per-day" in said -> restService(model.service, tomorrow(model.service))
                "per-min" in said -> restService(model.service, soon(MINUTE_MS))
                else -> FreeModelRests.rest(model, soon)
            }
            FreeService.Gemini -> FreeModelRests.rest(model, if ("perday" in said) tomorrow(model.service) else soon)
            FreeService.Groq -> FreeModelRests.rest(model, soon)
        }
        // Every model of this service is out: the person should know why someone else answers.
        if (FreeModelRests.serviceUntil(model.service) == 0L) {
            val out = catalog.models(model.service).map(FreeModelRests::modelUntil)
            if (out.isNotEmpty() && out.all { it > 0L }) restService(model.service, out.min())
        }
    }

    private fun restService(service: FreeService, until: Long) {
        FreeModelRests.rest(service, until)
        FreeModels.refresh(context)
        val next = FreeModels.connected(context).firstOrNull { FreeModelRests.serviceUntil(it) == 0L } ?: return
        if (until - System.currentTimeMillis() <= BUSY_MS) return
        val text = words.switched(service.label, next.label)
        Handler(Looper.getMainLooper()).post { runCatching { Toast.makeText(context, text, Toast.LENGTH_LONG).show() } }
    }

    private fun soon(ms: Long) = System.currentTimeMillis() + ms
    private fun tomorrow(service: FreeService) = LocalDate.now(service.resets).plusDays(1).atStartOfDay(service.resets).toInstant().toEpochMilli()
    private fun clock(at: Long) = DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(at + 59_999).atZone(ZoneId.systemDefault()))

    /** Said so that the agent passes it on at once: trying again would change nothing. */
    private fun refusal(message: String) =
        FreeModelAnswer(400, JSONObject().put("error", JSONObject().put("message", message).put("code", "unsupported_parameter").put("type", "free_models")))

    private companion object {
        const val TRIES = 3
        const val BUSY_MS = 30_000L
        const val MINUTE_MS = 60_000L
        const val KEY_MS = 10 * 60_000L
        const val GONE_MS = 6 * 3_600_000L
        val client: OkHttpClient = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS).build()

        fun mayAnswer(context: Context): Boolean =
            !HermesNetworkPolicy.isExternalNetworkBlocked(context, "https://openrouter.ai") &&
                RemoteProcessingConsentStore(context).allowed(RemoteProcessingTarget(FreeModels.PROVIDER, FreeModels.recipients(context)))
    }
}
