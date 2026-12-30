@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
package br.to.seduc.sgediariowidget

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Peças do Material 3 Expressive usadas no app. Cada uma entra no lugar de um controle que já existia, sem botão a mais.
 * Com "Remover animações" ligado no Android, tudo fica parado e continua mostrando o mesmo estado.
 */

/** Uma ação com rótulo: item do menu do botão + ou do botão dividido. */
internal data class AcaoSge(val rotulo: String, val icone: ImageVector, val aoClicar: () -> Unit)

/**
 * Escolha única em grupo de botões: o tocado cresce, os vizinhos cedem espaço e o escolhido vira cápsula.
 * A largura acompanha o tamanho do rótulo, para "Pendentes" não ficar apertado ao lado de "Todas".
 */
@Composable
fun Segmentado(opcoes: List<String>, selecionado: Int, modifier: Modifier = Modifier, descricoes: List<String> = opcoes, aoSelecionar: (Int) -> Unit) {
    val cores = ToggleButtonDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.primary, checkedContentColor = MaterialTheme.colorScheme.onPrimary)
    val recuo = 4.dp
    // overflowIndicator vazio: com peso em todos os itens, o grupo sempre cabe na largura e nunca abre um menu.
    ButtonGroup(overflowIndicator = {}, modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween), verticalAlignment = Alignment.CenterVertically) {
        opcoes.forEachIndexed { i, texto ->
            customItem(buttonGroupContent = {
                val toque = remember { MutableInteractionSource() }
                ToggleButton(checked = i == selecionado, onCheckedChange = { if (i != selecionado) aoSelecionar(i) },
                    modifier = Modifier.weight(texto.length.coerceAtLeast(3) + 2f).animateWidth(toque, recuo)
                        .semantics { role = Role.RadioButton; selected = i == selecionado; if (descricoes[i] != texto) contentDescription = descricoes[i] },
                    shapes = when (i) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        opcoes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    colors = cores, contentPadding = PaddingValues(horizontal = recuo, vertical = 10.dp), interactionSource = toque) {
                    // Uma linha sempre: com letra grande ou tela estreita, a letra diminui um pouco em vez de quebrar a palavra.
                    Text(texto, autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize, stepSize = .5.sp),
                        style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }, menuContent = {})
        }
    }
}

/**
 * Progresso de uma consulta em andamento, em onda. Com [progresso] nulo, a onda percorre a barra (total desconhecido).
 * [ativo] falso deixa a linha reta: é uma proporção parada, e não algo acontecendo agora.
 * Com as animações do Android desligadas, a onda aparece parada.
 */
@Composable
fun BarraOndulada(
    progresso: Float?,
    modifier: Modifier = Modifier,
    ativo: Boolean = true,
    cor: Color = MaterialTheme.colorScheme.primary,
    trilho: Color = cor.copy(alpha = .18f),
    rotuloInicio: String? = null,
    rotuloFim: String? = null,
    mostrarPercentual: Boolean = false,
) {
    val alvo = progresso?.coerceIn(0f, 1f)
    // O avanço desliza até o valor novo, em vez de pular.
    val atual by animateFloatAsState(alvo ?: 0f, SgeMotion.padrao(SgeMotion.PAGINA), label = "barraOndulada")
    val mexendo = ativo && SgeMotion.animacoesAtivas
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (alvo == null) LinearWavyProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "Carregando" }, cor, trilho,
            amplitude = if (ativo) 1f else 0f)
        else LinearWavyProgressIndicator({ atual }, Modifier.fillMaxWidth(), cor, trilho,
            amplitude = { p -> if (ativo) WavyProgressIndicatorDefaults.indicatorAmplitude(p) else 0f },
            waveSpeed = if (mexendo) WavyProgressIndicatorDefaults.LinearDeterminateWavelength else 0.dp)
        val percentual = alvo?.takeIf { mostrarPercentual }?.let { "${(it * 100).roundToInt()}%" }
        if (rotuloInicio != null || rotuloFim != null || percentual != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(rotuloInicio.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (percentual != null) Text(percentual, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold), color = cor)
            Text(rotuloFim.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End)
        }
    }
}

/** Espera curta dentro de um botão: uma forma que se transforma, no lugar do círculo que gira. */
@Composable
internal fun CarregandoFormas(modifier: Modifier = Modifier, cor: Color = MaterialTheme.colorScheme.primary) = LoadingIndicator(modifier.size(28.dp), cor)

/**
 * Puxar a tela para baixo faz o mesmo que o botão Atualizar, que continua no lugar para quem usa leitor de tela.
 * A forma no alto só confirma o gesto: assim que a consulta começa, a barra ondulada e o texto da tela mostram o andamento.
 */
@Composable
internal fun PuxarParaAtualizar(ativo: Boolean, carregando: Boolean, aoAtualizar: () -> Unit, conteudo: @Composable BoxScope.() -> Unit) {
    val estado = rememberPullToRefreshState()
    var puxado by remember { mutableStateOf(false) }
    LaunchedEffect(puxado, carregando) { if (puxado) { delay(if (carregando) 700 else 4_000); puxado = false } }
    PullToRefreshBox(
        isRefreshing = puxado, onRefresh = { puxado = true; aoAtualizar() }, modifier = Modifier.fillMaxSize(), state = estado,
        enabled = ativo && !carregando && !puxado,
        indicator = { PullToRefreshDefaults.LoadingIndicator(state = estado, isRefreshing = puxado, modifier = Modifier.align(Alignment.TopCenter)) },
        content = conteudo)
}

/** Chave de ligar. Ligada, mostra um ✓ no botão: o estado não depende só da cor. Sem [aoMudar], a linha inteira responde ao toque. */
@Composable
internal fun ChaveSge(ligada: Boolean, aoMudar: ((Boolean) -> Unit)? = null, habilitada: Boolean = true) = Switch(
    checked = ligada, onCheckedChange = aoMudar, enabled = habilitada,
    thumbContent = if (ligada) ({ Icon(SgeIcons.Check, null, Modifier.size(SwitchDefaults.IconSize)) }) else null)

/** Forma do ícone nas telas vazias. É o único lugar com forma decorativa, para não cansar no dia a dia. */
internal val FormaVazio: Shape @Composable get() = MaterialShapes.Cookie9Sided.toShape()

/**
 * Botão dividido só com ícones: o toque faz o mais comum e a seta mostra as outras formas de fazer.
 * Durante a consulta, os dois lados param e o ícone vira o indicador de espera.
 */
@Composable
internal fun BotaoDividido(icone: ImageVector, descricao: String, ocupado: Boolean, aoClicar: () -> Unit, descricaoMenu: String, opcoes: List<AcaoSge>) {
    var aberto by remember { mutableStateOf(false) }
    val altura = 52.dp
    val giro by animateFloatAsState(if (aberto) 270f else 90f, SgeMotion.padrao(SgeMotion.PADRAO - 20), label = "setaDividido")
    SplitButtonLayout(
        leadingButton = {
            SplitButtonDefaults.TonalLeadingButton(aoClicar, Modifier.height(altura).semantics { contentDescription = descricao }, enabled = !ocupado,
                shapes = SplitButtonDefaults.leadingButtonShapesFor(altura), contentPadding = PaddingValues(horizontal = 15.dp)) {
                if (ocupado) CarregandoFormas(Modifier.size(22.dp)) else Icon(icone, null, Modifier.size(22.dp))
            }
        },
        trailingButton = {
            Box {
                SplitButtonDefaults.TonalTrailingButton(aberto, { aberto = it }, Modifier.height(altura).semantics {
                    contentDescription = descricaoMenu; stateDescription = if (aberto) "Aberto" else "Fechado"
                }, enabled = !ocupado, shapes = SplitButtonDefaults.trailingButtonShapesFor(altura), contentPadding = PaddingValues(horizontal = 16.dp)) {
                    Icon(SgeIcons.Chevron, null, Modifier.size(15.dp).graphicsLayer { rotationZ = giro })
                }
                DropdownMenu(expanded = aberto, onDismissRequest = { aberto = false }) {
                    opcoes.forEach { o ->
                        DropdownMenuItem(text = { Text(o.rotulo) }, leadingIcon = { Icon(o.icone, null, Modifier.size(19.dp)) }, onClick = { aberto = false; o.aoClicar() })
                    }
                }
            }
        })
}

/**
 * Botão + que se abre nas ações da aba. Substitui a grade de atalhos do painel.
 * Tocar fora ou voltar fecha o menu; a tela por trás escurece para as ações ficarem em primeiro plano.
 * Com [fundo], o botão é de vidro tingido; aberto, volta à cor cheia.
 */
@Composable
internal fun BoxScope.MenuAcoes(acoes: List<AcaoSge>, fundo: FundoVidro? = null) {
    if (acoes.isEmpty()) return
    var aberto by rememberSaveable { mutableStateOf(false) }
    BackHandler(aberto) { aberto = false }
    AnimatedVisibility(aberto, enter = fadeIn(SgeMotion.padrao()), exit = fadeOut(SgeMotion.padrao(SgeMotion.RAPIDA))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .38f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Fechar ações") { aberto = false })
    }
    val fechada = MaterialTheme.colorScheme.primaryContainer
    val aberta = MaterialTheme.colorScheme.primary
    val abertura by animateFloatAsState(if (aberto) 1f else 0f, SgeMotion.mola(), label = "vidroBotao")
    val vidro = if (fundo != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Modifier.vidroReal(fundo,
        { lerp(16.dp, 28.dp, abertura.coerceIn(0f, 1f)) }, { lerp(fechada.copy(alpha = .72f), aberta, abertura.coerceIn(0f, 1f)) }) else null
    FloatingActionButtonMenu(expanded = aberto, modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = LocalEspacoDock.current), button = {
        val descricao = Modifier.semantics {
            contentDescription = if (aberto) "Fechar ações" else "Mais ações"
            stateDescription = if (aberto) "Aberto" else "Fechado"
        }
        val icone = @Composable { progresso: Float ->
            Icon(if (progresso > .5f) SgeIcons.Close else SgeIcons.Plus, null, Modifier.size(24.dp),
                tint = if (progresso > .5f) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer)
        }
        // O botão do Material pinta a própria sombra, que apareceria dentro do vidro.
        if (vidro != null) Box(vidro.size(56.dp).clip(RoundedCornerShape(if (aberto) 28.dp else 16.dp))
            .toggleable(aberto, role = Role.Button) { aberto = it }.then(descricao), Alignment.Center) { icone(abertura) }
        else ToggleFloatingActionButton(aberto, { aberto = it }, descricao) { icone(checkedProgress) }
    }) {
        acoes.forEach { a ->
            FloatingActionButtonMenuItem({ aberto = false; a.aoClicar() }, { Text(a.rotulo) }, { Icon(a.icone, null, Modifier.size(22.dp)) },
                Modifier.widthIn(max = 300.dp))
        }
    }
}
