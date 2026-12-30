package br.to.seduc.sgediariowidget

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import br.to.seduc.sgediariowidget.data.Faltoso
import br.to.seduc.sgediariowidget.data.SgeCifraLocal
import br.to.seduc.sgediariowidget.data.SgePainelStore
import br.to.seduc.sgediariowidget.data.SgePrivacidade
import br.to.seduc.sgediariowidget.data.SgeSessaoStore
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/*
 * Chamada offline: o professor marca as faltas sem internet e o app lança no SGE depois.
 * A lista de alunos é baixada uma vez por turma (Frequência Diária, só leitura) e fica no aparelho.
 * No envio, o script abre a Frequência Diária da turma na data, marca as faltas e salva — só depois
 * de o professor confirmar "Enviar ao SGE". Chamada já salva no SGE nunca é alterada.
 */

data class AlunoChamada(val id: String, val numero: String, val nome: String)

data class ChamadaOffline(
    val id: String, val turmaId: String, val turma: String, val componente: String, val dataIso: String,
    val faltas: List<String>, val status: String = StatusLancamento.PENDENTE, val erro: String? = null,
    val criadoEm: Long = System.currentTimeMillis()
) {
    fun json() = JSONObject().put("id", id).put("turmaId", turmaId).put("turma", turma).put("componente", componente)
        .put("dataIso", dataIso).put("faltas", JSONArray(faltas)).put("status", status).put("erro", erro ?: JSONObject.NULL).put("criadoEm", criadoEm)

    companion object {
        fun de(o: JSONObject) = ChamadaOffline(o.getString("id"), o.getString("turmaId"), o.optString("turma"), o.optString("componente"),
            o.getString("dataIso"), o.optJSONArray("faltas")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
            o.optString("status", StatusLancamento.PENDENTE), o.optString("erro").takeIf { !o.isNull("erro") && it.isNotBlank() }, o.optLong("criadoEm"))
    }
}

object SgeChamadasStore {
    private const val CHAMADAS = "chamadas_offline_v1"
    private const val ALUNOS = "alunos_turma_v1"
    // Nomes e faltas ficam cifrados em repouso (AES-GCM/Keystore, ver SgeCifraLocal);
    // valor antigo em claro é migrado na primeira leitura.
    private fun lerBruto(ctx: Context, chave: String, padrao: String) =
        SgeCifraLocal.ler(ctx, PREFS, chave, padrao) ?: padrao
    private fun gravarBruto(ctx: Context, chave: String, valor: String) {
        SgeCifraLocal.gravar(ctx, PREFS, chave, valor)
    }

    fun ler(ctx: Context): List<ChamadaOffline> = runCatching {
        val a = JSONArray(lerBruto(ctx, CHAMADAS, "[]"))
        (0 until a.length()).map { ChamadaOffline.de(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun gravar(ctx: Context, lista: List<ChamadaOffline>) {
        gravarBruto(ctx, CHAMADAS, JSONArray().also { a -> lista.forEach { a.put(it.json()) } }.toString())
    }

    fun adicionar(ctx: Context, c: ChamadaOffline) = (ler(ctx).filterNot { it.turmaId == c.turmaId && it.dataIso == c.dataIso &&
        it.componente == c.componente && it.status != StatusLancamento.ENVIADO } + c).also { gravar(ctx, it) }
    fun atualizar(ctx: Context, id: String, status: String, erro: String?) =
        ler(ctx).map { if (it.id == id) it.copy(status = status, erro = erro) else it }.also { gravar(ctx, it) }
    fun remover(ctx: Context, id: String) = ler(ctx).filterNot { it.id == id }.also { gravar(ctx, it) }
    fun limparEnviadas(ctx: Context) = ler(ctx).filterNot { it.status == StatusLancamento.ENVIADO }.also { gravar(ctx, it) }

    fun alunos(ctx: Context, turmaId: String): List<AlunoChamada> = runCatching {
        val a = JSONObject(lerBruto(ctx, ALUNOS, "{}")).optJSONObject(turmaId)?.optJSONArray("alunos") ?: return emptyList()
        (0 until a.length()).map { a.getJSONObject(it) }.map { AlunoChamada(it.getString("id"), it.optString("numero"), it.optString("nome")) }
    }.getOrDefault(emptyList())

    fun alunosAtualizadosMs(ctx: Context, turmaId: String): Long = runCatching {
        JSONObject(lerBruto(ctx, ALUNOS, "{}")).optJSONObject(turmaId)?.optLong("ms") ?: 0L
    }.getOrDefault(0L)

    /** A sincronização também chama: se os dados foram apagados durante a leitura, a lista antiga não volta. */
    fun salvarAlunos(ctx: Context, turmaId: String, alunos: List<AlunoChamada>) = SgeSessaoStore.gravarSeAtual(ctx) {
        val o = runCatching { JSONObject(lerBruto(ctx, ALUNOS, "{}")) }.getOrDefault(JSONObject())
        o.put(turmaId, (o.optJSONObject(turmaId) ?: JSONObject()).put("ms", System.currentTimeMillis()).put("alunos", JSONArray().also { a ->
            alunos.forEach { a.put(JSONObject().put("id", it.id).put("numero", it.numero).put("nome", it.nome)) }
        }))
        gravarBruto(ctx, ALUNOS, o.toString())
    }

    /** Quem está faltando muito nesta turma, por estudante. Fica junto da lista: é apagado com ela. */
    fun faltosos(ctx: Context, turmaId: String): Map<String, Faltoso> = runCatching {
        Faltoso.lerLista(JSONObject(lerBruto(ctx, ALUNOS, "{}")).optJSONObject(turmaId)?.optJSONArray("faltosos")).orEmpty().associateBy { it.alunoId }
    }.getOrDefault(emptyMap())

    fun faltososAtualizadosMs(ctx: Context, turmaId: String): Long = runCatching {
        JSONObject(lerBruto(ctx, ALUNOS, "{}")).optJSONObject(turmaId)?.optLong("faltososMs") ?: 0L
    }.getOrDefault(0L)

    /** Só guarda se a turma já tem a lista de estudantes no aparelho. */
    fun salvarFaltosos(ctx: Context, turmaId: String, faltosos: List<Faltoso>) = SgeSessaoStore.gravarSeAtual(ctx) {
        val o = runCatching { JSONObject(lerBruto(ctx, ALUNOS, "{}")) }.getOrDefault(JSONObject())
        o.optJSONObject(turmaId)?.let { t ->
            t.put("faltosos", Faltoso.lista(faltosos)).put("faltososMs", System.currentTimeMillis())
            gravarBruto(ctx, ALUNOS, o.toString())
        }
    }
}

object SgeEnvioSge {
    private const val PREFIXO = "chamada-"

    /** Baixa a lista de alunos da turma (precisa de uma data com aula da turma). */
    suspend fun baixarAlunos(ctx: Context, inj: SgeInjetor, turmaId: String, dataIso: String): String {
        val r = inj.listarAlunos(turmaId, dataIso)
        if (r.status != "ok") return r.mensagem ?: "Não foi possível ler a lista de alunos."
        val a = r.dados?.optJSONArray("alunos") ?: JSONArray()
        val alunos = (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optBoolean("ativo", true) }
            .map { AlunoChamada(it.getString("id"), it.optString("numero"), it.optString("nome")) }
        if (alunos.isEmpty()) return "O SGE não listou alunos nessa data."
        SgeChamadasStore.salvarAlunos(ctx, turmaId, alunos)
        return "${alunos.size} alunos guardados no aparelho."
    }

    suspend fun enviarChamada(ctx: Context, inj: SgeInjetor, c: ChamadaOffline, salvar: Boolean): ResultadoSge {
        val p = JSONObject().put("requestId", PREFIXO + c.id).put("turmaId", c.turmaId).put("dataIso", c.dataIso)
            .put("componente", c.componente).put("faltas", JSONArray(c.faltas)).put("salvar", salvar)
        val r = inj.lancarFrequencia(p)
        when (r.status) {
            "salvo" -> SgeChamadasStore.atualizar(ctx, c.id, StatusLancamento.ENVIADO, null)
            "ok" -> SgeChamadasStore.atualizar(ctx, c.id, StatusLancamento.PREENCHIDO, null)
            else -> SgeChamadasStore.atualizar(ctx, c.id, StatusLancamento.ERRO, r.mensagem ?: r.codigo)
        }
        return r
    }

    /** Envia tudo o que está pendente: conteúdos e chamadas. Para na sessão expirada. */
    suspend fun enviarTudo(ctx: Context, inj: SgeInjetor): String {
        var ok = 0; var falhas = 0
        val conteudos = SgeLancamentosStore.ler(ctx).filter { it.status != StatusLancamento.ENVIADO }
        for (l in conteudos) {
            val r = SgeLancamentoSync.preencher(ctx, inj, l, salvar = true)
            if (r.status == "salvo") ok++ else falhas++
            if (r.codigo == "pagina_errada" || r.codigo == "sem_resposta") return resumo(ok, falhas, r.mensagem)
        }
        for (c in SgeChamadasStore.ler(ctx).filter { it.status != StatusLancamento.ENVIADO }) {
            val r = enviarChamada(ctx, inj, c, salvar = true)
            if (r.status == "salvo") ok++ else falhas++
            if (r.codigo == "pagina_errada" || r.codigo == "sem_resposta") return resumo(ok, falhas, r.mensagem)
        }
        return resumo(ok, falhas, null)
    }

    private fun resumo(ok: Int, falhas: Int, parada: String?) = buildString {
        append(if (ok + falhas == 0) "Nada pendente para enviar." else "$ok lançamento(s) salvo(s) no SGE.")
        if (falhas > 0) append(" $falhas não foram salvos: veja o motivo em cada item.")
        if (parada != null) append(" Parou: $parada")
    }

    fun pendentes(ctx: Context) = SgeLancamentosStore.ler(ctx).count { it.status != StatusLancamento.ENVIADO } +
        SgeChamadasStore.ler(ctx).count { it.status != StatusLancamento.ENVIADO }
}

/** Confirmação antes de salvar no SGE: lista o que vai ser enviado. */
@Composable
fun ConfirmarEnvio(qtd: Int, cancelar: () -> Unit, confirmar: () -> Unit) {
    AlertDialog(onDismissRequest = cancelar, title = { Text("Enviar ao SGE?") },
        text = { Text("O app vai abrir o SGE, preencher e salvar $qtd lançamento(s) em seu nome. Itens já lançados no SGE não são alterados. " +
            "Deixe o SGE Web aberto no perfil Servidor até terminar.") },
        confirmButton = { TextButton(onClick = confirmar) { Text("Enviar e salvar") } },
        dismissButton = { TextButton(onClick = cancelar) { Text("Cancelar") } })
}

private val formatoDia = DateTimeFormatter.ofPattern("dd/MM/uuuu")

@Composable
fun TelaChamadaOffline(aoAbrirSge: () -> Unit) {
    val ctx = LocalContext.current
    val turmas = remember {
        SgePainelStore.ler(ctx).turmas.map { it.turma }.distinctBy { it.id + "|" + it.disciplina }.sortedWith(compareBy({ it.nome }, { it.disciplina }))
    }
    var escolhida by remember { mutableStateOf(turmas.firstOrNull()) }
    var data by remember { mutableStateOf<LocalDate?>(LocalDate.now()) }
    var alunos by remember(escolhida) { mutableStateOf(escolhida?.let { SgeChamadasStore.alunos(ctx, it.id) }.orEmpty()) }
    var faltas by remember(escolhida, data) { mutableStateOf(setOf<String>()) }
    var lista by remember { mutableStateOf(SgeChamadasStore.ler(ctx)) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var confirmar by remember { mutableStateOf<ChamadaOffline?>(null) }
    var confirmarTudo by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    fun nome(n: String) = if (SgeUi.privacidade) SgePrivacidade.iniciais(n) else n
    fun recarregar() { lista = SgeChamadasStore.ler(ctx); escolhida?.let { alunos = SgeChamadasStore.alunos(ctx, it.id) } }

    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Chamada offline", style = MaterialTheme.typography.headlineSmall)
                Text("Marque as faltas agora, mesmo sem internet. Depois toque em Enviar ao SGE: o app abre a Frequência Diária, marca as faltas e salva.",
                    style = MaterialTheme.typography.bodyMedium)
                if (turmas.isEmpty()) Text("Sincronize o Meu diário primeiro para o app conhecer suas turmas.", color = MaterialTheme.colorScheme.error)
                else Box {
                    OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(escolhida?.let { "${it.nome.substringBefore('/')} · ${it.disciplina}" } ?: "Escolha a turma", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        turmas.forEach { t -> DropdownMenuItem(text = { Text("${t.nome.substringBefore('/')} · ${t.disciplina}") }, onClick = { escolhida = t; menu = false }) }
                    }
                }
                CampoData("Data da aula", data, Modifier.fillMaxWidth()) { data = it }
                if (escolhida != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (alunos.isEmpty()) "Lista de alunos ainda não baixada." else "${alunos.size} alunos no aparelho.",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(enabled = data != null, onClick = {
                        val t = escolhida ?: return@TextButton
                        aoAbrirSge()
                        SgeAutomacaoHost.executar(ctx) { inj -> SgeEnvioSge.baixarAlunos(ctx, inj, t.id, data!!.toString()).also { recarregar() } }
                    }) { Text(if (alunos.isEmpty()) "Baixar lista do SGE" else "Atualizar lista") }
                }
            }
        }
        if (alunos.isNotEmpty() && data != null) {
            item { Text("Toque em quem faltou (${faltas.size} falta(s)).", style = MaterialTheme.typography.titleSmall) }
            items(alunos, key = { "a" + it.id }) { a ->
                val falta = a.id in faltas
                Surface(shape = MaterialTheme.shapes.medium, color = if (falta) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { faltas = if (falta) faltas - a.id else faltas + a.id }) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(a.numero, Modifier.width(32.dp), style = MaterialTheme.typography.bodySmall)
                        Text(nome(a.nome), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(if (falta) "Falta" else "Presente", style = MaterialTheme.typography.labelLarge,
                            color = if (falta) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
                    }
                }
            }
            item {
                Button(onClick = {
                    val t = escolhida ?: return@Button
                    lista = SgeChamadasStore.adicionar(ctx, ChamadaOffline(java.util.UUID.randomUUID().toString(), t.id, t.nome, t.disciplina,
                        data!!.toString(), faltas.toList()))
                    faltas = emptySet(); aviso = "Chamada guardada no aparelho."
                }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Guardar chamada") }
                aviso?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            }
        }
        if (lista.isNotEmpty()) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Chamadas guardadas", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Button(enabled = SgeEnvioSge.pendentes(ctx) > 0, onClick = { confirmarTudo = true }) { Text("Enviar tudo ao SGE") }
            }
        }
        items(lista, key = { it.id }) { c ->
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val dia = runCatching { LocalDate.parse(c.dataIso).format(formatoDia) }.getOrDefault(c.dataIso)
                    Text("$dia · ${c.turma.substringBefore('/')} · ${c.componente}", style = MaterialTheme.typography.titleSmall)
                    Text(when (c.status) { StatusLancamento.ENVIADO -> "Salva no SGE"; StatusLancamento.PREENCHIDO -> "Marcada no SGE, falta salvar"
                        StatusLancamento.ERRO -> "Não enviada"; else -> "No aparelho" } + " · ${c.faltas.size} falta(s)", style = MaterialTheme.typography.bodySmall)
                    c.erro?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    Row {
                        if (c.status != StatusLancamento.ENVIADO) TextButton(onClick = { confirmar = c }) { Text("Enviar ao SGE") }
                        TextButton(onClick = { lista = SgeChamadasStore.remover(ctx, c.id) }) { Text("Excluir") }
                    }
                }
            }
        }
        if (lista.any { it.status == StatusLancamento.ENVIADO }) item {
            TextButton(onClick = { lista = SgeChamadasStore.limparEnviadas(ctx) }) { Text("Limpar enviadas") }
        }
    }
    confirmar?.let { c ->
        ConfirmarEnvio(1, { confirmar = null }) {
            confirmar = null; aoAbrirSge()
            SgeAutomacaoHost.executar(ctx) { inj -> SgeEnvioSge.enviarChamada(ctx, inj, c, salvar = true).let { r -> recarregar(); r.mensagem ?: r.status } }
        }
    }
    if (confirmarTudo) ConfirmarEnvio(SgeEnvioSge.pendentes(ctx), { confirmarTudo = false }) {
        confirmarTudo = false; aoAbrirSge()
        SgeAutomacaoHost.executar(ctx) { inj -> SgeEnvioSge.enviarTudo(ctx, inj).also { recarregar() } }
    }
}
