package br.to.seduc.sgediariowidget.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.json.JSONObject

/**
 * O mesmo backup de [SgeBackup], fechado com uma senha escolhida pela pessoa. Uma chave guardada no aparelho não
 * serviria: a cópia existe justamente para abrir em outro. A cifra é a de [SgeArquivoTurmas]; o formato está em
 * `docs/backup.md`. A senha nunca é guardada: quem chama apaga o CharArray depois de usar.
 */
object SgeBackupSenha {
    const val EXTENSAO = "sge-backup"
    const val FORMATO = "sge-diario-backup-cifrado"
    /** O texto cifrado é pouco maior que o backup: cabeçalho e selo do AES-GCM. */
    const val LIMITE = SgeBackup.LIMITE + 4096

    fun cifrar(json: String, senha: CharArray): ByteArray = SgeArquivoTurmas.cifrar(json, senha, FORMATO, "backup-json")

    fun cifrado(arquivo: ByteArray): Boolean {
        val quebra = arquivo.take(4096).indexOf('\n'.code.toByte())
        return quebra > 0 && runCatching { JSONObject(String(arquivo, 0, quebra, Charsets.UTF_8)).optString("formato") }.getOrNull() == FORMATO
    }

    /** Lança [SgeArquivoTurmas.SenhaIncorreta] com senha errada ou arquivo mexido. */
    fun abrir(arquivo: ByteArray, senha: CharArray): SgeBackup.Validado = SgeBackup.validar(SgeArquivoTurmas.decifrar(arquivo, senha, FORMATO))
}

@Composable private fun CampoSenha(valor: String, rotulo: String, erro: Boolean = false, aoMudar: (String) -> Unit) =
    OutlinedTextField(valor, aoMudar, label = { Text(rotulo) }, singleLine = true, isError = erro, modifier = Modifier.fillMaxWidth(),
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))

/** [aoCriar] recebe null quando a pessoa prefere a cópia sem senha. */
@Composable fun DialogoCriarBackup(nuvem: Boolean, aoCriar: (CharArray?) -> Unit, aoCancelar: () -> Unit) {
    var senha by remember { mutableStateOf("") }
    var repetida by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = aoCancelar,
        title = { Text("Proteger com senha?") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (nuvem) "Com senha, nem quem entrar na sua conta Google consegue ler a cópia." else "Com senha, quem encontrar o arquivo não consegue ler a cópia.")
            CampoSenha(senha, "Senha (mín. ${SgeArquivoTurmas.SENHA_MINIMA} caracteres)") { senha = it }
            CampoSenha(repetida, "Repita a senha", erro = repetida.isNotEmpty() && senha != repetida) { repetida = it }
            Text("Guarde bem a senha. O app não a guarda e, sem ela, a cópia não abre.", style = MaterialTheme.typography.bodySmall)
        } },
        confirmButton = { Button(enabled = senha.length >= SgeArquivoTurmas.SENHA_MINIMA && senha == repetida,
            onClick = { aoCriar(senha.toCharArray()) }) { Text(if (nuvem) "Enviar com senha" else "Criar com senha") } },
        dismissButton = { Row {
            TextButton(onClick = { aoCriar(null) }) { Text("Sem senha") }
            TextButton(onClick = aoCancelar) { Text("Cancelar") }
        } })
}

@Composable fun DialogoAbrirBackup(senhaErrada: Boolean, aoAbrir: (CharArray) -> Unit, aoCancelar: () -> Unit) {
    var senha by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = aoCancelar,
        title = { Text("Esta cópia tem senha") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Digite a senha que você criou ao fazer o backup.")
            CampoSenha(senha, "Senha do backup", erro = senhaErrada) { senha = it }
            if (senhaErrada) Text("Senha incorreta ou arquivo danificado. Nenhum dado foi alterado.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        } },
        confirmButton = { Button(enabled = senha.isNotEmpty(), onClick = { aoAbrir(senha.toCharArray()) }) { Text("Abrir") } },
        dismissButton = { TextButton(onClick = aoCancelar) { Text("Cancelar") } })
}
