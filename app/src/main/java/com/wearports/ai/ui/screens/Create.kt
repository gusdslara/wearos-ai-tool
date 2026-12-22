package com.wearports.ai.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.speech.RecognizerIntent
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavController
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.Keyboard
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.Trash
import com.wearports.ai.AiApp
import com.wearports.ai.Routes
import com.wearports.ai.audio.VoiceRecorder
import com.wearports.ai.core.Job
import com.wearports.ai.core.JobKind
import com.wearports.ai.core.JobStatus
import com.wearports.ai.core.Provider
import com.wearports.ai.jobs.JobWorker
import com.wearports.ai.ui.markdown
import com.wearports.ai.ui.openOnPhone
import com.wearports.ai.ui.rememberTextInput
import com.wearports.ai.ui.rememberWithMic
import kotlinx.coroutines.launch

private val suggestions = mapOf(
    JobKind.IMAGE to listOf("Um farol ao pôr do sol em aquarela", "Ícone minimalista de um café", "Gato astronauta em estilo pixel art"),
    JobKind.VIDEO to listOf("Ondas quebrando em câmera lenta ao amanhecer", "Timelapse de uma cidade à noite", "Folha caindo numa poça d'água"),
    JobKind.RESEARCH to listOf("Melhores práticas de sono baseadas em estudos recentes", "Comparar carros elétricos compactos à venda no Brasil", "Estado atual da energia de fusão"),
)

@Composable
fun CreateScreen(nav: NavController, p: Provider, kind: JobKind) {
    val ctx = LocalContext.current
    val app = AiApp.instance
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val recorder = remember { VoiceRecorder() }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun submit(prompt: String) {
        val job = Job(provider = p.id, kind = kind, prompt = prompt)
        app.store.upsert(job)
        JobWorker.enqueue(ctx, job)
        nav.navigate(Routes.job(job.id)) { popUpTo("create/{p}/{kind}") { inclusive = true } }
    }

    val type = rememberTextInput { submit(it) }
    val systemStt = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { submit(it) }
        }
    }
    val speak = rememberWithMic(onDenied = { error = "Permita o microfone para ditar." }) {
        if (!app.ai.canTranscribeInCloud()) {
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Descreva o pedido")
            runCatching { systemStt.launch(i) }.onFailure { type("Descreva o pedido", null) }
            return@rememberWithMic
        }
        scope.launch {
            busy = "Ouvindo… toque para parar"
            runCatching {
                val wav = recorder.record() ?: return@runCatching null
                busy = "Transcrevendo…"
                app.ai.transcribe(wav, p)
            }.onSuccess { t -> busy = null; if (!t.isNullOrBlank()) submit(t) }
             .onFailure { busy = null; error = it.message }
        }
    }

    val title = when (kind) { JobKind.IMAGE -> "Criar imagem"; JobKind.VIDEO -> "Criar vídeo"; JobKind.RESEARCH -> "Pesquisa profunda" }
    Box(Modifier.fillMaxSize()) {
        ListScreen(edgeButton = { EdgeButton(onClick = speak) { Icon(Lucide.Mic, "Ditar pedido") } }) { spec ->
            header(title, spec)
            note(spec, when (kind) {
                JobKind.IMAGE -> "Descreva a imagem. Ela aparece aqui e em Criações."
                JobKind.VIDEO -> "Descreva a cena. O vídeo leva alguns minutos; você recebe um aviso."
                JobKind.RESEARCH -> "Faça a pergunta. O relatório com fontes leva de 5 a 30 min; você recebe um aviso."
            })
            error?.let { note(spec, it, error = true) }
            action(spec, "Digitar pedido", Lucide.Keyboard, tonal = false) { type(title, null) }
            header("Ideias", spec)
            suggestions[kind].orEmpty().forEach { s -> action(spec, s, Lucide.Sparkles) { submit(s) } }
        }
        busy?.let { Box(Modifier.clickable { recorder.stop() }) { BusyOverlay(it) } }
    }
}

@Composable
fun JobScreen(nav: NavController, id: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val jobs by AiApp.instance.store.jobs.collectAsState()
    val job = jobs.firstOrNull { it.id == id }
    var confirmDelete by remember { mutableStateOf(false) }
    var fullImage by remember { mutableStateOf(false) }
    if (job == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Item removido") }
        return
    }
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val p = Provider.of(job.provider)

    Box(Modifier.fillMaxSize()) {
        ListScreen { spec ->
            header(when (job.kind) { JobKind.IMAGE -> "Imagem"; JobKind.VIDEO -> "Vídeo"; JobKind.RESEARCH -> "Pesquisa" } + " · " + p.label, spec)
            note(spec, job.prompt)
            when (job.status) {
                JobStatus.RUNNING -> {
                    item { Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(40.dp)) } }
                    note(spec, "Trabalhando nisso. Pode sair do app: você recebe um aviso quando ficar pronto.")
                }
                JobStatus.FAILED -> note(spec, job.error ?: "Falhou", error = true)
                JobStatus.DONE -> when (job.kind) {
                    JobKind.IMAGE -> item {
                        val bmp = remember(job.result) {
                            runCatching { BitmapFactory.decodeFile(job.result, BitmapFactory.Options().apply { inSampleSize = 2 }) }.getOrNull()
                        }
                        if (bmp != null) {
                            Image(bmp.asImageBitmap(), contentDescription = "${job.prompt}. Toque para ampliar", contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)).clickable { fullImage = true })
                        }
                    }
                    JobKind.VIDEO -> item {
                        AndroidView(
                            factory = { c -> VideoView(c).apply {
                                setVideoPath(job.result)
                                setOnPreparedListener { mp -> mp.isLooping = true; start() }
                                setOnClickListener { if (isPlaying) pause() else start() }
                            } },
                            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)),
                        )
                    }
                    JobKind.RESEARCH -> {
                        // Split the report into paragraphs so the list can scale and scroll smoothly with the crown.
                        job.result.orEmpty().split(Regex("\n{2,}")).filter { it.isNotBlank() }.forEach { para ->
                            item { Text(markdown(para, accent, muted), Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 3.dp), style = MaterialTheme.typography.bodySmall) }
                        }
                        if (job.sources.isNotEmpty()) {
                            header("Fontes", spec)
                            job.sources.forEachIndexed { i, s ->
                                action(spec, "${i + 1}. ${s.title}", Lucide.Globe, "Abrir no celular") { scope.launch { openOnPhone(ctx, s.url) } }
                            }
                        }
                    }
                }
            }
            action(spec, if (confirmDelete) "Toque de novo para apagar" else "Apagar", Lucide.Trash, danger = confirmDelete) {
                if (!confirmDelete) confirmDelete = true
                else { JobWorker.cancel(ctx, job.id); AiApp.instance.store.deleteJob(job.id); nav.popBackStack() }
            }
        }
        if (fullImage && job.kind == JobKind.IMAGE) {
            val fullBmp = remember(job.result) { runCatching { BitmapFactory.decodeFile(job.result) }.getOrNull() }
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).clickable { fullImage = false },
                contentAlignment = Alignment.Center,
            ) {
                if (fullBmp != null) {
                    Image(fullBmp.asImageBitmap(), contentDescription = job.prompt, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}
