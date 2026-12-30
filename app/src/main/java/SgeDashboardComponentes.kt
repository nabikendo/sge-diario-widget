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
/** Componentes dos cartões do painel (extraídos de SgeDashboardScreen.kt, sem mudança de comportamento). */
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

internal fun GrupoPendencias.estadoNoModulo(modulo: Int): EstadoGrupo {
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
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = FormaVazio) {
                Box(Modifier.size(60.dp), contentAlignment = Alignment.Center) {
                    Icon(SgeIcons.Cards, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Text(titulo, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (acao != null) Button(onClick = aoAgir) { Text(acao) }
        }
    }
}
