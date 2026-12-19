@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package br.to.seduc.sgediariowidget

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import br.to.seduc.sgediariowidget.data.*

/* ---------- Diário do professor: visual limpo, em grade ---------- */

/** Título grande (estilo iOS/HarmonyOS): data acima, "Diário" e o período numa pílula à direita. */
@Composable
internal fun CabecalhoDiario(perfil: PerfilSge?, fonte: FontePainel, turmasIds: List<String>) {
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
internal fun BimestrePilula(fonte: FontePainel, turmasIds: List<String>) {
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
internal fun ResumoDiario(total: Int, turmasPendentes: Int, emDia: Int, turmas: Int, parcial: Boolean, carregando: Boolean, aoAtualizar: () -> Unit, aoAtualizarRapido: (() -> Unit)? = null) {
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
internal fun AtalhosDiario(aoHistorico: (() -> Unit)?, aoLembrete: (() -> Unit)?, aoMatriz: (() -> Unit)?, aoHorario: (() -> Unit)? = null) {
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
internal fun AtalhoQuadrado(icone: ImageVector, rotulo: String, aoClicar: () -> Unit, modifier: Modifier = Modifier) {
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

