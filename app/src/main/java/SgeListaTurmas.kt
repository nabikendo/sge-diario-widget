package br.to.seduc.sgediariowidget

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.core.content.FileProvider
import br.to.seduc.sgediariowidget.data.SgeArquivoTurmas
import br.to.seduc.sgediariowidget.data.SgeArquivosTemporarios
import br.to.seduc.sgediariowidget.data.SgePainelStore
import br.to.seduc.sgediariowidget.data.TurmaMonitorada
import br.to.seduc.sgediariowidget.data.contarSge
import java.io.File
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lista de estudantes de todas as turmas num arquivo só, para importar no Atlas e no EducLib.
 * Colunas Número;Nome;Turma: é o formato que os dois já entendem. O computador gera o mesmo arquivo em listaTurmas.js.
 */
data class ListaDeEstudantes(val csv: String, val turmas: Int, val estudantes: Int)

object SgeListaTurmas {
    private val espacos = Regex("\\s+")
    private fun limpo(s: String) = s.replace(espacos, " ").trim()
    private fun curto(nome: String) = nome.substringBefore('/').trim()
    private fun campo(s: String) = "\"" + (if (s.firstOrNull() in setOf('=', '+', '-', '@')) "'$s" else s).replace("\"", "\"\"") + "\""

    /** O nome curto da turma ("13.01") só vale quando não se repete; senão, entra o nome completo e, por último, a escola. */
    fun gerar(turmas: List<TurmaMonitorada>, alunosDe: (String) -> List<AlunoChamada>): ListaDeEstudantes {
        val pt = Collator.getInstance(Locale.forLanguageTag("pt-BR"))
        val comLista = turmas.distinctBy { it.id }.map { it.copy(nome = limpo(it.nome), escola = limpo(it.escola)) to alunosDe(it.id) }
            .filter { (t, alunos) -> t.nome.isNotEmpty() && alunos.isNotEmpty() }
        val curtos = comLista.groupingBy { curto(it.first.nome) }.eachCount()
        val nomes = comLista.groupingBy { it.first.nome }.eachCount()
        val linhas = comLista.map { (t, alunos) ->
            when {
                curtos.getValue(curto(t.nome)) == 1 -> curto(t.nome)
                nomes.getValue(t.nome) == 1 || t.escola.isEmpty() -> t.nome
                else -> "${t.nome} · ${t.escola}"
            } to alunos
        }.sortedWith { a, b -> pt.compare(a.first, b.first) }.flatMap { (turma, alunos) ->
            alunos.map { limpo(it.numero).takeIf { n -> n.isNotEmpty() && n.all { c -> c in '0'..'9' } }?.toIntOrNull() to limpo(it.nome) }
                .filter { it.second.isNotEmpty() }
                .sortedWith { a, b -> compareValues(a.first ?: Int.MAX_VALUE, b.first ?: Int.MAX_VALUE).takeIf { it != 0 } ?: pt.compare(a.second, b.second) }
                .map { (numero, nome) -> "${numero ?: ""};${campo(nome)};${campo(turma)}" }
        }
        val csv = if (linhas.isEmpty()) "" else "\uFEFF" + (listOf("Número;Nome;Turma") + linhas).joinToString("\r\n") + "\r\n"
        return ListaDeEstudantes(csv, comLista.size, linhas.size)
    }

    fun ler(ctx: Context) = gerar(SgePainelStore.ler(ctx).turmas.map { it.turma }) { SgeChamadasStore.alunos(ctx, it) }

    /** Um arquivo só, sempre com o mesmo nome: a lista nova substitui a antiga, e "Apagar dados locais" a remove. */
    fun gravar(pasta: File, lista: ListaDeEstudantes): File =
        File(pasta.apply { mkdirs() }, "SGE-lista-de-estudantes.csv").also { it.writeText(lista.csv, Charsets.UTF_8) }

    /**
     * Mesmo CSV, cifrado com senha (formato em docs/arquivo-turmas-cifrado.md). Apaga a cópia
     * em claro que um compartilhamento anterior possa ter deixado na pasta.
     */
    fun gravarCifrado(pasta: File, lista: ListaDeEstudantes, senha: CharArray): File {
        pasta.mkdirs()
        File(pasta, "SGE-lista-de-estudantes.csv").delete()
        return File(pasta, "SGE-lista-de-estudantes.${SgeArquivoTurmas.EXTENSAO}")
            .also { it.writeBytes(SgeArquivoTurmas.cifrar(lista.csv, senha)) }
    }
}

/** Cartão no fim de Lançar aula, onde as listas das turmas já aparecem. */
@Composable
fun CartaoListaTurmas(lista: ListaDeEstudantes) {
    val ctx = LocalContext.current
    val corrotina = rememberCoroutineScope()
    var confirmar by remember { mutableStateOf(false) }
    var erro by remember { mutableStateOf(false) }
    val total = "${contarSge(lista.estudantes, "estudante", "estudantes")} de ${contarSge(lista.turmas, "turma", "turmas")}"
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Levar as turmas para o Atlas e o EducLib", style = MaterialTheme.typography.titleMedium)
            Text("Um arquivo com número, nome e turma ($total), para importar nos dois apps sem digitar.", style = MaterialTheme.typography.bodyMedium)
            if (erro) Text("Não foi possível compartilhar a lista.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = { erro = false; confirmar = true }) { Text("Compartilhar lista") }
        }
    }
    if (confirmar) {
        var senha by remember { mutableStateOf("") }
        var repetida by remember { mutableStateOf("") }
        val senhaOk = senha.length >= SgeArquivoTurmas.SENHA_MINIMA && senha == repetida
        fun compartilhar(cifrado: Boolean) {
            confirmar = false
            val chars = senha.toCharArray()
            senha = ""; repetida = ""
            corrotina.launch {
                try {
                    val arquivo = withContext(Dispatchers.IO) {
                        if (cifrado) SgeListaTurmas.gravarCifrado(SgeArquivosTemporarios.pasta(ctx), lista, chars)
                        else SgeListaTurmas.gravar(SgeArquivosTemporarios.pasta(ctx), lista)
                    }
                    SgeArquivosTemporarios.usar(ctx, arquivo)
                    val tipo = if (cifrado) "application/octet-stream" else "text/csv"
                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.arquivos", arquivo)
                    val enviar = Intent(Intent.ACTION_SEND).setType(tipo).putExtra(Intent.EXTRA_STREAM, uri)
                        .setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { setClipDataSafely(uri, "Lista de estudantes", tipo) }
                    ctx.startActivity(Intent.createChooser(enviar, "Compartilhar lista de estudantes"))
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { erro = true }
                finally { chars.fill('\u0000') }
            }
        }
        AlertDialog(onDismissRequest = { confirmar = false },
            title = { Text("Compartilhar a lista de estudantes?") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("O caminho recomendado é o arquivo cifrado com senha: quem receber só abre com a senha, que você combina fora da mensagem. A senha não fica guardada no app.")
                OutlinedTextField(senha, { senha = it }, label = { Text("Senha do arquivo (mín. ${SgeArquivoTurmas.SENHA_MINIMA} caracteres)") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(repetida, { repetida = it }, label = { Text("Repita a senha") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                    isError = repetida.isNotEmpty() && senha != repetida)
                Text("Sem senha, o CSV leva o nome completo de $total em claro: envie só para um aparelho seu ou da escola e apague a mensagem depois de importar.",
                    style = MaterialTheme.typography.bodySmall)
            } },
            confirmButton = { Button(enabled = senhaOk, onClick = { compartilhar(cifrado = true) }) { Text("Compartilhar cifrado") } },
            dismissButton = { Row {
                TextButton(onClick = { compartilhar(cifrado = false) }) { Text("CSV em claro") }
                TextButton(onClick = { confirmar = false }) { Text("Cancelar") }
            } })
    }
}
