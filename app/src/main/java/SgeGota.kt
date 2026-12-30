package br.to.seduc.sgediariowidget

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlin.math.abs
import kotlin.math.ceil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * Vidro que se mexe: a gota que acompanha o dedo na dock e o desfoque gradual do topo. Pede Android 13.
 *
 * Adaptado do Material Glass (github.com/nazrielnr/material-glass), Copyright dos autores do Material Glass,
 * licença Apache 2.0 (http://www.apache.org/licenses/LICENSE-2.0). Mudanças: só os dois efeitos, sobre o vidro deste app.
 */

/** Guarda o fundo (e o que [extra] desenhar) numa área com [folga] em volta da peça, e mostra pelo [efeito]. */
private fun DrawScope.desenharPelo(
    camada: GraphicsLayer, fundo: FundoVidro, papel: Color, minha: Offset, folga: Float, efeito: RenderEffect, extra: DrawScope.() -> Unit = {},
) {
    val salto = fundo.origem - minha
    camada.renderEffect = efeito.asComposeRenderEffect()
    camada.record(size = IntSize(ceil(size.width + 2 * folga).toInt(), ceil(size.height + 2 * folga).toInt())) {
        drawRect(papel)
        translate(folga + salto.x, folga + salto.y) { drawLayer(fundo.camada) }
        translate(folga, folga) { extra() }
    }
    translate(-folga, -folga) { drawLayer(camada) }
}

/** A gota de vidro das abas. Parada, não aparece; com o dedo segurando a barra, sobe e vai com ele. */
@Stable
internal class Gota(private val escopo: CoroutineScope, internal val barra: GraphicsLayer) {
    private val subida = Animatable(0f, .001f)
    private val centro = Animatable(0f)
    private val largura = Animatable(0f)
    internal val lugares = mutableStateMapOf<Int, Rect>()
    internal var origem by mutableStateOf(Offset.Zero)

    /** Aba debaixo do dedo; -1 com a gota parada. */
    var sobre by mutableIntStateOf(-1)
        private set

    /** 0 parada, 1 no alto. Leia ao desenhar. */
    val altura get() = subida.value.coerceIn(0f, 1f)

    private fun maisPerto(x: Float) = lugares.minByOrNull { abs(it.value.center.x - origem.x - x) }?.key ?: -1

    fun pegar(de: Int, x: Float) {
        val inicio = lugares[de] ?: return
        sobre = maisPerto(x)
        escopo.launch { subida.animateTo(1f, spring(.6f, 380f)) }
        escopo.launch {
            if (subida.value < .05f) { centro.snapTo(inicio.center.x - origem.x); largura.snapTo(inicio.width) }
            seguir(x)
        }
    }

    /** true quando passou para outra aba. */
    fun seguir(x: Float): Boolean {
        val antes = sobre
        sobre = maisPerto(x)
        val lugar = lugares[sobre] ?: return false
        val de = lugares.values.minOf { it.center.x } - origem.x
        val ate = lugares.values.maxOf { it.center.x } - origem.x
        escopo.launch { centro.animateTo(x.coerceIn(de, ate), spring(.8f, 700f)) }
        escopo.launch { largura.animateTo(lugar.width, spring(.8f, 500f)) }
        return sobre != antes
    }

    fun soltar(em: Int) {
        lugares[em]?.let { lugar ->
            escopo.launch { centro.animateTo(lugar.center.x - origem.x, spring(.8f, 500f)) }
            escopo.launch { largura.animateTo(lugar.width, spring(.8f, 500f)) }
        }
        sobre = -1
        escopo.launch { subida.animateTo(0f, spring(1f, 700f)) }
    }

    /** Onde a gota está, em pixels da barra: do tamanho da aba em repouso e maior que a barra no alto. */
    fun DrawScope.area(): Rect {
        val lugar = lugares.values.firstOrNull() ?: return Rect.Zero
        val alto = subida.value.coerceAtLeast(0f)
        val l = largura.value + 18.dp.toPx() * alto
        val a = lugar.height + minOf(lugar.height * .6f, 26.dp.toPx()) * alto
        return Rect(Offset(centro.value - l / 2, lugar.center.y - origem.y - a / 2), Size(l, a))
    }
}

@Composable
internal fun rememberGota(): Gota {
    val escopo = rememberCoroutineScope()
    val camada = rememberGraphicsLayer()
    return remember(camada) { Gota(escopo, camada) }
}

/** Marca o lugar de uma aba para a gota. */
internal fun Modifier.lugarDaGota(gota: Gota, indice: Int): Modifier =
    onGloballyPositioned { gota.lugares[indice] = Rect(it.positionOnScreen(), it.size.toSize()) }

/**
 * Segurar ou arrastar na barra levanta a gota; soltar escolhe a aba debaixo dela. Um toque curto continua sendo da aba.
 * Vem antes do modificador que pinta o vidro.
 */
@Composable
internal fun Modifier.barraDaGota(gota: Gota, atual: Int, ligada: Boolean, vibrar: Boolean, escolher: (Int) -> Unit): Modifier {
    if (!ligada || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val agora by rememberUpdatedState(atual)
    val aoEscolher by rememberUpdatedState(escolher)
    val sentir by rememberUpdatedState(vibrar)
    val haptico = LocalHapticFeedback.current
    return this
        .onGloballyPositioned { gota.origem = it.positionOnScreen() }
        .pointerInput(gota) {
            awaitEachGesture {
                val toque = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val segurou = withTimeoutOrNull<Boolean>(SEGURAR_MS) {
                    var resposta: Boolean? = null
                    while (resposta == null) {
                        val m = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == toque.id }
                        val andou = (m?.position ?: toque.position) - toque.position
                        resposta = when {
                            m == null || !m.pressed -> false
                            andou.getDistance() > viewConfiguration.touchSlop -> abs(andou.x) > abs(andou.y)
                            else -> null
                        }
                    }
                    resposta
                } ?: true
                if (!segurou) return@awaitEachGesture
                gota.pegar(agora, toque.position.x)
                var escolhida = -1
                try {
                    while (true) {
                        val m = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == toque.id } ?: break
                        m.consume()
                        if (!m.pressed) { escolhida = gota.sobre; break }
                        if (gota.seguir(m.position.x) && sentir) haptico.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                } finally { gota.soltar(if (escolhida >= 0) escolhida else agora) }
                if (escolhida >= 0 && escolhida != agora) aoEscolher(escolhida)
            }
        }
        .drawWithContent {
            if (gota.altura < .02f) drawContent() else {
                gota.barra.record { this@drawWithContent.drawContent() }
                drawLayer(gota.barra)
            }
        }
}

/** A lente da gota. Irmã da barra, desenhada depois dela, com o mesmo tamanho. */
@Composable
internal fun BoxScope.LenteDaGota(gota: Gota, fundo: FundoVidro, papel: Color, claro: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val camada = rememberGraphicsLayer()
    val sombreador = remember { RuntimeShader(GOTA_AGSL) }
    Box(Modifier.matchParentSize().drawBehind {
        val altura = gota.altura
        if (altura < .02f) return@drawBehind
        val area = with(gota) { area() }
        if (area.width < 1f) return@drawBehind
        val folga = 28.dp.toPx()
        sombreador.setFloatUniform("box", area.center.x + folga, area.center.y + folga, area.width / 2, area.height / 2)
        sombreador.setFloatUniform("size", size.width + 2 * folga, size.height + 2 * folga)
        sombreador.setFloatUniform("bevel", minOf(18.dp.toPx(), area.minDimension * .36f))
        sombreador.setFloatUniform("lift", altura)
        sombreador.setFloatUniform("light", if (claro) 1f else 0f)
        sombreador.setFloatUniform("density", density)
        // A forma nasce igual ao que está embaixo; a transparência só cobre o comecinho.
        camada.alpha = (altura / .15f).coerceAtMost(1f)
        desenharPelo(camada, fundo, papel, gota.origem, folga, RenderEffect.createRuntimeShaderEffect(sombreador, "content")) { drawLayer(gota.barra) }
    })
}

/** O que passa por baixo do topo perde o foco aos poucos, sem linha. [forca] vai de 0 a 1 e é lida ao desenhar. */
@Composable
internal fun Modifier.topoDesfocado(fundo: FundoVidro?, papel: Color, raio: Dp = 9.dp, forca: () -> Float): Modifier {
    val desfoca = fundo != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val tinta = Brush.verticalGradient(
        0f to papel.copy(alpha = if (desfoca) .94f else 1f),
        .6f to papel.copy(alpha = if (desfoca) .55f else .96f),
        1f to papel.copy(alpha = 0f))
    val desfoque = if (fundo != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Modifier.desfoqueDoTopo(fundo, papel, raio, forca) else Modifier
    return this.then(desfoque).drawBehind { drawRect(tinta, alpha = forca().coerceIn(0f, 1f)) }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun Modifier.desfoqueDoTopo(fundo: FundoVidro, papel: Color, raio: Dp, forca: () -> Float): Modifier {
    val camada = rememberGraphicsLayer()
    // Duas passadas, de lado e para baixo, custam bem menos que uma em duas dimensões.
    val deLado = remember { RuntimeShader(TOPO_AGSL) }
    val paraBaixo = remember { RuntimeShader(TOPO_AGSL) }
    var minha by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { minha = it.positionOnScreen() }.drawBehind {
        val f = forca().coerceIn(0f, 1f)
        if (f < .01f || size.minDimension < 1f) return@drawBehind
        deLado.setFloatUniform("axis", 1f, 0f)
        paraBaixo.setFloatUniform("axis", 0f, 1f)
        for (s in arrayOf(deLado, paraBaixo)) {
            s.setFloatUniform("size", size.width, size.height)
            s.setFloatUniform("radius", raio.toPx() * f)
        }
        desenharPelo(camada, fundo, papel, minha, 0f, RenderEffect.createChainEffect(
            RenderEffect.createRuntimeShaderEffect(paraBaixo, "content"), RenderEffect.createRuntimeShaderEffect(deLado, "content")))
    }
}

/** Tempo que separa um toque de segurar. */
private const val SEGURAR_MS = 180L

private const val CAIXA_AGSL = """
float roundBox(float2 p, float4 r, float radius) {
    float2 q = abs(p - r.xy) - r.zw + radius;
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - radius;
}
"""

// Aumenta só o meio e, na beirada, mostra o que está em cima e embaixo da barra.
private const val GOTA_AGSL = """
uniform shader content;
uniform float4 box;
uniform float2 size;
uniform float bevel;
uniform float lift;
uniform float light;
uniform float density;
$CAIXA_AGSL
half4 main(float2 xy) {
    float radius = min(box.z, box.w);
    float d = roundBox(xy, box, radius);
    float dark = 0.10 * lift * exp(-max(roundBox(xy - float2(0.0, 2.0 * density), box, radius), 0.0) / (3.0 * density));
    if (d > 1.0) return half4(0.0, 0.0, 0.0, dark);

    float edge = 1.0 - clamp(-d / bevel, 0.0, 1.0);
    float2 e = float2(1.5, 0.0);
    float2 g = float2(roundBox(xy + e.xy, box, radius) - roundBox(xy - e.xy, box, radius),
                      roundBox(xy + e.yx, box, radius) - roundBox(xy - e.yx, box, radius));
    float2 n = g / max(length(g), 0.0001);
    float zoom = mix(1.0, mix(1.18, 1.0, edge), lift);
    float2 bend = n * (1.0 - sqrt(max(1.0 - edge * edge, 0.0))) * bevel * 0.45 * mix(1.0, 0.6, light) * lift;
    float2 at = clamp(box.xy + (xy - box.xy) / zoom + bend, float2(0.5), size - 0.5);
    float3 plain = float3(content.eval(at).rgb);

    float luma = dot(plain, float3(0.2126, 0.7152, 0.0722));
    float3 color = clamp(mix(float3(luma), plain, 1.3), 0.0, 1.0);
    color *= 1.0 + 0.28 * (1.0 - light);
    float facing = abs(dot(n, normalize(float2(-0.55, -0.83))));
    float rim = 1.0 - smoothstep(0.0, 1.2 * density, -d);
    color += float3(mix(0.55, 0.30, light) * rim * (0.3 + 0.7 * facing * facing));
    float line = 1.0 - smoothstep(0.8 * density, 1.6 * density, -d);
    color = mix(color, float3(0.39, 0.45, 0.55), 0.30 * light * line);
    color = mix(plain, color, lift);

    float cover = 1.0 - smoothstep(-1.0, 1.0, d);
    return half4(half3(clamp(color, 0.0, 1.0) * cover), cover + dark * (1.0 - cover));
}
"""

private const val TOPO_AGSL = """
uniform shader content;
uniform float2 size;
uniform float2 axis;
uniform float radius;

half4 main(float2 xy) {
    if (xy.x < 0.0 || xy.y < 0.0 || xy.x > size.x || xy.y > size.y) return half4(0.0);
    float r = radius * (1.0 - smoothstep(0.35 * size.y, size.y, xy.y));
    if (r < 0.5) return content.eval(xy);
    half4 sum = half4(0.0);
    float total = 0.0;
    for (int i = -8; i <= 8; i++) {
        float at = float(i) / 8.0;
        float weight = exp(-4.0 * at * at);
        sum += content.eval(clamp(xy + axis * at * r, float2(0.5), size - 0.5)) * weight;
        total += weight;
    }
    return sum / total;
}
"""
