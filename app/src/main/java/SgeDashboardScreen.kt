@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package br.to.seduc.sgediariowidget

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.to.seduc.sgediariowidget.data.*
import java.util.UUID

@Composable
fun TelaCartoes(
    fonte: FontePainel, painel: PainelSge, coord: CoordPainel, docentes: PainelDocentes,
    conhecidas: List<Pair<String, String>>, por: Agrupamento, aoAgrupar: (Agrupamento) -> Unit,
    aoAbrir: (GrupoPendencias) -> Unit, aoSincronizar: () -> Unit, aoCarregarTurmas: () -> Unit,
    aoAtualizarDocentes: () -> Unit, aoAbrirSge: () -> Unit, aoAjuda: () -> Unit, selecionada: String? = null, filtroAvancado: FiltroAvancado = FiltroAvancado(), organizacao: Map<String,DadosTurma> = emptyMap(), aoFiltros: ()->Unit = {}, aoMapa: ()->Unit = {}, aoLote: ()->Unit = {}, aoSemana: ()->Unit = {}, aoFrequencia: ()->Unit = {}, aoHorario: ()->Unit = {},
    filtrosSalvos: List<FiltroSalvo> = emptyList(), aoAplicarFiltro: (FiltroAvancado)->Unit = {}, aoSalvarFiltro: (FiltroSalvo)->Unit = {}, aoExcluirFiltro: (String)->Unit = {},
    filaCoord: FilaCoord? = null, aoPausarFila: ()->Unit = {}, aoRetomarFila: ()->Unit = {}, aoTentarFalhas: ()->Unit = {}, pausaDiario: PausaPessoal? = null, aoPausarDiario: ()->Unit = {}, aoRetomarDiario: ()->Unit = {}, perfil: PerfilSge? = null,
    aoLembrete: (() -> Unit)? = null, aoHistorico: (() -> Unit)? = null, aoMatriz: (() -> Unit)? = null,
    aoSincronizarRapido: (() -> Unit)? = null
) {
    var busca by rememberSaveable(fonte.name) { mutableStateOf("") }
    val filtro = filtroAvancado.estado
    val modulo = filtroAvancado.modulo
    var mostrarBusca by rememberSaveable(fonte.name) { mutableStateOf(false) }
    var menuFiltro by remember { mutableStateOf(false) }
    var mostrarMensagem by remember { mutableStateOf(false) }
    var mostrarComparacao by rememberSaveable(fonte.name) { mutableStateOf(false) }
    var mostrarSalvarFiltro by remember { mutableStateOf(false) }
    var nomeFiltro by remember { mutableStateOf("") }
    var filaExpandida by rememberSaveable(fonte.name) { mutableStateOf(true) }
    val alphaCartoes = remember { Animatable(1f) }
    var agrupamentoAnterior by remember { mutableStateOf(por) }
    LaunchedEffect(por) {
        if (agrupamentoAnterior != por) {
            agrupamentoAnterior = por
            if (!SgeMotion.animacoesAtivas) alphaCartoes.snapTo(1f)
            else {
                alphaCartoes.snapTo(.85f)
                alphaCartoes.animateTo(1f, SgeMotion.padrao(SgeMotion.PADRAO))
            }
        }
    }
    val focoBusca = remember { FocusRequester() }
    LaunchedEffect(SgeUi.buscaPedida) { if (SgeUi.buscaPedida > 0) mostrarBusca = true }
    LaunchedEffect(mostrarBusca) { if (mostrarBusca) runCatching { focoBusca.requestFocus() } }
    val escola = fonte == FontePainel.COORDENACAO
    val mudancas = if (escola) coord.mudancas else painel.mudancas
    val resultados = remember(escola, coord.turmas, painel.turmas, filtroAvancado, organizacao, docentes) { SgeOrganizacao.filtrar(if (escola) coord.turmas.flatMap { it.disciplinas } else painel.turmas, filtroAvancado, organizacao, docentes) }
    val grupos = remember(resultados, docentes, conhecidas, por, escola, filtroAvancado) {
        val list = SgeDashboard.agrupar(resultados, por, docentes.vinculos, docentes.locais)
        if (escola && por == Agrupamento.TURMA && !filtroAvancado.copy(modulo = -1).ativo) list + conhecidas.filter { (id, _) -> list.none { id in it.turmaIds } }
            .map { (id, nome) -> GrupoPendencias("turma:$id", nome.substringBefore('/'), nome.substringAfter('/', "Ainda não consultada"), emptyList(), setOf(id)) }
        else list
    }
    val porTurma = remember(resultados) { SgeDashboard.agrupar(resultados, Agrupamento.TURMA) }
    fun exigeConferencia(g: GrupoPendencias): Boolean = g.modulos.getOrNull(modulo)?.let { !it.completa } ?: g.exigeConferencia
    val pendentes = porTurma.count { it.estadoNoModulo(modulo) == EstadoGrupo.PENDENTE }
    val coberturaParcial = remember(resultados, modulo) {
        resultados.any { r -> r.modulos.withIndex().any { (i, m) -> (modulo < 0 || i == modulo) && !m.coberturaCompleta && !m.naoConfigurado } }
    }
    val conferir = porTurma.count(::exigeConferencia) + if (escola) conhecidas.count { (id, _) -> porTurma.none { id in it.turmaIds } } else 0
    val totalPendencias = remember(porTurma, modulo) {
        porTurma.sumOf { g -> g.modulos.sumOf { if (modulo < 0 || it.indice == modulo) (it.quantidade ?: 0).coerceAtLeast(0) else 0 } }
    }
    val emDia = porTurma.count { it.estadoNoModulo(modulo) == EstadoGrupo.EM_DIA }
    val naoConsultadas = if (escola) conhecidas.count { (id, _) -> porTurma.none { id in it.turmaIds } } else 0
    val nomesProf = remember(docentes) { SgeBusca.indiceProfessores(docentes.vinculos, docentes.locais) }
    val sgeMudou = remember(resultados) { SgeSaude.sgeMudou(resultados) }
    val semVinculo = remember(coord.turmas, docentes) { coord.turmas.flatMap { it.disciplinas }.filter { SgeOrganizacao.professores(it, docentes).isEmpty() } }
    val diagnosticosRevisao = remember(docentes.diagnosticos) { docentes.diagnosticos }
    val visiveis = grupos.filter { g ->
        (busca.isBlank() || SgeBusca.combina(busca, g.titulo + " " + g.subtitulo + " " + g.resultados.joinToString { it.turma.nome + " " + it.turma.disciplina + " " + nomesProf(it) })) &&
            when(filtro) { 1 -> g.estadoNoModulo(modulo) == EstadoGrupo.PENDENTE; 2 -> exigeConferencia(g)
                3 -> g.estadoNoModulo(modulo) == EstadoGrupo.EM_DIA; else -> true }
    }
    val carregando = if (escola) coord.sincronizando else painel.sincronizando
    val mensagemStatus = if (escola) coord.mensagem else painel.mensagem
    val falhaRecente = listOf("Não foi possível", "Sessão expirada", "O perfil ativo", "A consulta demorou", "Turma não encontrada")
        .any { mensagemStatus.startsWith(it, ignoreCase = true) } || mensagemStatus.startsWith("Fila concluída:") ||
        mensagemStatus.contains("não verificada", ignoreCase = true) || mensagemStatus.contains("cobertura parcial", ignoreCase = true)
    val mostrarResumo = mudancas.isNotEmpty() && !falhaRecente
    // Esqueleto só na primeira consulta (sem nenhum dado para mostrar); nas atualizações os cartões permanecem.
    val mostrarEsqueleto = carregando && resultados.isEmpty() && (!escola || conhecidas.isEmpty())
    val estadoGrade = rememberLazyGridState()
    // Diário do professor em estilo limpo: a linha de status só aparece quando há algo a dizer (consulta, falha, pausa ou mudança).
    val linhaStatus = escola || carregando || falhaRecente || pausaDiario?.pausada == true || (mostrarResumo && mudancas.any { it.delta != 0 })
    Box(Modifier.fillMaxSize()) {
    if (escola) BrilhoTopo()
    Crossfade(targetState = mostrarEsqueleto, animationSpec = SgeMotion.padrao(SgeMotion.PADRAO), label = "esqueletoPainel") { esqueleto ->
    if (esqueleto) DashboardSkeleton() else LazyVerticalGrid(state = estadoGrade, columns = GridCells.Adaptive(if (escola) 285.dp else 158.dp), contentPadding = PaddingValues(20.dp, 10.dp, 20.dp, 26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), horizontalArrangement = Arrangement.spacedBy(if (escola) 14.dp else 12.dp)) {
        if (!escola) item(span = { GridItemSpan(maxLineSpan) }) { CabecalhoDiario(perfil, fonte, conhecidas.map { it.first }) }
        if (escola) item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(saudacaoAgora(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        perfil?.let { SeloPerfil(it) }
                    }
                    // Título em duas linhas, com uma palavra no tom de destaque (estilo limpo, sem subtítulo longo).
                    Text(buildAnnotatedString {
                        append(if (escola) "Sua escola,\n" else "Seu diário,\n")
                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append(if (escola) "toda" else "já") }
                        append(if (escola) " à vista." else " organizado.")
                    }, style = MaterialTheme.typography.displaySmall.copy(fontSize = 36.sp, lineHeight = 40.sp),
                        modifier = Modifier.semantics { heading() })
                }
            }
        }
        if (escola) item(span = { GridItemSpan(maxLineSpan) }) {
            SeletorBimestre(fonte, conhecidas.map { it.first })
        }
        if (!escola) item(span = { GridItemSpan(maxLineSpan) }) {
            ResumoDiario(totalPendencias, pendentes, emDia, porTurma.size, coberturaParcial, carregando, aoSincronizar, aoSincronizarRapido)
        }
        if (escola) item(span = { GridItemSpan(maxLineSpan) }) {
            HeroResumo(totalPendencias, pendentes, conferir, emDia, porTurma.size + naoConsultadas, porTurma.size, coberturaParcial, escola, carregando,
                podeAtualizar = if (escola) conhecidas.isNotEmpty() else !carregando,
                descricaoAcao = if (carregando) (if (escola) "Verificação em andamento" else "Atualizando o diário") else if (escola) "Verificar turmas" else "Atualizar diário",
                aoAtualizar = aoSincronizar)
        }
        if (linhaStatus) item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                AnimatedVisibility(visible = carregando, enter = SgeMotion.abrirBloco(),
                    exit = SgeMotion.fecharBloco()) {
                    val progresso = if (escola) filaCoord?.progresso else pausaDiario?.progresso
                    BarraSegmentada(progresso, Modifier.fillMaxWidth().padding(top = 2.dp), segmentos = 32, altura = 10.dp)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AnimatedContent(targetState = if (mostrarResumo) {
                        val melhoras = mudancas.count { it.delta < 0 }; val aumentos = mudancas.count { it.delta > 0 }
                        val comparados = mudancas.map { it.turmaId }.distinct().size
                        if (melhoras == 0 && aumentos == 0) "$comparados turma(s) comparada(s) · sem mudanças"
                        else "$comparados turma(s) comparada(s) · ↓ $melhoras módulo(s) melhoraram · ↑ $aumentos módulo(s) aumentaram"
                    } else if (escola) coord.mensagem else painel.mensagem,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).clickable(
                            onClickLabel = if (mostrarResumo) "Abrir comparação com a consulta anterior" else "Ver detalhes da última atualização",
                            role = Role.Button
                        ) { if (mostrarResumo) mostrarComparacao = true else mostrarMensagem = true }.padding(vertical = 6.dp),
                        transitionSpec = {
                            (fadeIn(SgeMotion.padrao(SgeMotion.PADRAO - 60, atraso = 40)) + slideInVertically(SgeMotion.entrada(SgeMotion.PADRAO)) { it / 3 }) togetherWith
                                (fadeOut(SgeMotion.padrao(SgeMotion.RAPIDA - 20)) + slideOutVertically(SgeMotion.saida(SgeMotion.RAPIDA)) { -it / 4 })
                        },
                        label = "mensagemAtualizacao") { mensagem ->
                        Text(mensagem, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(SgeIcons.Chevron, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    val diarioPausando = !escola && carregando && pausaDiario?.pausada == true
                    val podePausar = carregando && !diarioPausando && (!escola || filaCoord?.ids?.isNotEmpty() == true)
                    val podeContinuar = !carregando && if (escola) filaCoord?.let { it.pausada && it.ids.isNotEmpty() } == true else pausaDiario?.pausada == true
                    if (podePausar) TextButton(onClick = if (escola) aoPausarFila else aoPausarDiario) { Text("Pausar") }
                    else if (diarioPausando) TextButton(onClick = {}, enabled = false) { Text("Pausando…") }
                    else if (podeContinuar && perfil == PerfilSge.EXPIRADO) Button(onClick = aoAbrirSge) { Text("Entrar no SGE") }
                    else if (podeContinuar) Button(onClick = if (escola) aoRetomarFila else aoRetomarDiario) { Text("Continuar") }
                    if (escola) TextButton(onClick = aoCarregarTurmas) { Text(if (conhecidas.isEmpty()) "Ler turmas do SGE" else "Reler turmas do SGE") }
                }
            }
        }
        if (!escola) item(span = { GridItemSpan(maxLineSpan) }) { BannerFalhas(painel.turmas, carregando, aoSincronizar) }
        if (escola && filaCoord != null) item(span = { GridItemSpan(maxLineSpan) }) {
            val fila = filaCoord!!
            val nomesFalhas = fila.falhas.mapNotNull { id -> coord.turmas.firstOrNull { it.id == id }?.nome }.distinct()
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(
                        onClickLabel = if (filaExpandida) "Recolher detalhes da verificação" else "Expandir detalhes da verificação",
                        role = Role.Button
                    ) { filaExpandida = !filaExpandida }.semantics {
                        stateDescription = if (filaExpandida) "Expandida" else "Recolhida"
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (fila.pausada) "Verificação pausada" else if (fila.ids.isNotEmpty()) "Verificação da escola em andamento" else "Verificação da escola concluída",
                            Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        val giroChevron by animateFloatAsState(if (filaExpandida) 270f else 90f, SgeMotion.padrao(SgeMotion.PADRAO - 20), label = "chevronFila")
                        Icon(SgeIcons.Chevron, null, Modifier.size(18.dp).graphicsLayer { rotationZ = giroChevron })
                    }
                    BarraSegmentada(fila.progresso, Modifier.fillMaxWidth(), altura = 16.dp, rotuloInicio = "Início", rotuloFim = "Escola inteira", mostrarPercentual = true)
                    Text("Consultadas: ${fila.concluidas.size} · Ignoradas (recentes): ${fila.puladas} · Falhas: ${fila.falhas.size} · Restantes: ${fila.ids.size}",
                        style = MaterialTheme.typography.bodySmall)
                    AnimatedVisibility(visible = filaExpandida, enter = SgeMotion.abrirBloco(), exit = SgeMotion.fecharBloco()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (nomesFalhas.isNotEmpty()) Text("Falharam: ${nomesFalhas.joinToString(" · ")}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (fila.ids.isNotEmpty() && fila.pausada) {
                                    if (perfil == PerfilSge.EXPIRADO) Button(onClick = aoAbrirSge) { Text("Entrar no SGE") }
                                    else Button(onClick = aoRetomarFila) { Text("Retomar") }
                                }
                                if (fila.ids.isNotEmpty() && !fila.pausada) OutlinedButton(onClick = aoPausarFila) { Text("Pausar") }
                                if (fila.falhas.isNotEmpty() && fila.ids.isEmpty()) Button(onClick = aoTentarFalhas) { Text("Tentar falhas (${fila.falhas.size})") }
                            }
                        }
                    }
                }
            }
        }
        if (sgeMudou) item(span = { GridItemSpan(maxLineSpan) }) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer) {
                Text("O SGE parece ter mudado: várias telas não foram reconhecidas. Atualize o app (Ajustes → Atualizações do app) antes de confiar nesta consulta.",
                    Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (escola) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = aoMapa, modifier = Modifier.weight(1f)) { Text("Mapa da escola") }
                    OutlinedButton(onClick = aoLote, modifier = Modifier.weight(1f)) { Text("Relatórios em lote") }
                }
                if (escola) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = aoSemana, modifier = Modifier.weight(1f)) { Text("Conferência semanal") }
                    OutlinedButton(onClick = aoFrequencia, modifier = Modifier.weight(1f)) { Text("Frequência entre componentes") }
                }
                // Issue #23: atalhos para o histórico da semana e o lembrete do dia no "Meu diário".
                if (!escola) AtalhosDiario(aoHistorico, aoLembrete, aoMatriz, aoHorario)
            }
        }
        if (escola) item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                PilulaFiltro(filtroAvancado.qualificador.isBlank(), { aoAplicarFiltro(filtroAvancado.copy(qualificador = "", estado = 0)) }) { Text("Tudo") }
                PilulaFiltro(filtroAvancado.qualificador == "conferir", { aoAplicarFiltro(filtroAvancado.copy(qualificador = "conferir", estado = 0)) }) { Text("A conferir") }
                PilulaFiltro(filtroAvancado.qualificador == "sem_vinculo", { aoAplicarFiltro(filtroAvancado.copy(qualificador = "sem_vinculo", estado = 0)) }) { Text("Sem vínculo docente") }
                PilulaFiltro(filtroAvancado.qualificador == "dados_antigos", { aoAplicarFiltro(filtroAvancado.copy(qualificador = "dados_antigos", estado = 0)) }) { Text("Dados antigos") }
                filtrosSalvos.forEach { salvo ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                        PilulaFiltro(salvo.filtro == filtroAvancado, { aoAplicarFiltro(salvo.filtro) }) { Text(salvo.nome) }
                        IconButton(onClick = { aoExcluirFiltro(salvo.id) }, modifier = Modifier.size(36.dp)) {
                            Icon(SgeIcons.Close, "Remover filtro ${salvo.nome}", Modifier.size(15.dp))
                        }
                    }
                }
                AssistChip(onClick = { nomeFiltro = ""; mostrarSalvarFiltro = true }, enabled = filtroAvancado.ativo, label = { Text("+ Salvar atual") })
            }
        }
        if (!escola) item(span = { GridItemSpan(maxLineSpan) }) {
            FiltroDiario(filtro, por, buscaAtiva = mostrarBusca || busca.isNotBlank(),
                aoFiltro = { aoAplicarFiltro(filtroAvancado.copy(estado = it, qualificador = "")) }, aoAgrupar = aoAgrupar,
                aoBuscar = { mostrarBusca = !mostrarBusca }, aoFiltros = aoFiltros)
        }
        if (escola) item(span = { GridItemSpan(maxLineSpan) }) {
            val opcoes = if (escola) Agrupamento.values().toList() else listOf(Agrupamento.TURMA, Agrupamento.COMPONENTE)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { Segmentado(opcoes.map { it.titulo }, opcoes.indexOf(por).coerceAtLeast(0)) { aoAgrupar(opcoes[it]) } }
                BotaoQuadrado("Buscar", { mostrarBusca = !mostrarBusca }, marcado = mostrarBusca || busca.isNotBlank()) {
                    Icon(SgeIcons.Search, null, Modifier.size(20.dp))
                }
                Box {
                    BotaoQuadrado("Filtrar: " + listOf("todas as situações", "pendências", "a conferir", "em dia")[filtro], { menuFiltro = true }, marcado = filtro != 0) {
                        Icon(SgeIcons.Settings, null, Modifier.size(20.dp))
                    }
                    DropdownMenu(expanded = menuFiltro, onDismissRequest = { menuFiltro = false }) {
                        listOf("Todas as situações", "Pendências", "A conferir", "Em dia").forEachIndexed { i, label ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { aoAplicarFiltro(filtroAvancado.copy(estado = i, qualificador = "")); menuFiltro = false },
                                trailingIcon = if (filtro == i) ({ Icon(SgeIcons.Check, null, Modifier.size(17.dp)) }) else null)
                        }
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Filtros detalhados…") }, onClick = { menuFiltro = false; aoFiltros() })
                    }
                }
            }
        }
        if (escola && (semVinculo.isNotEmpty() || diagnosticosRevisao.isNotEmpty())) item(span = { GridItemSpan(maxLineSpan) }) {
            val ambiguos = diagnosticosRevisao.count { it.tipo == "ambiguo" }
            val semCorrespondencia = diagnosticosRevisao.count { it.tipo == "sem_correspondencia" }
            val componenteAusente = diagnosticosRevisao.count { it.tipo == "componente_ausente" }
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.tertiaryContainer) {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${semVinculo.size} turma(s)/componente(s) sem vínculo · ${diagnosticosRevisao.size} linha(s) de horário para revisar", style = MaterialTheme.typography.titleSmall)
                        Text(if (diagnosticosRevisao.isNotEmpty()) "$ambiguos ambígua(s), $semCorrespondencia sem correspondência e $componenteAusente sem componente. Nada foi atribuído automaticamente." else "Os vínculos podem ser ajustados neste aparelho, sem alterar o SGE.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                    TextButton(onClick = {
                        aoAgrupar(Agrupamento.TURMA)
                        aoAplicarFiltro(filtroAvancado.copy(qualificador = "sem_vinculo", estado = 0))
                    }) { Text("Revisar") }
                }
            }
        }
        if (escola && por == Agrupamento.PROFESSOR) item(span = { GridItemSpan(maxLineSpan) }) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Professores do horário", style = MaterialTheme.typography.titleSmall)
                        Text(docentes.mensagem, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = aoAtualizarDocentes, enabled = conhecidas.isNotEmpty() && !docentes.sincronizando) {
                        if (docentes.sincronizando) CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp)
                        else Icon(SgeIcons.Refresh, "Atualizar vínculos docentes", Modifier.size(21.dp))
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "busca:${fonte.name}") {
            AnimatedVisibility(visible = mostrarBusca || busca.isNotBlank(),
                enter = SgeMotion.abrirBloco(), exit = SgeMotion.fecharBloco()) {
                OutlinedTextField(value = busca, onValueChange = { busca = it }, modifier = Modifier.fillMaxWidth().focusRequester(focoBusca), singleLine = true,
                    placeholder = { Text("Buscar turma, disciplina ou professor") }, leadingIcon = { Icon(SgeIcons.Search, null, Modifier.size(19.dp)) },
                    trailingIcon = ({ IconButton(onClick = { busca = ""; mostrarBusca = false }) { Icon(SgeIcons.Close, "Fechar busca", Modifier.size(17.dp)) } }),
                    shape = CircleShape, colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface, focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = Color.Transparent))
            }
        }
        if (escola) item(span = { GridItemSpan(maxLineSpan) }, key = "resumoResultados:${fonte.name}") {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (filtroAvancado.ativo) Text("Critérios ativos · ${descreverFiltro(filtroAvancado, docentes)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (busca.isNotBlank()) Text("Busca · $busca", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Resultados", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text("${visiveis.size} ${if (visiveis.size == 1) "cartão" else "cartões"}",
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (grupos.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            MensagemVazia(if (escola) "Conecte sua escola" else "Seu diário começa aqui",
                if (escola) "No SGE Web, ative Unidade escolar e abra Escola → Conteúdo Aplicado. Depois, carregue e verifique as turmas."
                else "Entre com o perfil Servidor no SGE Web e toque em Atualizar diário para consultar suas turmas.", "Abrir SGE Web", aoAbrirSge)
        } else if (visiveis.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            MensagemVazia("Nenhum cartão neste filtro", "Mude a busca ou o estado selecionado para visualizar outros resultados.")
        }
        items(visiveis, key = { it.chave }) { grupo ->
            Box(Modifier.animateItemPlacement(SgeMotion.mola()).graphicsLayer { alpha = alphaCartoes.value }) {
                if (escola) CartaoGrupo(grupo, por, selecionado = grupo.chave == selecionada, mudancas = mudancas, modulo = modulo) { aoAbrir(grupo) }
                else CartaoCompacto(grupo, por, modulo, selecionado = grupo.chave == selecionada) { aoAbrir(grupo) }
            }
        }
        if (escola) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("As contagens se referem à última consulta. Aguardando avaliação aparece nos detalhes e não conta como pendência do professor.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    }
    // Título grande que encolhe: ao rolar, o cabeçalho sai da grade e uma barra compacta aparece no topo.
    val tituloRecolhido by remember { derivedStateOf { estadoGrade.firstVisibleItemIndex > 0 } }
    AnimatedVisibility(visible = tituloRecolhido && !mostrarEsqueleto, modifier = Modifier.align(Alignment.TopCenter),
        enter = fadeIn(SgeMotion.padrao(SgeMotion.RAPIDA + 30)) + slideInVertically(SgeMotion.entrada(SgeMotion.PADRAO)) { -it / 2 },
        exit = fadeOut(SgeMotion.padrao(SgeMotion.RAPIDA)) + slideOutVertically(SgeMotion.saida(SgeMotion.RAPIDA)) { -it / 2 }) {
        Surface(color = MaterialTheme.colorScheme.background.copy(alpha = .94f), modifier = Modifier.fillMaxWidth()) {
            Text(if (escola) "Coordenação" else "Diário", Modifier.padding(horizontal = 20.dp, vertical = 10.dp), style = MaterialTheme.typography.titleMedium)
        }
    }
    }
    if (mostrarMensagem) AlertDialog(onDismissRequest = { mostrarMensagem = false }, title = { Text("Última atualização") },
        text = { Text(if (escola) coord.mensagem else painel.mensagem) },
        confirmButton = { TextButton(onClick = { mostrarMensagem = false }) { Text("Entendi") } })
    if (mostrarComparacao) ModalBottomSheet(onDismissRequest = { mostrarComparacao = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Mudanças desde a consulta anterior", style = MaterialTheme.typography.headlineSmall)
            Text("Só comparamos a mesma turma, os mesmos componentes e módulos com cobertura completa nos dois momentos. Dados ausentes, parciais ou não configurados ficam fora.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            mudancas.groupBy { it.turmaId }.toSortedMap().forEach { (_, lista) ->
                Text(lista.first().turma, style = MaterialTheme.typography.titleMedium)
                lista.sortedBy { it.indice }.forEach { m ->
                    val corMudanca = when { m.delta < 0 -> MaterialTheme.colorScheme.tertiary; m.delta > 0 -> MaterialTheme.colorScheme.error; else -> MaterialTheme.colorScheme.onSurfaceVariant }
                    Text("${SgeDashboard.nomes[m.indice]} · ${m.anterior} → ${m.atual}" + when {
                        m.delta < 0 -> " · melhorou ${kotlin.math.abs(m.delta)}"
                        m.delta > 0 -> " · aumentou ${m.delta}"
                        else -> " · sem alteração"
                    }, style = MaterialTheme.typography.bodyMedium, color = corMudanca)
                }
                HorizontalDivider()
            }
            Spacer(Modifier.height(18.dp))
        }
    }
    if (mostrarSalvarFiltro) AlertDialog(onDismissRequest = { mostrarSalvarFiltro = false }, title = { Text("Salvar filtro atual") },
        text = { OutlinedTextField(value = nomeFiltro, onValueChange = { nomeFiltro = it.take(40) }, singleLine = true, label = { Text("Nome do filtro") }) },
        confirmButton = { Button(onClick = {
            nomeFiltro.trim().takeIf { it.isNotBlank() }?.let { aoSalvarFiltro(FiltroSalvo(UUID.randomUUID().toString(), it, filtroAvancado)) }
            mostrarSalvarFiltro = false
        }, enabled = nomeFiltro.isNotBlank()) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = { mostrarSalvarFiltro = false }) { Text("Cancelar") } })
}

/**
 * Seletor de bimestre na tela inicial (coordenação e diário). Ao trocar, grava a escolha e
 * sincroniza sozinho: a coordenação verifica as turmas conhecidas; o diário, a sincronização pessoal.
 */
@Composable
fun SeletorBimestre(fonte: FontePainel, turmasIds: List<String>) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var escolhido by remember { mutableStateOf(br.to.seduc.sgediariowidget.data.SgeBimestre.ler(ctx)) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(0 to "Atual", 1 to "1º", 2 to "2º", 3 to "3º", 4 to "4º", 5 to "Todos").forEach { (valor, rotulo) ->
            FilterChip(selected = escolhido == valor, onClick = {
                if (escolhido != valor) {
                    escolhido = valor
                    br.to.seduc.sgediariowidget.data.SgeBimestre.salvar(ctx, valor)
                    if (fonte == FontePainel.COORDENACAO) br.to.seduc.sgediariowidget.worker.SgeSyncWorker.verificarTurmas(ctx, turmasIds)
                    else br.to.seduc.sgediariowidget.worker.SgeSyncWorker.sincronizarAgora(ctx)
                }
            }, label = { Text(rotulo, maxLines = 1, softWrap = false) })
        }
    }
}

private fun saudacaoAgora(): String = when (java.time.LocalTime.now().hour) { in 5..11 -> "Bom dia"; in 12..17 -> "Boa tarde"; else -> "Boa noite" }

/** Brilho suave no topo da tela, no tom da paleta escolhida (fica parado; não compete com o conteúdo). */
@Composable
private fun BrilhoTopo() {
    val escuro = MaterialTheme.colorScheme.background.luminance() < .5f
    val brilho = LocalPaleta.current.brilho
    val intensidade = if (escuro) .10f else .55f
    Canvas(Modifier.fillMaxWidth().height(340.dp)) {
        drawRect(Brush.radialGradient(listOf(brilho.copy(alpha = intensidade), Color.Transparent),
            center = Offset(size.width * .92f, size.height * .12f), radius = size.width * .85f))
        drawRect(Brush.radialGradient(listOf(Color(0xFFBFD8FF).copy(alpha = intensidade * .6f), Color.Transparent),
            center = Offset(size.width * .78f, size.height * .62f), radius = size.width * .55f))
    }
}

