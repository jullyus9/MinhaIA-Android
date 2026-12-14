package br.com.minhaia.android

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collect
import java.io.File
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Conversation
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private val Navy = Color(0xFF071426)
private val Panel = Color(0xFF10243D)
private val Blue = Color(0xFF2583F5)
private val Pale = Color(0xFFEAF2FC)
private val Muted = Color(0xFF9DB0C7)

data class ChatMessage(val role: String, val content: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("minhaia", MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Blue, background = Navy, surface = Panel, onBackground = Pale, onSurface = Pale)) {
                MinhaIAApp(
                    initialEndpoint = prefs.getString("endpoint", "https://api.openai.com/v1/chat/completions") ?: "",
                    initialModel = prefs.getString("model", "gpt-4o-mini") ?: "",
                    initialKey = prefs.getString("key", "") ?: "",
                    saveSettings = { endpoint, model, key -> prefs.edit().putString("endpoint", endpoint).putString("model", model).putString("key", key).apply() },
                    saveHistory = { messages ->
                        val array = JSONArray()
                        messages.forEach { array.put(JSONObject().put("role", it.role).put("content", it.content)) }
                        prefs.edit().putString("history", array.toString()).apply()
                    },
                    initialHistory = runCatching {
                        val array = JSONArray(prefs.getString("history", "[]") ?: "[]")
                        (0 until array.length()).map { i -> array.getJSONObject(i).let { ChatMessage(it.getString("role"), it.getString("content")) } }
                    }.getOrDefault(emptyList())
                )
            }
        }
    }
}

@Composable
private fun MinhaIAApp(
    initialEndpoint: String,
    initialModel: String,
    initialKey: String,
    saveSettings: (String, String, String) -> Unit,
    saveHistory: (List<ChatMessage>) -> Unit,
    initialHistory: List<ChatMessage>
) {
    var endpoint by remember { mutableStateOf(initialEndpoint) }
    var model by remember { mutableStateOf(initialModel) }
    var apiKey by remember { mutableStateOf(initialKey) }
    var messages by remember { mutableStateOf(initialHistory) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf("") }
    var localEngine by remember { mutableStateOf<Engine?>(null) }
    var localConversation by remember { mutableStateOf<Conversation?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        val savedModel = File(context.filesDir, "gemma3-1b-it-int4.litertlm")
        if (savedModel.exists() && savedModel.length() > 100_000_000L) {
            busy = true
            info = "Carregando o modelo local salvo neste aparelho..."
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val engine = Engine(EngineConfig(modelPath = savedModel.absolutePath, backend = Backend.CPU()))
                    engine.initialize()
                    Pair(engine, engine.createConversation())
                }
                localEngine = loaded.first
                localConversation = loaded.second
                info = "IA local pronta. Você pode conversar sem chave de API e sem internet."
            } catch (e: Exception) {
                info = "O modelo salvo não pôde ser iniciado: ${e.message ?: "verifique a memória disponível"}"
            } finally { busy = false }
        }
    }
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                info = "Importando e preparando o modelo local. Isso pode levar alguns minutos..."
                try {
                    val loaded = withContext(Dispatchers.IO) {
                        val modelFile = File(context.filesDir, "gemma3-1b-it-int4.litertlm")
                        context.contentResolver.openInputStream(uri)?.use { source ->
                            modelFile.outputStream().use { destination -> source.copyTo(destination) }
                        } ?: error("Não foi possível abrir o arquivo selecionado.")
                        val engine = Engine(EngineConfig(modelPath = modelFile.absolutePath, backend = Backend.CPU()))
                        engine.initialize()
                        Pair(engine, engine.createConversation())
                    }
                    localEngine = loaded.first
                    localConversation = loaded.second
                    info = "IA local pronta. Agora você pode conversar sem chave de API e sem internet."
                } catch (e: Exception) {
                    info = "Não foi possível carregar o modelo: ${e.message ?: "arquivo incompatível ou memória insuficiente"}"
                } finally { busy = false }
            }
        }
    }
    val listState = rememberLazyListState()

    suspend fun sendMessage(overrideText: String? = null) {
        val prompt = (overrideText ?: input).trim()
        if (prompt.isEmpty() || busy) return
        if (localConversation == null && apiKey.isBlank()) {
            info = "Para usar sem chave, baixe o Gemma 3 1B e toque em Importar modelo. Se preferir, configure uma API nas configurações."
            return
        }
        val previousMessages = messages
        val updated = previousMessages + ChatMessage("user", prompt)
        messages = updated
        saveHistory(updated)
        input = ""
        busy = true
        info = ""
        try {
            val answer = if (localConversation != null) {
                withContext(Dispatchers.IO) {
                    val output = StringBuilder()
                    localConversation!!.sendMessageAsync(prompt).collect { chunk -> output.append(chunk.toString()) }
                    output.toString().trim().ifBlank { "Não consegui gerar uma resposta. Tente novamente." }
                }
            } else {
                withContext(Dispatchers.IO) { requestAI(endpoint, model, apiKey, updated) }
            }
            messages = updated + ChatMessage("assistant", answer)
            saveHistory(messages)
        } catch (e: Exception) {
            // Preserve the prompt so the user can correct settings or retry without retyping.
            messages = previousMessages
            saveHistory(previousMessages)
            input = prompt
            info = "Falha ao consultar a IA: ${e.message ?: "verifique endpoint, modelo, chave de API e internet"}. Sua mensagem foi preservada; corrija e toque em Enviar novamente."
        } finally { busy = false }
    }

    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) {
                input = if (input.isBlank()) spoken else input.trimEnd() + " " + spoken
                info = "Texto reconhecido. Confira a mensagem e toque em Enviar."
            } else {
                info = "Nenhuma fala foi identificada. Tente novamente em um local mais silencioso."
            }
        } else {
            info = "Reconhecimento cancelado. Toque no microfone para tentar novamente."
        }
    }
    val speechIntent = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale sua mensagem")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
    }

    LaunchedEffect(messages.size, busy) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Column(Modifier.fillMaxSize().background(Navy)) {
        Row(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { messages = emptyList(); saveHistory(messages); info = "" }) { Icon(Icons.Default.Add, contentDescription = "Nova conversa", tint = Pale) }
            Column(Modifier.weight(1f)) {
                Text("MinhaIA", color = Pale, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(if (localConversation != null) "IA local • funciona offline" else "Assistente com IA local", color = Muted, fontSize = 11.sp)
            }
            IconButton(onClick = { settingsOpen = true }) { Icon(Icons.Default.Settings, contentDescription = "Configurações", tint = Pale) }
        }

        Row(
            Modifier.fillMaxWidth().background(Navy).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://huggingface.co/litert-community/Gemma3-1B-IT"))) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            ) { Text("Baixar modelo (584 MB)", fontSize = 11.sp) }
            OutlinedButton(
                onClick = { modelPicker.launch(arrayOf("*/*")) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            ) { Text(if (localConversation == null) "Importar modelo" else "Modelo pronto", fontSize = 11.sp) }
        }

        if (messages.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.size(76.dp).background(Blue, CircleShape), contentAlignment = Alignment.Center) { Text("M", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold) }
                Spacer(Modifier.height(22.dp))
                Text("Olá! Eu sou a MinhaIA.", color = Pale, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("Digite ou fale comigo. Como posso ajudar?", color = Muted, fontSize = 15.sp)
                Spacer(Modifier.height(24.dp))
                listOf("Explique um assunto de forma simples", "Ajude-me a criar um projeto", "Escreva um texto para mim").forEach { suggestion ->
                    Surface(Modifier.fillMaxWidth().padding(vertical = 5.dp).clickable { input = suggestion }, color = Panel, shape = RoundedCornerShape(14.dp)) {
                        Text(suggestion, Modifier.padding(15.dp), color = Pale, fontSize = 14.sp)
                    }
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), state = listState, contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(messages) { message ->
                    val isUser = message.role == "user"
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
                        Surface(color = if (isUser) Blue else Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.widthIn(max = 320.dp)) {
                            Text(message.content, Modifier.padding(14.dp), color = Color.White, fontSize = 15.sp, lineHeight = 22.sp)
                        }
                    }
                }
                if (busy) item { Text("MinhaIA está pensando...", Modifier.padding(8.dp), color = Muted, fontSize = 13.sp) }
            }
        }

        if (info.isNotBlank()) Text(info, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), color = Color(0xFFFFC36B), fontSize = 12.sp)
        Row(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f).background(Navy, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 13.dp)) {
                if (input.isEmpty()) Text("Digite sua mensagem...", color = Muted, fontSize = 14.sp)
                BasicTextField(value = input, onValueChange = { input = it }, modifier = Modifier.fillMaxWidth(), enabled = !busy, textStyle = androidx.compose.ui.text.TextStyle(color = Pale, fontSize = 15.sp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { scope.launch { sendMessage() } }), maxLines = 5)
            }
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = {
                    runCatching { speechLauncher.launch(speechIntent) }
                        .onFailure { info = "Reconhecimento de voz indisponível neste aparelho. Verifique se há um serviço de voz instalado." }
                },
                enabled = !busy,
                modifier = Modifier.size(46.dp).background(Color(0xFF203A58), CircleShape)
            ) {
                Icon(Icons.Default.Mic, contentDescription = "Ditar mensagem", tint = Pale)
            }
            Button(
                onClick = { scope.launch { sendMessage() } },
                enabled = input.isNotBlank() && !busy,
                modifier = Modifier.height(46.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Blue,
                    disabledContainerColor = Color(0xFF33465D)
                )
            ) {
                Icon(Icons.Default.ArrowUpward, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(5.dp))
                Text("Enviar", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
        Text("As respostas podem conter erros. Confira informações importantes.", Modifier.fillMaxWidth().background(Panel).padding(bottom = 8.dp), color = Muted, fontSize = 10.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }

    if (settingsOpen) {
        AlertDialog(
            onDismissRequest = { settingsOpen = false }, containerColor = Panel,
            title = { Text("Configurações da IA", color = Pale) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Endereço da API compatível com OpenAI", color = Muted, fontSize = 12.sp)
                    OutlinedTextField(value = endpoint, onValueChange = { endpoint = it }, singleLine = true, label = { Text("Endpoint") })
                    OutlinedTextField(value = model, onValueChange = { model = it }, singleLine = true, label = { Text("Modelo") })
                    OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(), label = { Text("Chave de API") })
                    Text("A chave fica salva somente neste aparelho. Não compartilhe seu APK com sua chave pessoal.", color = Muted, fontSize = 11.sp)
                }
            },
            confirmButton = { TextButton(onClick = { saveSettings(endpoint.trim(), model.trim(), apiKey.trim()); settingsOpen = false; info = "Configurações salvas." }) { Text("Salvar", color = Blue) } },
            dismissButton = { TextButton(onClick = { settingsOpen = false }) { Text("Cancelar", color = Muted) } }
        )
    }
}

private fun requestAI(endpoint: String, model: String, apiKey: String, history: List<ChatMessage>): String {
    require(endpoint.startsWith("https://")) { "Use um endereço HTTPS válido." }
    val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"; connectTimeout = 20000; readTimeout = 60000; doOutput = true
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("Authorization", "Bearer $apiKey")
    }
    try {
        val payload = JSONObject().put("model", model).put("messages", JSONArray().apply {
            history.forEach { put(JSONObject().put("role", it.role).put("content", it.content)) }
        }).put("temperature", 0.7)
        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream.bufferedReader().use { it.readText() }
        if (code !in 200..299) {
            val detail = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
            throw IllegalStateException(detail?.takeIf { it.isNotBlank() } ?: "Erro HTTP $code")
        }
        return JSONObject(body).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
    } finally { connection.disconnect() }
}
