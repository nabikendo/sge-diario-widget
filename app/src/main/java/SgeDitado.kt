package br.to.seduc.sgediariowidget

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue

/**
 * Ditar por voz, com o ditado do próprio celular (a janela do Google ou do fabricante). O app não usa o microfone
 * nem pede permissão: recebe só o texto pronto, que o professor confere antes de guardar.
 */
object SgeDitado {
    fun pedido(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Diga o que foi feito na aula")

    /** O ditado continua o que já estava escrito, em vez de apagar. */
    fun juntar(escrito: String, falado: String): String {
        val novo = falado.trim()
        if (novo.isEmpty()) return escrito
        val antes = escrito.trimEnd()
        if (antes.isEmpty()) return novo.replaceFirstChar { it.uppercase() }
        return if (antes.last() in ".!?:") "$antes ${novo.replaceFirstChar { it.uppercase() }}" else "$antes $novo"
    }
}

@Composable
fun BotaoDitar(aoOuvir: (String) -> Unit, aoFalhar: (String) -> Unit) {
    val ouvir by rememberUpdatedState(aoOuvir)
    val janela = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { ouvir(it) }
    }
    OutlinedButton(onClick = {
        runCatching { janela.launch(SgeDitado.pedido()) }
            .onFailure { aoFalhar("Este celular não tem ditado por voz. Use o microfone do teclado, se ele tiver.") }
    }) { Text("Ditar por voz") }
}
