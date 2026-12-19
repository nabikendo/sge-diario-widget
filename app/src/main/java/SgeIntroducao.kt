package br.to.seduc.sgediariowidget

import android.os.Build
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.to.seduc.sgediariowidget.data.EstadoGrupo

@Composable
fun TelaIntroducao(concluir: (Boolean) -> Unit) {
    var pagina by rememberSaveable { mutableStateOf(0) }
    val escopo = rememberCoroutineScope()
    // Deslocamento da página em px: o dedo o atualiza na hora; ao soltar, o Animatable leva até o alvo.
    var deslPx by remember { mutableFloatStateOf(0f) }
    var largura by remember { mutableFloatStateOf(0f) }
    val anim = remember { Animatable(0f) }
    val ocupado = remember { mutableStateOf(false) }
    val arrastoEstado = rememberDraggableState { dx -> if (!ocupado.value) deslPx += dx }
    suspend fun animarPara(alvo: Float, spec: AnimationSpec<Float>) {
        anim.snapTo(deslPx)
        anim.animateTo(alvo, spec) { deslPx = value }
    }
    suspend fun trocar(nova: Int) {
        if (ocupado.value || nova !in 0..2 || nova == pagina) return
        val sentido = if (nova > pagina) 1 else -1
        ocupado.value = true
        try {
            animarPara(-sentido * largura, tween(SgeMotion.PAGINA, easing = SgeMotion.Saida))
            pagina = nova
            deslPx = sentido * largura
            animarPara(0f, tween(SgeMotion.PAGINA, easing = SgeMotion.Entrada))
        } finally {
            ocupado.value = false
        }
    }
    // Fundo praticamente opaco (e fosco sobre a tela borrada, no Android 12+) para o texto ficar sempre legível.
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = if (Build.VERSION.SDK_INT >= 31) .92f else 1f))
        .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primaryContainer.copy(alpha = .45f), MaterialTheme.colorScheme.background.copy(alpha = 0f)))),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("SGE DIÁRIO", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { concluir(false) }) { Text("Agora não") }
        }
        Box(Modifier.weight(1f).fillMaxWidth()
            .onSizeChanged { largura = it.width.toFloat() }
            .clipToBounds()
            .draggable(orientation = Orientation.Horizontal, state = arrastoEstado, onDragStopped = {
                if (!ocupado.value) {
                    val limite = largura * .25f
                    when {
                        deslPx < -limite && pagina < 2 -> trocar(pagina + 1)
                        deslPx > limite && pagina > 0 -> trocar(pagina - 1)
                        else -> animarPara(0f, tween(SgeMotion.PADRAO, easing = SgeMotion.Padrao))
                    }
                }
            })) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxSize().align(Alignment.TopCenter)
                .graphicsLayer { translationX = deslPx }
                .verticalScroll(rememberScrollState()).padding(28.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                if (pagina == 0) CartoesIntroducao() else Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
                    Icon(if (pagina == 1) SgeIcons.Globe else SgeIcons.Check, null,
                        Modifier.padding(24.dp).size(52.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Text(when(pagina) { 0 -> "Seu diário,\ncom clareza."; 1 -> "Conecte. Consulte.\nAcompanhe."; else -> "Cada estado\ntem um significado." }, style = MaterialTheme.typography.displaySmall)
                Text(when(pagina) {
                    0 -> "Acompanhe conteúdos, frequência e planejamentos em cartões. Toque em uma turma para abrir os detalhes dos cinco módulos."
                    1 -> "O app consulta o SGE usando a sessão do SGE Web. A senha fica na página de login; o app não pede nem guarda sua senha."
                    else -> "Os números mostram a última consulta. Uma informação não verificada nunca aparece como uma pendência igual a zero."
                }, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(17.dp)) {
                        when(pagina) {
                            0 -> {
                                Text("COMO VOCÊ NAVEGA", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Escalonado(0) { LinhaExplicacao(SgeIcons.Cards, "Seu diário", "Suas turmas e componentes, com busca e filtros por situação.") }
                                Escalonado(1) { LinhaExplicacao(SgeIcons.People, "Coordenação", "Visões por turma, componente e vínculo do professor.") }
                                Escalonado(2) { LinhaExplicacao(SgeIcons.Settings, "Widgets", "Escolha o recorte e o formato para cada widget.") }
                            }
                            1 -> {
                                Escalonado(0) { LinhaExplicacao(SgeIcons.Globe, "1. Entre no SGE Web", "Use Servidor para seu diário ou Unidade escolar para a coordenação.") }
                                Escalonado(1) { LinhaExplicacao(SgeIcons.Refresh, "2. Atualize os dados", "Na coordenação, abra Escola → Conteúdo Aplicado e carregue as turmas primeiro.") }
                                Escalonado(2) { LinhaExplicacao(SgeIcons.Book, "3. Resolva no SGE", "O aplicativo só consulta. Os lançamentos e correções continuam no SGE.") }
                            }
                            else -> {
                                Escalonado(0) { EstadoExplicado(EstadoGrupo.PENDENTE, "Há algo para resolver no SGE.") }
                                Escalonado(1) { EstadoExplicado(EstadoGrupo.CONFERIR, "Leitura parcial: confira antes de confiar. * é contagem parcial; — não há contagem confirmada.") }
                                Escalonado(2) { EstadoExplicado(EstadoGrupo.EM_DIA, "Módulos consultados sem nenhuma pendência.") }
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                repeat(3) { i -> Box(Modifier.padding(4.dp).size(if (i == pagina) 9.dp else 7.dp).background(
                    if (i == pagina) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)) }
            }
            if (pagina < 2) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (pagina > 0) OutlinedButton(onClick = { escopo.launch { trocar(pagina - 1) } }) { Text("Voltar") }
                Button(onClick = { escopo.launch { trocar(pagina + 1) } }, modifier = Modifier.weight(1f)) { Text("Continuar") }
            } else {
                Button(onClick = { concluir(true) }, modifier = Modifier.fillMaxWidth()) { Text("Conectar ao SGE") }
                TextButton(onClick = { concluir(false) }, modifier = Modifier.fillMaxWidth()) { Text("Ver meu painel") }
            }
        }
    }
}
/** Cada linha entra em sequência (fade e subida curta). Com animações desligadas, aparece pronta. */
@Composable
private fun Escalonado(indice: Int, conteudo: @Composable () -> Unit) {
    val contexto = LocalContext.current
    val densidade = LocalDensity.current
    val semMovimento = remember { Settings.Global.getFloat(contexto.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val p = remember { Animatable(if (semMovimento) 1f else 0f) }
    LaunchedEffect(Unit) { if (!semMovimento) p.animateTo(1f, tween(360, delayMillis = 90 * indice, easing = SgeMotion.Entrada)) }
    Box(Modifier.graphicsLayer { alpha = p.value; translationY = (1f - p.value) * with(densidade) { 16.dp.toPx() } }) { conteudo() }
}

/** Três cartões de estado que se alinham ao entrar. Decorativo: fica oculto para o TalkBack. */
@Composable
private fun CartoesIntroducao() {
    val contexto = LocalContext.current
    // Com animações desligadas nas configurações de acessibilidade, os cartões já aparecem prontos.
    val semMovimento = remember { Settings.Global.getFloat(contexto.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var entrou by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { entrou = true }
    val p by animateFloatAsState(if (entrou || semMovimento) 1f else 0f, tween(600, easing = SgeMotion.Entrada), label = "cartoes")
    val cartoes = listOf(
        Triple("Pendências", MaterialTheme.colorScheme.error, "Chamada · 3 dias"),
        Triple("A conferir", corAlerta(), "Planos · leitura parcial"),
        Triple("Em dia", MaterialTheme.colorScheme.tertiary, "Conteúdo Aplicado"))
    // Posição final de cada cartão (dp) e rotação; partem empilhados no centro.
    val finais = listOf(Triple(14f, 26f, -6f), Triple(50f, 12f, -1f), Triple(86f, 0f, 4f))
    Box(Modifier.fillMaxWidth().height(170.dp).clearAndSetSemantics { }, contentAlignment = Alignment.TopStart) {
        cartoes.forEachIndexed { i, (titulo, cor, detalhe) ->
            val (x, y, giro) = finais[i]
            Surface(
                modifier = Modifier
                    .offset(x = (68f + (x - 68f) * p).dp, y = (30f + (y - 30f) * p).dp)
                    .width(200.dp)
                    .graphicsLayer { rotationZ = giro * p; alpha = (0.4f + 0.6f * p) },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(titulo, style = MaterialTheme.typography.labelMedium, color = cor)
                    Text(detalhe, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

