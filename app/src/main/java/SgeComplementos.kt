package br.to.seduc.sgediariowidget.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Leituras complementares de cada turma/componente, além dos cinco módulos:
 * resumo de registros do SGE, situação dos conteúdos, notas não lançadas,
 * periodicidade dos planos e dias pendentes fora do calendário da escola.
 * Tudo vem de telas de consulta; nada é gravado no SGE.
 */
data class ResumoRegistros(
    val previstos: Int? = null, val registrados: Int? = null, val faltantes: Int? = null,
    val previstosPorBimestre: Map<Int, Int> = emptyMap(),
    val registradosPorBimestre: Map<Int, Int> = emptyMap(),
    val faltantesPorBimestre: Map<Int, Int> = emptyMap(),
    val faltantesPorComponente: Map<String, Int> = emptyMap(),
    val previstosPorComponente: Map<String, Int> = emptyMap(),
    val registradosPorComponente: Map<String, Int> = emptyMap(),
) {
    val vazio get() = previstos == null && registrados == null && faltantes == null

    /**
     * Números de um componente. Os totais e os números por bimestre do Resumo de Registros são da TURMA
     * inteira (todos os componentes); só a seção "Por componente" vale para um componente.
     */
    fun doComponente(componente: String): Triple<Int?, Int?, Int?>? {
        val alvo = normalizarSge(componente)
        fun de(m: Map<String, Int>) = m.entries.firstOrNull { normalizarSge(it.key) == alvo }?.value
        val f = de(faltantesPorComponente); val p = de(previstosPorComponente); val r = de(registradosPorComponente)
        return if (f == null && p == null && r == null) null else Triple(p, r, f)
    }
}

data class SituacaoConteudos(val naoEnviados: Int = 0, val aguardando: Int = 0, val aprovados: Int = 0, val reprovados: Int = 0) {
    val total get() = naoEnviados + aguardando + aprovados + reprovados
}

data class AulaHorario(val dia: String, val horario: String, val componente: String, val turma: String)

data class ComplementoTurma(
    val chave: String, val turmaId: String, val turma: String, val componente: String,
    val resumo: ResumoRegistros? = null,
    val situacao: SituacaoConteudos? = null,
    /** Bimestre ("Primeiro"…"Quarto") -> estudantes ativos sem nota lançada. */
    val notasSemLancamento: Map<String, Int>? = null,
    val bimestreAtual: Int? = null,
    /** Tipo de planejamento -> periodicidade lida dos períodos do SGE (quinzenal, mensal…). */
    val periodicidade: Map<String, String> = emptyMap(),
    val foraDoCalendario: List<LocalDate> = emptyList(),
    val calendarioLido: Boolean = false,
    val atualizadoMs: Long = 0L
) {
    /** Bimestres já encerrados (anteriores ao atual) com estudantes sem nota: pendência real. */
    fun notasAtrasadas(): Map<String, Int> {
        val atual = bimestreAtual ?: return emptyMap()
        return notasSemLancamento.orEmpty().filter { (b, n) -> n > 0 && (SgeComplementos.numeroBimestre(b) ?: 99) < atual }
    }
    fun notasDoAtual(): Int? = bimestreAtual?.let { n -> notasSemLancamento?.entries?.firstOrNull { SgeComplementos.numeroBimestre(it.key) == n }?.value }
}

object SgeComplementos {
    private val dataRegex = Regex("\\d{2}/\\d{2}/\\d{4}")
    private val formato = DateTimeFormatter.ofPattern("dd/MM/uuuu")
    private val ordinais = listOf("primeiro", "segundo", "terceiro", "quarto")

    fun numeroBimestre(texto: String): Int? {
        val t = normalizarSge(texto)
        ordinais.forEachIndexed { i, o -> if (t.startsWith(o)) return i + 1 }
        return Regex("(\\d)\\s*[ºo°]?\\s*bim").find(t)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun inteiro(t: String?): Int? = t?.let { Regex("\\d+").find(it.replace(".", ""))?.value?.toIntOrNull() }

    /** Aba "Resumo de Registros" do Conteúdo Aplicado: cartões Previstos, Registrados e Faltantes. */
    fun resumo(html: String): ResumoRegistros? {
        val doc = Jsoup.parse(html)
        fun cartao(classe: String) = doc.selectFirst(".card.$classe")
        val prev = cartao("color-previstos"); val reg = cartao("color-registrados"); val falt = cartao("color-faltantes")
        if (prev == null && reg == null && falt == null) return null
        fun total(c: org.jsoup.nodes.Element?) = inteiro(c?.selectFirst(".card-section strong")?.text())
        fun porBimestre(c: org.jsoup.nodes.Element?): Map<Int, Int> = c?.select(".card-section")
            ?.firstOrNull { it.selectFirst("h4")?.text()?.contains("período", true) == true }
            ?.select("li")?.mapNotNull { li ->
                val t = li.text()
                val n = numeroBimestre(t.substringBefore(':')) ?: return@mapNotNull null
                val v = inteiro(t.substringAfter(':', "")) ?: return@mapNotNull null
                n to v
            }?.toMap().orEmpty()
        fun porComponente(c: org.jsoup.nodes.Element?): Map<String, Int> = c?.select(".card-section")
            ?.firstOrNull { it.selectFirst("h4")?.text()?.contains("componente", true) == true }
            ?.select("li")?.mapNotNull { li ->
                val spans = li.select("span")
                val nome = (spans.getOrNull(0)?.text() ?: li.text().substringBeforeLast(':')).trim().removeSuffix(":").trim()
                val v = inteiro(spans.getOrNull(1)?.text() ?: li.text().substringAfterLast(':')) ?: return@mapNotNull null
                if (nome.isBlank()) null else nome to v
            }?.toMap().orEmpty()
        return ResumoRegistros(total(prev), total(reg), total(falt), porBimestre(prev), porBimestre(reg), porBimestre(falt),
            porComponente(falt), porComponente(prev), porComponente(reg))
    }

    /** Aba "Listagem de Registros": situação de cada conteúdo do componente (B.td-situacao). */
    fun situacao(html: String, componente: String? = null): SituacaoConteudos? {
        val doc = Jsoup.parse(html)
        val linhas = doc.select("table tbody tr").filter { it.selectFirst("b.td-situacao") != null }
        if (linhas.isEmpty()) return if (doc.select(".calendario").isNotEmpty()) SituacaoConteudos() else null
        val alvo = componente?.let(::normalizarSge)
        var ne = 0; var ag = 0; var ap = 0; var rp = 0
        linhas.forEach { tr ->
            if (alvo != null) {
                val texto = normalizarSge(tr.text())
                val comp = Regex("componente curricular:\\s*(.+?)(objeto|unidade|habilidade|$)").find(texto)?.groupValues?.get(1)?.trim()
                if (comp != null && !comp.startsWith(alvo)) return@forEach
            }
            when (normalizarSge(tr.selectFirst("b.td-situacao")!!.text())) {
                "nao enviado" -> ne++
                "aguardando avaliacao" -> ag++
                "aprovado" -> ap++
                "reprovado" -> rp++
            }
        }
        return SituacaoConteudos(ne, ag, ap, rp)
    }

    /** Tela Notas do componente: estudantes ativos (data-ativo=True) com célula nota-nao-lancada, por bimestre. */
    fun notasSemLancamento(html: String): Map<String, Int>? {
        val doc = Jsoup.parse(html)
        val linhas = doc.select("tbody tr").filter { it.selectFirst("td.nota") != null }
        if (linhas.isEmpty()) return null
        val mapa = linkedMapOf<String, Int>()
        linhas.filter { !it.attr("data-ativo").equals("false", true) }.forEach { tr ->
            tr.select("td.nota[data-bimestre]").forEach { td ->
                val b = td.attr("data-bimestre").trim()
                if (b.isEmpty()) return@forEach
                mapa.putIfAbsent(b, 0)
                if (td.hasClass("nota-nao-lancada")) mapa[b] = mapa.getValue(b) + 1
            }
        }
        return mapa
    }

    /** Calendário escolar (GetCalculaMesCalendarioEscolar): dia letivo = célula com data-data e número sublinhado. */
    fun diasLetivos(html: String): Set<LocalDate> = Jsoup.parse(html).select("td[data-data]").mapNotNull { td ->
        if (td.selectFirst("u") == null) null
        else dataRegex.find(td.attr("data-data"))?.value?.let { runCatching { LocalDate.parse(it, formato) }.getOrNull() }
    }.toSet()

    /** Escolhe o calendário da escola; o "padrão" só quando não há outro. */
    fun calendarioDaEscola(pagina: Document): String? {
        val ops = pagina.select("#CalendarioId option").filter { it.attr("value").isNotBlank() }
        return (ops.firstOrNull { !normalizarSge(it.text()).contains("padrao") } ?: ops.firstOrNull())?.attr("value")
    }

    /** Periodicidade a partir das descrições dos períodos devolvidos pelo SGE. */
    fun periodicidade(descricoes: List<String>): String? {
        val t = descricoes.map(::normalizarSge)
        return when {
            t.isEmpty() -> null
            t.any { it.contains("quinzena") } -> "quinzenal"
            t.any { it.contains("semana") } -> "semanal"
            t.any { it.contains("bimestre") } -> "bimestral"
            t.any { it.contains("trimestre") } -> "trimestral"
            t.any { it.contains("semestre") } -> "semestral"
            t.any { Regex("janeiro|fevereiro|marco|abril|maio|junho|julho|agosto|setembro|outubro|novembro|dezembro").containsMatchIn(it) } -> "mensal"
            t.any { it.contains("anual") || it.contains("ano") } -> "anual"
            else -> null
        }
    }

    /** Quadro de horário do professor: uma tabela por dia, linhas Horário · Componente · Turma. */
    fun quadroHorario(html: String): List<AulaHorario> = Jsoup.parse(html).select("table").flatMap { t ->
        val dia = t.selectFirst("thead tr th, tr th")?.text()?.trim().orEmpty()
        t.select("tbody tr").mapNotNull { tr ->
            val c = tr.select("td")
            if (c.size == 3 && c[0].text().contains("às")) AulaHorario(dia, c[0].text().trim(), c[1].text().trim(), c[2].text().trim()) else null
        }
    }

    fun professores(turmaId: String, componente: String, docentes: PainelDocentes): List<String> {
        val chave = chaveVinculo(turmaId, componente)
        return (docentes.locais[chave] ?: docentes.vinculos.filter { chaveVinculo(it.turmaId, it.componente) == chave }.map { it.docente })
            .map { it.nome }.distinct()
    }
}

object SgeComplementosStore {
    private const val KEY = "complementos_v1"
    private const val HORARIO = "quadro_horario_v1"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(SgePainelStore.PREFS_NAME, Context.MODE_PRIVATE)
    private fun mapa(m: Map<*, Int>) = JSONObject().also { j -> m.forEach { (k, v) -> j.put(k.toString(), v) } }
    private fun lerMapa(j: JSONObject?): Map<String, Int> = j?.keys()?.asSequence()?.associateWith { j.getInt(it) }.orEmpty()
    private fun lerMapaInt(j: JSONObject?): Map<Int, Int> = lerMapa(j).mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }.toMap()

    private fun json(c: ComplementoTurma) = JSONObject().put("chave", c.chave).put("id", c.turmaId).put("turma", c.turma).put("comp", c.componente)
        .put("resumo", c.resumo?.let { r -> JSONObject().put("p", r.previstos ?: JSONObject.NULL).put("r", r.registrados ?: JSONObject.NULL)
            .put("f", r.faltantes ?: JSONObject.NULL).put("pb", mapa(r.previstosPorBimestre)).put("rb", mapa(r.registradosPorBimestre))
            .put("fb", mapa(r.faltantesPorBimestre)).put("fc", mapa(r.faltantesPorComponente))
            .put("pc", mapa(r.previstosPorComponente)).put("rc", mapa(r.registradosPorComponente)) })
        .put("sit", c.situacao?.let { JSONObject().put("ne", it.naoEnviados).put("ag", it.aguardando).put("ap", it.aprovados).put("rp", it.reprovados) })
        .put("notas", c.notasSemLancamento?.let { mapa(it) }).put("bim", c.bimestreAtual ?: JSONObject.NULL)
        .put("per", JSONObject(c.periodicidade)).put("fora", JSONArray(c.foraDoCalendario.map(LocalDate::toString)))
        .put("cal", c.calendarioLido).put("ms", c.atualizadoMs)

    private fun ler(o: JSONObject): ComplementoTurma {
        fun int(j: JSONObject, k: String) = if (j.isNull(k)) null else j.optInt(k)
        return ComplementoTurma(o.getString("chave"), o.getString("id"), o.optString("turma"), o.optString("comp"),
            o.optJSONObject("resumo")?.let { r -> ResumoRegistros(int(r, "p"), int(r, "r"), int(r, "f"), lerMapaInt(r.optJSONObject("pb")),
                lerMapaInt(r.optJSONObject("rb")), lerMapaInt(r.optJSONObject("fb")), lerMapa(r.optJSONObject("fc")),
                lerMapa(r.optJSONObject("pc")), lerMapa(r.optJSONObject("rc"))) },
            o.optJSONObject("sit")?.let { SituacaoConteudos(it.optInt("ne"), it.optInt("ag"), it.optInt("ap"), it.optInt("rp")) },
            o.optJSONObject("notas")?.let(::lerMapa), int(o, "bim"),
            o.optJSONObject("per")?.let { p -> p.keys().asSequence().associateWith { p.getString(it) } }.orEmpty(),
            o.optJSONArray("fora")?.let { a -> (0 until a.length()).mapNotNull { runCatching { LocalDate.parse(a.getString(it)) }.getOrNull() } }.orEmpty(),
            o.optBoolean("cal"), o.optLong("ms"))
    }

    fun todos(ctx: Context): Map<String, ComplementoTurma> = runCatching {
        val a = JSONArray(prefs(ctx).getString(KEY, "[]"))
        (0 until a.length()).map { ler(a.getJSONObject(it)) }.associateBy { it.chave }
    }.getOrDefault(emptyMap())

    @Synchronized fun salvar(ctx: Context, novos: List<ComplementoTurma>) {
        if (novos.isEmpty()) return
        val atual = todos(ctx) + novos.associateBy { it.chave }
        val a = JSONArray().also { j -> atual.values.forEach { j.put(json(it)) } }
        prefs(ctx).edit().putString(KEY, a.toString()).apply()
    }

    fun salvarHorario(ctx: Context, aulas: List<AulaHorario>) {
        if (aulas.isEmpty()) return
        val a = JSONArray().also { j -> aulas.forEach { j.put(JSONObject().put("d", it.dia).put("h", it.horario).put("c", it.componente).put("t", it.turma)) } }
        prefs(ctx).edit().putString(HORARIO, JSONObject().put("ms", System.currentTimeMillis()).put("aulas", a).toString()).apply()
    }

    fun horario(ctx: Context): Pair<Long, List<AulaHorario>> = runCatching {
        val j = JSONObject(prefs(ctx).getString(HORARIO, null) ?: return@runCatching 0L to emptyList())
        val a = j.getJSONArray("aulas")
        j.optLong("ms") to (0 until a.length()).map { a.getJSONObject(it).let { o -> AulaHorario(o.getString("d"), o.getString("h"), o.getString("c"), o.getString("t")) } }
    }.getOrDefault(0L to emptyList())
}
