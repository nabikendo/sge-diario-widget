package br.to.seduc.sgediariowidget

import android.annotation.SuppressLint
import android.content.Intent
import android.content.SharedPreferences
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.app.Activity
import android.app.HandoffActivityData
import android.app.HandoffActivityDataRequestInfo
import android.content.ComponentName
import android.os.PersistableBundle
import android.provider.ContactsContract
import android.provider.ContactsPickerSessionContract
import androidx.activity.result.contract.ActivityResultContracts
import br.to.seduc.sgediariowidget.worker.LembreteWorker
import android.webkit.CookieManager
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import android.app.DownloadManager
import android.app.TimePickerDialog
import android.os.Environment
import androidx.activity.enableEdgeToEdge
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.withResumed
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import br.to.seduc.sgediariowidget.worker.SgeNoturnoWorker
import br.to.seduc.sgediariowidget.worker.SgeExtrasWorker
import java.io.File
import java.io.IOException
import java.time.LocalDate
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material3.MaterialTheme
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import br.to.seduc.sgediariowidget.data.*
import br.to.seduc.sgediariowidget.widget.SgeWidgets
import br.to.seduc.sgediariowidget.widget.SgeWidgetStore
import br.to.seduc.sgediariowidget.worker.SgeSyncWorker
import br.to.seduc.sgediariowidget.worker.SgeDocentesWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONTokener

class MainActivity : ComponentActivity() {
    private var handoffRecebido by mutableStateOf<PedidoHandoff?>(null)
    private var handoffAtual = ContextoHandoff(0)
    private var semanaSelecionada by mutableStateOf(LocalDate.now())
    private lateinit var atualizador: SgeAtualizador
    private var backupPendente by mutableStateOf<SgeBackup.Validado?>(null)
    private var lotePronto by mutableStateOf<ArquivosLote?>(null)
    private var loteCompartilhado = false
    private var operando by mutableStateOf(false)
    private var pdfParaContato: File? = null
    private val escolherContatoPdf = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val arquivo = pdfParaContato.also { pdfParaContato = null } ?: return@registerForActivityResult
        val contato = r.data?.data
        // Desistiu do contato: o PDF não vai a lugar nenhum.
        if (r.resultCode != Activity.RESULT_OK || contato == null) { arquivo.delete(); return@registerForActivityResult }
        runCatching {
            val pdf = FileProvider.getUriForFile(this, "$packageName.arquivos", arquivo)
            val email = contentResolver.query(contato, arrayOf(ContactsContract.Data.DATA1), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }?.takeIf { it.contains('@') } ?: error("Contato sem e-mail disponível")
            val enviar = Intent(Intent.ACTION_SEND).setType("application/pdf")
                .putExtra(Intent.EXTRA_EMAIL, arrayOf(email)).putExtra(Intent.EXTRA_STREAM, pdf)
                .apply { setClipDataSafely(pdf, "Relatório SGE", "application/pdf"); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            startActivity(Intent.createChooser(enviar, "Compartilhar PDF com $email"))
        }.onFailure { arquivo.delete(); aviso("Não foi possível obter o e-mail deste contato. Compartilhe o PDF pelo menu normal.") }
    }
    private val criarBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { quandoAtiva { comProtecao { salvarBackup(it, null) } } }
    }
    /** Pergunta da senha aberta: false é para arquivo, true é para o Google Drive. */
    private var perguntaSenhaBackup by mutableStateOf<Boolean?>(null)
    private var senhaDoArquivo: CharArray? = null
    private val criarBackupComSenha = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val senha = senhaDoArquivo; senhaDoArquivo = null
        when {
            uri == null -> senha?.fill('\u0000')
            senha != null -> quandoAtiva { comProtecao { salvarBackup(uri, senha) } }
            // O Android fechou o app com o seletor aberto e a senha, que só fica na memória, se perdeu.
            else -> {
                runCatching { android.provider.DocumentsContract.deleteDocument(contentResolver, uri) }
                aviso("O backup não foi criado. Tente de novo e digite a senha outra vez.")
            }
        }
    }
    private fun criarBackupEscolhido(nuvem: Boolean, senha: CharArray?) {
        val nome = "SGE-Diario-backup-${LocalDate.now()}"
        when {
            nuvem -> backupNuvem(senha)
            senha == null -> criarBackup.launch("$nome.json")
            else -> { senhaDoArquivo = senha; criarBackupComSenha.launch("$nome.${SgeBackupSenha.EXTENSAO}") }
        }
    }
    private var backupComSenha by mutableStateOf<ByteArray?>(null)
    private var senhaBackupErrada by mutableStateOf(false)
    /** Cópia do arquivo ou do Drive: com senha, pergunta antes; sem senha, já mostra o resumo para confirmar. */
    private suspend fun receberBackup(bytes: ByteArray) {
        val aberto = if (SgeBackupSenha.cifrado(bytes)) null else withContext(Dispatchers.Default) { SgeBackup.validar(bytes.toString(Charsets.UTF_8)) }
        lifecycle.withResumed { comProtecao { if (aberto != null) backupPendente = aberto else { senhaBackupErrada = false; backupComSenha = bytes } } }
    }
    private fun abrirBackupComSenha(bytes: ByteArray, senha: CharArray) {
        lifecycleScope.launch {
            operando = true
            try {
                backupPendente = withContext(Dispatchers.Default) { SgeBackupSenha.abrir(bytes, senha) }
                backupComSenha = null
            } catch (e: CancellationException) { throw e }
            catch (_: SgeArquivoTurmas.SenhaIncorreta) { senhaBackupErrada = true }
            catch (_: Exception) { backupComSenha = null; aviso("Backup inválido ou incompatível. Nenhum dado foi alterado.") }
            finally { senha.fill('\u0000'); operando = false }
        }
    }
    private val abrirBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { lifecycleScope.launch {
            try {
                receberBackup(withContext(Dispatchers.IO) { contentResolver.openInputStream(it)!!.use { entrada -> entrada.readBytesLimitados(SgeBackupSenha.LIMITE) } })
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { aviso("Backup inválido ou incompatível. Nenhum dado foi alterado.") }
        } }
    }
    private var acaoNuvemPendente: ((String) -> Unit)? = null
    private val autorizarDrive = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val acao = acaoNuvemPendente; acaoNuvemPendente = null
        val token = runCatching { Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(r.data).accessToken }.getOrNull()
        if (token != null && acao != null) acao(token) else aviso("Autorização do Google Drive não concedida. Nada foi enviado nem alterado.")
    }
    /** Pede o escopo drive.appdata (pasta oculta do app); o Google mostra a escolha da conta e o consentimento se preciso. */
    private fun comDrive(acao: (String) -> Unit) {
        val pedido = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SgeDriveBackup.ESCOPO))).build()
        Identity.getAuthorizationClient(this).authorize(pedido)
            .addOnSuccessListener { res ->
                val intencao = res.pendingIntent
                if (res.hasResolution() && intencao != null) {
                    acaoNuvemPendente = acao
                    autorizarDrive.launch(IntentSenderRequest.Builder(intencao.intentSender).build())
                } else res.accessToken?.let(acao) ?: aviso("Não foi possível obter acesso ao Google Drive.")
            }
            .addOnFailureListener { aviso(mensagemNuvem(it)) }
    }
    private fun mensagemNuvem(e: Throwable): String = when {
        e is SgeDriveBackup.SemBackup -> e.message.orEmpty()
        e is SgeDriveBackup.Falha && (e.codigo == 401 || e.codigo == 403) -> "O Google Drive recusou o acesso. Tente novamente e aceite a autorização."
        e is ApiException && e.statusCode == 7 -> "Sem conexão com a internet. Conecte-se e tente novamente."
        e is ApiException && e.statusCode == 10 -> "Backup na nuvem ainda não está configurado neste aplicativo (falta o cliente OAuth do Google). Use o backup em arquivo."
        e is ApiException -> "Não foi possível acessar a conta Google (código ${e.statusCode})."
        e is IOException && e !is SgeDriveBackup.Falha -> "Sem conexão com a internet. Conecte-se e tente novamente."
        e is SgeDriveBackup.Falha -> "O Google Drive respondeu com erro ${e.codigo}. Tente novamente mais tarde."
        else -> "O backup na nuvem está inválido ou incompatível. Nenhum dado foi alterado."
    }
    private fun backupNuvem(senha: CharArray?) {
        comDrive { token -> lifecycleScope.launch {
            operando = true
            try {
                val valores = getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE).all
                val versao = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
                val anteriorApagado = withContext(Dispatchers.IO) {
                    val texto = SgeBackup.criar(valores, versao)
                    SgeBackup.validar(texto)
                    if (senha == null) { SgeDriveBackup.enviar(token, texto); true }
                    else SgeDriveBackup.enviarComSenha(token, SgeBackupSenha.cifrar(texto, senha))
                }
                aviso(when {
                    senha == null -> "Backup enviado ao Google Drive (pasta oculta do app)."
                    anteriorApagado -> "Backup com senha enviado ao Google Drive (pasta oculta do app)."
                    else -> "Backup com senha enviado, mas a cópia anterior continua no Drive. Envie de novo mais tarde para apagá-la."
                })
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { aviso(mensagemNuvem(e)) }
            finally { senha?.fill('\u0000'); operando = false }
        } }
    }
    private fun restaurarNuvem() {
        comDrive { token -> lifecycleScope.launch {
            operando = true
            try {
                receberBackup(withContext(Dispatchers.IO) { SgeDriveBackup.baixar(token) })
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { aviso(mensagemNuvem(e)) }
            finally { operando = false }
        } }
    }
    private lateinit var web: WebView
    private lateinit var protecao: CoordProtecao
    private val coordDesbloqueada = mutableStateOf(false)
    private val modoComputadorWeb = mutableStateOf(true)
    private data class WebDownload(val url: String, val userAgent: String?, val contentDisposition: String?, val mimeType: String?)
    private var downloadPendente: WebDownload? = null
    private val pedidoWidget = mutableStateOf<PedidoWidget?>(null)
    private val pedirNotificacao = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> definirLembrete(ok) }
    private val pedirNotificacaoConsulta = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private val pedirArmazenamento = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val arquivo = downloadPendente
        downloadPendente = null
        if (ok) arquivo?.let(::baixarWeb) else aviso("Permita acesso aos arquivos para salvar em Downloads.")
    }
    private var retornoArquivosWeb: android.webkit.ValueCallback<Array<Uri>>? = null
    private val escolherArquivosWeb = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val retorno = retornoArquivosWeb; retornoArquivosWeb = null
        retorno?.onReceiveValue(android.webkit.WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
    }
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)
        semanaSelecionada = lerSemanaHandoff(savedInstanceState?.getString("semana_selecionada"))
            ?: LocalDate.now()
        receberHandoff(intent)
        protecao = CoordProtecao(this)
        atualizador = SgeAtualizador(this)
        val prefs = getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE)
        // Dados de estudantes cifrados em repouso: migra o que ainda estiver em claro
        // (idempotente) e avisa se algo não pôde ser cifrado/decifrado, sem apagar nada.
        runCatching { SgeCifraLocal.migrar(this) }
        if (SgeCifraLocal.aviso(this)) android.os.Handler(android.os.Looper.getMainLooper()).post {
            aviso("Alguns dados cifrados de estudantes não puderam ser lidos neste aparelho. Nada foi apagado; se persistir, apague os dados locais em Ajustes e sincronize de novo.")
        }
        lifecycleScope.launch(Dispatchers.IO) { SgeArquivosTemporarios.limpar(SgeArquivosTemporarios.pasta(this@MainActivity)) }
        SgeSyncWorker.agendarPeriodico(this)
        SgeNoturnoWorker.agendar(this, prefs.getBoolean("coord_noturna", false))
        LembreteWorker.agendar(this, prefs.getBoolean("lembrete", false))
        SgeExtrasWorker.agendar(this)
        // Cookies permanecem no CookieManager; o app nunca copia a senha do formulário.
        prefs.edit().remove("sge_cookies").apply()
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.blockNetworkImage = SgeExtras.ler(this@MainActivity).economiaDados
            settings.setSupportMultipleWindows(false)
            val agenteCelular = settings.userAgentString.orEmpty()
            prefs.edit().putString("web_user_agent_celular", agenteCelular).apply()
            modoComputadorWeb.value = prefs.getBoolean("web_computador", true)
            SgeWebComputador.aplicar(settings, modoComputadorWeb.value, agenteCelular)
            // Consultas em segundo plano mantêm um agente desktop estável, independentemente do modo visível.
            prefs.edit().putString("web_user_agent", SgeWebComputador.agenteComputador(agenteCelular)).apply()
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                val arquivo = WebDownload(url, userAgent, contentDisposition, mimeType)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                    checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    downloadPendente = arquivo
                    pedirArmazenamento.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else baixarWeb(arquivo)
            }
            // Sem WebChromeClient o SGE não mostra alert/confirm/prompt nem abre o seletor de arquivos:
            // era isso que travava o lançamento de Conteúdo e Frequência.
            webChromeClient = SgeWebChromeClient(this@MainActivity) { retorno, intent ->
                retornoArquivosWeb?.onReceiveValue(null)
                retornoArquivosWeb = retorno
                runCatching { escolherArquivosWeb.launch(intent) }.onFailure { retornoArquivosWeb = null }.isSuccess
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                    val destino = request?.url ?: return false
                    when (SgeNavegacao.destino(destino.toString(), request.isForMainFrame)) {
                        SgeNavegacao.Destino.AQUI -> return false
                        SgeNavegacao.Destino.AQUI_COM_HTTPS -> { view?.loadUrl(SgeNavegacao.comHttps(destino.toString())); return true }
                        SgeNavegacao.Destino.FORA -> Unit
                    }
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, destino).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    return true
                }
                override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                    runOnUiThread { Toast.makeText(this@MainActivity, "O SGE Web foi reiniciado pelo sistema.", Toast.LENGTH_SHORT).show(); recreate() }
                    return true
                }
                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    // O Android não consulta a regra acima em envio de formulário nem ao reabrir a última página.
                    if (SgeNavegacao.outroSite(url)) {
                        view?.stopLoading(); view?.loadUrl(SgeSyncWorker.BASE + "/"); return
                    }
                    // Atualiza o endereço que a ponte do lançamento confere já no início da navegação,
                    // antes que o JavaScript da página nova rode.
                    SgeAutomacaoHost.injetor?.aoMudarUrl(url)
                }
                override fun onPageCommitVisible(view: WebView?, url: String?) { SgeWebComputador.viewport(view, modoComputadorWeb.value, url); verificarSessao() }
                override fun onPageFinished(view: WebView?, url: String?) {
                    SgeWebComputador.viewport(view, modoComputadorWeb.value, url)
                    SgeAtalhoWeb.aoPaginaPronta(view, url)
                    if (SgeWebComputador.ehLogin(url)) SgeSessaoStore.salvar(this@MainActivity, PerfilSge.EXPIRADO)
                    CookieManager.getInstance().flush(); verificarSessao(); extrairEscola(); instalarHook()
                    SgeAutomacaoHost.injetor?.aoMudarUrl(url)
                }
                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    SgeAutomacaoHost.injetor?.aoMudarUrl(url)
                }
            }
        }
        // Automação do Conteúdo Aplicado: a ponte JS precisa existir antes da primeira carga.
        val injetor = SgeInjetor(web, this)
        SgeAutomacaoHost.injetor = injetor
        SgeAutomacaoHost.escopo = lifecycleScope
        lifecycleScope.launch {
            SgeLancamentoSync.acompanhar(this@MainActivity, injetor) { Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show() }
        }
        val state = savedInstanceState?.getBundle("web_state")
        if (state == null || web.restoreState(state) == null) web.loadUrl(SgeSyncWorker.BASE + "/")
        SgeUi.carregar(this); SgeUi.aplicarJanela(this)
        registrarAtalhos()
        receberDestino(intent)
        val versao = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "Prévia"
        setContent {
            protecao.Ligar()
            var filtros by remember { mutableStateOf(SgeFiltrosStore.ler(this)) }
            var filtrosSalvos by remember { mutableStateOf(SgeFiltrosSalvosStore.ler(this)) }
            var organizacao by remember { mutableStateOf(SgeOrganizacao.ler(this)) }
            var economia by remember { mutableStateOf(SgeEconomia.ler(this)) }
            var historico by remember { mutableStateOf(SgeHistoricoStore.ler(this)) }
            var perfil by remember { mutableStateOf(SgeSessaoStore.perfil(this)) }
            var bloqueio by remember { mutableStateOf(SgeSessaoStore.protegida(this)) }
            var noturna by remember { mutableStateOf(prefs.getBoolean("coord_noturna", false)) }
            var statusNoturno by remember { mutableStateOf(prefs.getString("coord_noturna_status", "").orEmpty()) }
            var tema by remember { mutableStateOf(prefs.getInt("tema", 0)) }
            var cor by remember { mutableStateOf(prefs.getInt("estilo", 0)) }
            var painel by remember { mutableStateOf(SgePainelStore.ler(this)) }
            var coord by remember { mutableStateOf(SgeCoordStore.ler(this)) }
            var filaCoord by remember { mutableStateOf(SgeFila.ler(this)) }
            var pausaDiario by remember { mutableStateOf(SgePausaPessoal.ler(this)) }
            var docentes by remember { mutableStateOf(SgeDocentesStore.ler(this)) }
            var conhecidas by remember { mutableStateOf(SgeWidgetStore.conhecidas(this)) }
            var webVisivel by remember { mutableStateOf(false) }
            var papel by remember { mutableStateOf(prefs.getInt("papel", 0)) }
            var lembrete by remember { mutableStateOf(prefs.getBoolean("lembrete", false)) }
            var lembreteMinuto by remember { mutableStateOf(prefs.getInt("lembrete_minuto", 17 * 60).coerceIn(0, 1439)) }
            val scope = rememberCoroutineScope()
            DisposableEffect(this@MainActivity, webVisivel) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, evento ->
                    if (!BuildConfig.DISTRIBUICAO_PLAY && evento == Lifecycle.Event.ON_RESUME && !webVisivel && prefs.getBoolean("introducao_v2",false)) scope.launch { atualizador.verificar(false) }
                }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }
            DisposableEffect(prefs) {
                val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, chave -> if (chave == "turmas_escola") return@OnSharedPreferenceChangeListener; runOnUiThread {
                    if (chave == null || chave == "historico_semanal_v1") historico = SgeHistoricoStore.ler(this@MainActivity)
                    filtros = SgeFiltrosStore.ler(this@MainActivity)
                    filtrosSalvos = SgeFiltrosSalvosStore.ler(this@MainActivity)
                    organizacao = SgeOrganizacao.ler(this@MainActivity); economia = SgeEconomia.ler(this@MainActivity)
                    perfil = SgeSessaoStore.perfil(this@MainActivity); bloqueio = SgeSessaoStore.protegida(this@MainActivity)
                    noturna = prefs.getBoolean("coord_noturna", false); statusNoturno = prefs.getString("coord_noturna_status", "").orEmpty()
                    // Leitura pesada fora da thread principal: a sincronização grava a cada módulo.
                    if (chave == null || chave == "painel_v2") lifecycleScope.launch(Dispatchers.IO) { val p = SgePainelStore.ler(this@MainActivity); withContext(Dispatchers.Main) { painel = p } }
                    if (chave == null || chave == "painel_coord_v2" || chave == SgeEscopo.CHAVE_AREA) lifecycleScope.launch(Dispatchers.IO) { val c = SgeCoordStore.ler(this@MainActivity); withContext(Dispatchers.Main) { coord = c } }
                    filaCoord = SgeFila.ler(this@MainActivity)
                    if (::web.isInitialized) web.settings.blockNetworkImage = SgeExtras.ler(this@MainActivity).economiaDados
                    pausaDiario = SgePausaPessoal.ler(this@MainActivity)
                    docentes = SgeDocentesStore.ler(this@MainActivity)
                    conhecidas = SgeWidgetStore.conhecidas(this@MainActivity)
                    tema = prefs.getInt("tema", 0); cor = prefs.getInt("estilo", 0)
                    papel = prefs.getInt("papel", 0); lembrete = prefs.getBoolean("lembrete", false)
                    lembreteMinuto = prefs.getInt("lembrete_minuto", 17 * 60).coerceIn(0, 1439)
                } }
                prefs.registerOnSharedPreferenceChangeListener(listener)
                onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
            }
            LaunchedEffect(Unit) { SgeWidgets.atualizar(this@MainActivity) }
            LaunchedEffect(webVisivel) { if (!BuildConfig.DISTRIBUICAO_PLAY && !webVisivel && prefs.getBoolean("introducao_v2",false)) atualizador.verificar(false) }
            LaunchedEffect(webVisivel) {
                while (webVisivel) { extrairEscola(); instalarHook(); lerPerfilDaPagina(); delay(4000) }
            }
            SgeTema(tema, cor) {
                val scheme = MaterialTheme.colorScheme
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = scheme.background.luminance() > .5f
                        isAppearanceLightNavigationBars = scheme.background.luminance() > .5f
                    }
                }
                AppDiario(web, painel, coord, docentes, conhecidas, !prefs.getBoolean("introducao_v2", false), pedidoWidget.value,
                    tema, cor, versao,
                    { prefs.edit().putInt("tema", it).apply(); scope.launch { SgeWidgets.atualizar(this@MainActivity) } },
                    { prefs.edit().putInt("estilo", it).apply(); scope.launch { SgeWidgets.atualizar(this@MainActivity) } },
                    { prefs.edit().putBoolean("introducao_v2", true).apply() },
                    { sincronizarPessoal() }, { verificarTurmas(it) },
                    { extrairEscola(); Toast.makeText(this@MainActivity, "Lendo as turmas da página do SGE…", Toast.LENGTH_SHORT).show() },
                    { SgeDocentesWorker.atualizar(this@MainActivity) },
                    { _ -> comProtecao { copiarTexto(SgeDiagnosticoUnico.gerar(this@MainActivity), "Diagnóstico único copiado") } },
                    { copiarPagina() },
                    { resultado, ps -> SgeDocentesStore.vincularLocal(this@MainActivity, resultado, ps); scope.launch { SgeWidgets.atualizar(this@MainActivity) } },
                    { tipo -> if (!SgeWidgets.fixar(this@MainActivity, tipo)) Toast.makeText(this@MainActivity,
                        "Abra o seletor de widgets da tela inicial e procure SGE Diário.", Toast.LENGTH_LONG).show() },
                    { g, recorte -> compartilhar(g, recorte) }, { webVisivel = it },
                    papel, lembrete, { definirPapel(it) }, { alternarLembrete(it) }, { sairDoSge() }, { comProtecao { limparDadosLocais() } }, { abrirUrl(it) },
                    historico, perfil, bloqueio, coordDesbloqueada.value, { comProtecao {} }, { alterarBloqueio(it) },
                    noturna, { ativarNoturna(it) }, statusNoturno, { g, fonte, recorte -> exportarPdf(g, fonte, recorte) },
                    { g, fonte, recorte -> exportarPdf(g, fonte, recorte, escolherContato = true) },
                    RecursosSge(organizacao, economia,
                        { SgeOrganizacao.salvar(this@MainActivity,it) }, { SgeEconomia.salvar(this@MainActivity,it); reagendar(); aviso("Preferências de sincronização salvas") },
                        { comProtecao { perguntaSenhaBackup = false } },
                        { comProtecao { abrirBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) } },
                        {
                            if (BuildConfig.DISTRIBUICAO_PLAY) {
                                abrirUrl("https://play.google.com/store/apps/details?id=$packageName")
                            } else {
                                atualizador.aberto = true
                                scope.launch { atualizador.verificar(true) }
                            }
                        },
                        { gs,escola,responsavel,recorte -> gerarLote(gs,escola,responsavel,recorte) },
                        filtros, { fonte, f -> SgeFiltrosStore.salvar(this@MainActivity,fonte,f) }, filtrosSalvos,
                        { fonte, salvo ->
                            val atualizados = filtrosSalvos.toMutableMap().apply { put(fonte, (get(fonte).orEmpty() + salvo).takeLast(20)) }
                            filtrosSalvos = atualizados; SgeFiltrosSalvosStore.salvar(this@MainActivity, atualizados)
                        },
                        { fonte, id ->
                            val atualizados = filtrosSalvos.toMutableMap().apply { put(fonte, get(fonte).orEmpty().filterNot { it.id == id }) }
                            filtrosSalvos = atualizados; SgeFiltrosSalvosStore.salvar(this@MainActivity, atualizados)
                        }, filaCoord,
                        { SgeSyncWorker.pausar(this@MainActivity) },
                        { SgeSyncWorker.retomar(this@MainActivity) },
                        { SgeSyncWorker.tentarFalhas(this@MainActivity) },
                        pausaDiario = pausaDiario, aoPausarDiario = { SgeSyncWorker.pausarPessoal(this@MainActivity) },
                        aoRetomarDiario = { extrairTurmas { SgeSyncWorker.retomarPessoal(this@MainActivity) } },
                        aoBackupNuvem = { comProtecao { perguntaSenhaBackup = true } }, aoRestaurarNuvem = { comProtecao { restaurarNuvem() } }),
                    horarioLembrete = String.format(java.util.Locale.ROOT, "%02d:%02d", lembreteMinuto / 60, lembreteMinuto % 60),
                    aoEscolherHorarioLembrete = {
                        val atual = prefs.getInt("lembrete_minuto", 17 * 60).coerceIn(0, 1439)
                        TimePickerDialog(this@MainActivity, { _, hora, minuto ->
                            prefs.edit().putInt("lembrete_minuto", hora * 60 + minuto).apply()
                            LembreteWorker.agendar(this@MainActivity, prefs.getBoolean("lembrete", false), recriar = true)
                        }, atual / 60, atual % 60, true).show()
                    },
                    modoComputador = modoComputadorWeb.value,
                    aoModoComputador = { alterarModoWeb(it) },
                    aoAtalhoSge = { id, turma, componente, modulo, datas, horario -> abrirAtalhoSge(id, turma, componente, modulo, datas, horario) },
                    semana = semanaSelecionada, aoSemana = { semanaSelecionada = it },
                    pedidoHandoff = handoffRecebido,
                    aoContextoHandoff = ::atualizarHandoff,
                    aoCsv = { exportarCsv(it) },
                    aoTrocarPerfil = { trocarPerfil() },
                    aoSincronizarRapido = { sincronizarPessoal(rapido = true) })
                var mostrarNovidades by remember { mutableStateOf(
                    SgeNovidades.deveMostrar(prefs.getString(SgeNovidades.CHAVE, null), versao, prefs.getBoolean("introducao_v2", false))) }
                LaunchedEffect(Unit) {
                    if (!mostrarNovidades) prefs.edit().putString(SgeNovidades.CHAVE, versao).apply()
                }
                if (mostrarNovidades) NovidadesDialog(versao) {
                    mostrarNovidades = false
                    prefs.edit().putString(SgeNovidades.CHAVE, versao).apply()
                }
                if (!BuildConfig.DISTRIBUICAO_PLAY) AtualizacoesDialog(atualizador) { lifecycleScope.launch {
                    try { val arquivo = atualizador.prepararInstalacao(); lifecycle.withResumed { if(atualizador.aberto) atualizador.instalar(arquivo) } }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { atualizador.falha(e.message ?: "Não foi possível conferir a atualização.") }
                } }
                if (operando) AlertDialog(onDismissRequest = {}, title = { Text("Preparando arquivos…") }, text = { BarraOndulada(null, Modifier.fillMaxWidth()) }, confirmButton = {})
                if (!bloqueio || coordDesbloqueada.value) {
                    perguntaSenhaBackup?.let { nuvem -> DialogoCriarBackup(nuvem,
                        aoCriar = { perguntaSenhaBackup = null; criarBackupEscolhido(nuvem, it) }, aoCancelar = { perguntaSenhaBackup = null }) }
                    backupComSenha?.let { bytes -> DialogoAbrirBackup(senhaBackupErrada,
                        aoAbrir = { abrirBackupComSenha(bytes, it) }, aoCancelar = { backupComSenha = null }) }
                    backupPendente?.let { b -> AlertDialog(onDismissRequest = { backupPendente = null }, title = { Text("Restaurar este backup?") },
                        text = { Text("Backup da versão ${b.versao}, criado em ${b.criado}. Contém ${b.resultados} resultado(s) de turma/componente. Substitui painéis, histórico, vínculos e preferências locais. Sua sessão e proteção biométrica não são importadas.") },
                        confirmButton = { Button(onClick = { backupPendente = null; restaurarBackup(b) }) { Text("Restaurar e substituir") } },
                        dismissButton = { TextButton(onClick = { backupPendente = null }) { Text("Cancelar") } }) }
                    lotePronto?.let { l -> AlertDialog(onDismissRequest = { fecharLote(l) }, title = { Text("${l.professores} relatório(s) prontos") },
                        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Escolha o arquivo para salvar, compartilhar ou imprimir. As folhas de recebimento têm espaço para data e assinatura.")
                            Button(onClick = { compartilharArquivo(l.zip,"application/zip") }) { Text("ZIP por professor") }
                            OutlinedButton(onClick = { compartilharArquivo(l.impressao,"application/pdf") }) { Text("PDF para impressão") }
                            OutlinedButton(onClick = { compartilharArquivo(l.recibos,"application/pdf") }) { Text("Folhas de recebimento") }
                            l.planilha?.let { p -> OutlinedButton(onClick = { compartilharArquivo(p,"text/csv") }) { Text("Planilha (CSV) para reunião") } }
                        } }, confirmButton = { TextButton(onClick = { fecharLote(l) }) { Text("Concluir") } }) }
                }
            }
        }
    }
    private fun aviso(texto: String) { Toast.makeText(this, texto, Toast.LENGTH_LONG).show() }
    private fun quandoAtiva(acao: ()->Unit) { lifecycleScope.launch { lifecycle.withResumed { acao() } } }
    private fun baixarWeb(arquivo: WebDownload) {
        val uri = runCatching { Uri.parse(arquivo.url) }.getOrNull()
        if (uri?.scheme != "https" || !uri.host.equals("sge.seduc.to.pontoid.com.br", ignoreCase = true)) {
            aviso("Por segurança, só é possível baixar arquivos do domínio oficial do SGE."); return
        }
        runCatching {
            val nome = android.webkit.URLUtil.guessFileName(arquivo.url, arquivo.contentDisposition, arquivo.mimeType)
                .replace(Regex("[^\\p{L}\\p{N}._() -]"), "_").trim().trim('.').take(140).ifBlank { "arquivo-sge" }
            val pedido = DownloadManager.Request(uri).setTitle(nome).setDescription("Baixando arquivo do SGE")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true).setAllowedOverRoaming(false)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, nome)
            arquivo.mimeType?.takeIf { it.isNotBlank() }?.let(pedido::setMimeType)
            CookieManager.getInstance().getCookie(arquivo.url)?.takeIf { it.isNotBlank() }?.let { pedido.addRequestHeader("Cookie", it) }
            (arquivo.userAgent?.takeIf { it.isNotBlank() } ?: web.settings.userAgentString).let { pedido.addRequestHeader("User-Agent", it) }
            val id = (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(pedido)
            aviso("Download iniciado. O arquivo ficará em Downloads (nº $id).")
        }.onFailure { aviso("Não foi possível iniciar o download. Confira a conexão e o espaço disponível.") }
    }
    private fun abrirAtalhoSge(turmaId: String, turma: String, componente: String, modulo: Int,
            datas: List<String> = emptyList(), horario: String = "") {
        if (!::web.isInitialized) return
        SgeAtalhoWeb.abrir(web, SgeSyncWorker.BASE, AtalhoSge(turmaId, turma, componente, modulo, datas, horario))
    }
    /** Girar a tela, dobrar o aparelho ou mudar o tamanho da janela reajusta a página sem recarregar. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::web.isInitialized) web.post { SgeWebComputador.viewport(web, modoComputadorWeb.value) }
    }
    private fun alterarModoWeb(computador: Boolean) {
        if (!::web.isInitialized || modoComputadorWeb.value == computador) return
        val prefs = getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE)
        val agenteCelular = prefs.getString("web_user_agent_celular", null) ?: web.settings.userAgentString.orEmpty()
        modoComputadorWeb.value = computador
        SgeWebComputador.aplicar(web.settings, computador, agenteCelular)
        prefs.edit().putBoolean("web_computador", computador)
            .putString("web_user_agent", SgeWebComputador.agenteComputador(agenteCelular)).apply()
        web.reload()
    }
    private fun reagendar() {
        val p = getSharedPreferences(SgePainelStore.PREFS_NAME,MODE_PRIVATE)
        SgeSyncWorker.agendarPeriodico(this)
        SgeNoturnoWorker.agendar(this,p.getBoolean("coord_noturna",false),recriar=true)
        LembreteWorker.agendar(this,p.getBoolean("lembrete",false),recriar=true)
    }
    private fun salvarBackup(uri: Uri, senha: CharArray?) {
        lifecycleScope.launch {
            operando = true
            try {
                val valores = getSharedPreferences(SgePainelStore.PREFS_NAME,MODE_PRIVATE).all
                val versao = packageManager.getPackageInfo(packageName,0).versionName.orEmpty()
                withContext(Dispatchers.IO) {
                    val texto = SgeBackup.criar(valores,versao)
                    SgeBackup.validar(texto)
                    val bytes = if (senha == null) texto.toByteArray(Charsets.UTF_8) else SgeBackupSenha.cifrar(texto, senha)
                    contentResolver.openOutputStream(uri,"wt")!!.use { it.write(bytes) }
                }
                aviso(if (senha == null) "Backup salvo no local escolhido" else "Backup com senha salvo no local escolhido")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { aviso("Não foi possível salvar o backup. Confira o local escolhido.") }
            finally { senha?.fill('\u0000'); operando = false }
        }
    }
    private fun restaurarBackup(b: SgeBackup.Validado) {
        comProtecao { lifecycleScope.launch {
            operando = true
            try {
                cancelarConsultas()
                withContext(Dispatchers.IO) {
                    // Aguarda o cancelamento das filas antes da transação de restauração.
                    val wm = androidx.work.WorkManager.getInstance(this@MainActivity)
                    SgeLimpeza.consultas.forEach { wm.cancelUniqueWork(it).result.get() }
                    SgeBackup.restaurar(this@MainActivity,b)
                }
                reagendar(); SgeWidgets.atualizar(this@MainActivity)
                aviso("Backup restaurado. Confira a sessão no SGE Web antes de atualizar.")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { aviso("Não foi possível restaurar o backup.") }
            finally { operando = false }
        } }
    }
    private fun gerarLote(gs: List<GrupoPendencias>, escola: String, responsavel: String, recorte: String) {
        if (operando) return
        comProtecao { lifecycleScope.launch {
            operando = true
            try {
                val l = withContext(Dispatchers.IO) { SgeRelatoriosLote.criar(SgeArquivosTemporarios.pasta(this@MainActivity),gs.map { SgeEscopo.filtrarGrupo(this@MainActivity, it) },escola,responsavel,recorte) }
                SgeArquivosTemporarios.usar(this@MainActivity, l.zip)
                lifecycle.withResumed { loteCompartilhado = false; lotePronto = l }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { aviso("Não foi possível gerar o lote de relatórios.") }
            finally { operando = false }
        } }
    }
    /** Planilha (CSV, separador ";" e BOM) do cartão aberto, para reunião pedagógica. */
    private fun exportarCsv(g: GrupoPendencias) {
        comProtecao {
            lifecycleScope.launch {
                runCatching {
                    val arquivo = withContext(Dispatchers.IO) {
                        val pasta = SgeArquivosTemporarios.pasta(this@MainActivity).apply { mkdirs() }
                        File(pasta, "SGE-pendencias-${LocalDate.now()}.csv").also {
                            it.writeText(SgeCsv.gerar(listOf(SgeEscopo.filtrarGrupo(this@MainActivity, g)), java.time.LocalDateTime.now()), Charsets.UTF_8)
                        }
                    }
                    compartilharArquivo(arquivo, "text/csv")
                }.onFailure { if (it is CancellationException) throw it; aviso("Não foi possível gerar a planilha.") }
            }
        }
    }
    /** Tenta clicar em "Trocar/Alterar perfil" na página do SGE; se não achar, orienta o usuário. */
    private fun trocarPerfil() {
        if (!::web.isInitialized) return
        // O SGE lista os perfis em a.alteraPerfil (data-caracteristicaid); o clique abre a confirmação do próprio SGE
        // e chama /usuario/alterarperfillogado/{id}. Escolhe o perfil que não está ativo.
        val alvo = if (SgeSessaoStore.perfil(this) == PerfilSge.COORDENACAO) "servidor" else "unidade"
        web.evaluateJavascript("""(function(){var ps=Array.prototype.slice.call(document.querySelectorAll('a.alteraPerfil'));
            for(var k=0;k<ps.length;k++){var tx=(ps[k].textContent||'').toLowerCase();if(tx.indexOf('$alvo')>=0){ps[k].click();return 'ok';}}
            if(ps.length==1){ps[0].click();return 'ok';}
            var r=/(trocar|alterar|mudar).{0,12}perfil|perfil.{0,12}(trocar|alterar)/i;
            var els=Array.prototype.slice.call(document.querySelectorAll('a,button,li,span'));
            for(var i=0;i<els.length;i++){var t=(els[i].textContent||'').replace(/\s+/g,' ').trim();if(t.length<60&&r.test(t)){els[i].click();return 'ok';}}
            return 'nao';})()""") { raw ->
            if (raw?.contains("ok") != true) Toast.makeText(this, "Abra o menu do seu usuário no SGE e escolha Trocar de perfil.", Toast.LENGTH_LONG).show()
        }
    }
    /** Fechou sem compartilhar nada: o lote não tem mais uso. */
    private fun fecharLote(l: ArquivosLote) {
        lotePronto = null
        if (!loteCompartilhado) lifecycleScope.launch(Dispatchers.IO) { l.apagar() }
    }
    private fun compartilharArquivo(arquivo: File, tipo: String) {
        comProtecao {
            if (!arquivo.exists()) { aviso("Este arquivo já foi apagado do aparelho por segurança. Gere o relatório de novo."); return@comProtecao }
            runCatching {
                loteCompartilhado = true
                SgeArquivosTemporarios.usar(this, arquivo)
                val uri = FileProvider.getUriForFile(this,"$packageName.arquivos",arquivo)
                val enviar = Intent(Intent.ACTION_SEND).setType(tipo).putExtra(Intent.EXTRA_STREAM,uri)
                    .apply { setClipDataSafely(uri, "Arquivo SGE", tipo); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                startActivity(Intent.createChooser(enviar,"Salvar ou compartilhar arquivo"))
            }.onFailure { aviso("Não foi possível abrir o compartilhamento deste arquivo.") }
        }
    }
    private fun comProtecao(acao: () -> Unit) {
        if (!SgeSessaoStore.protegida(this) || coordDesbloqueada.value) acao()
        else protecao.autenticar { coordDesbloqueada.value = true; acao() }
    }
    private fun alterarBloqueio(ativo: Boolean) {
        val aplicar = {
            getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE).edit().putBoolean("coord_biometria", ativo).apply()
            coordDesbloqueada.value = ativo
            lifecycleScope.launch { SgeWidgets.atualizar(this@MainActivity) }
            Unit
        }
        if (ativo) protecao.autenticar(aplicar) else comProtecao(aplicar)
    }
    private fun ativarNoturna(ativa: Boolean) {
        val hora = SgeEconomia.ler(this).horaNoturna.coerceIn(0, 23)
        getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE).edit()
            .putBoolean("coord_noturna", ativa)
            .putBoolean("coord_retry_pending", false)
            .putString("coord_noturna_status", if (ativa) "Ativa; consulta noturna prevista por volta de %02d:00. O Android pode adiá-la.".format(hora)
                else "Verificação noturna desativada.")
            .apply()
        SgeNoturnoWorker.agendar(this, ativa, recriar = true)
    }
    private fun exportarPdf(g: GrupoPendencias, fonte: FontePainel, recorte: String = "", escolherContato: Boolean = false) {
        val iniciar = {
            lifecycleScope.launch {
                try {
                    val arquivo = withContext(Dispatchers.IO) { SgeRelatorioPdf.criar(SgeArquivosTemporarios.pasta(this@MainActivity), SgeEscopo.filtrarGrupo(this@MainActivity, g), fonte, recorte, SgeBimestre.ler(this@MainActivity)) }
                    SgeArquivosTemporarios.usar(this@MainActivity, arquivo)
                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || (fonte == FontePainel.COORDENACAO && SgeSessaoStore.protegida(this@MainActivity) && !coordDesbloqueada.value)) return@launch
                    val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.arquivos", arquivo)
                    if (escolherContato) {
                        pdfParaContato = arquivo
                        val intent = if (Build.VERSION.SDK_INT >= 37) {
                            Intent(ContactsPickerSessionContract.ACTION_PICK_CONTACTS).apply {
                                putExtra(ContactsPickerSessionContract.EXTRA_PICK_CONTACTS_REQUESTED_DATA_FIELDS,
                                    arrayListOf(ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE))
                            }
                        } else Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Email.CONTENT_URI)
                        escolherContatoPdf.launch(intent)
                        return@launch
                    }
                    val enviar = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
                        .apply { setClipDataSafely(uri, "Relatório SGE", "application/pdf"); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    startActivity(Intent.createChooser(enviar, "Compartilhar PDF"))
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { Toast.makeText(this@MainActivity, "Não foi possível gerar ou compartilhar o PDF.", Toast.LENGTH_LONG).show() }
            }
            Unit
        }
        if (fonte == FontePainel.COORDENACAO) comProtecao(iniciar) else iniciar()
    }
    /** Saiu da tela de login: confirma o perfil já, para o selo ficar verde sem esperar a consulta de fundo. */
    private var acabouDeEntrar = false
    private var ultimaConfirmacaoPerfil = 0L
    private fun confirmarPerfilRapido() {
        val perfilAtual = SgeSessaoStore.perfil(this)
        val conhecido = perfilAtual == PerfilSge.PROFESSOR || perfilAtual == PerfilSge.COORDENACAO
        if (conhecido && !acabouDeEntrar) return
        val agora = System.currentTimeMillis()
        if (agora - ultimaConfirmacaoPerfil < 15_000L) return
        ultimaConfirmacaoPerfil = agora; acabouDeEntrar = false
        val cookies = CookieManager.getInstance().getCookie(SgeSyncWorker.BASE) ?: return
        val prefs = getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE)
        val agente = prefs.getString("web_user_agent", null) ?: web.settings.userAgentString
        val contexto = prefs.getString("turmas_contexto", null)
        lifecycleScope.launch {
            val perfil = withContext(Dispatchers.IO) {
                runCatching { kotlinx.coroutines.withTimeout(15_000L) {
                    SgeReadClient(cookies, agente, contexto) {}.let { c -> runCatching { c.ehPerfilEscola() }; c.perfilObservado }
                } }.getOrNull()
            }
            if (perfil == PerfilSge.PROFESSOR || perfil == PerfilSge.COORDENACAO) salvarPerfilComAviso(perfil)
        }
    }
    /** Salva o perfil do SGE e avisa quando ele muda entre Servidor e Unidade escolar (issue #21). */
    private fun salvarPerfilComAviso(novo: PerfilSge) {
        val anterior = SgeSessaoStore.perfil(this)
        SgeSessaoStore.salvar(this, novo)
        val conhecido = anterior == PerfilSge.PROFESSOR || anterior == PerfilSge.COORDENACAO
        if (conhecido && anterior != novo) {
            val nome = if (novo == PerfilSge.COORDENACAO) "Unidade escolar" else "Servidor"
            Toast.makeText(this, "O SGE mudou para o perfil $nome.", Toast.LENGTH_LONG).show()
        }
    }
    private fun lerPerfilDaPagina() {
        if (!::web.isInitialized || web.url?.startsWith(SgeSyncWorker.BASE + "/") != true) return
        web.evaluateJavascript("""(function(){var e=document.querySelector('#ehPerfilEscola'),p=document.querySelector('#ehPerfilProfessor');if(!e||!p)return null;return JSON.stringify({escola:e.value,professor:p.value});})()""") { raw ->
            runCatching {
                val value = JSONTokener(raw).nextValue()
                if (value is String) {
                    val j = org.json.JSONObject(value)
                    val e = j.optString("escola").equals("true", true); val p = j.optString("professor").equals("true", true)
                    if (e != p) salvarPerfilComAviso(if (e) PerfilSge.COORDENACAO else PerfilSge.PROFESSOR)
                }
            }
        }
    }
    override fun onStop() { coordDesbloqueada.value = false; super.onStop() }
    private fun definirPapel(valor: Int) { getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE).edit().putInt("papel", valor).apply() }
    private fun definirLembrete(ligado: Boolean) {
        getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE).edit().putBoolean("lembrete", ligado).apply()
        LembreteWorker.agendar(this, ligado, recriar = true)
        if (!ligado) Toast.makeText(this, "Lembrete desativado", Toast.LENGTH_SHORT).show()
    }
    private fun alternarLembrete(ligar: Boolean) {
        if (ligar && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pedirNotificacao.launch(Manifest.permission.POST_NOTIFICATIONS); return
        }
        definirLembrete(ligar)
        if (ligar) {
            val minuto = getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE).getInt("lembrete_minuto", 17 * 60).coerceIn(0, 1439)
            val hora = String.format(java.util.Locale.ROOT, "%02d:%02d", minuto / 60, minuto % 60)
            Toast.makeText(this, "Lembrete diário ativado para $hora", Toast.LENGTH_SHORT).show()
        }
    }
    private fun cancelarConsultas() {
        SgeSessaoStore.invalidar(this)
        val wm = androidx.work.WorkManager.getInstance(this)
        SgeLimpeza.consultas.forEach { wm.cancelUniqueWork(it) }
    }
    private fun sairDoSge() {
        cancelarConsultas()
        SgeFila.salvar(this, null)
        SgePausaPessoal.limpar(this)
        val pessoal = SgePainelStore.ler(this)
        SgePainelStore.salvar(this, pessoal.copy(sincronizando = false, inicioConsulta = 0L, sessaoAtiva = false,
            mensagem = "Sessão encerrada. Dados abaixo são da última consulta."))
        val coordenacao = SgeCoordStore.ler(this)
        SgeCoordStore.salvar(this, coordenacao.copy(sincronizando = false, inicioConsulta = 0L,
            mensagem = "Sessão encerrada. Dados abaixo são da última consulta."))
        coordDesbloqueada.value = false; SgeSessaoStore.salvar(this, PerfilSge.EXPIRADO)
        encerrarNoServidor()
        val prefs = getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE)
        prefs.edit().remove("turmas_contexto").remove("turmas_escola").apply()
        Toast.makeText(this, "Sessão encerrada neste aparelho", Toast.LENGTH_SHORT).show()
    }
    /**
     * Os cookies saem do aparelho na hora, com ou sem internet. A cópia em memória serve só para pedir a saída ao SGE,
     * com o "Sair" que a página dele oferece, e some em seguida.
     */
    private fun encerrarNoServidor() {
        val gerente = CookieManager.getInstance()
        val cookies = gerente.getCookie(SgeSyncWorker.BASE).orEmpty()
        val agente = web.settings.userAgentString.orEmpty()
        val leitura = CompletableDeferred<String?>()
        val limpeza = CompletableDeferred<Unit>()
        web.evaluateJavascript(SgeEncerrarSessao.SCRIPT) { leitura.complete(it) }
        gerente.removeAllCookies { gerente.flush(); limpeza.complete(Unit) }
        lifecycleScope.launch {
            val pedido = SgeEncerrarSessao.ler(withTimeoutOrNull(1_500L) { leitura.await() })
            limpeza.await()
            if (!isFinishing && !isDestroyed) web.loadUrl(SgeSyncWorker.BASE + "/")
            if (pedido == null || cookies.isBlank()) return@launch
            if (withContext(NonCancellable + Dispatchers.IO) { SgeEncerrarSessao.encerrar(pedido, cookies, agente) })
                Toast.makeText(this@MainActivity, "O SGE também encerrou a sessão", Toast.LENGTH_SHORT).show()
        }
    }
    private fun limparDadosLocais() {
        cancelarConsultas()
        lifecycleScope.launch {
            val apagou = withContext(Dispatchers.IO) { SgeLimpeza.apagar(this@MainActivity) }
            web.clearCache(true)
            SgeWidgets.atualizar(this@MainActivity)
            Toast.makeText(this@MainActivity, if (apagou) "Dados locais apagados" else "Não foi possível apagar tudo. Tente de novo.",
                if (apagou) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
        }
    }
    private fun abrirUrl(url: String) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }

    private fun oferecerNotificacaoConsulta() {
        if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE)
        if (prefs.getBoolean("notificacao_consulta_oferecida", false)) return
        prefs.edit().putBoolean("notificacao_consulta_oferecida", true).apply()
        pedirNotificacaoConsulta.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun sincronizarPessoal(rapido: Boolean = false) {
        val p = SgePainelStore.ler(this)
        if (p.sincronizando) return
        oferecerNotificacaoConsulta()
        SgePainelStore.salvar(this, p.copy(sincronizando = true, inicioConsulta = System.currentTimeMillis(),
            mensagem = if (rapido) "Verificação rápida: iniciando…" else "Iniciando consulta…"))
        extrairEscola(); extrairTurmas { if (rapido) SgeSyncWorker.sincronizarRapido(this) else SgeSyncWorker.sincronizarAgora(this) }
    }
    private fun verificarTurmas(ids: List<String>) {
        if (ids.isEmpty()) return
        val fila = SgeFila.ler(this)
        val todas = fila != null && ids.toSet().containsAll(fila.ids)
        // Com a fila andando, tocar no botão geral pausa; com a fila pausada, retoma de onde parou.
        if (SgeCoordStore.ler(this).sincronizando) { if (todas) SgeSyncWorker.pausar(this); return }
        if (fila != null && fila.pausada && fila.ids.isNotEmpty() && todas) { SgeSyncWorker.retomar(this); return }
        oferecerNotificacaoConsulta()
        SgeSyncWorker.verificarTurmas(this, ids.distinct())
    }
    private fun copiarTexto(texto: String, mensagem: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("SGE Diário", texto))
        Toast.makeText(this, mensagem, Toast.LENGTH_SHORT).show()
    }
    private fun compartilhar(g: GrupoPendencias, recorte: String = "") {
        val porProfessor = g.chave.startsWith("professor:")
        val texto = if (porProfessor) SgeRelatorioTexto.mensagemProfessor(g) else SgeRelatorioTexto.gerar(g, recorte)
        val titulo = if (porProfessor) "Mensagem pronta para o professor" else "Compartilhar resumo"
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto), titulo))
    }
    private fun registrarAtalhos() {
        runCatching {
            fun atalho(id: String, curto: String, longo: String, icone: Int) = androidx.core.content.pm.ShortcutInfoCompat.Builder(this, id)
                .setShortLabel(curto).setLongLabel(longo).setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(this, icone))
                .setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("sge_atalho", id)).build()
            androidx.core.content.pm.ShortcutManagerCompat.setDynamicShortcuts(this, listOf(
                atalho("diario", "Meu diário", "Abrir meu diário", R.drawable.ic_widget_refresh),
                atalho("sincronizar", "Sincronizar", "Sincronizar agora", R.drawable.ic_widget_refresh),
                atalho("coordenacao", "Coordenação", "Abrir a coordenação", R.drawable.ic_widget_settings),
                atalho("relatorio", "Relatório", "Gerar relatório em PDF", R.drawable.ic_widget_down)))
        }
    }
    private fun atalhoSincronizar() {
        if (SgeSessaoStore.perfil(this) == PerfilSge.COORDENACAO) comProtecao { verificarTurmas(SgeWidgetStore.conhecidas(this).map { it.first }.distinct()) }
        else sincronizarPessoal()
    }
    private fun atalhoRelatorio() {
        val escola = SgeSessaoStore.perfil(this) == PerfilSge.COORDENACAO
        val rs = if (escola) SgeCoordStore.ler(this).turmas.flatMap { it.disciplinas } else SgePainelStore.ler(this).turmas
        if (rs.isEmpty()) { aviso("Ainda não há consulta para gerar o relatório."); return }
        val g = GrupoPendencias(if (escola) "escola" else "diario", if (escola) "Escola inteira" else "Seu diário",
            "${rs.map { it.turma.id }.distinct().size} turma(s)", rs, rs.map { it.turma.id }.toSet())
        exportarPdf(g, if (escola) FontePainel.COORDENACAO else FontePainel.PESSOAL)
    }
    private fun receberDestino(intent: Intent?) {
        // Deep link do ecossistema (Synand): sge-diario://abrir/<destino>. Só navegação,
        // lista fechada em SgePonte.destinos; nunca sincroniza nem lança chamada.
        val uri = intent?.data
        SgePonte.destinoDe(uri?.scheme, uri?.host, uri?.path)?.let { destino ->
            intent?.data = null
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                pedidoWidget.value = when (destino) {
                    "coordenacao" -> PedidoWidget(FontePainel.COORDENACAO, Agrupamento.TURMA, "")
                    "lancar-aula" -> PedidoWidget(FontePainel.PESSOAL, Agrupamento.TURMA, "", pagina = "lancamento")
                    "chamada" -> PedidoWidget(FontePainel.PESSOAL, Agrupamento.TURMA, "", pagina = "chamada")
                    else -> PedidoWidget(FontePainel.PESSOAL, Agrupamento.TURMA, "")
                }
            }
            return
        }
        intent?.getStringExtra("sge_atalho")?.let { a ->
            intent?.removeExtra("sge_atalho")
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                when (a) {
                    "diario" -> pedidoWidget.value = PedidoWidget(FontePainel.PESSOAL, Agrupamento.TURMA, "")
                    "sincronizar" -> atalhoSincronizar()
                    "coordenacao" -> pedidoWidget.value = PedidoWidget(FontePainel.COORDENACAO, Agrupamento.TURMA, "")
                    "relatorio" -> atalhoRelatorio()
                }
            }
        }
        if (intent?.hasExtra("sge_fonte") != true) return
        runCatching { PedidoWidget(FontePainel.valueOf(intent.getStringExtra("sge_fonte")!!),
            Agrupamento.valueOf(intent.getStringExtra("sge_por") ?: "TURMA"), intent.getStringExtra("sge_grupo").orEmpty(),
            modulo = intent.getIntExtra("sge_modulo", -1).takeIf { it in SgeDashboard.nomes.indices } ?: -1) }
            .getOrNull()?.let { pedidoWidget.value = it }
    }
    /** Teclado externo (notebook/tablet): Ctrl+R atualiza, Ctrl+F busca, Ctrl+1 e Ctrl+2 trocam de painel. */
    override fun dispatchKeyEvent(e: android.view.KeyEvent): Boolean {
        if (e.action == android.view.KeyEvent.ACTION_DOWN && e.isCtrlPressed && e.repeatCount == 0) {
            when (e.keyCode) {
                android.view.KeyEvent.KEYCODE_R -> { atalhoSincronizar(); return true }
                android.view.KeyEvent.KEYCODE_F -> { SgeUi.buscaPedida++; return true }
                android.view.KeyEvent.KEYCODE_1 -> { pedidoWidget.value = PedidoWidget(FontePainel.PESSOAL, Agrupamento.TURMA, ""); return true }
                android.view.KeyEvent.KEYCODE_2 -> { pedidoWidget.value = PedidoWidget(FontePainel.COORDENACAO, Agrupamento.TURMA, ""); return true }
            }
        }
        return super.dispatchKeyEvent(e)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receberHandoff(intent)
        receberDestino(intent)
    }

    private fun receberHandoff(intent: Intent) {
        if (Build.VERSION.SDK_INT < 37) return
        val aba = intent.getIntExtra("handoff_aba", -1)
        if (aba !in 0..1) return
        val modulo = intent.getIntExtra("handoff_modulo", -1).takeIf { it in 0..4 } ?: -1
        val semana = if (aba == 1) lerSemanaHandoff(intent.getStringExtra("handoff_semana")) else null
        semana?.let { semanaSelecionada = it }
        handoffRecebido = PedidoHandoff(ContextoHandoff(aba, modulo, semana))
        intent.removeExtra("handoff_aba")
        intent.removeExtra("handoff_modulo")
        intent.removeExtra("handoff_semana")
    }

    private fun atualizarHandoff(contexto: ContextoHandoff?) {
        if (Build.VERSION.SDK_INT < 37) return
        contexto?.let { handoffAtual = it }
        val habilitado = contexto != null
        if (isHandoffEnabled != habilitado) setHandoffEnabled(habilitado, null)
    }

    override fun onHandoffActivityDataRequested(requestInfo: HandoffActivityDataRequestInfo): HandoffActivityData {
        return HandoffActivityData.Builder(ComponentName(this, MainActivity::class.java))
            .setExtras(PersistableBundle().apply {
                putInt("handoff_aba", handoffAtual.aba)
                putInt("handoff_modulo", handoffAtual.modulo)
                handoffAtual.semana?.let { putString("handoff_semana", it.toString()) }
            })
            .build()
    }
    /** O SGE monta #TurmaContextoId no navegador; guardamos a lista lida do WebView logado para o Worker. */
    private fun extrairTurmas(depois: () -> Unit) {
        if (!::web.isInitialized) { depois(); return }
        val js = """(function(){var s=document.querySelector('#TurmaContextoId');if(!s)return null;
            return JSON.stringify(Array.prototype.slice.call(s.options).filter(function(o){return o.value;}).map(function(o){
            return {v:o.value,d:o.getAttribute('data-turmadescricao')||o.text.trim(),e:o.getAttribute('data-escoladescricao')||'',t:o.getAttribute('data-tipodaturmaenum')||''};}));})()"""
        web.evaluateJavascript(js) { raw ->
            runCatching {
                val v = JSONTokener(raw).nextValue()
                if (v is String && v.length > 2) getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE)
                    .edit().putString("turmas_contexto", v).apply()
            }
            depois()
        }
    }
    /** Copia só a ESTRUTURA da página aberta no WebView (ids, colunas, rotas do menu), sem textos de células. */
    private fun copiarPagina() {
        if (!::web.isInitialized) return
        val js = """(function(){function t(x){return (x||'').replace(/\s+/g,' ').trim().slice(0,40)}
            function A(l){return Array.prototype.slice.call(l)}
            var r={path:location.pathname,title:t(document.title)};
            r.ids=A(document.querySelectorAll('[id]')).map(function(e){return e.id}).filter(function(i){return i.indexOf('eNomenclatura')!==0}).slice(0,80);
            r.selects=A(document.querySelectorAll('select')).slice(0,15).map(function(s){return (s.id||s.name)+'('+s.options.length+')'});
            r.tabelas=A(document.querySelectorAll('table')).slice(0,8).map(function(tb){return {id:tb.id,cab:A(tb.querySelectorAll('thead th')).map(function(h){return t(h.textContent)}),linhas:tb.querySelectorAll('tbody tr').length}});
            r.menu=A(document.querySelectorAll('#left-panel a')).slice(0,100).map(function(a){var h=a.getAttribute('href')||'';return t(a.textContent)+' -> '+h.split('?')[0].slice(0,60)+(a.getAttribute('onclick')?' [onclick:'+a.getAttribute('onclick').slice(0,50)+']':'')+' ['+A(a.attributes).map(function(x){return x.name}).filter(function(n){return n.indexOf('data-')===0}).join(',')+']'});
            r.acoesContexto=A(document.querySelectorAll('#div-contexto-acoes-turma a,#div-contexto-acoes-turma button,#div-contexto-acoes-turma [onclick],#div-contexto-turma-visao-professor a,#div-contexto-turma-visao-professor button')).slice(0,40).map(function(e){return {tag:e.tagName,id:e.id,t:t(e.textContent),titulo:t(e.getAttribute('title')||e.getAttribute('data-original-title')||''),href:(e.getAttribute('href')||'').slice(0,50),oc:(e.getAttribute('onclick')||'').slice(0,60),cls:(e.className||'').slice(0,40)}});
            r.botoes=A(document.querySelectorAll('#content button,#content a.btn,#content input[type=button],#content input[type=submit]')).slice(0,30).map(function(e){return (e.id||'-')+':'+t(e.textContent||e.value)});
            r.rotas=A(new Set(A(document.querySelectorAll('a[href],[data-url],[onclick]')).map(function(e){var s=e.getAttribute('href')||e.getAttribute('data-url')||e.getAttribute('onclick')||'';var m=s.match(/\/[A-Za-z]+(\/[A-Za-z]+)*/);return m?m[0]:null}).filter(Boolean))).slice(0,60);
            r.abas=A(document.querySelectorAll('.nav-tabs a,[role=tab]')).slice(0,12).map(function(a){return t(a.textContent)});
            r.turmasSel=A(document.querySelectorAll('#SelecaoDeTurma option,#TurmaContextoId option')).slice(0,4).map(function(o){return {v:o.value.replace(/[0-9]/g,'9').slice(0,30),attrs:A(o.attributes).map(function(a){return a.name}).join(','),t:t(o.text)}});
            function est(el){var d=document.createElement('div');d.innerHTML=el.getAttribute('data-content')||'';return {cls:(el.className||'').slice(0,60),cab:A(d.querySelectorAll('th')).map(function(h){return t(h.textContent)}),linhas:d.querySelectorAll('tr').length,col1:A(d.querySelectorAll('tr td:first-child')).map(function(c){return t(c.textContent)}).slice(0,6),acoes:A(d.querySelectorAll('a,button')).map(function(b){return t(b.textContent)+'|'+(b.className||'').slice(0,40)}).slice(0,6)}}
            var dv=A(document.querySelectorAll('.calendario .semana [data-content]'));
            var verm=dv.filter(function(e){return /vermelho/.test(e.className)}).slice(0,2);
            var outros=dv.filter(function(e){return !/vermelho/.test(e.className)}).slice(0,2);
            r.diasVermelhos=verm.map(est);r.diasOutros=outros.map(est);
            r.legenda=A(document.querySelectorAll('.calendario .legenda *,.legenda *')).slice(0,12).map(function(e){return (e.className||'').slice(0,30)+':'+t(e.textContent)});
            function linhas(el){var d=document.createElement('div');d.innerHTML=el.getAttribute('data-content')||'';return A(d.querySelectorAll('tr')).map(function(tr){var tds=A(tr.querySelectorAll('td'));return {d:t(tds[0]&&tds[0].textContent),n:tds.length,tc:(tr.className||'').slice(0,30),b:tr.querySelectorAll('a,button').length,i:A(tr.querySelectorAll('i,.glyphicon')).map(function(x){return (x.className||'').slice(0,40)}).slice(0,3),x:tds.slice(1).map(function(c){var s=t(c.textContent);return (s.length<=12?s:'len'+s.length)+':'+(c.className||'').slice(0,20)})}})}
            var vd=dv.filter(function(e){return /verde/.test(e.className)}).slice(0,1);
            r.linhasVermelho=verm.length?linhas(verm[0]):[];r.linhasVerde=vd.length?linhas(vd[0]):[];
            var al=document.getElementById('content_login')||document.getElementById('login-form');
            if(al){var cs=[],e=al,n=0;while(e&&n++<12){var c=getComputedStyle(e),bb=e.getBoundingClientRect();
                cs.push({tag:e.tagName,id:e.id,cls:(e.className||'').toString().slice(0,80),box:[Math.round(bb.left),Math.round(bb.top),Math.round(bb.width),Math.round(bb.height)],disp:c.display,pos:c.position,flt:c.cssFloat,ml:c.marginLeft,mr:c.marginRight,w:c.width,tx:c.transform==='none'?'':c.transform});e=e.parentElement}
                r.loginLayout={vw:document.documentElement.clientWidth,dpr:window.devicePixelRatio,meta:(document.querySelector('meta[name=viewport]')||{}).content||'',cadeia:cs,
                irmaos:A(al.parentElement?al.parentElement.children:[]).map(function(s){var q=s.getBoundingClientRect();return {tag:s.tagName,id:s.id,cls:(s.className||'').toString().slice(0,60),w:Math.round(q.width),l:Math.round(q.left)}})}}
            if(al){function no(e){var c=getComputedStyle(e),q=e.getBoundingClientRect();return {tag:e.tagName,id:e.id,cls:(e.className||'').toString().slice(0,50),pos:c.position,top:c.top,bot:c.bottom,tx:c.transform==='none'?'':c.transform,disp:c.display,h:c.height,ov:c.overflow,op:c.opacity,vis:c.visibility,box:[Math.round(q.left),Math.round(q.top),Math.round(q.width),Math.round(q.height)]}}
                var fila=[[al,0]],arv=[];while(fila.length&&arv.length<30){var it=fila.shift(),x=it[0],d=it[1];var o=no(x);o.nv=d;arv.push(o);if(d<5)A(x.children).forEach(function(f){if(!/^(SCRIPT|STYLE|LINK|META)$/.test(f.tagName))fila.push([f,d+1])})}
                r.loginArvore=arv;
                r.loginSobrepostos=A(document.querySelectorAll('body *')).filter(function(e){var c=getComputedStyle(e),q=e.getBoundingClientRect();return (c.position==='fixed'||c.position==='absolute'||c.position==='sticky')&&q.width*q.height>2000}).slice(0,15).map(no);
                r.loginTela={w:innerWidth,h:innerHeight,rolagemY:Math.round(window.scrollY),altura:document.documentElement.scrollHeight,filhosBody:A(document.body.children).slice(0,12).map(function(e){return e.tagName+'#'+e.id+'.'+(e.className||'').toString().slice(0,30)})}}
            r.idsFim=A(document.querySelectorAll('[id]')).map(function(e){return e.id}).filter(function(i){return !/^(select2|s2id|eNomenclatura)/.test(i)}).slice(-80);
            r.formularios=A(document.querySelectorAll('form')).slice(0,8).map(function(f){var q=f.getBoundingClientRect();return {id:f.id,acao:(f.getAttribute('action')||'').split('?')[0].slice(0,80),metodo:f.method,vis:q.width>0&&q.height>0,box:[Math.round(q.top),Math.round(q.height)],
                campos:A(f.elements).slice(0,40).map(function(c){return (c.tagName==='TEXTAREA'?'textarea':c.tagName==='SELECT'?'select':(c.type||c.tagName.toLowerCase()))+':'+(c.name||c.id||'-')+(c.required?'*':'')+(c.offsetParent===null?'(oculto)':'')}),
                botoes:A(f.querySelectorAll('button,input[type=submit],a.btn')).slice(0,10).map(function(b){return t(b.textContent||b.value)+'|'+(b.getAttribute('onclick')||'').slice(0,70)})}});
            r.sobrepostos=A(document.querySelectorAll('body *')).filter(function(e){var c=getComputedStyle(e),q=e.getBoundingClientRect();return (c.position==='fixed'||c.position==='sticky'||(c.position==='absolute'&&c.zIndex!=='auto'))&&c.display!=='none'&&c.visibility!=='hidden'&&q.width*q.height>4000}).slice(0,15).map(function(e){var c=getComputedStyle(e),q=e.getBoundingClientRect();return {tag:e.tagName,id:e.id,cls:(e.className||'').toString().slice(0,60),pos:c.position,z:c.zIndex,box:[Math.round(q.left),Math.round(q.top),Math.round(q.width),Math.round(q.height)],ov:c.overflowY,h:c.height,maxh:c.maxHeight,bg:c.backgroundColor}});
            r.tela={w:innerWidth,h:innerHeight,vw:document.documentElement.clientWidth,dpr:window.devicePixelRatio,zoom:window.visualViewport?Math.round(visualViewport.scale*100)/100:null,rolagemY:Math.round(scrollY),altura:document.documentElement.scrollHeight,meta:(document.querySelector('meta[name=viewport]')||{}).content||''};
            r.modais=A(document.querySelectorAll('.modal.in,.modal.show,.ui-dialog,.bootbox,.popover')).slice(0,5).map(function(e){var q=e.getBoundingClientRect();return {cls:(e.className||'').toString().slice(0,60),id:e.id,box:[Math.round(q.top),Math.round(q.height)],txt:t(e.textContent)}});
            r.cliques=(window.__cliques||[]).slice(-15);
            r.modalArvore=A(document.querySelectorAll('.modal.in')).slice(0,1).map(function(m){var fila=[[m,0]],out=[];while(fila.length&&out.length<45){var it=fila.shift(),x=it[0],d=it[1];var c=getComputedStyle(x),q=x.getBoundingClientRect();
                out.push({nv:d,tag:x.tagName,id:x.id,cls:(x.className||'').toString().slice(0,50),disp:c.display,vis:c.visibility,op:c.opacity,pos:c.position,z:c.zIndex,bg:c.backgroundColor,box:[Math.round(q.top),Math.round(q.height)]});
                if(d<6)A(x.children).forEach(function(f){if(!/^(SCRIPT|STYLE|LINK|META|OPTION|BR|I|SPAN|LABEL)$/.test(f.tagName))fila.push([f,d+1])})}return out;})[0]||[];
            var gf=document.getElementById('gridFrequencia');if(gf){var cad=[],ef=gf,nf=0;while(ef&&nf++<10){var cf=getComputedStyle(ef),qf=ef.getBoundingClientRect();cad.push({tag:ef.tagName,id:ef.id,cls:(ef.className||'').toString().slice(0,50),disp:cf.display,vis:cf.visibility,op:cf.opacity,pos:cf.position,ov:cf.overflowX+'/'+cf.overflowY,h:cf.height,tx:cf.transform==='none'?'':cf.transform,sw:ef.scrollWidth,cw:ef.clientWidth,box:[Math.round(qf.left),Math.round(qf.top),Math.round(qf.width),Math.round(qf.height)]});ef=ef.parentElement;}
              var ag=document.getElementById('aguarde-frequencia');r.grade={cadeia:cad,aguarde:ag?getComputedStyle(ag).display:null,linhas:gf.querySelectorAll('tbody tr').length,celulas:gf.querySelectorAll('tbody tr:first-child td').length,celulasPrimeiraLinha:gf.querySelectorAll('tbody tr:first-child td').length};}
            r.erros=(window.__erros||[]).slice(-20);
            r.xhr=(window.__xhr||[]).slice(-40);
            return JSON.stringify(r)})()"""
        web.evaluateJavascript(js) { raw ->
            val txt = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull() ?: "(não foi possível ler a página)"
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("pagina", txt))
            Toast.makeText(this, "Estrutura da página copiada", Toast.LENGTH_SHORT).show()
        }
    }
    /** Lê as turmas de Escola → Conteúdo Aplicado (perfil Unidade escolar) do WebView logado. */
    private fun extrairEscola() {
        if (!::web.isInitialized) return
        val js = """(function(){var s=document.querySelector('#SelecaoDeTurma');if(!s)return null;
            return JSON.stringify(Array.prototype.slice.call(s.options).filter(function(o){return o.value;}).map(function(o){
            return {v:o.value,t:o.text.trim(),tp:o.getAttribute('data-tipodeturma')||'0'};}));})()"""
        web.evaluateJavascript(js) { raw ->
            runCatching {
                val v = JSONTokener(raw).nextValue()
                if (v is String && v.length > 2) getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE)
                    .takeIf { it.getString("turmas_escola", null) != v }?.edit()?.putString("turmas_escola", v)?.apply()
            }
        }
    }
    /** Registra os endereços das chamadas AJAX da página, para mapear telas novas (aparecem em "Copiar página"). */
    private fun instalarHook() {
        if (!::web.isInitialized) return
        web.evaluateJavascript("""(function(){if(window.__hook)return;window.__hook=true;window.__xhr=[];
            window.__erros=window.__erros||[];function err(x){try{window.__erros.push(String(x).slice(0,160));if(window.__erros.length>30)window.__erros.shift();}catch(e){}}
            window.addEventListener('error',function(ev){err('js: '+(ev.message||'')+' @'+String(ev.filename||'').split('/').pop()+':'+(ev.lineno||''));});
            window.addEventListener('unhandledrejection',function(ev){err('promise: '+(ev.reason&&ev.reason.message||ev.reason));});
            var ce=console.error;console.error=function(){try{err('console: '+Array.prototype.slice.call(arguments).join(' '));}catch(e){}return ce.apply(console,arguments);};
            var o=XMLHttpRequest.prototype.open,sd=XMLHttpRequest.prototype.send;XMLHttpRequest.prototype.open=function(m,u){this.__sgeU=m+' '+String(u).split('?')[0].slice(0,80);return o.apply(this,arguments);};
            XMLHttpRequest.prototype.send=function(){var x=this;try{x.addEventListener('loadend',function(){window.__xhr.push(x.__sgeU+' -> '+x.status);if(window.__xhr.length>60)window.__xhr.shift();});}catch(e){}return sd.apply(this,arguments);};
            if(window.fetch){var f=window.fetch;window.fetch=function(u,op){var d=((op&&op.method)||'GET')+' '+String(u&&u.url||u).split('?')[0].slice(0,80);return f.apply(this,arguments).then(function(r){window.__xhr.push('fetch '+d+' -> '+r.status);return r;},function(e){window.__xhr.push('fetch '+d+' -> falhou');throw e;});};}
            window.__cliques=window.__cliques||[];document.addEventListener('click',function(ev){try{var e=ev.target.closest('button,a,input,[onclick],td');if(!e)return;window.__cliques.push(e.tagName+'#'+(e.id||'')+' '+(e.textContent||e.value||'').replace(/\s+/g,' ').trim().slice(0,30)+' | '+(e.getAttribute('onclick')||'').slice(0,90));if(window.__cliques.length>30)window.__cliques.shift();}catch(x){}},true);
            function jq(){var J=window.jQuery;if(!J||J.__sgeHook){return;}J.__sgeHook=true;J(document).ajaxComplete(function(e,x,o){window.__xhr.push('jq '+(o.type||'GET')+' '+String(o.url).split('?')[0].slice(0,80)+' -> '+x.status);if(window.__xhr.length>60)window.__xhr.shift();});}
            jq();setTimeout(jq,1500);
            })()""", null)
        // Correção da tela cheia de Conteúdo Aplicado: o modal do SGE fica transparente e esmaecido no WebView.
        web.evaluateJavascript("""(function(){if(document.getElementById('sge-fix-modal-2')||/\/Acesso\/Entrar/i.test(location.pathname))return;
            var st=document.createElement('style');st.id='sge-fix-modal-2';
            st.textContent='#ModalConteudoTelaCheia.in{background:#fff!important}'
              +'.modal.in .modal-dialog,.modal.in .modal-content{opacity:1!important}'
              +'.modal.in .modal-content{background-color:#fff!important}'
              +'.modal.in .fade{opacity:1!important}'
              +'#ModalConteudoTelaCheia.in .modal-dialog{margin:0 auto!important;width:auto!important;max-width:100%!important;height:auto!important;min-height:100%!important}'
              +'#ModalConteudoTelaCheia.in .modal-content{height:auto!important;min-height:100%!important;max-height:none!important}'
              +'#ModalConteudoTelaCheia.in .modal-body{height:auto!important;max-height:none!important;overflow:visible!important;flex:none!important}'
              +'#ModalConteudoTelaCheia.in .modal-footer{position:sticky!important;bottom:0!important;background:#fff!important;z-index:5!important;border-top:1px solid #ddd!important}';
            (document.head||document.documentElement).appendChild(st);})()""", null)
        // Diário de Classe: o wrapper da grade de frequência colapsa para altura 0 no celular (tabela existe, fica invisível).
        web.evaluateJavascript("""(function(){if(document.getElementById('sge-fix-freq'))return;
            var st=document.createElement('style');st.id='sge-fix-freq';
            st.textContent='.tableCustomizada,#divTabelaFrequencia{height:auto!important;max-height:none!important;overflow-y:visible!important;overflow-x:auto!important}'
              +'#gridFrequencia{display:table!important;font-size:15px!important}'
              +'#gridFrequencia th:nth-child(2),#gridFrequencia td:nth-child(2){position:sticky!important;left:0;z-index:2;background:#fff}';
            (document.head||document.documentElement).appendChild(st);})()""", null)
    }
    private fun verificarSessao() {
        if (!::web.isInitialized) return
        web.evaluateJavascript("Boolean(document.querySelector('#TurmaContextoId') || document.querySelector('#ProfessorId') || document.querySelector('#left-panel'))") { raw ->
            val active = runCatching { JSONTokener(raw).nextValue() == true }.getOrDefault(false)
            if (active) { SgeSyncWorker.agendarPeriodico(this); SgeNoturnoWorker.agendar(this, getSharedPreferences(SgePainelStore.PREFS_NAME, MODE_PRIVATE).getBoolean("coord_noturna", false)); lerPerfilDaPagina(); CookieManager.getInstance().flush(); confirmarPerfilRapido(); extrairTurmas {}; web.postDelayed({ extrairTurmas {} }, 3000) }
            else if (web.url?.contains("/Acesso", ignoreCase = true) == true) acabouDeEntrar = true
        }
    }
    override fun onResume() { super.onResume(); SgeUi.carregar(this); SgeUi.aplicarJanela(this) }
    override fun onPause() { CookieManager.getInstance().flush(); super.onPause() }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("semana_selecionada", semanaSelecionada.toString())
        outState.putBundle("web_state", Bundle().also { web.saveState(it) })
        super.onSaveInstanceState(outState)
    }
    override fun onDestroy() {
        (web.parent as? android.view.ViewGroup)?.removeView(web)
        web.destroy()
        super.onDestroy()
    }
}
