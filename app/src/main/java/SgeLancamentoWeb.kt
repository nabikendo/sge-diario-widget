package br.to.seduc.sgediariowidget

import android.content.Context
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import br.to.seduc.sgediariowidget.worker.SgeSyncWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

// ───────────────────────── Ponte JS -> app ─────────────────────────

data class ResultadoSge(
    val requestId: String,
    /** ok | parcial | erro | salvo | nao_salvo | nao_confirmado */
    val status: String,
    val codigo: String? = null,
    val mensagem: String? = null,
    val naoEncontrados: List<String> = emptyList(),
    val sugestoes: Map<String, List<String>> = emptyMap(),
    val avisos: List<String> = emptyList(),
    val dados: JSONObject? = null,
) {
    val sucesso get() = status == "ok" || status == "parcial"

    companion object {
        fun de(texto: String): ResultadoSge = runCatching {
            val o = JSONObject(texto)
            val sug = o.optJSONObject("sugestoes")
            ResultadoSge(
                requestId = o.optString("requestId"),
                status = o.optString("status", "erro"),
                codigo = o.optString("codigo").takeIf { !o.isNull("codigo") && it.isNotBlank() },
                mensagem = o.optString("mensagem").takeIf { !o.isNull("mensagem") && it.isNotBlank() },
                naoEncontrados = o.optJSONArray("naoEncontrados").strings(),
                sugestoes = sug?.keys()?.asSequence()?.associateWith { sug.optJSONArray(it).strings() }.orEmpty(),
                avisos = o.optJSONArray("avisos").strings(),
                dados = o.optJSONObject("dados"),
            )
        }.getOrElse { ResultadoSge("", "erro", "json_invalido", it.message) }
    }
}

/**
 * window.SgeBridge no JavaScript. Roda numa thread do WebView: só lê e repassa.
 * Ignora mensagens se a página principal não for do SGE.
 */
class SgeBridge(private val urlAtual: () -> String?, private val aoReceber: (ResultadoSge) -> Unit) {
    @JavascriptInterface
    fun resultado(mensagem: String) {
        val host = urlAtual()?.let { Uri.parse(it).host } ?: return
        if (host != HOST_SGE) return
        aoReceber(ResultadoSge.de(mensagem))
    }

    companion object {
        val HOST_SGE: String = Uri.parse(SgeSyncWorker.BASE).host.orEmpty()
    }
}

/**
 * Criado em MainActivity ANTES do primeiro loadUrl (addJavascriptInterface vale a partir da próxima carga).
 * MainActivity chama aoMudarUrl() em onPageFinished.
 */
class SgeInjetor(private val web: WebView, ctx: Context) {
    private val script = ctx.assets.open("sge_automacao.js").bufferedReader().use { it.readText() }
    private val aguardando = ConcurrentHashMap<String, CompletableDeferred<ResultadoSge>>()
    private val _eventos = MutableSharedFlow<ResultadoSge>(extraBufferCapacity = 32)

    /** Mensagens que chegam depois da resposta principal (ex.: "salvo"). */
    val eventos: SharedFlow<ResultadoSge> = _eventos

    @Volatile private var urlAtual: String? = null
    fun aoMudarUrl(url: String?) { urlAtual = url }

    init {
        web.addJavascriptInterface(SgeBridge({ urlAtual }) { r ->
            val espera = aguardando.remove(r.requestId)
            if (espera != null) espera.complete(r) else _eventos.tryEmit(r)
        }, "SgeBridge")
    }

    suspend fun preencherConteudo(payload: JSONObject) =
        chamar(payload.getString("requestId"), "preencherConteudo($payload)", 90_000)

    /** Abre a Frequência Diária da turma na data, marca as faltas e (se pedido) salva. */
    suspend fun lancarFrequencia(payload: JSONObject) =
        chamar(payload.getString("requestId"), "lancarFrequencia($payload)", 90_000)

    /** Lê a lista de alunos da turma (Frequência Diária) na data indicada. Só leitura. */
    suspend fun listarAlunos(turmaId: String, dataIso: String): ResultadoSge {
        val id = novoId("alunos")
        val p = JSONObject().put("requestId", id).put("turmaId", turmaId).put("dataIso", dataIso)
        return chamar(id, "listarAlunos($p)", 90_000)
    }

    suspend fun exportarOpcoes(): ResultadoSge { val id = novoId("opcoes"); return chamar(id, "exportarOpcoes(${JSONObject.quote(id)})") }
    suspend fun listarAulas(): ResultadoSge { val id = novoId("aulas"); return chamar(id, "listarAulas(${JSONObject.quote(id)})") }

    private suspend fun chamar(requestId: String, chamada: String, tempoMs: Long = 45_000): ResultadoSge {
        val espera = CompletableDeferred<ResultadoSge>()
        aguardando[requestId] = espera
        withContext(Dispatchers.Main) {
            // O script se protege contra carga dupla (confere a versão).
            web.evaluateJavascript("$script\n;window.SgeAutomacao.$chamada;", null)
        }
        return try {
            withTimeout(tempoMs) { espera.await() }
        } catch (e: TimeoutCancellationException) {
            ResultadoSge(requestId, "erro", "sem_resposta", "O SGE não respondeu a tempo. A página do SGE está aberta?")
        } finally {
            aguardando.remove(requestId)
        }
    }

    private fun novoId(prefixo: String) = "$prefixo-${UUID.randomUUID()}"
}

// ───────────────────────── Sincronização ─────────────────────────

object SgeLancamentoSync {
    /** Chaves das opções capturadas (os ids ItemDoAgrupador_* mudam por série; o script acha os campos pelo rótulo). */
    const val CAMPO_OBJETOS = "objetos"
    const val CAMPO_HABILIDADES = "habilidades"
    private const val PREFIXO = "conteudo-"

    fun payload(ctx: Context, l: LancamentoMatriz, salvar: Boolean = false): JSONObject {
        val hab = SgeMatriz.porId(ctx, l.habilidadeId)
        fun item(campo: String, texto: String?): Any = texto?.takeIf { it.isNotBlank() }?.let {
            JSONObject().put("texto", it)
                .put("sgeValue", SgeOpcoesStore.valuePorTexto(ctx, l.gradeEscolarId, campo, it) ?: JSONObject.NULL)
        } ?: JSONObject.NULL
        return JSONObject()
            .put("requestId", PREFIXO + l.id)
            .put("turmaId", l.turmaId)
            .put("gradeEscolarId", l.gradeEscolarId)
            .put("componente", l.componente.rotulo)
            .put("dataIso", l.dataIso)
            .put("habilidadeCodigo", hab?.codigo ?: JSONObject.NULL)
            .put("habilidadeTexto", hab?.textoSge ?: JSONObject.NULL)
            .put("objetoUm", item(CAMPO_OBJETOS, l.objetoUm))
            .put("objetoDois", item(CAMPO_OBJETOS, l.objetoDois))
            .put("navegar", true)
            .put("salvar", salvar)
            .put("outros", l.outros ?: JSONObject.NULL)
            .put("atividadesObs", l.atividadesObs)
    }

    /** Preenche UM lançamento na janela do SGE. Com [salvar], também salva (só depois da confirmação do professor). */
    suspend fun preencher(ctx: Context, inj: SgeInjetor, l: LancamentoMatriz, salvar: Boolean = false): ResultadoSge {
        val r = inj.preencherConteudo(payload(ctx, l, salvar))
        when (r.status) {
            "salvo" -> SgeLancamentosStore.atualizarStatus(ctx, l.id, StatusLancamento.ENVIADO, null)
            "nao_salvo" -> SgeLancamentosStore.atualizarStatus(ctx, l.id, StatusLancamento.ERRO, r.mensagem ?: "O SGE não aceitou o conteúdo.")
            "ok" -> SgeLancamentosStore.atualizarStatus(ctx, l.id, StatusLancamento.PREENCHIDO, null)
            "parcial" -> SgeLancamentosStore.atualizarStatus(ctx, l.id, StatusLancamento.PREENCHIDO,
                "Escolha no SGE: " + r.naoEncontrados.joinToString())
            else -> SgeLancamentosStore.atualizarStatus(ctx, l.id, StatusLancamento.ERRO, r.mensagem ?: r.codigo)
        }
        return r
    }

    /** Confirmações que chegam depois que o professor toca em Salvar. */
    suspend fun acompanhar(ctx: Context, inj: SgeInjetor, aviso: (String) -> Unit) {
        inj.eventos.collect { ev ->
            if (!ev.requestId.startsWith(PREFIXO)) return@collect
            val id = ev.requestId.removePrefix(PREFIXO)
            when (ev.status) {
                "salvo" -> { SgeLancamentosStore.atualizarStatus(ctx, id, StatusLancamento.ENVIADO, null); aviso("Conteúdo salvo e confirmado no SGE.") }
                "nao_salvo", "nao_confirmado" -> {
                    SgeLancamentosStore.atualizarStatus(ctx, id, StatusLancamento.PREENCHIDO, ev.mensagem)
                    ev.mensagem?.let(aviso)
                }
            }
        }
    }

    /** Lê o Mapa de Registros da tela Conteúdo Aplicado e guarda a turma com seus componentes. */
    suspend fun atualizarAulas(ctx: Context, inj: SgeInjetor): String {
        val r = inj.listarAulas()
        if (r.status != "ok") return r.mensagem ?: "Não foi possível ler as aulas."
        val d = r.dados ?: return "O SGE não devolveu dados."
        val turmaId = d.optString("turmaId").takeIf { it.isNotBlank() }
            ?: return "Abra Conteúdo Aplicado de uma turma no SGE e tente de novo."
        val aulas = d.optJSONArray("aulas") ?: JSONArray()
        val grades = (0 until aulas.length()).map { aulas.getJSONObject(it) }.mapNotNull { a ->
            val c = Componente.deTexto(a.optString("componente")) ?: return@mapNotNull null
            a.optString("gradeEscolarId").takeIf { it.isNotBlank() && it != "null" }?.let { c to it }
        }.toMap()
        SgeTurmasAutomacao.registrar(ctx, turmaId, d.optString("turmaDescricao"), grades)
        val nomes = grades.keys.joinToString { it.rotulo }.ifBlank { "nenhum componente com aula pendente no mês" }
        return "Turma ${d.optString("turmaDescricao", turmaId)}: $nomes."
    }

    /** Captura as opções dos selects da janela Adicionar Conteúdo aberta. */
    suspend fun capturarOpcoes(ctx: Context, inj: SgeInjetor): String {
        val r = inj.exportarOpcoes()
        if (r.status != "ok") return r.mensagem ?: "Não foi possível ler as opções."
        val d = r.dados ?: return "O SGE não devolveu dados."
        val grade = d.optString("gradeEscolarId").takeIf { it.isNotBlank() }
            ?: return "Escolha o componente na janela antes de capturar."
        val campos = d.optJSONObject("campos") ?: JSONObject()
        val mapa = listOf(CAMPO_OBJETOS, CAMPO_HABILIDADES).associateWith { c ->
            val arr = campos.optJSONArray(c) ?: JSONArray()
            (0 until arr.length()).map { arr.getJSONObject(it) }.map { it.optString("value") to it.optString("texto") }
        }
        SgeOpcoesStore.salvar(ctx, grade, mapa)
        return "Opções capturadas: ${mapa[CAMPO_OBJETOS]?.size ?: 0} objetos e ${mapa[CAMPO_HABILIDADES]?.size ?: 0} habilidades (componente $grade)."
    }
}

/** Ligação entre a Activity (dona do WebView) e as telas Compose. */
object SgeAutomacaoHost {
    @Volatile var injetor: SgeInjetor? = null
    @Volatile var escopo: CoroutineScope? = null

    /** Roda no escopo da Activity (não morre ao trocar de tela) e mostra o resultado num aviso. */
    fun executar(ctx: Context, bloco: suspend (SgeInjetor) -> String) {
        val app = ctx.applicationContext
        val inj = injetor
        val esc = escopo
        if (inj == null || esc == null) {
            Toast.makeText(app, "Abra o SGE Web no app e tente de novo.", Toast.LENGTH_LONG).show()
            return
        }
        esc.launch {
            val msg = try { bloco(inj) } catch (e: CancellationException) { throw e } catch (e: Exception) { "Falhou: ${e.message}" }
            Toast.makeText(app, msg, Toast.LENGTH_LONG).show()
        }
    }
}

