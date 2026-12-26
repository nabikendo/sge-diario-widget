package br.to.seduc.sgediariowidget.worker

import android.content.Context
import android.webkit.CookieManager
import androidx.work.*
import br.to.seduc.sgediariowidget.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import java.time.LocalDate

/**
 * Compara a frequência entre os componentes de cada turma (perfil Unidade escolar).
 * Uma tarefa por turma: cada uma lê o Diário de Classe de todos os componentes no período escolhido.
 * Só consultas de leitura; nenhuma rota de gravação é chamada.
 */
class SgeConsistenciaWorker(private val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(SgeSessaoStore.contextoConsulta(ctx)) { executar() }

    private suspend fun executar(): Result {
        val geracao = SgeSessaoStore.geracao(ctx)
        val turmaId = inputData.getString("turma_id")
        val ultimo = inputData.getBoolean("ultimo", false)
        val cookiesAtualizados = mutableListOf<String>()
        try {
            val prefs = ctx.getSharedPreferences(SgePainelStore.PREFS_NAME, Context.MODE_PRIVATE)
            val cookies = withContext(Dispatchers.Main) { CookieManager.getInstance().getCookie(SgeSyncWorker.BASE) }
            if (cookies.isNullOrBlank()) throw SessaoExpirada()
            val agent = prefs.getString("web_user_agent", null) ?: error("Entre no SGE Web primeiro.")
            val client = SgeReadClient(cookies, agent, prefs.getString("turmas_contexto", null)) { cookiesAtualizados.add(it) }
            if (turmaId == null) iniciar(client) else verificarTurma(client, turmaId, ultimo)
            return Result.success()
        } catch (e: CancellationException) {
            if (e !is TimeoutCancellationException) throw e
            registrarFalha(turmaId, ultimo, "A leitura da turma excedeu o tempo disponível.")
            return Result.success()
        } catch (e: Exception) {
            val encerrar = turmaId == null || ultimo || e is SessaoExpirada
            if (e is SessaoExpirada) WorkManager.getInstance(ctx).cancelUniqueWork(UNICO_TURMAS)
            registrarFalha(turmaId, encerrar, e.message.orEmpty().take(180))
            return if (turmaId == null || e is SessaoExpirada) Result.failure() else Result.success()
        } finally {
            withContext(NonCancellable + Dispatchers.Main) {
                if (SgeSessaoStore.geracao(ctx) == geracao) {
                    cookiesAtualizados.forEach { CookieManager.getInstance().setCookie(SgeSyncWorker.BASE, it) }
                    CookieManager.getInstance().flush()
                }
            }
        }
    }

    private suspend fun iniciar(client: SgeReadClient) {
        check(withContext(Dispatchers.IO) { withTimeout(60_000L) { client.ehPerfilEscola().also { SgeSessaoStore.salvar(ctx, client.perfilObservado) } } }) {
            "Ative o perfil Unidade escolar no SGE Web para comparar a frequência das turmas."
        }
        val turmas = turmasDaEscola(ctx)
        check(turmas.isNotEmpty()) { "Carregue as turmas da escola (Ler turmas do SGE) antes de verificar." }
        val periodo = PeriodoConsistencia.ler(ctx)
        val hoje = LocalDate.now()
        val bimestre = if (periodo == PeriodoConsistencia.BIMESTRE)
            withContext(Dispatchers.IO) { withTimeout(60_000L) { client.bimestreAtual(turmas.first().first) } } else null
        val (inicio, fim) = SgeConsistencia.janela(periodo, hoje, bimestre)
        // Datas dos bimestres: a tela agrupa os itens por bimestre e mês.
        val bimestres = withContext(Dispatchers.IO) { withTimeout(60_000L) { client.bimestres(turmas.first().first) } }
            .map { (n, a, b) -> JanelaBimestre(n, a, b) }
        SgeConsistenciaStore.salvar(ctx, PainelConsistencia(periodo, inicio, fim, emptyList(), true, System.currentTimeMillis(), turmas.size,
            "Verificando 0/${turmas.size} turmas…", bimestres))
        val reqs = turmas.mapIndexed { i, (id, nome) ->
            OneTimeWorkRequestBuilder<SgeConsistenciaWorker>().setConstraints(rede()).setInputData(workDataOf(
                "turma_id" to id, "turma_nome" to nome, "inicio" to inicio.toString(), "fim" to fim.toString(),
                "ultimo" to (i == turmas.lastIndex))).build()
        }
        var cadeia = WorkManager.getInstance(ctx).beginUniqueWork(UNICO_TURMAS, ExistingWorkPolicy.REPLACE, reqs.first())
        reqs.drop(1).forEach { cadeia = cadeia.then(it) }
        SgeSessaoStore.gravarSeAtual(ctx) { cadeia.enqueue() }
    }

    private suspend fun verificarTurma(client: SgeReadClient, turmaId: String, ultimo: Boolean) {
        val nome = inputData.getString("turma_nome").orEmpty()
        val inicio = LocalDate.parse(inputData.getString("inicio"))
        val fim = LocalDate.parse(inputData.getString("fim"))
        val falhas = mutableListOf<String>(); val fora = mutableSetOf<String>()
        val (componentes, marcas) = withContext(Dispatchers.IO) {
            withTimeout(8 * 60_000L) {
                val comps = client.componentesDoDiario(turmaId)
                comps to comps.flatMap { (grade, componente) ->
                    try {
                        val html = client.diarioDoPeriodo(turmaId, grade, inicio, fim)
                        SgeParsing.alunos(html).filterNot { it.cursando }.mapTo(fora) { it.id }
                        SgeConsistencia.marcas(html, componente)
                    }
                    catch (e: SessaoExpirada) { throw e }
                    catch (_: Exception) { falhas += componente; emptyList() }
                }
            }
        }
        val resultado = ConsistenciaTurma(turmaId, nome, SgeConsistencia.analisar(turmaId, nome, marcas),
            componentes.size, falhas, if (componentes.isEmpty()) "O SGE não listou componentes no Diário de Classe." else null,
            System.currentTimeMillis(), SgeBuscaAtiva.analisar(marcas, fora))
        atualizar(resultado, ultimo)
    }

    private fun atualizar(t: ConsistenciaTurma, ultimo: Boolean) {
        val p = SgeConsistenciaStore.ler(ctx)
        val turmas = p.turmas.filterNot { it.id == t.id } + t
        SgeConsistenciaStore.salvar(ctx, p.copy(turmas = turmas, sincronizando = !ultimo,
            inicioMs = if (ultimo) p.inicioMs else System.currentTimeMillis(),
            mensagem = if (ultimo) mensagemFinal(turmas) else "Verificando ${turmas.size}/${p.total} turmas…"))
    }

    private fun registrarFalha(turmaId: String?, encerrar: Boolean, motivo: String) {
        val p = SgeConsistenciaStore.ler(ctx)
        val turmas = if (turmaId == null) p.turmas else p.turmas.filterNot { it.id == turmaId } +
            ConsistenciaTurma(turmaId, inputData.getString("turma_nome").orEmpty(), erro = motivo.ifBlank { "Falha na leitura." },
                atualizadoMs = System.currentTimeMillis())
        SgeConsistenciaStore.salvar(ctx, p.copy(turmas = turmas, sincronizando = !encerrar,
            mensagem = if (encerrar) "Verificação encerrada. $motivo".trim() else "Uma turma não pôde ser lida; seguindo com as demais."))
    }

    private fun mensagemFinal(turmas: List<ConsistenciaTurma>): String {
        val n = turmas.sumOf { it.itens.size }
        val problemas = turmas.count { it.erro != null || it.falhas.isNotEmpty() }
        val semVir = turmas.sumOf { t -> t.faltosos.orEmpty().count { it.semVirAgora } }
        return "Verificação concluída: ${contarSge(n, "item", "itens")} a conferir em ${contarSge(turmas.size, "turma", "turmas")}." +
            (if (semVir > 0) " ${contarSge(semVir, "estudante está", "estudantes estão")} sem vir há três dias ou mais." else "") +
            if (problemas > 0) " ${contarSge(problemas, "turma teve", "turmas tiveram")} leitura incompleta." else ""
    }

    companion object {
        private const val UNICO_INICIO = "sge_consistencia_inicio"
        private const val UNICO_TURMAS = "sge_consistencia_turmas"
        private fun rede() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Turmas da escola já lidas pelo app, respeitando as categorias ativadas em Ajustes. */
        fun turmasDaEscola(ctx: Context): List<Pair<String, String>> {
            val a = runCatching { JSONArray(ctx.getSharedPreferences(SgePainelStore.PREFS_NAME, Context.MODE_PRIVATE).getString("turmas_escola", "[]")) }
                .getOrDefault(JSONArray())
            return (0 until a.length()).map { a.getJSONObject(it) }.filter { SgeEscopo.permitida(ctx, it.optString("t")) }
                .map { it.getString("v").substringBefore('_') to it.optString("t") }.distinctBy { it.first }
        }

        fun verificar(ctx: Context) {
            val p = SgeConsistenciaStore.ler(ctx)
            SgeConsistenciaStore.salvar(ctx, p.copy(periodo = PeriodoConsistencia.ler(ctx), sincronizando = true,
                inicioMs = System.currentTimeMillis(), mensagem = "Conferindo o perfil e as turmas…"))
            WorkManager.getInstance(ctx).cancelUniqueWork(UNICO_TURMAS)
            WorkManager.getInstance(ctx).enqueueUniqueWork(UNICO_INICIO, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<SgeConsistenciaWorker>().setConstraints(rede()).build())
        }

        fun cancelar(ctx: Context) {
            WorkManager.getInstance(ctx).cancelUniqueWork(UNICO_INICIO)
            WorkManager.getInstance(ctx).cancelUniqueWork(UNICO_TURMAS)
            val p = SgeConsistenciaStore.ler(ctx)
            SgeConsistenciaStore.salvar(ctx, p.copy(sincronizando = false, mensagem = "Verificação cancelada. Os resultados já lidos foram mantidos."))
        }
    }
}
