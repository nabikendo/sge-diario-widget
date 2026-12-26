@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package br.to.seduc.sgediariowidget

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import br.to.seduc.sgediariowidget.data.*
import java.time.LocalDateTime
import java.util.UUID

@Composable fun corEstado(estado: EstadoGrupo): Color = when (estado) {
    EstadoGrupo.PENDENTE -> MaterialTheme.colorScheme.error
    EstadoGrupo.CONFERIR, EstadoGrupo.SEM_DADOS -> corAlerta()
    EstadoGrupo.EM_DIA -> MaterialTheme.colorScheme.tertiary
}
fun nomeEstado(estado: EstadoGrupo) = when (estado) {
    EstadoGrupo.PENDENTE -> "Pendências"; EstadoGrupo.CONFERIR -> "A conferir"
    EstadoGrupo.EM_DIA -> "Em dia"; EstadoGrupo.SEM_DADOS -> "Sem consulta"
}
@Composable fun iconeModulo(i: Int) = when (i) {
    0 -> SgeIcons.Book; 1 -> SgeIcons.Calendar; 4 -> SgeIcons.User; else -> SgeIcons.Document
}

@Composable
fun EmblemaEstado(estado: EstadoGrupo) {
    val cor = corEstado(estado)
    Surface(color = cor.copy(alpha = .15f), shape = RoundedCornerShape(40.dp)) {
        Row(Modifier.padding(horizontal = 9.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(if (estado == EstadoGrupo.EM_DIA) SgeIcons.Check else if (estado == EstadoGrupo.PENDENTE) SgeIcons.Clock else SgeIcons.Info,
                null, Modifier.size(13.dp), tint = cor)
            Text(nomeEstado(estado), color = cor, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Marca vetorial/typográfica determinística: o próprio código identifica a turma, sem ilustração decorativa. */
@Composable
private fun MarcaTurma(codigo: String) {
    val esquema = MaterialTheme.colorScheme
    val (fundo, tinta) = when ((codigo.hashCode() and Int.MAX_VALUE) % 3) {
        0 -> esquema.primaryContainer to esquema.onPrimaryContainer
        1 -> esquema.secondaryContainer to esquema.onSecondaryContainer
        else -> esquema.tertiaryContainer to esquema.onTertiaryContainer
    }
    val codigoTurma = codigo.trim().substringBefore(' ')
    val partes = Regex("^(\\d{1,3})[.-](\\d{1,3})$").matchEntire(codigoTurma)
    Surface(color = fundo, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, tinta.copy(alpha = .12f))) {
        Column(Modifier.size(56.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            if (partes != null) {
                Text(partes.groupValues[1], style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = tinta, maxLines = 1)
                HorizontalDivider(Modifier.width(18.dp), color = tinta.copy(alpha = .35f), thickness = 1.dp)
                Text(partes.groupValues[2], style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold), color = tinta, maxLines = 1)
            } else {
                Text(codigoTurma.take(5).uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = tinta, maxLines = 1, overflow = TextOverflow.Clip)
            }
        }
    }
}

private fun GrupoPendencias.estadoNoModulo(modulo: Int): EstadoGrupo {
    val resumo = modulos.getOrNull(modulo) ?: return estado
    return when {
        resultados.isEmpty() -> EstadoGrupo.SEM_DADOS
        (resumo.quantidade ?: 0) > 0 -> EstadoGrupo.PENDENTE
        !resumo.completa -> EstadoGrupo.CONFERIR
        else -> EstadoGrupo.EM_DIA
    }
}

@Composable
fun CartaoGrupo(grupo: GrupoPendencias, por: Agrupamento, selecionado: Boolean = false,
    mudancas: List<MudancaModulo> = emptyList(), modulo: Int = -1, abrir: () -> Unit) {
    val estado = grupo.estadoNoModulo(modulo)
    val horasDado = remember(grupo) { SgeIdade.maisAntigaPorModulo(grupo.resultados, LocalDateTime.now()) }
    val tituloV = tituloVisivel(grupo)
    val descricao = buildString {
        append(tituloV).append(". ").append(nomeEstado(estado))
        horasDado?.let { append(". Dados ").append(SgeIdade.texto(it)) }
        append(". Toque para ver detalhes.")
    }
    val escuroCartao = MaterialTheme.colorScheme.background.luminance() < .5f
    val interacao = remember { MutableInteractionSource() }
    val corBorda by animateColorAsState(
        if (selecionado) MaterialTheme.colorScheme.primary else Color.Transparent,
        SgeMotion.padrao(SgeMotion.PADRAO), label = "bordaGrupo"
    )
    Surface(onClick = abrir, interactionSource = interacao,
        modifier = Modifier.escalaToque(interacao, 0.985f).vidro(RoundedCornerShape(RaioCartao), escuroCartao, 5.dp)
            .animateContentSize(SgeMotion.mola())
            .semantics(mergeDescendants = true) { contentDescription = descricao },
        color = Color.Transparent, shape = RoundedCornerShape(RaioCartao),
        border = if (selecionado) BorderStroke(1.5.dp, corBorda) else null) {
        Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                if (por == Agrupamento.TURMA && grupo.turmaIds.size <= 1) {
                    MarcaTurma(grupo.resultados.firstOrNull()?.turma?.nome?.substringBefore('/') ?: tituloV)
                } else Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(22.dp)) {
                    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                        if (por == Agrupamento.TURMA) Text(tituloV.substringBefore(' ').take(6), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.primary, maxLines = 1)
                        else Icon(if (por == Agrupamento.COMPONENTE) SgeIcons.Book else SgeIcons.User, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(tituloV, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(subtituloVisivel(grupo), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                EmblemaEstado(estado)
            }
            if (horasDado != null) {
                val parcial = grupo.modulos.any { !it.completa && !it.naoConfigurado }
                val corIdade = when { horasDado >= 24 -> MaterialTheme.colorScheme.onSurfaceVariant; parcial -> corAlerta();
                    SgeIdade.faixa(horasDado) == SgeIdade.Faixa.RECENTE -> MaterialTheme.colorScheme.tertiary; else -> corAlerta() }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(SgeIcons.Clock, null, Modifier.size(13.dp), tint = corIdade)
                    Text(when { horasDado >= 24 -> "Desatualizado · ${SgeIdade.texto(horasDado)}"; parcial -> "Cobertura parcial · ${SgeIdade.texto(horasDado)}"; else -> "Dados ${SgeIdade.texto(horasDado)}" },
                        style = MaterialTheme.typography.labelSmall, color = corIdade)
                }
            }
            val mudancasVisiveis = if (por == Agrupamento.TURMA) mudancas.filter { it.turmaId in grupo.turmaIds && it.delta != 0 && (modulo < 0 || it.indice == modulo) } else emptyList()
            val modulosVisiveis = if (modulo >= 0) listOfNotNull(grupo.modulos.getOrNull(modulo)) else (grupo.modulos.filter { (it.quantidade ?: 0) > 0 } +
                mudancasVisiveis.mapNotNull { mudanca -> grupo.modulos.firstOrNull { it.indice == mudanca.indice } })
                .distinctBy { it.indice }
            if (modulosVisiveis.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        modulosVisiveis.take(2).forEach { m ->
                            val variacao = mudancasVisiveis.firstOrNull { it.indice == m.indice }
                            val corModulo = if ((m.quantidade ?: 0) <= 0) MaterialTheme.colorScheme.tertiary else if (m.indice == 1) MaterialTheme.colorScheme.error else corAlerta()
                            Surface(Modifier.weight(1f), color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(22.dp)) {
                                Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(Modifier.size(8.dp).background(corModulo, CircleShape))
                                        Text(SgeDashboard.nomes[m.indice], style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(if (m.quantidade == null || m.naoConfigurado) m.valor() else "${m.valor()} ${m.unidade()}", style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    variacao?.let {
                                        val melhorou = it.delta < 0
                                        val corVariacao = if (melhorou) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                                        Surface(color = corVariacao.copy(alpha = .15f), shape = CircleShape) {
                                            Text("${if (melhorou) "↓" else "↑"}${kotlin.math.abs(it.delta)}${if (it.indice < 2) " d" else " doc"}",
                                                Modifier.padding(horizontal = 7.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = corVariacao)
                                        }
                                    }
                                }
                            }
                        }
                        if (modulosVisiveis.size == 1) Spacer(Modifier.weight(1f))
                    }
                    if (modulosVisiveis.size > 2) Text("+ ${contarSge(modulosVisiveis.size - 2, "módulo", "módulos")} com pendência ou mudança", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else Text(when(grupo.estado) {
                EstadoGrupo.EM_DIA -> "Tudo conferido nesta consulta."
                EstadoGrupo.SEM_DADOS -> "Toque para consultar esta turma."
                else -> "Existem dados que precisam de conferência."
            }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (estado == EstadoGrupo.PENDENTE && (grupo.modulos.getOrNull(modulo)?.let { !it.completa } ?: grupo.exigeConferencia)) Text("Inclui dados a conferir", style = MaterialTheme.typography.labelSmall, color = corAlerta())
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Ver detalhes →", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f))
                Icon(SgeIcons.Chevron, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
fun MensagemVazia(titulo: String, texto: String, acao: String? = null, aoAgir: () -> Unit = {}) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(RaioCartao)) {
        Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(18.dp)) {
                Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                    Icon(SgeIcons.Cards, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Text(titulo, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (acao != null) Button(onClick = aoAgir) { Text(acao) }
        }
    }
}

@Composable
fun TelaCartoes(
    fonte: FontePainel, painel: PainelSge, coord: CoordPainel, docentes: PainelDocentes,
    conhecidas: List<Pair<String, String>>, por: Agrupamento, aoAgrupar: (Agrupamento) -> Unit,
    aoAbrir: (GrupoPendencias) -> Unit, aoSincronizar: () -> Unit, aoCarregarTurmas: () -> Unit,
    aoAtualizarDocentes: () -> Unit, aoAbrirSge: () -> Unit, aoAjuda: () -> Unit, selecionada: String? = null, filtroAvancado: FiltroAvancado = FiltroAvancado(), organizacao: Map<String,DadosTurma> = emptyMap(), aoFiltros: ()->Unit = {}, aoMapa: ()->Unit = {}, aoLote: ()->Unit = {}, aoSemana: ()->Unit = {}, aoFrequencia: ()->Unit = {}, aoHorario: ()->Unit = {},
    filtrosSalvos: List<FiltroSalvo> = emptyList(), aoAplicarFiltro: (FiltroAvancado)->Unit = {}, aoSalvarFiltro: (FiltroSalvo)->Unit = {}, aoExcluirFiltro: (String)->Unit = {},
    filaCoord: FilaCoord? = null, aoPausarFila: ()->Unit = {}, aoRetomarFila: ()->Unit = {}, aoTentarFalhas: ()->Unit = {}, pausaDiario: PausaPessoal? = null, aoPausarDiario: ()->Unit = {}, aoRetomarDiario: ()->Unit = {}, perfil: PerfilSge? = null,
    aoLembrete: (() -> Unit)? = null, aoHistorico: (() -> Unit)? = null, aoMatriz: (() -> Unit)? = null,
    aoSincronizarRapido: (() -> Unit)? = null, aoMural: (() -> Unit)? = null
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
                if (!escola && aoMural != null) CartaoMural(aoMural)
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


/* ---------- Diário do professor: visual limpo, em grade ---------- */

/** Título grande (estilo iOS/HarmonyOS): data acima, "Diário" e o período numa pílula à direita. */
@Composable
private fun CabecalhoDiario(perfil: PerfilSge?, fonte: FontePainel, turmasIds: List<String>) {
    val hoje = remember {
        java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", java.util.Locale.forLanguageTag("pt-BR")))
            .replaceFirstChar { it.uppercase() }
    }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(hoje, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Diário", style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f).semantics { heading() })
            BimestrePilula(fonte, turmasIds)
        }
        perfil?.takeIf { it == PerfilSge.EXPIRADO || it == PerfilSge.COORDENACAO }?.let { SeloPerfil(it) }
    }
}

/** Período do painel numa pílula com menu (substitui a fileira de seis botões). Trocar sincroniza sozinho. */
@Composable
private fun BimestrePilula(fonte: FontePainel, turmasIds: List<String>) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var escolhido by remember { mutableStateOf(SgeBimestre.ler(ctx)) }
    var aberto by remember { mutableStateOf(false) }
    val opcoes = listOf(0 to "Bimestre atual", 1 to "1º bimestre", 2 to "2º bimestre", 3 to "3º bimestre", 4 to "4º bimestre", 5 to "Ano inteiro")
    val rotulo = opcoes.firstOrNull { it.first == escolhido }?.second ?: "Bimestre atual"
    Box {
        Surface(onClick = { aberto = true }, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.heightIn(min = 40.dp).semantics { contentDescription = "Período: $rotulo. Toque para trocar." }) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(when (escolhido) { in 1..4 -> "${escolhido}º bim."; 5 -> "Ano"; else -> "Atual" }, style = MaterialTheme.typography.labelLarge)
                Icon(SgeIcons.Chevron, null, Modifier.size(13.dp).graphicsLayer { rotationZ = 90f })
            }
        }
        DropdownMenu(expanded = aberto, onDismissRequest = { aberto = false }) {
            opcoes.forEach { (valor, texto) ->
                DropdownMenuItem(text = { Text(texto) },
                    trailingIcon = if (valor == escolhido) ({ Icon(SgeIcons.Check, null, Modifier.size(17.dp)) }) else null,
                    onClick = {
                        aberto = false
                        if (valor != escolhido) {
                            escolhido = valor
                            SgeBimestre.salvar(ctx, valor)
                            if (fonte == FontePainel.COORDENACAO) br.to.seduc.sgediariowidget.worker.SgeSyncWorker.verificarTurmas(ctx, turmasIds)
                            else br.to.seduc.sgediariowidget.worker.SgeSyncWorker.sincronizarAgora(ctx)
                        }
                    })
            }
        }
    }
}

/** Resumo em um cartão branco: número de pendências, turmas em dia numa barra fina e ações de consulta (rápida e completa). */
@Composable
private fun ResumoDiario(total: Int, turmasPendentes: Int, emDia: Int, turmas: Int, parcial: Boolean, carregando: Boolean, aoAtualizar: () -> Unit, aoAtualizarRapido: (() -> Unit)? = null) {
    val semDados = turmas == 0
    val fracaoAlvo = if (turmas > 0) emDia.toFloat() / turmas else 0f
    val fracao by animateFloatAsState(fracaoAlvo, SgeMotion.mola(), label = "progressoEmDia")
    val interacaoAtualizar = remember { MutableInteractionSource() }
    val interacaoRapida = remember { MutableInteractionSource() }
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().animateContentSize(SgeMotion.mola())) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AnimatedContent(targetState = if (semDados) "—" else "$total${if (parcial) "*" else ""}",
                        transitionSpec = { SgeMotion.numero() }, label = "totalPendencias") { valor ->
                        Text(valor,
                            style = MaterialTheme.typography.displaySmall.copy(fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    }
                    Text(when {
                        semDados -> "Nenhuma turma consultada ainda"
                        total == 0 -> "Nada pendente no diário"
                        else -> "${if (total == 1) "pendência" else "pendências"} em ${contarSge(turmasPendentes, "turma", "turmas")}"
                    }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        Box(Modifier.fillMaxWidth(fracao.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(MaterialTheme.colorScheme.tertiary))
                    }
                    Text("$emDia de ${contarSge(turmas, "turma", "turmas")} em dia", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (parcial && !semDados) Text("* Algumas consultas ficaram incompletas.", style = MaterialTheme.typography.labelSmall, color = corAlerta())
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalIconButton(onClick = aoAtualizar, enabled = !carregando, interactionSource = interacaoAtualizar,
                        modifier = Modifier.escalaToque(interacaoAtualizar, 0.93f).size(52.dp).semantics { contentDescription = if (carregando) "Atualizando o diário" else "Atualizar diário" }) {
                        if (carregando) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        else Icon(SgeIcons.Refresh, null, Modifier.size(22.dp))
                    }
                    if (aoAtualizarRapido != null && !semDados) {
                        Surface(onClick = aoAtualizarRapido, enabled = !carregando, interactionSource = interacaoRapida,
                            shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = if (carregando) .06f else .12f),
                            modifier = Modifier.escalaToque(interacaoRapida, 0.94f).semantics { contentDescription = "Verificação rápida: só conteúdo e chamada" }) {
                            Text("Rápida", Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = if (carregando) .45f else 1f),
                                maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

/** Atalhos em grade (ícone + rótulo), no lugar dos botões contornados. */
@Composable
private fun AtalhosDiario(aoHistorico: (() -> Unit)?, aoLembrete: (() -> Unit)?, aoMatriz: (() -> Unit)?, aoHorario: (() -> Unit)? = null) {
    val itens = listOfNotNull(
        aoMatriz?.let { Triple(SgeIcons.Book, "Lançar aula", it) },
        aoHorario?.let { Triple(SgeIcons.Cards, "Horário", it) },
        aoHistorico?.let { Triple(SgeIcons.Calendar, "Histórico", it) },
        aoLembrete?.let { Triple(SgeIcons.Clock, "Lembrete", it) },
    )
    if (itens.isEmpty()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itens.forEach { (icone, rotulo, acao) -> AtalhoQuadrado(icone, rotulo, acao, Modifier.weight(1f)) }
    }
}

@Composable
private fun AtalhoQuadrado(icone: ImageVector, rotulo: String, aoClicar: () -> Unit, modifier: Modifier = Modifier) {
    val interacao = remember { MutableInteractionSource() }
    Surface(onClick = aoClicar, interactionSource = interacao, shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface,
        modifier = modifier.escalaToque(interacao, 0.96f).heightIn(min = 88.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = .12f)) {
                Icon(icone, null, Modifier.padding(8.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Text(rotulo, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Filtro do diário: segmentos simples + busca + menu com o resto (a conferir, agrupar, filtros detalhados). */
@Composable
private fun FiltroDiario(filtro: Int, por: Agrupamento, buscaAtiva: Boolean, aoFiltro: (Int) -> Unit, aoAgrupar: (Agrupamento) -> Unit,
    aoBuscar: () -> Unit, aoFiltros: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val estados = listOf(0, 1, 3) // todas, pendências, em dia
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) { Segmentado(listOf("Todas", "Pendentes", "Em dia"), estados.indexOf(filtro)) { aoFiltro(estados[it]) } }
        BotaoQuadrado("Buscar", aoBuscar, marcado = buscaAtiva) { Icon(SgeIcons.Search, null, Modifier.size(20.dp)) }
        Box {
            BotaoQuadrado("Mais opções de exibição", { menu = true }, marcado = por != Agrupamento.TURMA || filtro == 2) {
                Icon(SgeIcons.Settings, null, Modifier.size(20.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("A conferir") }, onClick = { aoFiltro(if (filtro == 2) 0 else 2); menu = false },
                    trailingIcon = if (filtro == 2) ({ Icon(SgeIcons.Check, null, Modifier.size(17.dp)) }) else null)
                DropdownMenuItem(text = { Text(if (por == Agrupamento.TURMA) "Agrupar por componente" else "Agrupar por turma") },
                    onClick = { aoAgrupar(if (por == Agrupamento.TURMA) Agrupamento.COMPONENTE else Agrupamento.TURMA); menu = false })
                HorizontalDivider()
                DropdownMenuItem(text = { Text("Filtros detalhados…") }, onClick = { menu = false; aoFiltros() })
            }
        }
    }
}

/**
 * Cartão pequeno para a grade do diário (duas colunas no celular): componente, turma em destaque, turno e a situação.
 * Os detalhes de cada módulo ficam na tela da turma.
 */
@Composable
fun CartaoCompacto(grupo: GrupoPendencias, por: Agrupamento, modulo: Int, selecionado: Boolean = false, abrir: () -> Unit) {
    val estado = grupo.estadoNoModulo(modulo)
    val total = grupo.modulos.sumOf { if (modulo < 0 || it.indice == modulo) (it.quantidade ?: 0).coerceAtLeast(0) else 0 }
    val porTurma = por == Agrupamento.TURMA
    val titulo = tituloVisivel(grupo)
    val topo = if (porTurma) subtituloVisivel(grupo) else contarSge(grupo.turmaIds.size, "turma", "turmas")
    val detalhe = if (porTurma) grupo.resultados.firstOrNull()?.turma?.nome?.substringAfter('/', "").orEmpty() else subtituloVisivel(grupo)
    val corAlvo = when (estado) {
        EstadoGrupo.PENDENTE -> MaterialTheme.colorScheme.error
        EstadoGrupo.EM_DIA -> MaterialTheme.colorScheme.tertiary
        EstadoGrupo.CONFERIR -> corAlerta()
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val cor by animateColorAsState(corAlvo, SgeMotion.padrao(SgeMotion.PADRAO), label = "corEstadoCompacto")
    val situacao = when (estado) {
        EstadoGrupo.PENDENTE -> contarSge(total, "pendência", "pendências")
        EstadoGrupo.EM_DIA -> "Em dia"
        EstadoGrupo.CONFERIR -> "A conferir"
        else -> "Não consultada"
    }
    val interacao = remember { MutableInteractionSource() }
    Surface(onClick = abrir, interactionSource = interacao, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface,
        border = if (selecionado) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.escalaToque(interacao, 0.97f).fillMaxWidth().semantics(mergeDescendants = true) {
            contentDescription = "$titulo, $topo${if (detalhe.isNotBlank()) ", $detalhe" else ""}. $situacao. Toque para ver detalhes."
        }) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(topo.uppercase(), style = MaterialTheme.typography.labelSmall.copy(letterSpacing = .6.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(titulo, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detalhe.ifBlank { " " }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).background(cor, CircleShape))
                Text(situacao, style = MaterialTheme.typography.labelLarge, color = if (estado == EstadoGrupo.PENDENTE) cor else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
