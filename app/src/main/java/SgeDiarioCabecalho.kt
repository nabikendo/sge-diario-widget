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
/** Cabeçalho, resumo e filtro do diário do professor (extraídos de SgeDashboardScreen.kt, sem mudança de comportamento). */
/**
 * Período do painel, igual na coordenação e no diário. Ao trocar, grava a escolha e sincroniza sozinho:
 * a coordenação verifica as turmas conhecidas; o diário, a sincronização pessoal.
 */
@Composable
fun SeletorBimestre(fonte: FontePainel, turmasIds: List<String>) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var escolhido by remember { mutableStateOf(SgeBimestre.ler(ctx)) }
    val valores = listOf(0, 1, 2, 3, 4, 5)
    Segmentado(listOf("Atual", "1º", "2º", "3º", "4º", "Ano"), valores.indexOf(escolhido).coerceAtLeast(0), Modifier.widthIn(max = 520.dp),
        descricoes = listOf("Bimestre atual", "1º bimestre", "2º bimestre", "3º bimestre", "4º bimestre", "Ano inteiro")) { i ->
        escolhido = valores[i]
        SgeBimestre.salvar(ctx, escolhido)
        if (fonte == FontePainel.COORDENACAO) br.to.seduc.sgediariowidget.worker.SgeSyncWorker.verificarTurmas(ctx, turmasIds)
        else br.to.seduc.sgediariowidget.worker.SgeSyncWorker.sincronizarAgora(ctx)
    }
}

internal fun saudacaoAgora(): String = when (java.time.LocalTime.now().hour) { in 5..11 -> "Bom dia"; in 12..17 -> "Boa tarde"; else -> "Boa noite" }

/** Brilho suave no topo da tela, no tom da paleta escolhida (fica parado; não compete com o conteúdo). */
@Composable
internal fun BrilhoTopo() {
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

/** Título grande: data acima, "Diário" e o período logo abaixo. */
@Composable
internal fun CabecalhoDiario(perfil: PerfilSge?, fonte: FontePainel, turmasIds: List<String>) {
    val hoje = remember {
        java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", java.util.Locale.forLanguageTag("pt-BR")))
            .replaceFirstChar { it.uppercase() }
    }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(hoje, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Diário", style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
            modifier = Modifier.semantics { heading() })
        perfil?.takeIf { it == PerfilSge.EXPIRADO || it == PerfilSge.COORDENACAO }?.let { SeloPerfil(it) }
        Spacer(Modifier.height(8.dp))
        SeletorBimestre(fonte, turmasIds)
    }
}

/** Resumo em um cartão branco: número de pendências, turmas em dia numa barra fina e ações de consulta (rápida e completa). */
@Composable
internal fun ResumoDiario(total: Int, turmasPendentes: Int, emDia: Int, turmas: Int, parcial: Boolean, carregando: Boolean, aoAtualizar: () -> Unit, aoAtualizarRapido: (() -> Unit)? = null) {
    val semDados = turmas == 0
    val fracaoAlvo = if (turmas > 0) emDia.toFloat() / turmas else 0f
    val fracao by animateFloatAsState(fracaoAlvo, SgeMotion.mola(), label = "progressoEmDia")
    val interacaoAtualizar = remember { MutableInteractionSource() }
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
                val descricao = if (carregando) "Atualizando o diário" else "Atualizar diário"
                if (aoAtualizarRapido != null && !semDados) BotaoDividido(SgeIcons.Refresh, descricao, carregando, aoAtualizar, "Outras formas de atualizar",
                    listOf(AcaoSge("Atualizar tudo", SgeIcons.Refresh, aoAtualizar), AcaoSge("Rápida: só conteúdo e chamada", SgeIcons.Clock, aoAtualizarRapido)))
                else FilledTonalIconButton(onClick = aoAtualizar, enabled = !carregando, interactionSource = interacaoAtualizar,
                    modifier = Modifier.escalaToque(interacaoAtualizar, 0.93f).size(52.dp).semantics { contentDescription = descricao }) {
                    if (carregando) CarregandoFormas() else Icon(SgeIcons.Refresh, null, Modifier.size(22.dp))
                }
            }
        }
    }
}

/** Filtro do diário: segmentos simples + busca + menu com o resto (a conferir, agrupar, filtros detalhados). */
@Composable
internal fun FiltroDiario(filtro: Int, por: Agrupamento, buscaAtiva: Boolean, aoFiltro: (Int) -> Unit, aoAgrupar: (Agrupamento) -> Unit,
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
