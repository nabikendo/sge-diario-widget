package br.to.seduc.sgediariowidget.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Conferência de frequência entre componentes (perfil Unidade escolar).
 * Compara, para cada estudante e dia, as marcações de todas as aulas da turma:
 * presença numa aula e falta em outra no mesmo dia vira um item "a conferir".
 * Só lê o Diário de Classe (NotasFaltas/ListarFrequencia); nada é gravado no SGE.
 */
enum class PeriodoConsistencia(val titulo: String, val resumo: String) {
    SEMANA("Semana", "últimos 7 dias"),
    MES("Mês", "mês atual até hoje"),
    BIMESTRE("Bimestre", "bimestre atual até hoje");

    companion object {
        private const val CHAVE = "consistencia_periodo"
        fun ler(ctx: Context): PeriodoConsistencia = runCatching {
            valueOf(ctx.getSharedPreferences(SgePainelStore.PREFS_NAME, Context.MODE_PRIVATE).getString(CHAVE, SEMANA.name)!!)
        }.getOrDefault(SEMANA)
        fun salvar(ctx: Context, p: PeriodoConsistencia) {
            ctx.getSharedPreferences(SgePainelStore.PREFS_NAME, Context.MODE_PRIVATE).edit().putString(CHAVE, p.name).apply()
        }
    }
}

enum class TipoInconsistencia(val titulo: String, val explicacao: String) {
    FALTA_ISOLADA("Falta isolada", "Presente nas outras aulas do dia e com falta em uma só."),
    PRESENCA_ISOLADA("Presença isolada", "Com falta nas outras aulas do dia e presença em uma só."),
    MISTO("Presença e falta no mesmo dia", "Pode ser atraso ou saída antecipada. Confira com a turma.")
}

/** Uma marcação lida do diário: [marca] é '*' (presença), 'F', 'J' ou 'A'. */
data class MarcaFrequencia(val alunoId: String, val aluno: String, val data: LocalDate, val componente: String, val aula: Int, val marca: Char)

data class AulaMarcada(val componente: String, val aula: Int) {
    fun rotulo() = if (aula > 0) "$componente (${aula}ª aula)" else componente
}

data class Inconsistencia(
    val turmaId: String, val turma: String, val alunoId: String, val aluno: String, val data: LocalDate,
    val tipo: TipoInconsistencia, val faltas: List<AulaMarcada>, val presencas: List<AulaMarcada>
) {
    /** Componentes "suspeitos": a marcação que destoa das demais do dia. */
    fun destoantes(): List<AulaMarcada> = if (tipo == TipoInconsistencia.PRESENCA_ISOLADA) presencas else faltas
}

data class ConsistenciaTurma(
    val id: String, val nome: String, val itens: List<Inconsistencia> = emptyList(),
    val componentes: Int = 0, val falhas: List<String> = emptyList(), val erro: String? = null, val atualizadoMs: Long = 0L,
    /** Quem está faltando muito; null = verificação feita por uma versão do app que ainda não olhava isso. */
    val faltosos: List<Faltoso>? = null
)

data class PainelConsistencia(
    val periodo: PeriodoConsistencia = PeriodoConsistencia.SEMANA,
    val inicio: LocalDate? = null, val fim: LocalDate? = null,
    val turmas: List<ConsistenciaTurma> = emptyList(),
    val sincronizando: Boolean = false, val inicioMs: Long = 0L, val total: Int = 0,
    val mensagem: String = "Toque em Verificar para comparar a frequência entre os componentes de cada turma.",
    val bimestres: List<JanelaBimestre> = emptyList()
) {
    val itens: List<Inconsistencia> get() = turmas.flatMap { it.itens }
}

data class JanelaBimestre(val numero: Int, val inicio: LocalDate, val fim: LocalDate)

/** Organização da tela: bimestre > mês > turma > estudante (cada estudante com os dias a conferir). */
data class GrupoAluno(val alunoId: String, val aluno: String, val dias: List<Inconsistencia>)
data class GrupoTurma(val id: String, val nome: String, val alunos: List<GrupoAluno>) {
    val ocorrencias get() = alunos.sumOf { it.dias.size }
}
data class GrupoMes(val mes: java.time.YearMonth, val turmas: List<GrupoTurma>) {
    val ocorrencias get() = turmas.sumOf { it.ocorrencias }
}
/** [numero] null = dia fora das datas de bimestre informadas pelo SGE. */
data class GrupoBimestre(val numero: Int?, val inicio: LocalDate?, val fim: LocalDate?, val meses: List<GrupoMes>) {
    val ocorrencias get() = meses.sumOf { it.ocorrencias }
}

object SgeConsistencia {
    /** Mais recente primeiro; turmas pelo nome; estudantes com mais dias primeiro. */
    fun agrupar(itens: List<Inconsistencia>, bimestres: List<JanelaBimestre>): List<GrupoBimestre> =
        itens.groupBy { i -> bimestres.firstOrNull { !i.data.isBefore(it.inicio) && !i.data.isAfter(it.fim) } }
            .map { (b, doBim) ->
                GrupoBimestre(b?.numero, b?.inicio, b?.fim, doBim.groupBy { java.time.YearMonth.from(it.data) }.toSortedMap(compareByDescending { it })
                    .map { (mes, doMes) ->
                        GrupoMes(mes, doMes.groupBy { it.turmaId }.map { (id, daTurma) ->
                            GrupoTurma(id, daTurma.first().turma, daTurma.groupBy { it.alunoId }.map { (aid, dias) ->
                                GrupoAluno(aid, dias.first().aluno, dias.sortedBy { it.data })
                            }.sortedWith(compareByDescending<GrupoAluno> { it.dias.size }.thenBy { normalizarSge(it.aluno) }))
                        }.sortedBy { normalizarSge(it.nome) })
                    })
            }.sortedWith(compareByDescending<GrupoBimestre> { it.numero ?: 0 })

    private val formato = DateTimeFormatter.ofPattern("dd/MM/uuuu")
    private val dataRegex = Regex("\\d{2}/\\d{2}/\\d{4}")

    /** Lê as marcações de uma tabela #gridFrequencia. Células vazias (sem lançamento ou fora da turma) são ignoradas. */
    fun marcas(html: String, componente: String): List<MarcaFrequencia> {
        val grade = Jsoup.parse(html).selectFirst("#gridFrequencia") ?: return emptyList()
        return grade.select("td.cellFrequencia").mapNotNull { c ->
            val texto = (c.selectFirst("font")?.text() ?: c.ownText()).trim().uppercase()
            val marca = texto.firstOrNull()?.takeIf { it in "*FJA" } ?: return@mapNotNull null
            val dia = dataRegex.find(c.attr("data-dia").ifBlank { c.attr("title") })?.value ?: return@mapNotNull null
            val id = c.attr("data-alunoturmaid").ifBlank { c.attr("data-aluno") }.ifBlank { return@mapNotNull null }
            MarcaFrequencia(id, c.attr("data-aluno").trim().ifBlank { c.attr("title").substringAfter(" - ", "").trim() },
                LocalDate.parse(dia, formato), componente, c.selectFirst("sub")?.text()?.trim()?.toIntOrNull() ?: 0, marca)
        }
    }

    /**
     * Agrupa por estudante e dia. Justificadas (J) e abonos (A) ficam fora da comparação:
     * a falta já foi tratada pela escola.
     */
    fun analisar(turmaId: String, turma: String, marcas: List<MarcaFrequencia>): List<Inconsistencia> =
        marcas.groupBy { it.alunoId to it.data }.mapNotNull { (chave, dia) ->
            val presencas = dia.filter { it.marca == '*' }.map { AulaMarcada(it.componente, it.aula) }.distinct()
            val faltas = dia.filter { it.marca == 'F' }.map { AulaMarcada(it.componente, it.aula) }.distinct()
            if (presencas.isEmpty() || faltas.isEmpty()) return@mapNotNull null
            val tipo = when {
                faltas.size == 1 && presencas.size >= 2 -> TipoInconsistencia.FALTA_ISOLADA
                presencas.size == 1 && faltas.size >= 2 -> TipoInconsistencia.PRESENCA_ISOLADA
                else -> TipoInconsistencia.MISTO
            }
            Inconsistencia(turmaId, turma, chave.first, dia.first().aluno, chave.second, tipo,
                faltas.sortedWith(compareBy({ it.componente }, { it.aula })), presencas.sortedWith(compareBy({ it.componente }, { it.aula })))
        }.sortedWith(compareBy({ it.tipo.ordinal }, { it.data }, { normalizarSge(it.aluno) }))

    /** Janela consultada. Bimestre usa as datas que o SGE informar; sem elas, cai para o mês. */
    fun janela(periodo: PeriodoConsistencia, hoje: LocalDate, bimestre: Pair<LocalDate, LocalDate>?): Pair<LocalDate, LocalDate> = when (periodo) {
        PeriodoConsistencia.SEMANA -> hoje.minusDays(6) to hoje
        PeriodoConsistencia.MES -> hoje.withDayOfMonth(1) to hoje
        PeriodoConsistencia.BIMESTRE -> bimestre?.let { it.first to minOf(it.second, hoje) } ?: (hoje.withDayOfMonth(1) to hoje)
    }

    /** Professores do componente pelos vínculos lidos do horário. */
    fun professores(turmaId: String, componente: String, docentes: PainelDocentes): List<String> {
        val chave = chaveVinculo(turmaId, componente)
        return (docentes.locais[chave] ?: docentes.vinculos.filter { chaveVinculo(it.turmaId, it.componente) == chave }.map { it.docente })
            .map { it.nome }.distinct()
    }

    fun texto(itens: List<Inconsistencia>, painel: PainelConsistencia, docentes: PainelDocentes, nome: (String) -> String): String = buildString {
        appendLine("Frequência entre componentes · ${painel.inicio?.format(formato).orEmpty()} a ${painel.fim?.format(formato).orEmpty()}")
        itens.groupBy { it.turma }.forEach { (turma, lista) ->
            appendLine(); appendLine(turma)
            lista.forEach { i ->
                val dest = i.destoantes().joinToString { a ->
                    val profs = professores(i.turmaId, a.componente, docentes)
                    a.rotulo() + if (profs.isEmpty()) "" else " – " + profs.joinToString(" / ")
                }
                appendLine("• ${i.data.format(formato)} · ${nome(i.aluno)} · ${i.tipo.titulo}: $dest " +
                    "(presenças ${i.presencas.size}, faltas ${i.faltas.size})")
            }
        }
        appendLine()
        append("Itens a conferir, não erros confirmados: atraso, saída antecipada ou atividade externa explicam parte deles. Justificadas e abonos não entram na comparação.")
    }
}

object SgeConsistenciaStore {
    private const val KEY = "consistencia_frequencia_v1"
    private fun aulas(a: List<AulaMarcada>) = JSONArray().also { j -> a.forEach { j.put(JSONObject().put("c", it.componente).put("a", it.aula)) } }
    private fun lerAulas(j: JSONArray?) = j?.let { (0 until it.length()).map { k -> it.getJSONObject(k).let { o -> AulaMarcada(o.getString("c"), o.optInt("a")) } } }.orEmpty()

    fun salvar(ctx: Context, p: PainelConsistencia) {
        val j = JSONObject().put("periodo", p.periodo.name).put("inicio", p.inicio?.toString()).put("fim", p.fim?.toString())
            .put("sinc", p.sincronizando).put("inicioMs", p.inicioMs).put("total", p.total).put("msg", p.mensagem)
            .put("bims", JSONArray().also { a -> p.bimestres.forEach { b -> a.put(JSONObject().put("n", b.numero).put("i", b.inicio.toString()).put("f", b.fim.toString())) } })
            .put("turmas", JSONArray().also { a -> p.turmas.forEach { t ->
                a.put(JSONObject().put("id", t.id).put("nome", t.nome).put("comp", t.componentes).put("erro", t.erro ?: JSONObject.NULL)
                    .put("ms", t.atualizadoMs).put("falhas", JSONArray(t.falhas)).put("faltosos", t.faltosos?.let { Faltoso.lista(it) } ?: JSONObject.NULL)
                    .put("itens", JSONArray().also { ia -> t.itens.forEach { i ->
                        ia.put(JSONObject().put("al", i.alunoId).put("n", i.aluno).put("d", i.data.toString()).put("t", i.tipo.name)
                            .put("f", aulas(i.faltas)).put("p", aulas(i.presencas)))
                    } }))
            } })
        // Nome do estudante nas inconsistências: cifrado em repouso (ver SgeCifraLocal).
        // Se o valor atual estiver ilegível, gravar recusa sobrescrever em vez de apagar.
        SgeSessaoStore.gravarSeAtual(ctx) {
            SgeCifraLocal.gravar(ctx, SgePainelStore.PREFS_NAME, KEY, j.toString(), commit = true)
        }
    }

    fun ler(ctx: Context): PainelConsistencia = runCatching {
        if (SgeCifraLocal.ilegivel(ctx, SgePainelStore.PREFS_NAME, KEY))
            return@runCatching PainelConsistencia(mensagem = "Os dados cifrados da conferência não puderam ser lidos neste aparelho. Nada foi apagado; se persistir, apague os dados locais em Ajustes e verifique de novo.")
        val raw = SgeCifraLocal.ler(ctx, SgePainelStore.PREFS_NAME, KEY, null) ?: return@runCatching PainelConsistencia()
        val j = JSONObject(raw)
        val ts = j.getJSONArray("turmas")
        val p = PainelConsistencia(
            runCatching { PeriodoConsistencia.valueOf(j.getString("periodo")) }.getOrDefault(PeriodoConsistencia.SEMANA),
            j.optString("inicio").takeIf { it.isNotBlank() && it != "null" }?.let(LocalDate::parse),
            j.optString("fim").takeIf { it.isNotBlank() && it != "null" }?.let(LocalDate::parse),
            (0 until ts.length()).map { k ->
                val o = ts.getJSONObject(k); val ia = o.getJSONArray("itens")
                ConsistenciaTurma(o.getString("id"), o.getString("nome"), (0 until ia.length()).map { x ->
                    val i = ia.getJSONObject(x)
                    Inconsistencia(o.getString("id"), o.getString("nome"), i.getString("al"), i.optString("n"), LocalDate.parse(i.getString("d")),
                        TipoInconsistencia.valueOf(i.getString("t")), lerAulas(i.optJSONArray("f")), lerAulas(i.optJSONArray("p")))
                }, o.optInt("comp"), o.optJSONArray("falhas")?.let { f -> (0 until f.length()).map { f.getString(it) } }.orEmpty(),
                    if (o.isNull("erro")) null else o.getString("erro"), o.optLong("ms"), Faltoso.lerLista(o.optJSONArray("faltosos")))
            },
            j.optBoolean("sinc"), j.optLong("inicioMs"), j.optInt("total"), j.optString("msg"),
            j.optJSONArray("bims")?.let { a -> (0 until a.length()).map { k -> a.getJSONObject(k).let { b ->
                JanelaBimestre(b.getInt("n"), LocalDate.parse(b.getString("i")), LocalDate.parse(b.getString("f"))) } } }.orEmpty())
        if (p.sincronizando && System.currentTimeMillis() - p.inicioMs > 40 * 60 * 1000L)
            p.copy(sincronizando = false, mensagem = "A verificação foi interrompida. Toque em Verificar novamente.") else p
    }.getOrElse { PainelConsistencia() }
}
