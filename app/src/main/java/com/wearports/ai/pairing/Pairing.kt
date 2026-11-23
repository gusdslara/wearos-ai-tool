package com.wearports.ai.pairing

import android.content.Context
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.wearports.ai.AiApp
import com.wearports.ai.core.KeyVault
import com.wearports.ai.core.Provider
import com.wearports.ai.net.Net
import com.wearports.ai.net.obj
import com.wearports.ai.net.s
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add

/** Message paths shared with the :companion phone app. Keep both copies in sync. */
object PairContract {
    const val PATH_KEYS = "/wearai/keys"           // phone -> watch: {"gemini":"…","openai":"…","perplexity":"…"}; "" removes
    const val PATH_STATUS = "/wearai/status"       // phone -> watch: asks which providers are configured
    const val PATH_ACK = "/wearai/ack"             // watch -> phone: {"configured":["gemini",…]}
    const val CAPABILITY_PHONE = "wearai_companion"
    const val SETUP_URI = "wearai://setup"
}

/** Applies a JSON payload of keys (from the phone app or the Wi-Fi page). Returns how many changed. */
fun applyKeysPayload(vault: KeyVault, json: String): Int {
    val o = runCatching { Net.json.parseToJsonElement(json).obj() }.getOrNull() ?: return 0
    var n = 0
    Provider.entries.forEach { p ->
        if (o.containsKey(p.id)) { vault.set(p, o.s(p.id)); n++ }
    }
    return n
}

fun statusPayload(vault: KeyVault): ByteArray = buildJsonObject {
    putJsonArray("configured") { vault.configured.value.forEach { add(it.id) } }
    put("watch", android.os.Build.MODEL)
}.toString().toByteArray()

/** Receives keys from the companion app over the Wear Data Layer (Bluetooth or cloud relay). */
class PhoneKeysService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val vault = AiApp.instance.vault
        when (event.path) {
            PairContract.PATH_KEYS -> applyKeysPayload(vault, String(event.data))
            PairContract.PATH_STATUS -> Unit
            else -> return
        }
        reply(this, event.sourceNodeId, vault)
    }

    companion object {
        fun reply(ctx: Context, nodeId: String, vault: KeyVault) {
            Wearable.getMessageClient(ctx).sendMessage(nodeId, PairContract.PATH_ACK, statusPayload(vault))
        }
    }
}
