package com.wearports.ai.pairing

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.wearports.ai.core.KeyVault
import com.wearports.ai.core.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom

/**
 * Fallback pairing without the companion app: the watch serves a one-time page on the local
 * Wi-Fi and shows its address as a QR code. The URL carries a random token, the server only
 * answers that path and shuts down after a successful save or 10 minutes.
 */
class LanPairServer(private val context: Context, private val vault: KeyVault, private val scope: CoroutineScope) {
    sealed interface State {
        data object WaitingWifi : State
        data class Ready(val url: String) : State
        data class Saved(val count: Int) : State
        data class Failed(val reason: String) : State
    }

    private val _state = MutableStateFlow<State>(State.WaitingWifi)
    val state: StateFlow<State> = _state
    private val token = (1..8).map { "abcdefghjkmnpqrstuvwxyz23456789"[SecureRandom().nextInt(31)] }.joinToString("")
    private var server: ServerSocket? = null
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    // Wear OS keeps Wi-Fi off while the phone is nearby over Bluetooth; asking for a Wi-Fi
    // network wakes it up for as long as this screen is open.
    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) = startOn(lp)
        override fun onAvailable(network: Network) { cm.getLinkProperties(network)?.let { startOn(it) } }
        override fun onUnavailable() { _state.value = State.Failed("Wi-Fi indisponível") }
    }

    fun start() {
        val req = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        runCatching { cm.requestNetwork(req, wifiCallback, 30_000) }
            .onFailure { _state.value = State.Failed(it.message ?: "Wi-Fi indisponível") }
    }

    fun stop() {
        runCatching { cm.unregisterNetworkCallback(wifiCallback) }
        runCatching { server?.close() }
        server = null
    }

    @Synchronized
    private fun startOn(lp: LinkProperties) {
        if (server != null) return
        val ip = lp.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress ?: return
        val s = ServerSocket(0, 8, java.net.InetAddress.getByName(ip))
        server = s
        _state.value = State.Ready("http://$ip:${s.localPort}/$token")
        scope.launch(Dispatchers.IO) {
            val stopAt = System.currentTimeMillis() + 10 * 60_000
            s.soTimeout = 2000
            while (isActive && !s.isClosed && System.currentTimeMillis() < stopAt) {
                val c = try { s.accept() } catch (_: java.net.SocketTimeoutException) { continue } catch (_: Exception) { break }
                runCatching { c.use { handle(it) } }
            }
            if (_state.value is State.Ready) _state.value = State.Failed("Tempo esgotado. Abra de novo para gerar outro código.")
            runCatching { s.close() }
        }
    }

    private fun handle(c: Socket) {
        c.soTimeout = 10_000
        val input = BufferedReader(InputStreamReader(c.getInputStream(), Charsets.UTF_8))
        val requestLine = input.readLine() ?: return
        val (method, path) = requestLine.split(" ").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
        var length = 0
        while (true) {
            val h = input.readLine() ?: break
            if (h.isEmpty()) break
            if (h.lowercase().startsWith("content-length:")) length = h.substringAfter(':').trim().toIntOrNull() ?: 0
        }
        if (path.substringBefore('?') != "/$token") return respond(c, 404, "<h1>Código expirado</h1>")
        if (method == "POST") {
            val body = CharArray(length.coerceAtMost(16_384)).let { buf -> var r = 0; while (r < buf.size) { val n = input.read(buf, r, buf.size - r); if (n < 0) break; r += n }; String(buf, 0, r) }
            val form = body.split('&').mapNotNull { kv -> kv.split('=', limit = 2).takeIf { it.size == 2 }?.let { URLDecoder.decode(it[0], "UTF-8") to URLDecoder.decode(it[1], "UTF-8").trim() } }.toMap()
            val payload = buildJsonObject { Provider.entries.forEach { p -> form[p.id]?.takeIf { it.isNotEmpty() }?.let { put(p.id, it) } } }
            val n = applyKeysPayload(vault, payload.toString())
            respond(c, 200, page(saved = n))
            if (n > 0) { _state.value = State.Saved(n); runCatching { server?.close() } }
        } else respond(c, 200, page(saved = null))
    }

    private fun respond(c: Socket, code: Int, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val out = c.getOutputStream()
        out.write(("HTTP/1.1 $code OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n").toByteArray())
        out.write(bytes); out.flush()
    }

    private fun page(saved: Int?): String {
        val rows = Provider.entries.joinToString("") { p ->
            val status = if (vault.has(p)) "<span class=ok>salva: ${vault.preview(p)}</span>" else "<span class=no>sem chave</span>"
            """<label><b>${p.label}</b> $status
              <div class=row><input id="in-${p.id}" name="${p.id}" type="password" autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="${p.keyHint}">
              <button type=button class=paste onclick="pasteKey('${p.id}')">Colar</button></div>
              <a href="${p.keyConsoleUrl}" target="_blank" rel="noopener">Criar chave do ${p.label} ↗</a></label>"""
        }
        val banner = when {
            saved == null -> ""
            saved > 0 -> "<p class=done>Pronto! $saved chave(s) salva(s) no relógio. Pode fechar esta página.</p>"
            else -> "<p class=no>Nenhuma chave preenchida.</p>"
        }
        return """<!doctype html><html lang=pt-BR><meta charset=utf-8><meta name=viewport content="width=device-width,initial-scale=1">
<title>AI Wear · chaves</title><style>
:root{--bg:#0b0b0c;--card:#17181a;--fg:#ecebe8;--mute:#9a9893;--acc:#8ad4b9;--bad:#f2a7a0;--line:#3a3a3a}
@media (prefers-color-scheme:light){:root{--bg:#f6f5f2;--card:#fff;--fg:#1b1b1a;--mute:#5f5d58;--acc:#16775a;--bad:#a13b31;--line:#cfcdc8}}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--fg);font:16px/1.5 system-ui,sans-serif;padding:24px 16px}
main{max-width:480px;margin:auto}h1{font-size:22px;margin:0 0 4px}p{color:var(--mute);margin:0 0 20px}
label{display:block;background:var(--card);border-radius:16px;padding:16px;margin-bottom:12px}
.row{display:flex;gap:8px;align-items:center;margin:10px 0 8px}
input{flex:1;min-width:0;padding:12px;border-radius:10px;border:1px solid var(--line);background:transparent;color:inherit;font:15px ui-monospace,monospace;min-height:44px}
.paste{width:auto;min-height:44px;padding:0 14px;border-radius:10px;border:1px solid var(--line);background:transparent;color:var(--acc);font-weight:600;font-size:14px;cursor:pointer}
input:focus-visible,button:focus-visible,a:focus-visible{outline:2px solid var(--acc);outline-offset:2px}
a{color:var(--acc);font-size:14px}.ok{color:var(--acc);font-size:13px}.no{color:var(--bad);font-size:13px}
button[type=submit]{width:100%;min-height:48px;border:0;border-radius:24px;background:var(--acc);color:#04130d;font-weight:600;font-size:16px;cursor:pointer}
.done{color:var(--acc);font-weight:600}small{display:block;color:var(--mute);margin-top:16px}
</style><main><h1>Chaves de API do relógio</h1><p>Cole só as que quiser trocar. Campos vazios mantêm a chave atual.</p>$banner
<form method=post>$rows<button type=submit>Salvar no relógio</button></form>
<small>A página só existe na sua rede Wi-Fi local (HTTP sem TLS), enquanto a tela de QR estiver aberta no relógio. Use apenas em redes confiáveis. As chaves ficam criptografadas no relógio.</small></main>
<script>
async function pasteKey(id){
  const el=document.getElementById('in-'+id);
  try{const t=(await navigator.clipboard.readText()||'').trim();if(t)el.value=t;else el.focus();}
  catch(e){el.focus();}
}
</script></html>"""
    }
}
