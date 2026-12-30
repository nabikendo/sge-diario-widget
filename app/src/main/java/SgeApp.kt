package br.to.seduc.sgediariowidget

import java.time.LocalDate
import android.os.Build
import android.view.View
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import br.to.seduc.sgediariowidget.data.*
import br.to.seduc.sgediariowidget.widget.TipoWidget

data class PedidoWidget(val fonte: FontePainel, val por: Agrupamento, val grupo: String, val evento: Long = System.nanoTime(), val modulo: Int = -1, val pagina: String? = null)
private data class RotaSge(val aba: Int, val pagina: String?, val grupo: GrupoPendencias?, val fonte: FontePainel)

/** Turma → disciplinas em que o professor do grupo leciona (vínculos já lidos do horário). */
fun paresDoProfessor(g: GrupoPendencias, docentes: PainelDocentes): Map<String, Set<String>> =
    docentes.vinculos.filter { it.docente.id in g.professorIds && it.turmaId in g.turmaIds }
        .groupBy({ it.turmaId }, { it.componente }).mapValues { it.value.toSet() }

@Composable
fun AppDiario(
    web: WebView, painel: PainelSge, coordTotal: CoordPainel, docentes: PainelDocentes, conhecidas: List<Pair<String, String>>,
    introduzir: Boolean, pedido: PedidoWidget?, tema: Int, cor: Int, versao: String,
    aoTema: (Int) -> Unit, aoCor: (Int) -> Unit, aoIntroduzido: () -> Unit,
    aoSincronizarPessoal: () -> Unit, aoVerificarTurmas: (List<String>) -> Unit, aoCarregarTurmas: () -> Unit,
    aoAtualizarDocentes: () -> Unit, aoCopiarDiagnostico: (Boolean) -> Unit, aoCopiarPagina: () -> Unit,
    aoSalvarVinculo: (ResultadoTurma, List<DocenteRef>?) -> Unit,
    aoAdicionarWidget: (TipoWidget) -> Unit, aoCompartilhar: (GrupoPendencias,String) -> Unit,
    aoWebVisivel: (Boolean) -> Unit,
    papel: Int = 0, lembrete: Boolean = false, aoPapel: (Int) -> Unit = {}, aoLembrete: (Boolean) -> Unit = {},
    aoSair: () -> Unit = {}, aoLimpar: () -> Unit = {}, aoUrl: (String) -> Unit = {},
    historico: List<DiaHistorico> = emptyList(), perfil: PerfilSge = PerfilSge.DESCONHECIDO,
    bloqueioCoord: Boolean = false, coordDesbloqueada: Boolean = false, aoDesbloquear: () -> Unit = {},
    aoBloqueio: (Boolean) -> Unit = {}, noturna: Boolean = false, aoNoturna: (Boolean) -> Unit = {}, statusNoturno: String = "",
    aoPdf: (GrupoPendencias, FontePainel, String) -> Unit = { _, _, _ -> },
    aoPdfContato: (GrupoPendencias, FontePainel, String) -> Unit = { _, _, _ -> }, recursos: RecursosSge = RecursosSge(),
    horarioLembrete: String = "17:00", aoEscolherHorarioLembrete: () -> Unit = {},
    modoComputador: Boolean = true, aoModoComputador: (Boolean) -> Unit = {},
    aoAtalhoSge: (String, String, String, Int, List<String>, String) -> Unit = { _, _, _, _, _, _ -> },
    pedidoHandoff: PedidoHandoff? = null, aoContextoHandoff: (ContextoHandoff?) -> Unit = {},
    semana: LocalDate = LocalDate.now(), aoSemana: (LocalDate) -> Unit = {},
    aoCsv: (GrupoPendencias) -> Unit = {}, aoTrocarPerfil: () -> Unit = {},
    aoSincronizarRapido: () -> Unit = {}
) {
    val visiveis = remember(papel) { when (papel) { 1 -> setOf(0, 2); 2 -> setOf(1, 2); else -> setOf(0, 1, 2) } }
    var aba by rememberSaveable { mutableStateOf(if (papel == 2) 1 else 0) }
    LaunchedEffect(papel, aba) { if (aba !in visiveis) aba = visiveis.first() }
    var pagina by rememberSaveable { mutableStateOf<String?>(null) }
    // Pilha das páginas abertas a partir de outra página (ex.: Ajustes › Sincronização › Economia), separadas por "|".
    var pilhaPaginas by rememberSaveable { mutableStateOf("") }
    var categoriaAjustes by rememberSaveable { mutableStateOf<String?>(null) }
    var avancando by remember { mutableStateOf(true) }
    fun abrirPagina(destino: String) {
        avancando = true
        pagina?.let { atual -> pilhaPaginas = if (pilhaPaginas.isEmpty()) atual else "$pilhaPaginas|$atual" }
        pagina = destino
    }
    /** Volta um nível: categoria dos Ajustes → raiz dos Ajustes; subpágina → página de origem. */
    fun voltarPagina() {
        avancando = false
        if (pagina == "ajustes" && categoriaAjustes != null) { categoriaAjustes = null; return }
        val anterior = pilhaPaginas.substringAfterLast('|').ifEmpty { null }
        pilhaPaginas = if ('|' in pilhaPaginas) pilhaPaginas.substringBeforeLast('|') else ""
        pagina = anterior
    }
    // "Só o que é meu": na Coordenação, só turmas/componentes que também estão no diário pessoal.
    val ctxExtras = LocalContext.current
    var soMeu by remember { mutableStateOf(SgeExtras.ler(ctxExtras).soMeu) }
    LaunchedEffect(pagina) { soMeu = SgeExtras.ler(ctxExtras).soMeu }
    val coord = remember(coordTotal, painel, soMeu) {
        val meus = painel.turmas.map(::chaveResultado).toSet()
        if (!soMeu || meus.isEmpty()) coordTotal
        else coordTotal.copy(turmas = coordTotal.turmas.map { t -> t.copy(disciplinas = t.disciplinas.filter { chaveResultado(it) in meus }) }
            .filter { it.disciplinas.isNotEmpty() })
    }
    var intro by rememberSaveable { mutableStateOf(introduzir) }
    var porPessoal by rememberSaveable { mutableStateOf(Agrupamento.TURMA) }
    var porCoord by rememberSaveable { mutableStateOf(Agrupamento.TURMA) }
    var detalhe by remember { mutableStateOf<GrupoPendencias?>(null) }
    var origemDetalhe by remember { mutableStateOf<String?>(null) }
    var fonteDetalhe by remember { mutableStateOf(FontePainel.PESSOAL) }
    var fonteHistorico by rememberSaveable { mutableStateOf(FontePainel.PESSOAL) }
    var vincular by remember { mutableStateOf<ResultadoTurma?>(null) }
    var filtroPessoal by remember { mutableStateOf(FiltroAvancado()) }
    var filtroCoord by remember { mutableStateOf(FiltroAvancado()) }
    LaunchedEffect(recursos.filtros) {
        recursos.filtros[FontePainel.PESSOAL]?.let { filtroPessoal = it }
        recursos.filtros[FontePainel.COORDENACAO]?.let { filtroCoord = it }
    }
    var filtrosAbertos by remember { mutableStateOf(false) }
    var moduloDetalhe by remember { mutableStateOf(-1) }
    val rsCoord = coord.turmas.flatMap { it.disciplinas }
    val focus = LocalFocusManager.current
    val largo = LocalConfiguration.current.screenWidthDp >= 840
    val ctxApp = LocalContext.current
    var bimestreAjustes by remember { mutableStateOf(SgeBimestre.ler(ctxApp)) }
    // Com o teclado aberto (login no SGE Web) a pílula sai de cena para não espremer a página.
    val tecladoAberto = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val saveable = rememberSaveableStateHolder()
    fun grupos(fonte: FontePainel, por: Agrupamento): List<GrupoPendencias> {
        val rs = if (fonte == FontePainel.PESSOAL) painel.turmas else coord.turmas.flatMap { it.disciplinas }
        val gs = SgeDashboard.agrupar(rs, por, docentes.vinculos, docentes.locais)
        return if (fonte == FontePainel.COORDENACAO && por == Agrupamento.TURMA) gs + conhecidas.filter { (id, _) -> gs.none { id in it.turmaIds } }
            .map { (id, nome) -> GrupoPendencias("turma:$id", nome.substringBefore('/'), nome, emptyList(), setOf(id)) } else gs
    }
    LaunchedEffect(pedido) {
        pedido?.let { p ->
            aba = if (p.fonte == FontePainel.COORDENACAO) 1 else 0
            if (aba == 1) porCoord = p.por else porPessoal = if (p.por == Agrupamento.PROFESSOR) Agrupamento.TURMA else p.por
            // Deep link do ecossistema só navega (lista fechada); coordenação segue protegida.
            pagina = p.pagina?.takeIf { it in setOf("lancamento", "chamada") }
            fonteDetalhe = p.fonte
            origemDetalhe = null
            moduloDetalhe = p.modulo
            detalhe = grupos(p.fonte, p.por).firstOrNull { it.chave == p.grupo }
            if (p.modulo >= 0 && detalhe == null) {
                val recorte = FiltroAvancado(modulo = p.modulo)
                if (p.fonte == FontePainel.COORDENACAO) filtroCoord = recorte else filtroPessoal = recorte
            }
        }
    }
    LaunchedEffect(painel, coord, docentes) {
        detalhe?.let { atual ->
            grupos(fonteDetalhe, if (fonteDetalhe == FontePainel.PESSOAL) porPessoal else porCoord)
                .firstOrNull { it.chave == atual.chave }?.let { detalhe = it }
        }
    }
    val autorizado = !bloqueioCoord || coordDesbloqueada
    val protegida = !autorizado && ((pagina == null && (aba == 1 || aba == 2 || (detalhe != null && fonteDetalhe == FontePainel.COORDENACAO))) || pagina in setOf("mapa", "lote", "organizacao", "backup", "semana", "frequencia"))
    LaunchedEffect(pedidoHandoff) {
        val contexto = pedidoHandoff?.contexto ?: return@LaunchedEffect
        if (contexto.aba !in visiveis) return@LaunchedEffect
        aba = contexto.aba
        pagina = if (contexto.semana != null) "semana" else null
        detalhe = null
        origemDetalhe = null
        moduloDetalhe = -1
        if (aba == 1) filtroCoord = filtroCoord.copy(modulo = contexto.modulo)
        else filtroPessoal = filtroPessoal.copy(modulo = contexto.modulo)
    }
    val webVisivel = aba == 2 && pagina == null && detalhe == null && !intro && autorizado
    LaunchedEffect(webVisivel) { aoWebVisivel(webVisivel) }
    SideEffect {
        val contexto = when {
            !autorizado || intro || aba !in 0..1 -> null
            pagina == "semana" -> ContextoHandoff(1, semana = semana)
            pagina == null && detalhe == null ->
                ContextoHandoff(aba, if (aba == 1) filtroCoord.modulo else filtroPessoal.modulo)
            else -> null
        }
        aoContextoHandoff(contexto)
    }
    LaunchedEffect(pagina) { if (pagina == null) { pilhaPaginas = ""; categoriaAjustes = null } }
    BackHandler(enabled = intro || pagina != null || detalhe != null || aba != 0) {
        when { intro -> { intro = false; aoIntroduzido() }
            pagina != null -> voltarPagina()
            detalhe != null -> { detalhe = null; pagina = origemDetalhe; origemDetalhe = null }
            aba == 2 && web.canGoBack() -> web.goBack()
            else -> aba = 0 }
    }
    val titulo = when {
        pagina == "mapa" -> "Mapa da escola"; pagina == "lote" -> "Relatórios"; pagina == "organizacao" -> "Organizar turmas"; pagina == "economia" -> "Sincronização"; pagina == "backup" -> "Backup"; pagina == "rascunhos" || pagina == "lancamento" || pagina == "chamada" -> "Lançar aula"; pagina == "ajustes" -> CategoriaAjustes.titulo(categoriaAjustes) ?: "Ajustes"; pagina == "ajuda" -> "Como interpretar"
        pagina == "busca" -> "Busca"; pagina == "permissoes" -> "Permissões"; pagina == "privacidade" -> "Privacidade"; pagina == "compartilhar" -> "Compartilhar o app"; pagina == "semana" -> "Conferência semanal"; pagina == "frequencia" -> "Frequência entre componentes"; pagina == "horario" -> "Meu horário"; pagina == "historico" -> "Histórico"; pagina == "widgets" -> "Widgets"; pagina == "sobre" -> "Sobre"; detalhe != null && !largo -> "Pendências por módulo"; aba == 2 -> "SGE Web"; else -> "Diário"
    }
    val cabecalhoNaTela = pagina == null && detalhe == null && aba != 2
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        // Com a introdução aberta, o app por trás fica desfocado (Android 12+).
        Row(Modifier.fillMaxSize().then(if (intro && Build.VERSION.SDK_INT >= 31) Modifier.blur(22.dp) else Modifier)) {
        if (largo) RailDiario(aba, visiveis) { focus.clearFocus(); pagina = null; detalhe = null; aba = it }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val vidro = vidroLigado()
            val fundo = rememberFundoVidro()
            var topoPx by remember { mutableIntStateOf(0) }
            val topo = if (topoPx == 0) 54.dp else with(LocalDensity.current) { topoPx.toDp() }
            val estadoTopo = remember { EstadoTopo() }
            val topoFlutua = !largo && pagina == null && !webVisivel && !protegida
            val forcaTopo by animateFloatAsState(if (topoFlutua && estadoTopo.rolado) 1f else 0f, SgeMotion.padrao(SgeMotion.RAPIDA + 30), label = "topo")
            CompositionLocalProvider(LocalFundoVidro provides fundo.takeIf { vidro && !webVisivel }, LocalEstadoTopo provides estadoTopo) {
            // A dock flutua por cima das listas, que passam por baixo do vidro. O SGE Web não passa: termina onde ela começa.
            val espacoDock = if (!largo && !tecladoAberto) alturaDock() else 0.dp
            val dockVisivel = !largo && !tecladoAberto && pagina == null && detalhe == null
            CompositionLocalProvider(LocalEspacoDock provides espacoDock) { Box(Modifier.fillMaxSize()) {
                // O documento do SGE permanece anexado para preservar sessão, rolagem e navegação.
                AndroidView(factory = { web }, modifier = Modifier.fillMaxSize().padding(top = topo, bottom = if (dockVisivel) espacoDock else 0.dp), update = {
                    it.visibility = if (webVisivel) View.VISIBLE else View.INVISIBLE
                    it.importantForAccessibility = if (webVisivel) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                })
                Box(Modifier.fillMaxSize().fundoVidro(fundo, vidro && !webVisivel), contentAlignment = Alignment.TopCenter) { Box(Modifier.widthIn(max = if (detalhe != null && !largo) 820.dp else 1440.dp).fillMaxSize()) {
                if (protegida) Box(Modifier.padding(top = topo)) { TelaCoordenacaoProtegida(aoDesbloquear) } else AnimatedContent(targetState = RotaSge(aba, null, detalhe, fonteDetalhe),
                    contentKey = { it.pagina ?: if (largo && it.aba != 2) "aba:${it.aba}" else it.grupo?.let { g -> "detalhe:${g.chave}" } ?: "aba:${it.aba}" },
                    transitionSpec = {
                        when {
                            // Abrir uma turma: entra pela direita, como uma página nova.
                            !largo && initialState.grupo == null && targetState.grupo != null -> SgeMotion.avancar()
                            // Voltar da turma: o painel volta da esquerda e a turma sai pela direita.
                            !largo && initialState.grupo != null && targetState.grupo == null -> SgeMotion.voltar()
                            // Trocar de aba: desliza para o lado da aba escolhida.
                            initialState.aba != targetState.aba -> SgeMotion.lateral(if (targetState.aba > initialState.aba) 1 else -1)
                            else -> SgeMotion.suave()
                        }
                    },
                    label = "navegacao") { rota ->
                    // Cada tela guarda o próprio espaço do topo, para não pular durante a troca.
                    val porBaixo = !largo && rota.pagina == null
                    CompositionLocalProvider(LocalEspacoTopo provides if (porBaixo) topo else 0.dp) { Box(if (porBaixo) Modifier else Modifier.padding(top = topo)) { when {
                        rota.aba != 2 -> {
                            val fonte = if (rota.aba == 1) FontePainel.COORDENACAO else FontePainel.PESSOAL
                            @Composable fun lista() {
                                saveable.SaveableStateProvider("painel:${rota.aba}") {
                                    TelaCartoes(fonte, painel, coord, docentes, conhecidas, if (rota.aba == 1) porCoord else porPessoal,
                                        { if (rota.aba == 1) porCoord = it else porPessoal = it; detalhe = null },
                                        { fonteDetalhe = fonte; detalhe = it; moduloDetalhe = (if (fonte == FontePainel.COORDENACAO) filtroCoord else filtroPessoal).modulo; origemDetalhe = null; focus.clearFocus() },
                                        { if (rota.aba == 1) aoVerificarTurmas(conhecidas.map { it.first }) else aoSincronizarPessoal() },
                                        aoCarregarTurmas, aoAtualizarDocentes, { aba = 2 }, { pagina = "ajuda" },
                                        selecionada = if (largo) rota.grupo?.chave else null,
                                        filtroAvancado = if (rota.aba == 1) filtroCoord else filtroPessoal, organizacao = recursos.organizacao,
                                        aoFiltros = { filtrosAbertos = true }, aoMapa = { pagina = "mapa" }, aoLote = { pagina = "lote" }, aoSemana = { pagina = "semana" }, aoFrequencia = { pagina = "frequencia" }, aoHorario = { pagina = "horario" },
                                        filtrosSalvos = recursos.filtrosSalvos[fonte].orEmpty(),
                                        aoAplicarFiltro = { f -> if (rota.aba == 1) filtroCoord = f else filtroPessoal = f; recursos.aoFiltro(fonte, f) },
                                        aoSalvarFiltro = { recursos.aoSalvarFiltro(fonte, it) },
                                        aoExcluirFiltro = { recursos.aoExcluirFiltro(fonte, it) },
                                        filaCoord = recursos.filaCoord, aoPausarFila = recursos.aoPausarFila,
                                        aoRetomarFila = recursos.aoRetomarFila, aoTentarFalhas = recursos.aoTentarFalhas, perfil = perfil,
                                        pausaDiario = recursos.pausaDiario, aoPausarDiario = recursos.aoPausarDiario, aoRetomarDiario = recursos.aoRetomarDiario,
                                        aoHistorico = { abrirPagina("historico") },
                                        aoLembrete = { abrirPagina("ajustes"); categoriaAjustes = CategoriaAjustes.NOTIFICACOES },
                                        aoMatriz = { abrirPagina("lancamento") },
                                        aoSincronizarRapido = if (rota.aba == 0) aoSincronizarRapido else null)
                                }
                            }
                            @Composable fun detalhes(g: GrupoPendencias) {
                                val filtroAtual = if (rota.fonte == FontePainel.COORDENACAO) filtroCoord else filtroPessoal
                                val recorte = if (filtroAtual.ativo) descreverFiltro(filtroAtual, docentes) else ""
                                TelaDetalhes(g, rota.fonte, docentes,
                                    { if ((if (rota.fonte == FontePainel.COORDENACAO) coord.sincronizando else painel.sincronizando)) {
                                        android.widget.Toast.makeText(ctxApp, "Já há uma consulta em andamento. Aguarde terminar.", android.widget.Toast.LENGTH_SHORT).show()
                                    } else if (rota.fonte == FontePainel.COORDENACAO) {
                                        // Grupo de um professor: sincroniza só as disciplinas dele.
                                        val pares = if (g.professorIds.size == 1) paresDoProfessor(g, docentes) else emptyMap()
                                        if (pares.isNotEmpty()) br.to.seduc.sgediariowidget.worker.SgeSyncWorker.verificarComponentes(ctxApp, pares)
                                        else aoVerificarTurmas(g.turmaIds.toList())
                                        android.widget.Toast.makeText(ctxApp, "Sincronizando ${g.titulo}…", android.widget.Toast.LENGTH_SHORT).show()
                                    } else if (g.resultados.isNotEmpty() || g.turmaIds.isNotEmpty()) {
                                        br.to.seduc.sgediariowidget.worker.SgeSyncWorker.sincronizarTurmasPessoal(ctxApp,
                                            g.resultados.map(::chaveResultado).ifEmpty { g.turmaIds.toList() })
                                        android.widget.Toast.makeText(ctxApp, "Sincronizando ${g.titulo}…", android.widget.Toast.LENGTH_SHORT).show()
                                    } else aoSincronizarPessoal() },
                                    { detalhe = null; pagina = null; aba = 2 }, { vincular = it }, { aoCompartilhar(g, recorte) }, { aoPdf(g, rota.fonte, recorte) }, { aoPdfContato(g, rota.fonte, recorte) }, { aoCsv(g) }, moduloDetalhe,
                                    mudancas = if (rota.fonte == FontePainel.COORDENACAO) coord.mudancas else painel.mudancas,
                                    aoAtalhoSge = { r, modulo ->
                                        detalhe = null; pagina = null; aba = 2
                                        val mod = r.modulos.getOrNull(modulo)
                                        val datas = SgeAtalhoWeb.datasPendentes(mod?.detalhe.orEmpty())
                                        val horario = if (modulo==1) SgeAtalhoWeb.horarioPendente(mod?.detalhe.orEmpty()) else ""
                                        aoAtalhoSge(r.turma.id, r.turma.nome, r.turma.disciplina, modulo, datas, horario) })
                            }
                            if (largo) Row(Modifier.fillMaxSize()) {
                                Box(Modifier.weight(.43f).fillMaxHeight()) { lista() }
                                VerticalDivider(Modifier.fillMaxHeight())
                                Box(Modifier.weight(.57f).fillMaxHeight()) {
                                    AnimatedContent(targetState = rota.grupo, contentKey = { it?.chave },
                                        transitionSpec = { SgeMotion.suave() }, label = "detalheLargo") { grupo ->
                                        if (grupo != null) detalhes(grupo) else Column(Modifier.fillMaxSize().padding(30.dp), verticalArrangement = Arrangement.Center) {
                                            Icon(SgeIcons.Cards, null, Modifier.size(38.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(Modifier.height(16.dp)); Text("Escolha um cartão", style = MaterialTheme.typography.headlineSmall)
                                            Text("Os detalhes aparecem aqui. A lista permanece ao lado para você trocar de turma, componente ou professor.", style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            } else if (rota.grupo != null) detalhes(rota.grupo) else lista()
                        }
                        else -> Spacer(Modifier.fillMaxSize())
                    } } }
                }
                } }
                // Páginas (Ajustes, Mapa, Relatórios…) abrem POR CIMA do painel: o painel não é descartado,
                // então voltar é instantâneo e mantém a rolagem, sem recalcular agrupamentos e filtros.
                if (!protegida) AnimatedContent(targetState = pagina, label = "paginas",
                    transitionSpec = {
                        val abrindo = when { targetState == null -> false; initialState == null -> true; else -> avancando }
                        if (abrindo) SgeMotion.avancar() else SgeMotion.voltar()
                    }) { p ->
                    if (p != null) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.widthIn(max = 820.dp).fillMaxSize().padding(top = topo)) {
                            when (p) {
                        "ajustes" -> TelaAjustes(tema, cor, versao, aoTema, aoCor, { abrirPagina("widgets") }, { abrirPagina("ajuda") },
                            { intro = true }, { aoCopiarDiagnostico(aba == 1) },
                            papel, aoPapel, lembrete, aoLembrete, { abrirPagina("sobre") }, aoSair, aoLimpar,
                            { fonteHistorico = if (aba == 1) FontePainel.COORDENACAO else FontePainel.PESSOAL; abrirPagina("historico") },
                            bloqueioCoord, aoBloqueio, noturna, aoNoturna, statusNoturno, { abrirPagina("economia") }, { abrirPagina("backup") }, recursos.aoAtualizacoes,
                            horarioLembrete, aoEscolherHorarioLembrete,
                            bimestre = bimestreAjustes, aoBimestre = { bimestreAjustes = it; SgeBimestre.salvar(ctxApp, it) },
                            aoRascunhos = { abrirPagina("rascunhos") }, aoPreenchimento = { abrirPagina("lancamento") },
                            categoria = categoriaAjustes, aoCategoria = { categoriaAjustes = it },
                            aoPermissoes = { abrirPagina("permissoes") }, aoCompartilharApp = { abrirPagina("compartilhar") },
                            aoPrivacidade = { abrirPagina("privacidade") })
                        "mapa" -> TelaMapa(rsCoord, conhecidas, docentes, filtroCoord, recursos.organizacao,
                            { filtrosAbertos = true }, { pagina = "organizacao" }) { g, m -> fonteDetalhe = FontePainel.COORDENACAO; detalhe = g; moduloDetalhe = m; aba = 1; origemDetalhe = "mapa"; pagina = null }
                        "lote" -> TelaLote(rsCoord, docentes, filtroCoord, recursos.organizacao, { filtrosAbertos = true }, recursos.aoLote)
                        "organizacao" -> TelaOrganizacao(conhecidas, rsCoord, recursos.organizacao, recursos.aoOrganizacao)
                        "economia" -> TelaEconomia(recursos.economia, recursos.aoEconomia)
                        "backup" -> TelaBackup(recursos.aoBackup, recursos.aoRestaurar, recursos.aoBackupNuvem, recursos.aoRestaurarNuvem)
                        "semana" -> TelaConferenciaSemanal(coord, conhecidas, docentes, semana, aoSemana)
                        "frequencia" -> TelaConsistenciaFrequencia(docentes)
                        "horario" -> TelaMeuHorario()
                        "historico" -> TelaHistorico(historico, fonteHistorico, { fonteHistorico = it }, !autorizado, aoDesbloquear, docentes = docentes)
                        "rascunhos", "chamada", "lancamento" -> TelaLancarAula { pagina = null; detalhe = null; aba = 2 }
                        "sobre" -> TelaSobre(versao, aoUrl, { abrirPagina("compartilhar") }, { abrirPagina("privacidade") })
                        "busca" -> TelaBuscaGlobal(painel, coord, docentes,
                            aoGrupo = { fonte, grupo ->
                                aba = if (fonte == FontePainel.COORDENACAO) 1 else 0
                                fonteDetalhe = fonte; detalhe = grupo; origemDetalhe = null; moduloDetalhe = -1; pagina = null
                            },
                            aoAjuste = { categoria -> categoriaAjustes = categoria; pagina = "ajustes" })
                        "permissoes" -> TelaPermissoes()
                        "privacidade" -> TelaPrivacidadeSimples(aoUrl)
                        "compartilhar" -> TelaCompartilharApp()
                        "ajuda" -> TelaAjuda()
                        "widgets" -> TelaWidgets(aoAdicionarWidget)
                            }
                        }
                    }
                }
                if (dockVisivel) DockVidro(aba, visiveis, Modifier.align(Alignment.BottomCenter), fundo.takeIf { vidro && aba != 2 }) { focus.clearFocus(); aba = it }
            } }
            // O topo flutua: nas telas de lista, os cartões passam por baixo dele; nas outras, o conteúdo começa depois.
            Column(Modifier.align(Alignment.TopCenter).onSizeChanged { topoPx = it.height }
                .topoDesfocado(fundo.takeIf { vidro }, MaterialTheme.colorScheme.background) { forcaTopo }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                if (pagina != null || detalhe != null) IconButton(modifier = Modifier.vidroDoTopo(), onClick = { if (pagina != null) voltarPagina() else { detalhe = null; pagina = origemDetalhe; origemDetalhe = null } }) {
                    Icon(SgeIcons.Back, "Voltar", Modifier.size(21.dp))
                } else if (!cabecalhoNaTela) Icon(SgeIcons.Book, null, Modifier.padding(12.dp).size(22.dp), tint = MaterialTheme.colorScheme.primary)
                val emDetalhe = detalhe != null && pagina == null && !largo
                // Na tela larga a lista continua ao lado, com o título grande dela: repetir aqui mostrava o nome duas vezes.
                val tituloNaLista = largo && pagina == null && detalhe != null && aba != 2
                if (cabecalhoNaTela) Box(Modifier.weight(1f)) {
                    // O título grande rola com a lista; quando some, aparece pequeno aqui.
                    androidx.compose.animation.AnimatedVisibility(topoFlutua && estadoTopo.titulo != null, enter = fadeIn(SgeMotion.padrao()), exit = fadeOut(SgeMotion.padrao(SgeMotion.RAPIDA))) {
                        Text(if (aba == 1) "Coordenação" else "Diário", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                    }
                } else Column(Modifier.weight(1f).widthIn(min = 72.dp), horizontalAlignment = if (emDetalhe) Alignment.CenterHorizontally else Alignment.Start) {
                    if (!tituloNaLista) Text(if (emDetalhe) titulo.uppercase() else titulo, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = if (emDetalhe) MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.sp) else MaterialTheme.typography.titleMedium)
                    if (!emDetalhe && perfil == PerfilSge.EXPIRADO) SeloPerfil(perfil)
                }
                if (webVisivel) {
                    val compacto = PaddingValues(horizontal = 8.dp)
                    if (largo) {
                        TextButton(onClick = { aoModoComputador(!modoComputador) }, contentPadding = compacto, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(if (modoComputador) "Celular" else "Computador", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(onClick = aoCopiarPagina, contentPadding = compacto, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Copiar página", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                        }
                        var menuAutomacao by remember { mutableStateOf(false) }
                        Box {
                            TextButton(onClick = { menuAutomacao = true }, contentPadding = compacto, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Matriz", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                            }
                            MenuVidro(menuAutomacao, { menuAutomacao = false }) {
                                ItensMenuAutomacao({ menuAutomacao = false }) { pagina = "lancamento" }
                            }
                        }
                    } else {
                        // Em telas estreitas, as duas ações ficam num único menu e o título mantém o espaço dele.
                        var menuWeb by remember { mutableStateOf(false) }
                        Box {
                            TextButton(onClick = { menuWeb = true }, contentPadding = compacto, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Opções", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                            }
                            MenuVidro(menuWeb, { menuWeb = false }) {
                                DropdownMenuItem(text = { Text(if (modoComputador) "Modo celular" else "Modo computador") }, onClick = { menuWeb = false; aoModoComputador(!modoComputador) })
                                DropdownMenuItem(text = { Text("Copiar página") }, onClick = { menuWeb = false; aoCopiarPagina() })
                                ItensMenuAutomacao({ menuWeb = false }) { pagina = "lancamento" }
                            }
                        }
                    }
                }
                // Mesmo tamanho do botão Voltar, para o título ficar no centro. Compartilhar está na barra flutuante.
                if (emDetalhe) Spacer(Modifier.size(48.dp)) else Row(Modifier.vidroDoTopo()) {
                IconButton(onClick = { focus.clearFocus(); if (pagina != "busca") abrirPagina("busca") }) { Icon(SgeIcons.Search, "Busca global", Modifier.size(21.dp)) }
                IconButton(onClick = { focus.clearFocus(); if (pagina != "ajuda") abrirPagina("ajuda") }) { Icon(SgeIcons.Info, "Legendas e ajuda", Modifier.size(21.dp)) }
                IconButton(onClick = { focus.clearFocus(); if (pagina != "ajustes") abrirPagina("ajustes") }) { Icon(SgeIcons.Settings, "Ajustes", Modifier.size(21.dp)) }
                }
            }
            val avisoPerfil = when {
                aba == 0 && perfil == PerfilSge.COORDENACAO -> "O SGE está no perfil Unidade escolar. Para atualizar o seu diário, troque para Servidor no SGE Web."
                aba == 1 && perfil == PerfilSge.PROFESSOR -> "O SGE está no perfil Servidor. Para verificar turmas, troque para Unidade escolar no SGE Web."
                else -> null
            }
            AnimatedVisibility(visible = avisoPerfil != null && pagina == null && detalhe == null,
                enter = SgeMotion.abrirBloco(), exit = SgeMotion.fecharBloco()) {
                avisoPerfil?.let { msg ->
                    Surface(color = Color(0xFFFF9500).copy(alpha = .14f), shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp).fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text(msg, style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { aba = 2; aoTrocarPerfil() }) { Text("Trocar de perfil") }
                        }
                    }
                }
            }
            if (aba == 1 && pagina == null && detalhe == null && painel.turmas.isNotEmpty()) Row(Modifier.padding(horizontal = 12.dp, vertical = 2.dp)) {
                PilulaFiltro(soMeu, { soMeu = !soMeu; SgeExtras.salvar(ctxExtras, SgeExtras.ler(ctxExtras).copy(soMeu = soMeu)) }) { Text("Só o que é meu") }
            }
            }
            }
        }
        }
        if (intro) TelaIntroducao { abrirSge ->
            intro = false; aoIntroduzido(); pagina = null
            if (abrirSge) { detalhe = null; aba = 2 }
        }
        if (filtrosAbertos && autorizado) FiltrosDialog(if (aba == 1) filtroCoord else filtroPessoal,
            if (aba == 1) rsCoord else painel.turmas, recursos.organizacao, docentes, { filtrosAbertos = false }) {
            if (aba == 1) filtroCoord = it else filtroPessoal = it
            recursos.aoFiltro(if (aba == 1) FontePainel.COORDENACAO else FontePainel.PESSOAL, it)
            detalhe = null
        }
        vincular?.takeIf { autorizado }?.let { resultado -> VinculoDialog(resultado, docentes, { vincular = null }) { ps ->
            aoSalvarVinculo(resultado, ps); vincular = null; detalhe = null
        } }
    }
}

@Composable fun SeloPerfil(perfil: PerfilSge) {
    val cor = when (perfil) {
        PerfilSge.PROFESSOR -> MaterialTheme.colorScheme.primary
        PerfilSge.COORDENACAO -> MaterialTheme.colorScheme.tertiary
        PerfilSge.EXPIRADO -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(color = cor.copy(alpha = .15f), shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = 9.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(6.dp).background(cor, CircleShape))
            Text("Perfil: ${perfil.titulo}", style = MaterialTheme.typography.labelSmall, color = cor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable private fun RailDiario(aba: Int, visiveis: Set<Int>, escolher: (Int) -> Unit) {
    NavigationRail(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .92f)) {
        Spacer(Modifier.height(12.dp))
        listOf("Meu diário", "Coordenação", "SGE Web").forEachIndexed { i, label ->
            if (i !in visiveis) return@forEachIndexed
            NavigationRailItem(selected = i == aba, onClick = { escolher(i) }, alwaysShowLabel = true,
                colors = NavigationRailItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = .16f), selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary),
                icon = { Icon(listOf(SgeIcons.Cards, SgeIcons.People, SgeIcons.Globe)[i], null, Modifier.size(22.dp)) },
                label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1) })
        }
    }
}
