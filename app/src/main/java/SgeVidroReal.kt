package br.to.seduc.sgediariowidget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlin.math.ceil

/*
 * Vidro de verdade para o que flutua (dock, botão + e barra da turma): desfoca o que passa por baixo, entorta a imagem
 * na beirada e acende um filete de luz. Pede Android 13; sem isso, cada peça mantém o visual de sempre.
 * Nunca use em cartões ou listas: cada peça de vidro refaz o desenho da tela inteira por baixo dela.
 *
 * Adaptado do Material Glass (github.com/nazrielnr/material-glass), Copyright dos autores do Material Glass,
 * licença Apache 2.0 (http://www.apache.org/licenses/LICENSE-2.0). Mudanças: só o vidro parado, com uma forma por peça.
 */

/** Espaço que as listas deixam no fim para a dock, que flutua por cima delas. Zero quando não há dock. */
internal val LocalEspacoDock = compositionLocalOf { 0.dp }

/** O desenho guardado da tela que passa por baixo do vidro. O vidro nunca pode estar dentro dela. */
@Stable
internal class FundoVidro(val camada: GraphicsLayer) {
    var origem by mutableStateOf(Offset.Zero)
}

@Composable
internal fun rememberFundoVidro(): FundoVidro {
    val camada = rememberGraphicsLayer()
    return remember(camada) { FundoVidro(camada) }
}

/** Marca a tela que aparece por baixo do vidro. Com [ligado] falso, desenha normalmente e não gasta nada. */
internal fun Modifier.fundoVidro(fundo: FundoVidro, ligado: Boolean): Modifier = if (!ligado) this else this
    .onGloballyPositioned { fundo.origem = it.positionInRoot() }
    .drawWithContent {
        fundo.camada.record { this@drawWithContent.drawContent() }
        drawLayer(fundo.camada)
    }

/** O vidro fica desligado antes do Android 13, com alto contraste e na economia de bateria. */
@Composable
internal fun vidroLigado(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    val ctx = LocalContext.current
    val energia = remember(ctx) { ctx.getSystemService(PowerManager::class.java) }
    var economia by remember { mutableStateOf(energia?.isPowerSaveMode == true) }
    DisposableEffect(ctx) {
        val ouvinte = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { economia = energia?.isPowerSaveMode == true }
        }
        ContextCompat.registerReceiver(ctx, ouvinte, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { ctx.unregisterReceiver(ouvinte) }
    }
    return !economia && !SgeUi.altoContraste
}

/** Pinta o vidro atrás da peça. [raio] e [tinta] são lidos ao desenhar; o raio nunca passa de meia altura. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun Modifier.vidroReal(fundo: FundoVidro, raio: () -> Dp, tinta: () -> Color, desfoque: Dp = 10.dp): Modifier {
    val camada = rememberGraphicsLayer()
    val sombreador = remember { RuntimeShader(VIDRO_AGSL) }
    val papel = MaterialTheme.colorScheme.background
    val claro = papel.luminance() >= .5f
    var minha by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { minha = it.positionInRoot() }.drawBehind {
        if (size.minDimension < 1f) return@drawBehind
        val folga = 28.dp.toPx()
        val cor = tinta()
        sombreador.setFloatUniform("caixa", size.width / 2 + folga, size.height / 2 + folga, size.width / 2, size.height / 2)
        sombreador.setFloatUniform("raio", minOf(raio().toPx(), size.minDimension / 2))
        sombreador.setFloatUniform("tinta", cor.red, cor.green, cor.blue, cor.alpha)
        sombreador.setFloatUniform("borda", minOf(20.dp.toPx(), size.minDimension * .36f))
        sombreador.setFloatUniform("claro", if (claro) 1f else 0f)
        sombreador.setFloatUniform("dp", density)
        val borrar = desfoque.toPx()
        // Os valores são copiados quando o efeito é criado, por isso ele é refeito a cada desenho.
        camada.renderEffect = RenderEffect.createChainEffect(
            RenderEffect.createRuntimeShaderEffect(sombreador, "content"),
            RenderEffect.createBlurEffect(borrar, borrar, Shader.TileMode.CLAMP),
        ).asComposeRenderEffect()
        val salto = fundo.origem - minha
        camada.record(size = IntSize(ceil(size.width + 2 * folga).toInt(), ceil(size.height + 2 * folga).toInt())) {
            drawRect(papel)
            translate(folga + salto.x, folga + salto.y) { drawLayer(fundo.camada) }
        }
        translate(-folga, -folga) { drawLayer(camada) }
    }
}

// A borda é um quarto de círculo: a imagem entorta forte só na beirada. No tema claro, um fio cinza desenha o contorno.
private const val VIDRO_AGSL = """
uniform shader content;
uniform float4 caixa;
uniform float raio;
uniform float4 tinta;
uniform float borda;
uniform float claro;
uniform float dp;

float campo(float2 p) {
    float2 q = abs(p - caixa.xy) - caixa.zw + raio;
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - raio;
}

half4 main(float2 xy) {
    float d = campo(xy);
    float sombra = mix(0.34, 0.16, claro) * exp(-max(campo(xy - float2(0.0, 4.0 * dp)), 0.0) / (7.0 * dp));
    if (d > 1.0) return half4(0.0, 0.0, 0.0, sombra);

    float beira = 1.0 - clamp(-d / borda, 0.0, 1.0);
    float2 e = float2(1.5, 0.0);
    float2 g = float2(campo(xy + e.xy) - campo(xy - e.xy), campo(xy + e.yx) - campo(xy - e.yx));
    float2 n = g / max(length(g), 0.0001);
    float2 desvio = -n * (1.0 - sqrt(max(1.0 - beira * beira, 0.0))) * borda * 1.3;
    float3 cor = float3(content.eval(xy + desvio).rgb);
    float cinza = dot(cor, float3(0.2126, 0.7152, 0.0722));
    cor = clamp(mix(float3(cinza), cor, 1.35), 0.0, 1.0);
    cor = mix(cor, tinta.rgb, tinta.a);

    float luz = abs(dot(n, normalize(float2(-0.55, -0.83))));
    float filete = 1.0 - smoothstep(0.0, 1.2 * dp, -d);
    cor += float3(mix(0.40, 0.85, claro) * filete * (0.2 + 0.8 * luz * luz));
    float fio = 1.0 - smoothstep(0.6 * dp, 1.4 * dp, -d);
    cor = mix(cor, float3(0.39, 0.45, 0.55), 0.30 * claro * fio);

    float cobre = 1.0 - smoothstep(-1.0, 1.0, d);
    return half4(half3(clamp(cor, 0.0, 1.0) * cobre), cobre + sombra * (1.0 - cobre));
}
"""
