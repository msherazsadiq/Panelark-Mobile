package com.panelark

import com.panelark.core.Data
import com.panelark.core.HttpReply
import com.panelark.core.Platform
import com.panelark.core.Scope
import com.panelark.core.Session
import com.panelark.core.Updates
import com.panelark.core.asText
import com.panelark.core.checkAddress
import com.panelark.core.encode
import com.panelark.core.isLocal
import com.panelark.core.json
import com.panelark.core.parseNode
import com.panelark.core.verifyEcdsa
import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private fun obj(text: String) = json.parseToJsonElement(text).jsonObject

/** A phone that exists only in memory. */
private class FakePhone(var answer: (String, String, Map<String, String>, ByteArray?) -> HttpReply) : Platform {
    override val name = "android"
    override val appVersion = "1.2"
    val files = mutableMapOf<String, String>()
    val opened = mutableListOf<String>()
    val calls = mutableListOf<String>()
    var headers = emptyMap<String, String>()
    override suspend fun http(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpReply { synchronized(calls) { calls += "$method $url" + (body?.let { " " + it.decodeToString() } ?: "") }; this.headers = headers; return answer(method, url, headers, body) }
    override fun isGenuine(bytes: ByteArray, signature: ByteArray, publicKey: ByteArray) = verifyEcdsa(bytes, signature, publicKey)
    override suspend fun load(name: String) = files[name]
    override suspend fun save(name: String, text: String) { files[name] = text }
    override fun openUrl(url: String) { opened += url }
}

private object Server {
    private val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    val publicKey: String = Base64.getEncoder().encodeToString(keys.public.encoded)
    val shop = JsonObject(mapOf("app" to obj(File("samples/shop/app.json").readText()), "screens" to JsonObject(File("samples/shop/screens").listFiles()!!.associate { it.nameWithoutExtension to json.parseToJsonElement(it.readText()) })))
    fun sign(o: JsonObject): String {
        val bytes = o.toString().encodeToByteArray()
        val mark = Signature.getInstance("SHA256withECDSA").run { initSign(keys.private); update(bytes); sign() }
        return JsonObject(mapOf("keyId" to JsonPrimitive("k"), "payload" to JsonPrimitive(Base64.getEncoder().encodeToString(bytes)), "signature" to JsonPrimitive(Base64.getEncoder().encodeToString(mark)))).toString()
    }
    fun release(version: Int, project: String = "shop", body: JsonObject = shop, draft: Boolean = false) = sign(JsonObject(body + mapOf("project" to JsonPrimitive(project), "version" to JsonPrimitive(version), "draft" to JsonPrimitive(draft))))
}

class CoreTest {
    private val events = mutableListOf<PanelarkEvent>()
    private fun reply(text: String, status: Int = 200) = HttpReply(status, text.encodeToByteArray(), null)

    private fun run(phone: FakePhone, client: PanelarkClient, only: String? = null, test: suspend (Session) -> Unit) = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val tell: (PanelarkEvent) -> Unit = { synchronized(events) { events += it } }
        val s = Session(scope, phone, Updates(phone, client.serverUrl, client.projectId, client.publicKey, client.previewToken, emptySet(), tell), client.calls(client.setup.sources, phone), client.calls(client.setup.endpoints, phone), client.setup.natives, only, tell = tell)
        s.start()
        try { withTimeout(10_000) { test(s) } } finally { scope.cancel() }
    }
    private suspend fun until(what: () -> Boolean) = try { withTimeout(5_000) { while (!what()) delay(5) } } catch (e: Exception) { throw AssertionError("waited too long: $events") }

    private val products = """[{"id":"monstera","name":"Monstera","price":35.0},{"id":"cactus","name":"Cactus","price":14}]"""
    private fun client(server: String = "https://s.test", setup: PanelarkSetup.() -> Unit = {}) = PanelarkClient(server, "shop", Server.publicKey, "https://api.test/v2", { "Bearer t" }) {
        source("products.list", get("/products")); source("products.get", get("/products/{id}")); endpoint("order.create", post("/orders")); setup()
    }
    private fun phone(release: () -> String = { Server.release(1) }) = FakePhone { _, url, _, _ -> when { "/v1/" in url -> reply(release()); url.endsWith("/products") -> reply(products); "/products/" in url -> reply("""{"id":"cactus","name":"Cactus","price":14}"""); else -> reply("") } }

    @Test fun lookupsKeepTheirTypeAndNeverCalculate() {
        val s = Scope(mapOf("item" to obj("""{"price":35.0,"half":1.50,"on":true,"name":"Fern"}""")))
        assertEquals("35", s.resolve(JsonPrimitive("{{ item.price }}")).asText())
        assertEquals("$1.5 each", s.resolve(JsonPrimitive("\${{ item.half }} each")).asText())
        assertEquals(JsonPrimitive(true), s.resolve(JsonPrimitive("{{item.on}}")))
        assertEquals(JsonNull, s.resolve(JsonPrimitive("{{ 1 + 1 }}")))
        assertEquals("xy", s.resolve(JsonPrimitive("x{{ item.none }}y")).asText())
    }

    @Test fun showIf() {
        val s = Scope(mapOf("state" to obj("""{"n":3,"t":"","list":[]}""")))
        assertTrue(s.passes(obj("""{"value":"state.n","equals":3}""")))
        assertFalse(s.passes(obj("""{"value":"state.n","greater":5}""")))
        assertTrue(s.passes(obj("""{"value":"state.n","less":5}""")))
        assertTrue(s.passes(obj("""{"value":"state.t","empty":true}""")))
        assertFalse(s.passes(obj("""{"value":"state.list","empty":false}""")))
        assertFalse(s.passes(obj("""{"value":"state.n","notEquals":3}""")))
    }

    @Test fun oddNodesAreLeftOut() {
        val n = assertNotNull(parseNode(obj("""{"id":"a","type":"column","children":[5,{"type":7},{"id":"b","type":"text","props":3,"style":[]}]}""")))
        assertEquals(listOf("b"), n.children.map { it.id })
        assertNull(parseNode(JsonArray(emptyList())))
    }

    @Test fun addressesHaveToBeSafe() {
        assertEquals("https://a.com/x", checkAddress("serverUrl", "https://a.com/x/"))
        assertEquals("http://10.0.2.2:8080", checkAddress("serverUrl", "http://10.0.2.2:8080"))
        checkAddress("a", "http://192.168.1.4:8080"); checkAddress("a", "http://localhost")
        for (bad in listOf("http://a.com", "ftp://a", "a.com", "http://10.evil.com", "http://localhost.evil.com")) assertFailsWith<IllegalArgumentException> { checkAddress("serverUrl", bad) }
        assertEquals("a%2Fb%20c", encode("a/b c")); assertEquals("%2E%2E", encode(".."))
    }

    @Test fun theServersOwnSignatureIsAccepted() {
        val o = obj(File("samples/signed.json").readText()); val e = o["envelope"]!!.jsonObject
        val d = Base64.getDecoder(); val body = d.decode(e["payload"]!!.jsonPrimitive.content); val mark = d.decode(e["signature"]!!.jsonPrimitive.content); val key = d.decode(o["publicKey"]!!.jsonPrimitive.content)
        assertTrue(verifyEcdsa(body, mark, key))
        body[10] = (body[10] + 1).toByte()
        assertFalse(verifyEcdsa(body, mark, key))
    }

    @Test fun showsLoadsNavigatesAndSends() {
        val phone = phone()
        run(phone, client()) { s ->
            assertEquals("welcome", s.shown.value.top!!.screen)
            val first = s.shown.value
            s.run(listOf(obj("""{"do":"navigate","to":"products"}""")), first.top!!.key)
            until { s.shown.value.top!!.data.values.all { it is Data.Ready } && s.shown.value.top!!.screen == "products" }
            val item = Scope(mapOf("item" to obj("""{"id":"cact us"}""")))
            s.run(listOf(obj("""{"do":"navigate","to":"product_details","params":{"productId":"{{ item.id }}"}}""")), s.shown.value.top!!.key, item)
            until { phone.calls.any { it == "GET https://api.test/v2/products/cact%20us" } && s.shown.value.top!!.data.values.all { it is Data.Ready } }
            assertEquals("Bearer t", phone.headers["Authorization"])
            val top = s.shown.value.top!!.key
            s.setState(top, "note", JsonPrimitive("Hi"))
            s.run(listOf(obj("""{"do":"submit","endpoint":"order.create","values":{"id":"{{ params.productId }}","note":"{{ state.note }}"},"onSuccess":[{"do":"toast","text":"Sent"},{"do":"back"}]}""")), top)
            until { s.shown.value.toast == "Sent" && s.shown.value.top!!.screen == "products" }
            assertTrue(phone.calls.contains("""POST https://api.test/v2/orders {"id":"cact us","note":"Hi"}"""))
            assertTrue(s.back()); assertEquals("welcome", s.shown.value.top!!.screen); assertFalse(s.back())
        }
    }

    @Test fun aDoubleTapSendsOnce() {
        var sent = 0
        run(phone(), client { endpoint("order.create", load { sent++; delay(100); JsonNull }) }) { s ->
            val send = listOf(obj("""{"do":"submit","endpoint":"order.create","onSuccess":[{"do":"toast","text":"ok"}]}"""))
            repeat(3) { s.run(send, s.shown.value.top!!.key) }
            until { s.shown.value.toast == "ok" }
            assertEquals(1, sent)
        }
    }

    @Test fun failedDataCanBeLoadedAgain() {
        var works = false
        run(phone(), client { source("products.list", load { if (!works) error("offline") else json.parseToJsonElement(products) }) }, "products") { s ->
            until { s.shown.value.top!!.data.values.first() == Data.Failed }
            assertTrue(events.any { it is PanelarkEvent.DataFailed })
            works = true
            s.load(s.shown.value.top!!.key, s.shown.value.top!!.data.keys)
            until { s.shown.value.top!!.data.values.first() is Data.Ready }
        }
    }

    @Test fun savedVersionShowsOffline() {
        val phone = phone(); run(phone, client()) {}
        phone.answer = { _, _, _, _ -> throw java.io.IOException("no network") }
        run(phone, client()) { s -> assertEquals(1, s.shown.value.release!!.version); assertNull(s.shown.value.problem) }
    }

    @Test fun refusesWhatIsNotGenuine() {
        val phone = phone { Server.release(5) }; run(phone, client()) {}
        val saved = phone.files.values.single()
        fun refused(why: String, text: String) {
            events.clear(); phone.answer = { _, _, _, _ -> reply(text) }
            run(phone, client()) { s -> assertEquals(5, s.shown.value.release!!.version); assertTrue(events.any { it is PanelarkEvent.UpdateRefused && why in it.reason }, "$why: $events") }
            assertEquals(saved, phone.files.values.single())
        }
        refused("older", Server.release(4))
        refused("another project", Server.release(6, project = "other"))
        refused("draft", Server.release(6, draft = true))
        refused("signature", Server.release(6).replace(Regex("\"signature\":\"[^\"]{8}"), "\"signature\":\"MEUCIQDx"))
        refused("could not be read", "<html>")
        // A changed file on the phone is not trusted either.
        phone.files.keys.first().let { phone.files[it] = "{}" }; phone.answer = { _, _, _, _ -> throw java.io.IOException() }
        run(phone, client()) { s -> assertNull(s.shown.value.release); assertNotNull(s.shown.value.problem) }
    }

    @Test fun aNewVersionWaitsWhileSomeoneIsUsingTheApp() {
        val phone = phone(); run(phone, client()) {}
        phone.answer = { _, url, _, _ -> if ("/v1/" in url) { Thread.sleep(150); reply(Server.release(2)) } else reply(products) }
        runBlocking {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val c = client(); val s = Session(scope, phone, Updates(phone, c.serverUrl, c.projectId, c.publicKey, null, emptySet()) {}, emptyMap(), emptyMap(), emptyMap())
            val job = CompletableDeferred<Unit>()
            val t = Thread { runBlocking { s.start() }; job.complete(Unit) }.apply { start() }
            withTimeout(3000) { while (s.shown.value.release == null) delay(2) }
            s.setState(s.shown.value.top!!.key, "x", JsonPrimitive("typed"))
            job.await(); t.join()
            assertEquals(1, s.shown.value.release!!.version)
            assertEquals("typed", s.shown.value.top!!.state["x"].asText())
            scope.cancel()
        }
        phone.answer = { _, _, _, _ -> throw java.io.IOException() }
        run(phone, client()) { s -> assertEquals(2, s.shown.value.release!!.version) }
    }

    @Test fun unknownActionsAreSkippedAndUnsafeLinksIgnored() {
        val phone = phone()
        run(phone, client { native("scan") { args -> assertEquals("7", args["n"].asText()) } }) { s ->
            s.run(listOf(obj("""{"do":"dance"}"""), obj("""{"do":"openUrl","url":"javascript:alert(1)"}"""), obj("""{"do":"openUrl","url":"https://a.com"}"""), obj("""{"do":"native","name":"scan","args":{"n":7}}"""), obj("""{"do":"toast","text":"end"}""")), s.shown.value.top!!.key)
            until { s.shown.value.toast == "end" }
            assertEquals(listOf("https://a.com"), phone.opened)
            assertIs<PanelarkEvent.UnknownAction>(events.first { it is PanelarkEvent.UnknownAction })
            assertTrue(events.none { it is PanelarkEvent.ActionFailed })
        }
    }

    @Test fun phoneTellsTheServerWhatItCanDraw() {
        val phone = phone(); run(phone, client()) {}
        assertEquals(true, phone.headers["X-Panelark-Supports"]?.split(",")?.containsAll(listOf("column", "sheet")))
        assertEquals("1.2", phone.headers["X-Panelark-App"])
        assertNull(phone.headers["Authorization"], "the app's own login must never reach Panelark")
    }

    @Test fun `addresses on the same network are recognized`() {
        for (u in listOf("http://10.0.2.2:8080", "http://192.168.1.20:8080", "http://172.16.0.4", "http://localhost:8080/x", "http://mac.local:8080")) assertTrue(isLocal(u), u)
        for (u in listOf("https://panelark.mycompany.com", "https://172.32.0.1", "https://8.8.8.8", "https://10.example.com")) assertFalse(isLocal(u), u)
    }
}
