package com.mobilefork.hermesagent.freemodels

import android.app.Application
import android.content.Context
import com.mobilefork.hermesagent.auth.AuthRuntimeApplier
import com.mobilefork.hermesagent.data.AuthScope
import com.mobilefork.hermesagent.data.AuthSession
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.privacy.RemoteProcessingConsentStore
import com.mobilefork.hermesagent.privacy.RemoteProcessingTarget
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList

/** The free services answering in turn, against stand-ins for the real ones. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
class FreeModelsTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val kept = HashMap<String, String>()
    private val real = FreeModels.keys
    private val asked = CopyOnWriteArrayList<Pair<String, JSONObject>>()

    /** What a service says to a chat request, by the start of its path. */
    private val says = HashMap<String, (JSONObject) -> Triple<Int, String, Map<String, String>>>()

    private val services = object : NanoHTTPD("127.0.0.1", 0) {
        override fun useGzipWhenAccepted(r: Response?) = false
        override fun serve(session: IHTTPSession): Response {
            val service = session.uri.split('/')[1]
            if (session.uri.endsWith("/models")) return newFixedLengthResponse(Response.Status.OK, "application/json", JSONObject().put("data", lists.getValue(service)).toString())
            if (session.uri.endsWith("/key")) {
                val good = session.headers["authorization"] == "Bearer good"
                return newFixedLengthResponse(if (good) Response.Status.OK else Response.Status.UNAUTHORIZED, "application/json", """{"data":{"is_free_tier":true}}""")
            }
            val length = session.headers.getValue("content-length").toInt()
            val body = ByteArray(length).also { var at = 0; while (at < length) at += session.inputStream.read(it, at, length - at) }
            val request = JSONObject(String(body))
            asked += service to request
            val (code, text, headers) = says[service]?.invoke(request) ?: Triple(200, reply(service), emptyMap())
            val type = if (text.startsWith("data:") || text.startsWith(":")) "text/event-stream; charset=utf-8" else "application/json; charset=utf-8"
            return newFixedLengthResponse(Response.Status.lookup(code), type, text).apply { headers.forEach(::addHeader) }
        }
    }

    private fun reply(text: String) = """{"model":"m","choices":[{"message":{"role":"assistant","content":"$text"}}]}"""

    private fun router(id: String, price: String = "0", context: Int = 1_000_000, elo: Int? = null, images: Boolean = false, tools: Boolean = true) = JSONObject()
        .put("id", id).put("name", "Maker: $id (free)").put("context_length", context).put("pricing", JSONObject().put("prompt", price).put("completion", price))
        .put("architecture", JSONObject().put("input_modalities", JSONArray(if (images) listOf("text", "image") else listOf("text"))))
        .put("supported_parameters", JSONArray(if (tools) listOf("tools") else emptyList<String>()))
        .put("top_provider", JSONObject().put("max_completion_tokens", 8192))
        .apply { if (elo != null) put("benchmarks", JSONObject().put("design_arena", JSONArray().put(JSONObject().put("arena", "agents").put("elo", elo)))) }

    private val lists = mapOf(
        "openrouter" to JSONArray(listOf(
            router("paid/best", price = "0.00001", elo = 1500), router("sly/priced:free", price = "0.00001", elo = 1500), router("a/plain:free"), router("b/strong:free", elo = 1300),
            router("c/seeing:free", elo = 1100, images = true), router("d/small-1.7b:free", elo = 1400), router("e/toolcall:free", elo = 1400), router("f/chat:free", elo = 1400, tools = false),
            router("openrouter/free", context = 200_000, images = true),
        )),
        "gemini" to JSONArray(listOf("models/gemini-3.5-flash", "models/gemini-3.1-flash-lite", "models/gemini-3.5-pro", "models/gemini-3.5-flash-preview-tts", "models/gemini-2.5-flash").map { JSONObject().put("id", it) }),
        "groq" to JSONArray(listOf("whisper-large-v3", "openai/gpt-oss-20b", "openai/gpt-oss-120b", "openai/gpt-oss-safeguard-20b").map { JSONObject().put("id", it).put("context_window", 131072) }),
    )

    private fun base(service: FreeService) = "http://127.0.0.1:${services.listeningPort}/${service.id}"
    private fun dispatch(allowed: Boolean = true) = FreeModelDispatch(app, ::base, catalog = FreeModelCatalog(app, ::base), allowed = { allowed })
    private fun question(text: String = "Bună", stream: Boolean = false) =
        JSONObject().put("model", "auto").put("stream", stream).put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", text)))
    private fun FreeModelAnswer.text() = body.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
    private fun FreeModelAnswer.error() = body.getJSONObject("error").getString("message")

    @Before fun before() {
        services.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
        FreeModels.keys = object : FreeModels.Keys {
            override fun load(context: Context, provider: String) = kept[provider].orEmpty()
            override fun save(context: Context, provider: String, key: String) { kept[provider] = key }
        }
        FreeService.entries.forEach { FreeModels.disconnect(app, it); FreeModelRests.clear(it) }
        AppSettingsStore(app).update { it.copy(languageTag = "ro") }
    }

    @After fun after() {
        services.stop()
        FreeModelsRouter.stop()
        FreeModels.keys = real
        FreeService.entries.forEach(FreeModelRests::clear)
    }

    @Test fun onlyModelsThatCostNothingAreEverAsked() {
        FreeModels.connect(app, FreeService.OpenRouter, "good", 50)
        assertEquals(listOf("b/strong:free", "c/seeing:free", "a/plain:free", "openrouter/free"), FreeModelCatalog(app, ::base).models(FreeService.OpenRouter).map { it.id })
        says["openrouter"] = { Triple(503, "{}", emptyMap()) }
        dispatch().answer(question())
        assertTrue(asked.isNotEmpty() && asked.none { it.second.getString("model").startsWith("paid") || it.second.getString("model").startsWith("sly") })
    }

    @Test fun theNextServiceTakesOverWhenTheDayIsUsedUp() {
        FreeModels.connect(app, FreeService.OpenRouter, "good", 50)
        FreeModels.connect(app, FreeService.Gemini, "g")
        says["openrouter"] = { Triple(429, """{"error":{"message":"Rate limit exceeded: free-models-per-day. Add 10 credits","code":429}}""", emptyMap()) }
        val dispatch = dispatch()
        assertEquals("gemini", dispatch.answer(question()).text())
        assertEquals("gemini", dispatch.answer(question()).text())
        assertEquals("OpenRouter is asked once, then left alone until tomorrow", 1, asked.count { it.first == "openrouter" })
        val state = FreeModels.state.value
        assertTrue(state.services.first { it.service == FreeService.OpenRouter }.restingUntil > System.currentTimeMillis())
        assertEquals(FreeAnswer(FreeService.Gemini, "Gemini 3.5 Flash"), state.lastAnswer)
        assertEquals(1 to 2, state.services.first { it.service == FreeService.OpenRouter }.usedToday to state.services.first { it.service == FreeService.Gemini }.usedToday)
    }

    @Test fun oneBusyModelDoesNotRestTheWholeService() {
        FreeModels.connect(app, FreeService.OpenRouter, "good", 50)
        says["openrouter"] = { if (it.getString("model") == "b/strong:free") Triple(429, """{"error":{"message":"b/strong is temporarily rate-limited upstream"}}""", emptyMap()) else Triple(200, reply("ok"), emptyMap()) }
        assertEquals("ok", dispatch().answer(question()).text())
        assertEquals(listOf("b/strong:free", "c/seeing:free"), asked.map { it.second.getString("model") })
        assertEquals(0L, FreeModelRests.serviceUntil(FreeService.OpenRouter))
    }

    @Test fun whenEveryoneIsAtTheLimitThePersonIsToldUntilWhen() {
        FreeModels.connect(app, FreeService.OpenRouter, "good", 50)
        says["openrouter"] = { Triple(429, """{"error":{"message":"free-models-per-day"}}""", emptyMap()) }
        val answer = dispatch().answer(question())
        assertEquals(400, answer.code)
        assertTrue(answer.error(), Regex("Serviciile gratuite și-au atins limita până la \\d\\d:\\d\\d\\..*").matches(answer.error()))
        assertEquals("unsupported_parameter", answer.body.getJSONObject("error").getString("code"))
    }

    @Test fun aRefusedKeyIsSaidAndTheNextServiceAnswers() {
        FreeModels.connect(app, FreeService.Gemini, "old")
        FreeModels.connect(app, FreeService.Groq, "q")
        says["gemini"] = { Triple(400, """[{"error":{"code":400,"message":"API key not valid. Please pass a valid API key."}}]""", emptyMap()) }
        assertEquals("groq", dispatch().answer(question()).text())
        assertEquals("key", FreeModels.state.value.services.first { it.service == FreeService.Gemini }.problem)
    }

    @Test fun aTooLongConversationComesBackAsTheServiceSaidIt() {
        FreeModels.connect(app, FreeService.OpenRouter, "good", 50)
        says["openrouter"] = { Triple(400, """{"error":{"message":"maximum context length is 1000 tokens"}}""", emptyMap()) }
        val answer = dispatch().answer(question())
        assertEquals("maximum context length is 1000 tokens", answer.error())
        assertEquals("no service is punished for it", 0L, FreeModelRests.serviceUntil(FreeService.OpenRouter))
    }

    @Test fun longQuestionsSkipGroqAndPicturesGoToWhoSeesThem() {
        FreeModels.connect(app, FreeService.Groq, "q")
        val answer = dispatch().answer(question("cuvânt ".repeat(5_000)))
        assertTrue(answer.error(), "prea lungă" in answer.error())
        assertTrue(asked.isEmpty())
        FreeModels.connect(app, FreeService.OpenRouter, "good", 50)
        val picture = JSONObject().put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", JSONArray()
            .put(JSONObject().put("type", "text").put("text", "Ce e aici?"))
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/png;base64," + "A".repeat(200_000)))))))
        dispatch().answer(picture)
        assertEquals("c/seeing:free", asked.single().second.getString("model"))
    }

    @Test fun nothingIsSentWithoutConsent() {
        FreeModels.connect(app, FreeService.OpenRouter, "good", 50)
        assertEquals(400, dispatch(allowed = false).answer(question()).code)
        assertTrue(asked.isEmpty())
        // Consent names who receives the messages, so one more service asks again.
        val before = RemoteProcessingTarget.fromSettings(AppSettingsStore(app).load().copy(provider = "free", onDeviceBackend = "none"))!!
        assertEquals("OpenRouter", before.endpoint)
        RemoteProcessingConsentStore(app).accept(before)
        FreeModels.connect(app, FreeService.Gemini, "g")
        val now = RemoteProcessingTarget.fromSettings(AppSettingsStore(app).load().copy(provider = "free", onDeviceBackend = "none"))!!
        assertEquals("OpenRouter, Google Gemini", now.endpoint)
        assertFalse(RemoteProcessingConsentStore(app).allowed(now))
    }

    @Test fun aConversationIsWrittenTheWayEachServiceTakesIt() {
        val tool = JSONObject().put("type", "function").put("function", JSONObject().put("name", "find").put("strict", true).put("parameters", JSONObject(
            """{"type":"object","additionalProperties":false,"properties":{"q":{"type":"string","${'$'}comment":"x"}},"required":["q","gone"]}""")))
        val request = FreeModelRequest(JSONObject().put("tools", JSONArray().put(tool)).put("max_tokens", 64_000).put("reasoning_effort", "high").put("messages", JSONArray()
            .put(JSONObject().put("role", "assistant").put("content", JSONObject.NULL).put("reasoning_content", "hm").put("tool_calls", JSONArray().put(
                JSONObject().put("id", "1").put("type", "function").put("function", JSONObject().put("name", "find").put("arguments", "{}")))))
            .put(JSONObject().put("role", "tool").put("tool_call_id", "1").put("content", "găsit"))))
        val gemini = request.bodyFor(FreeModel(FreeService.Gemini, "g", "G", 1_000_000))
        val call = gemini.getJSONArray("messages").getJSONObject(0).getJSONArray("tool_calls").getJSONObject(0)
        assertEquals("skip_thought_signature_validator", call.getJSONObject("extra_content").getJSONObject("google").getString("thought_signature"))
        val parameters = gemini.getJSONArray("tools").getJSONObject(0).getJSONObject("function").getJSONObject("parameters")
        assertEquals("""{"type":"object","properties":{"q":{"type":"string"}},"required":["q"]}""", parameters.toString())
        val groq = request.bodyFor(FreeModel(FreeService.Groq, "q", "Q", 131_072))
        assertFalse("extra_content" in groq.toString() || "reasoning" in groq.toString())
        assertEquals(2_000, groq.getInt("max_tokens"))
        assertEquals(8_192, request.bodyFor(FreeModel(FreeService.OpenRouter, "o", "O", 1_000_000, 8_192)).getInt("max_tokens"))
    }

    @Test fun aStreamThatFailsBeforeTheFirstWordGoesToTheNextAndKeepsItsLetters() {
        FreeModels.connect(app, FreeService.OpenRouter, "good", 50)
        FreeModels.connect(app, FreeService.Gemini, "g")
        says["openrouter"] = { Triple(200, ": OPENROUTER PROCESSING\n\ndata: {\"error\":{\"code\":502,\"message\":\"down\"},\"choices\":[]}\n\n", emptyMap()) }
        val words = "data: {\"choices\":[{\"delta\":{\"content\":\"Știu\"}}]}\n\ndata: {\"choices\":[{\"delta\":{\"content\":\" că da\"}}]}\n\ndata: [DONE]\n\n"
        says["gemini"] = { Triple(200, words, emptyMap()) }
        assertEquals(words, dispatch().answer(question(stream = true)).stream!!.use { String(it.readBytes()) })
    }

    @Test fun theAddressStaysTheSameAndIsSecret() {
        val address = FreeModelsRouter.address(app)
        assertTrue(Regex("http://127\\.0\\.0\\.1:\\d+/[0-9a-f]{48}/v1").matches(address))
        assertEquals(address, FreeModelsRouter.address(app))
        fun get(url: String) = (URL(url).openConnection() as HttpURLConnection).run { responseCode to if (responseCode == 200) inputStream.reader().readText() else "" }
        val (code, models) = get("$address/models")
        assertEquals(200, code)
        assertEquals(FreeModelCatalog.CONTEXT, JSONObject(models).getJSONArray("data").getJSONObject(0).getInt("context_length"))
        assertEquals(404, get(address.replace(Regex("/[0-9a-f]{48}/"), "/") + "/models").first)
        FreeModelsRouter.stop()
        assertEquals("what the agent learned about it stays true after a restart", address, FreeModelsRouter.address(app))
        val target = FreeModelsRouter.runtimeTarget(app, "free", "auto", "")
        assertEquals(RuntimeTarget("custom", "auto", address), target)
        assertEquals(RuntimeTarget("anthropic", "claude", ""), FreeModelsRouter.runtimeTarget(app, "anthropic", "claude", ""))
    }

    /** Through the real local server, as the agent asks: the letters survive the way there and back. */
    @Test fun aRequestGoesThroughTheLocalServer() {
        val connection = URL(FreeModelsRouter.address(app) + "/chat/completions").openConnection() as HttpURLConnection
        connection.doOutput = true
        connection.outputStream.use { it.write(question("ăîșțâ").toString().toByteArray()) }
        assertEquals("nobody is connected yet", 400, connection.responseCode)
        assertNotEquals("", connection.errorStream.reader().readText())
    }

    @Test fun keysAreChecked() {
        val catalog = FreeModelCatalog(app, ::base)
        assertEquals(FreeKeyCheck("", 50), catalog.check(FreeService.OpenRouter, "good"))
        assertEquals("key", catalog.check(FreeService.OpenRouter, "bad").problem)
    }

    private fun signIn(key: String) = AuthSession(
        methodId = "openrouter", label = "OpenRouter", scope = AuthScope.RuntimeProvider, runtimeProvider = "openrouter", signedIn = true, apiKey = key,
    )

    @Test fun aSignInFromHereNeverPicksThePaidDefault() {
        AppSettingsStore(app).update { it.copy(provider = "free", model = "auto") }
        FreeModels.connect(app, FreeService.OpenRouter, "old", 50)
        FreeModels.claimSignIn(app)
        AuthRuntimeApplier.apply(app, signIn("old"))
        assertTrue("the earlier session does not stand in for the new one", FreeModels.isClaimed(app))
        AuthRuntimeApplier.apply(app, signIn("new"))
        assertFalse(FreeModels.isClaimed(app))
        assertEquals("new", kept["openrouter"])
        assertEquals("free" to "auto", AppSettingsStore(app).load().let { it.provider to it.model })
    }

    @Test fun theOrderIsThePersons() {
        FreeModels.connect(app, FreeService.OpenRouter, "good", 50)
        FreeModels.connect(app, FreeService.Groq, "q")
        FreeModels.moveUp(app, FreeService.Groq)
        assertEquals(listOf(FreeService.Groq, FreeService.OpenRouter), FreeModels.connected(app))
    }
}
