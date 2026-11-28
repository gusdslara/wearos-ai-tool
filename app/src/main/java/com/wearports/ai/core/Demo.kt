package com.wearports.ai.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import com.wearports.ai.net.ChatEvent
import com.wearports.ai.net.RemoteJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Demo mode for screenshots and showcases: every provider looks configured, answers stream
 * from canned text, the voice call is simulated and the gallery is pre-filled. No network.
 * Turn it on in Ajustes > Avançado, or with:
 *   adb shell am start -n com.wearports.ai/.MainActivity --ez demo true
 */
object Demo {
    private const val PREFIX = "demo-"
    private val minute = 60_000L

    fun apply(on: Boolean, store: Store, vault: KeyVault) {
        vault.demo = on
        if (on) seed(store) else clear(store)
    }

    private fun clear(store: Store) {
        store.conversations.value.filter { it.id.startsWith(PREFIX) }.forEach { store.deleteConversation(it.id) }
        store.jobs.value.filter { it.id.startsWith(PREFIX) }.forEach { store.deleteJob(it.id) }
    }

    private fun seed(store: Store) {
        clear(store)
        val now = System.currentTimeMillis()
        store.upsert(Job(id = "${PREFIX}video", provider = Provider.GEMINI.id, kind = JobKind.VIDEO,
            prompt = "Ondas quebrando em câmera lenta ao amanhecer", createdAt = now - 2 * minute))
        store.upsert(Job(id = "${PREFIX}research", provider = Provider.PERPLEXITY.id, kind = JobKind.RESEARCH,
            prompt = "Comparar carros elétricos compactos à venda no Brasil", status = JobStatus.DONE,
            result = REPORT, sources = REPORT_SOURCES, createdAt = now - 40 * minute))
        listOf(
            Triple("${PREFIX}img1", "Um farol ao pôr do sol em aquarela", 0),
            Triple("${PREFIX}img2", "Gato astronauta em estilo pixel art", 1),
        ).forEach { (id, prompt, style) ->
            val f = File(store.mediaDir, "$id.jpg").apply { writeBytes(art(style)) }
            store.upsert(Job(id = id, provider = if (style == 0) Provider.GEMINI.id else Provider.OPENAI.id, kind = JobKind.IMAGE,
                prompt = prompt, status = JobStatus.DONE, result = f.absolutePath, createdAt = now - (15 + style * 30) * minute))
        }
        CONVERSATIONS.reversed().forEach { store.upsert(it) }
    }

    // ---- canned API behaviour ------------------------------------------------------------------

    fun chat(p: Provider, question: String): Flow<ChatEvent> = flow {
        val answer = ANSWERS[p]!!
        for (chunk in answer.chunked(7)) { emit(ChatEvent.Delta(chunk)); delay(28) }
        emit(ChatEvent.Done(if (p == Provider.OPENAI) emptyList() else WEATHER_SOURCES, null))
    }

    suspend fun transcribe(): String { delay(700); return "Qual a melhor hora para correr hoje em São Paulo?" }

    suspend fun image(prompt: String): ByteArray {
        delay(2500)
        val p = prompt.lowercase()
        return art(when { "gato" in p || "cat" in p -> 1; "farol" in p || "lighthouse" in p -> 0; else -> 2 })
    }

    suspend fun research(): RemoteJob { delay(3000); return RemoteJob("demo", true, false, REPORT, REPORT_SOURCES, null) }

    /** Procedural artwork so the gallery has real pixels without shipping images. */
    fun art(style: Int, size: Int = 640): ByteArray {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val s = size.toFloat()
        if (style == 0) {
            // Watercolour sunset over the sea with a lighthouse.
            p.shader = LinearGradient(0f, 0f, 0f, s * .62f, intArrayOf(0xFF2B2D5C.toInt(), 0xFFE56B5D.toInt(), 0xFFF6C177.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, s, s * .62f, p)
            p.shader = RadialGradient(s * .5f, s * .6f, s * .16f, 0xFFFFE6A8.toInt(), 0x00FFE6A8, Shader.TileMode.CLAMP)
            c.drawCircle(s * .5f, s * .6f, s * .16f, p)
            p.shader = LinearGradient(0f, s * .6f, 0f, s, 0xFF2F5D7C.toInt(), 0xFF0E2233.toInt(), Shader.TileMode.CLAMP)
            c.drawRect(0f, s * .6f, s, s, p)
            p.shader = null
            p.color = 0x55FFE6A8
            for (i in 0..7) c.drawRect(s * (.42f + i % 3 * .03f), s * (.64f + i * .04f), s * (.58f - i % 2 * .03f), s * (.65f + i * .04f), p)
            p.color = 0xFF151A26.toInt()
            c.drawRect(s * .70f, s * .34f, s * .76f, s * .62f, p)
            c.drawRect(s * .685f, s * .30f, s * .775f, s * .345f, p)
            p.color = 0xFFF2F0E6.toInt()
            for (i in 0..2) c.drawRect(s * .70f, s * (.40f + i * .07f), s * .76f, s * (.425f + i * .07f), p)
            p.color = 0xFFFFE08A.toInt()
            c.drawCircle(s * .73f, s * .32f, s * .018f, p)
            p.color = 0xFF10151F.toInt()
            c.drawOval(s * .55f, s * .58f, s * 1.05f, s * .68f, p)
        } else if (style == 2) {
            // Minimal flat coffee icon.
            p.color = 0xFFF3E9DC.toInt(); c.drawRect(0f, 0f, s, s, p)
            p.color = 0xFFE0B98F.toInt(); c.drawCircle(s * .5f, s * .5f, s * .36f, p)
            p.color = 0xFF3B2A20.toInt()
            c.drawRoundRect(s * .32f, s * .40f, s * .62f, s * .70f, s * .05f, s * .05f, p)   // cup
            p.style = Paint.Style.STROKE; p.strokeWidth = s * .035f
            c.drawCircle(s * .65f, s * .53f, s * .06f, p)                                    // handle
            p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = s * .022f; p.color = 0xFF8A5A3C.toInt()
            for (i in 0..2) {                                                                // steam
                val x = s * (.39f + i * .08f)
                val path = android.graphics.Path().apply { moveTo(x, s * .35f); cubicTo(x - s * .03f, s * .31f, x + s * .03f, s * .28f, x, s * .24f) }
                c.drawPath(path, p)
            }
            p.style = Paint.Style.FILL
            p.color = 0xFF3B2A20.toInt(); c.drawRoundRect(s * .27f, s * .71f, s * .70f, s * .74f, s * .015f, s * .015f, p) // saucer
        } else {
            // Pixel-art cat astronaut.
            p.color = 0xFF0D1030.toInt(); c.drawRect(0f, 0f, s, s, p)
            val px = s / 32
            p.color = 0xFFE8E6FF.toInt()
            listOf(3 to 4, 27 to 6, 6 to 25, 24 to 27, 14 to 2, 29 to 18, 2 to 15).forEach { (x, y) -> c.drawRect(x * px, y * px, (x + 1) * px, (y + 1) * px, p) }
            fun block(x: Int, y: Int, w: Int, h: Int, color: Int) { p.color = color; c.drawRect(x * px, y * px, (x + w) * px, (y + h) * px, p) }
            block(9, 9, 14, 14, 0xFFDDE3EA.toInt())   // helmet
            block(11, 11, 10, 9, 0xFF6FB7E8.toInt())  // visor
            block(12, 13, 8, 6, 0xFFF0A04B.toInt())   // cat face
            block(12, 11, 2, 2, 0xFFF0A04B.toInt()); block(18, 11, 2, 2, 0xFFF0A04B.toInt()) // ears
            block(14, 15, 1, 1, 0xFF1B1B1B.toInt()); block(17, 15, 1, 1, 0xFF1B1B1B.toInt()) // eyes
            block(15, 17, 2, 1, 0xFFE0607E.toInt())   // nose
            block(10, 23, 12, 6, 0xFFDDE3EA.toInt())  // suit
            block(14, 24, 4, 2, 0xFFE0607E.toInt())   // badge
            block(7, 24, 3, 3, 0xFFB8C2CC.toInt()); block(22, 24, 3, 3, 0xFFB8C2CC.toInt())
            block(24, 9, 4, 4, 0xFFF6C177.toInt())    // planet
        }
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    // ---- content ---------------------------------------------------------------------------------

    private val WEATHER_SOURCES = listOf(
        Source("Previsão do tempo · INMET", "https://portal.inmet.gov.br"),
        Source("Qualidade do ar · CETESB", "https://cetesb.sp.gov.br"),
    )

    private val ANSWERS = mapOf(
        Provider.GEMINI to "Hoje o melhor horário é **entre 6h e 7h30**: cerca de 17 °C e ar mais limpo.\n\n- Depois das 11h passa de 28 °C\n- Chuva fraca prevista às 18h\n\nLeve água e protetor solar.",
        Provider.OPENAI to "Corra **cedo, por volta das 6h30**. A temperatura fica amena e o UV ainda está baixo. Se só puder à noite, prefira depois das 19h, quando a chuva passar.",
        Provider.PERPLEXITY to "O melhor horário é **6h–7h** [1]. A qualidade do ar em São Paulo está **boa** pela manhã e piora à tarde [2]. Há 60% de chance de chuva no fim do dia [1].",
    )

    private val CONVERSATIONS = listOf(
        Conversation(id = "${PREFIX}c1", provider = Provider.GEMINI.id, title = "Melhor hora para correr",
            messages = listOf(
                Msg("user", "Qual a melhor hora para correr hoje em São Paulo?", viaVoice = true),
                Msg("assistant", ANSWERS[Provider.GEMINI]!!, WEATHER_SOURCES),
            )),
        Conversation(id = "${PREFIX}c2", provider = Provider.GEMINI.id, title = "Receita rápida com ovos",
            messages = listOf(
                Msg("user", "Uma receita rápida com ovos e espinafre"),
                Msg("assistant", "**Omelete de espinafre (10 min)**\n1. Refogue 1 xícara de espinafre\n2. Bata 3 ovos com sal\n3. Junte e dobre ao firmar\n\nFinalize com queijo ralado."),
            )),
        Conversation(id = "${PREFIX}c3", provider = Provider.OPENAI.id, title = "Resposta para o e-mail",
            messages = listOf(
                Msg("user", "Me ajuda a responder que chego 15 minutos atrasado na reunião", viaVoice = true),
                Msg("assistant", "Claro:\n\n> Oi, pessoal! Vou chegar uns 15 minutos atrasado. Podem começar sem mim e eu me atualizo quando entrar. Obrigado!"),
            )),
        Conversation(id = "${PREFIX}c4", provider = Provider.PERPLEXITY.id, title = "Corrida em São Paulo",
            messages = listOf(
                Msg("user", "Qual a melhor hora para correr hoje em São Paulo?", viaVoice = true),
                Msg("assistant", ANSWERS[Provider.PERPLEXITY]!!, WEATHER_SOURCES),
            )),
    )

    private val REPORT = """
## Resumo
Três compactos elétricos dominam o mercado brasileiro em 2026: **BYD Dolphin Mini**, **Renault Kwid E-Tech** e **GWM Ora 03**. O Dolphin Mini lidera em custo-benefício [1].

## Comparativo
- **BYD Dolphin Mini**: 280 km de autonomia (PBEV), recarga DC 30 kW [1]
- **Renault Kwid E-Tech**: 180 km, o mais barato para manter [2]
- **GWM Ora 03**: 315 km, melhor acabamento e assistências [3]

## Custos
Rodando 1.000 km/mês, a energia custa cerca de **R$ 110** contra R$ 600 de gasolina [2]. O IPVA é isento ou reduzido em vários estados [4].

## Recomendação
Para uso urbano, o **Dolphin Mini** equilibra preço e autonomia. Quem pega estrada com frequência deve considerar o **Ora 03** [3].
""".trim()

    private val REPORT_SOURCES = listOf(
        Source("Autonomia PBEV 2026 · Inmetro", "https://www.gov.br/inmetro"),
        Source("Custo por km de elétricos · ABVE", "https://abve.org.br"),
        Source("Teste GWM Ora 03 · Quatro Rodas", "https://quatrorodas.abril.com.br"),
        Source("IPVA de veículos elétricos por estado", "https://www.gov.br"),
    )
}
