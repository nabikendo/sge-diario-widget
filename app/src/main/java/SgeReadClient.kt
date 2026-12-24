package br.to.seduc.sgediariowidget.data

import org.jsoup.Jsoup
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.YearMonth
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import org.jsoup.nodes.Document

data class TurmaMonitorada(val id: String, val nome: String, val escola: String, val disciplina: String, val tipo: String = "")

class SessaoExpirada : IllegalStateException("Sessão expirada. Entre novamente no SGE.")

/** Only the ListarFrequencia search uses POST; no save endpoint is called. */
/** Máximo de pedidos simultâneos ao SGE por cliente (igual ao desktop). */
const val MAX_SIMULTANEOS = 5

class SgeReadClient(cookies: String, private val userAgent: String, private val contextoSalvo: String? = null, private val onCookie: (String) -> Unit) {
    @Volatile
    var perfilObservado: PerfilSge = PerfilSge.DESCONHECIDO
        private set
    private val jar = ConcurrentHashMap<String, String>(cookies.split(';').mapNotNull {
        val p = it.trim().split('=', limit = 2)
        if (p.size == 2) p[0] to p[1] else null
    }.toMap())
    private val grades = ConcurrentHashMap<String, String>()
    private val conteudosHtml = ConcurrentHashMap<String, String>()
    private val frequenciaHtml = ConcurrentHashMap<String, String>()
    // Respostas que só dependem da turma: reaproveitadas entre os componentes dela durante a mesma consulta (thread-safe).
    private val gradesDaTurma = ConcurrentHashMap<String, JSONArray>()
    private val paginaPlanejamento = ConcurrentHashMap<String, String>()
    private val periodoLetivo = ConcurrentHashMap<String, JSONObject>()
    private val chavesLock = ConcurrentHashMap<String, Any>()
    private val horarioLock = Any()
    private val letivosLock = Any()
    private val bimestreLock = Any()
    @Volatile private var horarioFormCache: String? = null
    private fun <T> cachePorChave(mapa: ConcurrentHashMap<String, T>, prefixo: String, chave: String, carregar: () -> T): T {
        mapa[chave]?.let { return it }
        val trava = chavesLock.computeIfAbsent("$prefixo|$chave") { Any() }
        return synchronized(trava) {
            mapa[chave] ?: carregar().also { mapa[chave] = it }
        }
    }
    private fun gradesDe(turmaId: String): JSONArray = cachePorChave(gradesDaTurma, "grades", turmaId) {
        JSONObject(request("/PlanejamentoTurma/CarregueGradesEscolares", mapOf("turmaId" to turmaId))).getJSONArray("grades")
    }
    private fun periodoLetivoDe(turmaId: String): JSONObject = cachePorChave(periodoLetivo, "periodo", turmaId) {
        JSONObject(request("/NotasFaltas/ObtenhaInicioFimParametros", mapOf("turmaId" to turmaId, "bimestre" to "", "mes" to "")))
    }
    private fun paginaPlanejamentoDe(turmaId: String): String = cachePorChave(paginaPlanejamento, "plan", turmaId) {
        request("/planejamentoturma", mapOf("turmaId" to turmaId))
    }
    val historico: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private fun adicionarHistorico(linha: String) {
        synchronized(historico) {
            historico.add(linha)
            if (historico.size > 40) historico.removeAt(0)
        }
    }
    private val base = "https://sge.seduc.to.pontoid.com.br"
    /** No máximo [MAX_SIMULTANEOS] pedidos ao SGE ao mesmo tempo: as leituras em paralelo não podem sobrecarregar o servidor da Seduc. */
    private val vagas = java.util.concurrent.Semaphore(MAX_SIMULTANEOS, true)
    private fun <T> naVez(bloco: () -> T): T {
        vagas.acquire()
        try { return bloco() } finally { vagas.release() }
    }
    /** As consultas só leem dados; repetir é seguro. Cobre DNS/rede instáveis de madrugada ("Unable to resolve host"). */
    private fun <T> comRetentativa(bloco: () -> T): T {
        val esperas = longArrayOf(1_500, 4_000)
        var i = 0
        while (true) {
            try { return bloco() }
            catch (e: java.io.IOException) {
                val transitoria = e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException || e is java.net.NoRouteToHostException
                if (!transitoria || i >= esperas.size) throw e
                adicionarHistorico("tentativa ${i + 2}: ${e.javaClass.simpleName}")
                Thread.sleep(esperas[i++])
            }
        }
    }
    private fun request(path: String, params: Map<String, String> = emptyMap(), post: Boolean = false, ajax: Boolean = true): String {
        val cookiesSnapshot = HashMap(jar)
        val response = try { comRetentativa {
            naVez {
                Jsoup.connect(base + path).cookies(cookiesSnapshot).apply { if (ajax) header("X-Requested-With", "XMLHttpRequest") }
                    .userAgent(userAgent).data(params).timeout(30000).ignoreContentType(true).maxBodySize(12 * 1024 * 1024)
                    .method(if (post) org.jsoup.Connection.Method.POST else org.jsoup.Connection.Method.GET).execute().also { it.bufferUp() }
            } }
        } catch (e: Exception) {
            adicionarHistorico("$path -> falha de rede: ${e.javaClass.simpleName}")
            throw IllegalStateException("Falha de rede em $path: ${e.message ?: e.javaClass.simpleName}", e)
        }
        jar.putAll(response.cookies())
        // Mantém Path, Expires, HttpOnly, Secure e SameSite ao devolver cookies ao WebView.
        response.headers("Set-Cookie").forEach(onCookie)
        registrar(path, response)
        if (response.url().path.contains("/Acesso/Entrar", true)) throw SessaoExpirada()
        val body = response.body()
        if (body.contains("id=\"login-form\"") || body.contains("id=\"btn-entrar\"")) throw SessaoExpirada()
        if (response.statusCode() !in 200..299) throw IllegalStateException("SGE respondeu HTTP ${response.statusCode()} em $path")
        if (body.isBlank()) throw IllegalStateException("SGE retornou resposta vazia em $path")
        return body
    }
    private fun registrar(path: String, r: org.jsoup.Connection.Response) {
        val b = runCatching { r.body() }.getOrDefault("")
        adicionarHistorico("$path -> HTTP ${r.statusCode()} final=${r.url().path} ${b.length}B ${SgeDiag.estrutura(b)}".take(900))
    }

    /** Formulário /horariodeauladoprofessor cacheado por instância para evitar chamadas repetidas. */
    private fun horarioResposta(): String {
        horarioFormCache?.let { return it }
        return synchronized(horarioLock) {
            horarioFormCache ?: request("/horariodeauladoprofessor").also { horarioFormCache = it }
        }
    }

    /** Perfil ativo na sessão: true = Unidade escolar (coordenação); false = Servidor (professor). */
    fun ehPerfilEscola(): Boolean {
        val resposta = horarioResposta()
        val html = runCatching { JSONObject(resposta) }.getOrNull()?.optString("html")?.takeIf { it.isNotBlank() } ?: resposta
        perfilObservado = SgePerfil.ler(html)
        val d = Jsoup.parse(html)
        fun v(id: String) = d.selectFirst("#$id")?.attr("value")?.trim()?.lowercase()
        val esc = v("ehPerfilEscola"); val prof = v("ehPerfilProfessor"); val n = d.select("#ProfessorId option").size
        adicionarHistorico("Perfil: ehPerfilEscola=$esc ehPerfilProfessor=$prof professores=$n")
        return when (perfilObservado) { PerfilSge.COORDENACAO -> true; PerfilSge.PROFESSOR -> false; else -> error("Perfil do SGE não confirmado. Abra o horário no SGE Web e tente novamente.") }
    }
    /** Coordenação: aulas sem registro (ícone +) de uma turma, em todos os componentes. */
    fun pendenciasConteudoTurma(turmaId: String, tipo: String): List<PendenciaDia> {
        val j = JSONObject(request("/Conteudo/CarregarDadosConteudoAplicado", mapOf(
            "TurmaId" to turmaId, "TipoDeTurma" to tipo.ifBlank { "0" }, "GradeEscolarId" to "",
            "StatusConteudoAplicado" to "", "DataInicio" to "", "DataFinal" to "")))
        return SgeParsing.pendenciasCoordenacao(j.getString("html"), LocalDate.now())
    }

    /** Componentes curriculares da turma (o SGE lista só os que ela tem). */
    fun disciplinasDaTurma(turmaId: String): List<String> {
        val a = gradesDe(turmaId)
        return (0 until a.length()).map { a.getJSONObject(it).optString("Descricao").trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }

    /** Componentes do Diário de Classe da turma (id da grade escolar e nome). No perfil Unidade escolar vêm todos. */
    fun componentesDoDiario(turmaId: String): List<Pair<String, String>> {
        val resposta = request("/notasfaltas/frequencia/$turmaId")
        val html = runCatching { JSONObject(resposta) }.getOrNull()?.optString("html")?.takeIf { it.isNotBlank() } ?: resposta
        return Jsoup.parse(html).select("#DisciplinaId option").mapNotNull { o ->
            o.attr("value").trim().takeIf { it.isNotEmpty() }?.let { it to o.text().trim() }
        }.distinctBy { it.first }
    }

    /** Diário de Classe completo (todas as marcações) de um componente no intervalo. Consulta de leitura (POST de busca). */
    fun diarioDoPeriodo(turmaId: String, gradeEscolarId: String, inicio: LocalDate, fim: LocalDate): String {
        val f = DateTimeFormatter.ofPattern("dd/MM/uuuu")
        val r = JSONObject(request("/NotasFaltas/ListarFrequencia", mapOf(
            "turmaId" to turmaId, "gradeEscolarId" to gradeEscolarId, "bimestre" to "", "mes" to "",
            "dataInicial" to inicio.format(f), "dataFinal" to fim.format(f), "frequenciaNaoConcluida" to "false"), true))
        return r.optString("html")
    }

    /** Datas do bimestre que contém [hoje], lidas do SGE para a turma. */
    fun bimestreAtual(turmaId: String): Pair<LocalDate, LocalDate>? = runCatching {
        val anterior = bimestreFiltro
        bimestreFiltro = 0
        try { janelaDoFiltro(turmaId) } finally { bimestreFiltro = anterior }
    }.getOrNull()

    private fun htmlDe(resposta: String) = runCatching { JSONObject(resposta) }.getOrNull()?.optString("html")?.takeIf { it.isNotBlank() } ?: resposta

    /** Quadro de horário do professor lido na última chamada a [turmas]. */
    var quadroHorario: List<AulaHorario> = emptyList()
        private set
    /** "turmaId/componente" -> tipo de planejamento -> periodicidade lida dos períodos do SGE. */
    private val periodicidades = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()
    /** "turmaId|componente normalizado|tipo" -> código da periodicidade definida no SGE (referência para colegas da mesma área). */
    val codigosPeriodicidade = ConcurrentHashMap<String, String>()
    private val alunosPei = ConcurrentHashMap<String, List<AlunoDaTurma>>()
    /** Algum código de elegível ao PEI já bateu com o AlunoTurmaId do diário nesta leitura (formato confirmado). */
    @Volatile private var formatoPeiConfirmado = false
    @Volatile private var letivosLidos = false
    @Volatile private var letivos: Set<LocalDate>? = null

    /** Dias letivos do calendário da escola (não o "padrão"). Null se o SGE não devolver o calendário. */
    fun diasLetivosEscola(): Set<LocalDate>? {
        if (letivosLidos) return letivos
        return synchronized(letivosLock) {
            if (letivosLidos) return@synchronized letivos
            letivos = try {
                val pagina = Jsoup.parse(htmlDe(request("/calendarioescolar/calendarioescolar")))
                SgeComplementos.calendarioDaEscola(pagina)?.let { id ->
                    val j = JSONObject(request("/CalendarioEscolar/GetCalculaMesCalendarioEscolar", mapOf("calendarioId" to id)))
                    SgeComplementos.diasLetivos(j.optString("html")).takeIf { it.isNotEmpty() }
                }
            } catch (e: SessaoExpirada) { throw e } catch (_: Exception) { null }
            letivosLidos = true
            letivos?.let { SgeCalendario.letivosOficiais = it } // dias úteis do app passam a seguir o calendário da escola
            letivos
        }
    }

    /** Datas dos quatro bimestres da turma, lidas do SGE (os que ele não informar ficam de fora). */
    fun bimestres(turmaId: String): List<Triple<Int, LocalDate, LocalDate>> = try {
        val zero = detectarBimestreZero(turmaId)
        (1..4).mapNotNull { n ->
            janelaBimestreCache(turmaId, n, zero)?.let { Triple(n, it.first, it.second) }
        }
    } catch (e: SessaoExpirada) { throw e } catch (_: Exception) { emptyList() }

    /** Número do bimestre em andamento (o último que já começou), pelas datas do SGE. */
    fun numeroBimestreAtual(turmaId: String): Int? = try {
        val hoje = LocalDate.now()
        val zero = detectarBimestreZero(turmaId)
        (1..4).filter { n ->
            janelaBimestreCache(turmaId, n, zero)?.let { !hoje.isBefore(it.first) } == true
        }.maxOrNull()
    } catch (e: SessaoExpirada) { throw e } catch (_: Exception) { null }

    /** Leituras complementares do componente. Reaproveita o Conteúdo Aplicado já lido; só a tela de Notas é nova. */
    fun complementos(t: TurmaMonitorada, modulos: List<ResultadoModulo>): ComplementoTurma {
        val html = conteudosHtml[t.id + "/" + t.disciplina]
        val resumo = html?.let { runCatching { SgeComplementos.resumo(it) }.getOrNull() }
        val situacao = html?.let { runCatching { SgeComplementos.situacao(it, t.disciplina) }.getOrNull() }
        val notas = try {
            SgeComplementos.notasSemLancamento(htmlDe(request("/notasfaltas/porgradeescolar",
                mapOf("turmaId" to t.id, "gradeEscolarId" to grade(t), "disciplinaNome" to t.disciplina))))
        } catch (e: SessaoExpirada) { throw e } catch (_: Exception) { null }
        val calendario = diasLetivosEscola()
        val pendentes = modulos.take(2).flatMap { it.datas?.pendentes.orEmpty() }.distinct()
        val fora = calendario?.let { l -> pendentes.filter { it !in l } }.orEmpty().sorted()
        return ComplementoTurma(chaveVinculo(t.id, t.disciplina), t.id, t.nome, t.disciplina, resumo, situacao, notas,
            numeroBimestreAtual(t.id), periodicidades[t.id + "/" + t.disciplina].orEmpty(), fora, calendario != null, System.currentTimeMillis())
    }

    /** Mural Informativo: as duas listas que a tela do SGE carrega (só leitura). Consulta que falhou vem como null. */
    fun mural(): Map<OrigemMural, LeituraMural?> = OrigemMural.entries.associateWith { o ->
        try {
            // Mural sem recados pode responder com o corpo vazio, que [request] trata como erro.
            val resposta = try { request(o.rota, o.params) } catch (e: IllegalStateException) {
                if (e.message.orEmpty().startsWith("SGE retornou resposta vazia")) "" else throw e
            }
            SgeMural.ler(resposta, o)
        } catch (e: SessaoExpirada) { throw e } catch (_: Exception) { null }
    }

    private fun horarioHtml(): String {
        val resposta = horarioResposta()
        val json = runCatching { JSONObject(resposta) }.getOrNull()
        return json?.optString("html")?.takeIf { it.isNotBlank() }
            ?: json?.optString("data")?.takeIf { it.isNotBlank() } ?: resposta
    }

    fun professoresDaEscola(): List<DocenteRef> = SgeDocentesParsing.professores(horarioHtml()).also {
        check(it.isNotEmpty()) { "O SGE não retornou a lista de professores do perfil Unidade escolar." }
    }

    fun vinculosDocente(professor: DocenteRef, turmas: List<Pair<String, String>>): List<VinculoDocente> =
        analisarVinculosDocente(professor, turmas).vinculos

    fun analisarVinculosDocente(professor: DocenteRef, turmas: List<Pair<String, String>>): ResultadoVinculosDocente {
        val form = horarioHtml()
        val doc = Jsoup.parse(form)
        val escola = doc.selectFirst("#EscolaId")?.let { el ->
            el.attr("value").ifBlank { el.selectFirst("option[selected]")?.attr("value").orEmpty() }
        }.orEmpty()
        val json = JSONObject(request("/HorarioDeAulaDoProfessor/QuadroHorarioProfessor", mapOf(
            "dataReferencia" to LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/uuuu")),
            "tipo" to SgeDocentesParsing.tipoHorario(form), "colaboradorId" to professor.id,
            "escolaId" to escola, "turno" to "", "somenteConflitos" to "false")))
        return SgeDocentesParsing.analisarVinculos(json.getString("html"), professor, turmas)
    }

    fun turmas(incluir: Set<String> = emptySet()): List<TurmaMonitorada> {
        val home = Jsoup.parse(request("/", ajax = false))
        // O SGE carrega esta tela em #content por AJAX. O GET direto da rota
        // retorna a página de entrada sem o formulário/identidade do professor.
        // The portal loads this route with jQuery .load(), which normally
        // returns a raw HTML fragment. Some deployments wrap fragments in JSON.
        val horarioResposta = horarioResposta()
        val horarioJson = runCatching { JSONObject(horarioResposta) }.getOrNull()
        val horarioHtml = horarioJson?.optString("html")?.takeIf { it.isNotBlank() }
            ?: horarioJson?.optString("data")?.takeIf { it.isNotBlank() }
            ?: horarioResposta
        val horario = Jsoup.parse(horarioHtml)
        check(horario.selectFirst("#idProfessor") != null || horario.selectFirst("#ProfessorId") != null) {
            "A página de horário não retornou o formulário esperado (resposta AJAX do SGE)."
        }
        val professor = horario.selectFirst("#idProfessor")?.let { it.attr("value").ifBlank { it.attr("data-id") } }
            ?.takeIf { it.isNotBlank() }
            ?: horario.selectFirst("#ProfessorId")?.let { el ->
                el.attr("value").ifBlank { el.selectFirst("option[selected]")?.attr("value")
                ?: el.selectFirst("option[value]:not([value=''])")?.attr("value") ?: "" }
            }?.takeIf { it.isNotBlank() }
            ?: horario.select("[name='colaboradorId'], [name='ColaboradorId']").firstOrNull()?.attr("value")
                ?.takeIf { it.isNotBlank() }
            ?: error("O SGE não informou o identificador do professor no horário.")
        val tipo = horario.selectFirst("#Tipo")?.let { el ->
            el.attr("value").ifBlank { el.selectFirst("option[selected]")?.attr("value")
                ?: el.selectFirst("option[value]:not([value=''])")?.attr("value") ?: "" }
        }?.takeIf { it.isNotBlank() }
            ?: horario.select("[name='Tipo'] option[selected]").firstOrNull()?.attr("value")?.takeIf { it.isNotBlank() }
            ?: error("O SGE não informou o tipo de horário selecionado.")
        val json = JSONObject(request("/HorarioDeAulaDoProfessor/QuadroHorarioProfessor", mapOf(
            "dataReferencia" to LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/uuuu")),
            "tipo" to tipo, "colaboradorId" to professor, "escolaId" to "", "turno" to "", "somenteConflitos" to "false")))
        val doc = Jsoup.parse(json.getString("html"))
        quadroHorario = runCatching { SgeComplementos.quadroHorario(json.getString("html")) }.getOrDefault(emptyList())
        fun norm(x: String) = x.replace('\u00a0', ' ').trim().replace(Regex("\\s+"), " ").lowercase()
        data class Op(val valor: String, val desc: String, val escola: String, val tipo: String)
        val doHtml = home.select("#TurmaContextoId option").asSequence().filter { it.attr("value").isNotBlank() }.map {
            Op(it.attr("value"), norm(it.attr("data-turmadescricao").ifBlank { it.text() }),
                it.attr("data-escoladescricao"), it.attr("data-tipodaturmaenum"))
        }.toList()
        // A lista de turmas pode ser montada por JavaScript; nesse caso o app a lê do WebView logado.
        val doApp = if (doHtml.isNotEmpty()) emptyList() else runCatching {
            val a = JSONArray(contextoSalvo ?: "[]")
            (0 until a.length()).map { i -> val o = a.getJSONObject(i); Op(o.getString("v"), norm(o.getString("d")), o.optString("e"), o.optString("t")) }
        }.getOrDefault(emptyList())
        val opcoes = doHtml.ifEmpty { doApp }
        historico.add("Turmas disponíveis: html=${doHtml.size}, lidas do WebView=${doApp.size}; amostra: " +
            opcoes.take(5).joinToString(" ") { "[v=${it.valor} t=${it.tipo} d=${it.desc.take(25)}]" })
        check(opcoes.isNotEmpty()) {
            "O SGE não listou as turmas na página inicial. Abra a aba SGE Web, espere a página inicial carregar e toque em Sincronizar agora."
        }
        val nomesQuadro = doc.select("tr").mapNotNull { row ->
            val c = row.select("td"); if (c.size == 3 && c[0].text().contains("às")) c[2].text().trim() else null
        }.distinct()
        historico.add("Turmas no quadro de horário: " + nomesQuadro.joinToString(" | "))
        val found = doc.select("tr").mapNotNull { row ->
            val cells = row.select("td")
            if (cells.size != 3 || !cells[0].text().contains("às")) null else {
                val nome = cells[2].text().trim()
                val alvo = norm(nome)
                val exatas = opcoes.filter { it.desc == alvo }
                val matches = exatas.ifEmpty { opcoes.filter { it.desc.isNotEmpty() && (it.desc.startsWith(alvo) || alvo.startsWith(it.desc)) } }
                // Categoria pelo nome: 1–2 dígitos = Escolarização; 3 = Diversificada; 4 = AEE.
                val categoria = categoriaTurma(nome)
                val escolarizacao = matches.filter { it.tipo == "0" || it.tipo.isBlank() }
                // Padrão: só Escolarização. Diversificada e AEE entram só quando o usuário ativa a categoria em Ajustes.
                val escolhidas = when {
                    categoria == "ESCOLARIZACAO" -> escolarizacao
                    categoria in incluir -> matches
                    else -> emptyList()
                }
                if (matches.isEmpty()) {
                    throw IllegalStateException("Turma \"$nome\" do quadro não encontrada na lista de turmas do SGE")
                } else if (escolhidas.isEmpty()) {
                    historico.add("Turma ignorada (tipo não suportado): " + matches.joinToString { "tipo=" + it.tipo })
                    null
                } else {
                    val ids = escolhidas.map { it.valor.substringBefore('_') }.distinct()
                    check(ids.size == 1) { "Identificação ambígua da turma $nome: " + escolhidas.joinToString { "valor=" + it.valor } }
                    TurmaMonitorada(ids.single(), nome, escolhidas.first().escola, cells[1].text().trim(), escolhidas.first().tipo)
                }
            }
        }.distinct()
        check(found.isNotEmpty()) { "Horário sem turmas para a data de referência" }
        return found.sortedWith(compareBy({ it.escola }, { it.nome }, { it.disciplina }))
    }
    /** GradeEscolarId do componente da turma, ou null se o SGE não informar. Reaproveita o cache das consultas. */
    fun gradeEscolar(t: TurmaMonitorada): String? = try { grade(t) } catch (e: SessaoExpirada) { throw e } catch (_: Exception) { null }

    private fun grade(t: TurmaMonitorada): String = cachePorChave(grades, "grade", t.id + "/" + t.disciplina) {
        val a = gradesDe(t.id)
        (0 until a.length()).map { a.getJSONObject(it) }.singleOrNull {
            it.optString("Descricao").equals(t.disciplina, true)
        }?.get("Codigo")?.toString() ?: error("Componente não identificado")
    }
    private fun consulta(block: () -> ResultadoModulo): ResultadoModulo = try { block() }
        catch (e: SessaoExpirada) { throw e }
        catch (e: Exception) {
            val causa = e.message?.replace(Regex("\\s+"), " ")?.take(180) ?: e.javaClass.simpleName
            ResultadoModulo(detalhe = "Não verificado: $causa")
        }

    fun conteudos(t: TurmaMonitorada): ResultadoModulo = consulta {
        val j = JSONObject(request("/Conteudo/CarregarDadosConteudoAplicado", mapOf(
            "TurmaId" to t.id, "TipoDeTurma" to "0", "GradeEscolarId" to grade(t),
            "StatusConteudoAplicado" to "", "DataInicio" to "", "DataFinal" to "")))
        val html = j.getString("html")
        conteudosHtml[t.id + "/" + t.disciplina] = html
        SgeParsing.conteudos(html, t.disciplina, LocalDate.now(), janelaDoFiltro(t.id))
    }
    fun frequencia(t: TurmaMonitorada): ResultadoModulo = consulta {
        val j = periodoLetivoDe(t.id)
        val format = DateTimeFormatter.ofPattern("dd/MM/uuuu")
        val inicio = LocalDate.parse(j.getString("dataInicio"), format)
        val fim = minOf(LocalDate.now(), LocalDate.parse(j.getString("dataFim"), format))
        if (fim < inicio) return@consulta ResultadoModulo(0, "Período letivo ainda não iniciado.", coberturaCompleta = true)
        // Recorte pelo bimestre escolhido (ou o atual): consulta só o intervalo dele.
        val janela = janelaDoFiltro(t.id)
        val ini = janela?.let { maxOf(it.first, inicio) } ?: inicio
        val fimJanela = janela?.let { minOf(it.second, fim) } ?: fim
        if (fimJanela < ini) return@consulta ResultadoModulo(0, "Ainda não há aulas neste bimestre até hoje.", coberturaCompleta = true)
        val response = JSONObject(request("/NotasFaltas/ListarFrequencia", mapOf(
            "turmaId" to t.id, "gradeEscolarId" to grade(t), "bimestre" to "", "mes" to "",
            "dataInicial" to ini.format(format), "dataFinal" to fimJanela.format(format), "frequenciaNaoConcluida" to "true"), true))
        val htmlFreq = response.optString("html")
        if (htmlFreq.isBlank()) {
            // Sem tabela: o SGE pode estar informando que não há registros, ou uma falha.
            val msg = listOf("mensagem", "Mensagem", "message", "erro").firstNotNullOfOrNull { k ->
                response.optString(k).takeIf { it.isNotBlank() }
            }
            val vazio = msg != null && Regex("nenhum|não há|nao ha|sem registro|não encontr|não (foram|foi) encontr", RegexOption.IGNORE_CASE).containsMatchIn(msg)
            if (vazio) return@consulta ResultadoModulo(0, "O SGE informou: ${msg!!.take(120)}", coberturaCompleta = true,
                datas = DatasModulo(ini, fimJanela))
            error("O SGE respondeu sem a tabela de frequência (campos: ${response.keys().asSequence().joinToString(",")}" +
                (msg?.let { "; mensagem: ${it.take(120)}" } ?: "") + ")")
        }
        frequenciaHtml[t.id] = htmlFreq
        SgeParsing.frequencia(htmlFreq, fimJanela, ini)
    }

    /**
     * Lista de estudantes da turma (para a chamada offline). Usa o Diário de Classe já lido na sincronização;
     * se ele não trouxer células (nada pendente), consulta os últimos 30 dias sem o filtro. Só leitura.
     */
    /** Só o que já veio na sincronização (nenhuma consulta nova). */
    fun alunosDoCache(t: TurmaMonitorada): List<AlunoDaTurma> = frequenciaHtml[t.id]?.let { SgeParsing.alunos(it) }.orEmpty()

    fun alunosDaTurma(t: TurmaMonitorada): List<AlunoDaTurma> {
        frequenciaHtml[t.id]?.let { SgeParsing.alunos(it) }?.takeIf { it.isNotEmpty() }?.let { return it }
        val format = DateTimeFormatter.ofPattern("dd/MM/uuuu")
        val fim = LocalDate.now()
        val r = JSONObject(request("/NotasFaltas/ListarFrequencia", mapOf(
            "turmaId" to t.id, "gradeEscolarId" to grade(t), "bimestre" to "", "mes" to "",
            "dataInicial" to fim.minusDays(30).format(format), "dataFinal" to fim.format(format), "frequenciaNaoConcluida" to "false"), true))
        return SgeParsing.alunos(r.optString("html"))
    }
    /**
     * [referencia] só vem da coordenação, para quem nunca cadastrou o tipo: a periodicidade de um colega da mesma área
     * (ou a bimestral) substitui a que o SGE ainda não tem, e o detalhe começa com "Estimado · base: …".
     */
    fun planos(t: TurmaMonitorada, tipoNome: String, referencia: ReferenciaPeriodicidade? = null): ResultadoModulo = consulta {
        // Projeto integrador: o Plano de aula (no SGE, o de eletiva semestral) não é cobrado; só o Plano de curso.
        if (tipoNome.startsWith("PLANO DE AULA", true) && SgeAreas.ehProjetoIntegrador(t.disciplina))
            return@consulta ResultadoModulo(0, "Projeto integrador: só o Plano de curso é cobrado.", coberturaCompleta = true)
        val page = Jsoup.parse(paginaPlanejamentoDe(t.id))
        val opcoesTipo = page.select("#TipoDeRegistroPedagogicoId option")
        // Nome exato primeiro; depois prefixo (o SGE mostra "PEI - Plano de Ensino Individualizado").
        val tipo = (opcoesTipo.singleOrNull { it.text().trim().equals(tipoNome, true) }
            ?: opcoesTipo.singleOrNull { it.text().trim().startsWith(tipoNome, true) })?.attr("value") ?: return@consulta ResultadoModulo(null, "Tipo de planejamento não encontrado no seletor do SGE: $tipoNome. Confira a turma e o diagnóstico.", coberturaCompleta = false)
        val response = JSONObject(request("/PlanejamentoTurma/PartialPlanejamentos", mapOf(
            "TurmaId" to t.id, "TipoDeRegistroPedagogicoId" to tipo, "GradeEscolarId" to grade(t),
            "AtividadeDeAEEId" to "", "ModuloUnidadeCurricularId" to "", "Situacao" to "", "Periodos" to "[]")))
        val html = response.getString("html")
        val existentes = SgeParsing.planos(html)
        // Referência só para quem não tem nenhum registro deste tipo (nunca cadastrou).
        val emprestada = referencia?.takeIf { existentes.quantidade == 0 && existentes.aguardando == 0 && existentes.aprovados == 0 }
        try {
            val c = ausentes(t, tipo, Jsoup.parse(html), emprestada)
            val (cobertura, semDatas) = c.ausentes to c.semDatas
            c.codigo?.let { codigosPeriodicidade[chaveVinculo(t.id, t.disciplina) + "|" + tipoNome] = it }
            val periodicidade = c.periodicidade?.takeIf { !c.usouReferencia }?.also {
                periodicidades.computeIfAbsent(t.id + "/" + t.disciplina) { ConcurrentHashMap() }[tipoNome] = it
            }
            val estimado = if (c.usouReferencia) "${SgeAreas.PREFIXO_ESTIMADO}${c.base ?: emprestada!!.base} (nenhum cadastro ainda; periodicidade ${c.periodicidade ?: "de referência"}). " else ""
            existentes.copy(quantidade = existentes.quantidade!! + cobertura,
                detalhe = estimado + (periodicidade?.let { "Periodicidade no SGE: $it. " } ?: "") + "$cobertura documentos ausentes; ${existentes.quantidade} não enviados/reprovados; " +
                    (c.avisoCursando?.let { "$it " } ?: "") +
                    "${existentes.aguardando} aguardando avaliação; ${existentes.aprovados} aprovados. " +
                    (if (semDatas.isEmpty()) "Cobertura dos períodos iniciados, conforme configuração e elegibilidade do SGE."
                     else "Períodos sem datas identificadas e não contados: ${semDatas.take(4).joinToString(", ")}. Valor parcial."),
                coberturaCompleta = semDatas.isEmpty())
        } catch (e: SessaoExpirada) { throw e }
        catch (e: Exception) {
            val causa = e.message?.replace(Regex("\\s+"), " ")?.take(150) ?: e.javaClass.simpleName
            existentes.copy(detalhe = existentes.detalhe + " Cobertura não verificada: $causa")
        }
    }

    private class Cobertura(val ausentes: Int, val semDatas: List<String>, val codigo: String?, val usouReferencia: Boolean, val avisoCursando: String?, val base: String? = null, val periodicidade: String? = null)

    /** Estudantes do Diário de Classe da turma (uma leitura por turma), para o PEI contar só quem está cursando. */
    private fun alunosParaPei(t: TurmaMonitorada): List<AlunoDaTurma> = cachePorChave(alunosPei, "pei", t.id) {
        try { alunosDaTurma(t) } catch (e: SessaoExpirada) { throw e } catch (_: Exception) { emptyList() }
    }

    private fun ausentes(t: TurmaMonitorada, tipo: String, lista: Document, referencia: ReferenciaPeriodicidade? = null): Cobertura {
        val gradeId = grade(t)
        val form = Jsoup.parse(request("/PlanejamentoTurma/Editar/0", mapOf(
            "tipoDeTurma" to "0", "tipoDeRegistroPedagogicoId" to tipo, "gradeEscolarId" to gradeId, "turmaId" to t.id)))
        val configuracao = JSONObject(request("/PlanejamentoTurma/CarregarConfiguracoes", mapOf(
            "gradeEscolarId" to gradeId, "turmaId" to t.id, "tipoDeRegistroPedagogicoId" to tipo, "componentesAssociados" to "[]")))
        val definida = configuracao.has("exibirPeriodicidade") && !configuracao.getBoolean("exibirPeriodicidade")
        check(definida || referencia != null) { "A periodicidade precisa ser definida pelo professor" }
        val periodicidade: String
        var periodos: JSONArray
        var baseUsada = referencia?.base
        if (definida) {
            periodicidade = form.selectFirst("#TipoPeriodicidade")?.attr("value")
                ?.takeIf { it.isNotBlank() } ?: error("Periodicidade não identificada")
            periodos = JSONObject(request("/PlanejamentoTurma/CarreguePeriodos", mapOf(
                "GradeEscolarId" to gradeId, "Periodicidade" to "", "TurmaId" to t.id, "TipoDeRegistroPedagogicoId" to tipo))).getJSONArray("periodos")
        } else {
            // Periodicidade emprestada: a do colega da mesma área, ou a padrão (bimestral; semestral no PEI), do próprio seletor do SGE.
            fun carregar(codigo: String) = if (codigo.isBlank()) JSONArray() else JSONObject(request("/PlanejamentoTurma/CarreguePeriodos", mapOf(
                "GradeEscolarId" to gradeId, "Periodicidade" to codigo, "TurmaId" to t.id, "TipoDeRegistroPedagogicoId" to tipo))).optJSONArray("periodos") ?: JSONArray()
            var codigoUsado = referencia!!.codigo ?: SgeParsing.codigoPeriodicidade(form, referencia.base).orEmpty()
            periodos = carregar(codigoUsado)
            if (periodos.length() == 0 && referencia.codigo != null) {
                // O código do colega não serviu para esta turma/componente: vale a periodicidade padrão do seletor do SGE.
                val padrao = if (form.selectFirst("#AlunosTurmaId") != null) SgeAreas.SEMESTRAL else SgeAreas.BIMESTRAL
                codigoUsado = SgeParsing.codigoPeriodicidade(form, padrao).orEmpty()
                periodos = carregar(codigoUsado)
                if (periodos.length() > 0) baseUsada = padrao
            }
            periodicidade = codigoUsado
            if (periodos.length() == 0 && referencia.base == SgeAreas.BIMESTRAL && form.selectFirst("#AlunosTurmaId") == null)
                periodos = JSONArray((1..4).map { JSONObject().put("Codigo", "bimestre-$it").put("Descricao", "${it}º Bimestre") }) // sem código no SGE: os 4 bimestres
            check(periodos.length() > 0) { "O SGE não devolveu os períodos da periodicidade de referência" }
        }
        val periodicidadeDesc = SgeComplementos.periodicidade((0 until periodos.length()).map { periodos.getJSONObject(it).optString("Descricao") })
        val calendario = Jsoup.parse(conteudosHtml[t.id + "/" + t.disciplina] ?: error("Calendário de aulas não verificado"))
        val mesesComAula = SgeParsing.mesesComAula(calendario)
        val limites = periodoLetivoDe(t.id)
        val formato = DateTimeFormatter.ofPattern("dd/MM/uuuu")
        val inicioLetivo = LocalDate.parse(limites.getString("dataInicio"), formato)
        val fimLetivo = LocalDate.parse(limites.getString("dataFim"), formato)
        val hoje = LocalDate.now()
        val tabela = lista.selectFirst("#tabela_planejamentos") ?: error("Listagem ausente")
        val headers = tabela.select("thead th").map { it.text().trim() }
        val indicePeriodo = headers.indexOfFirst { it.equals("Período", true) }
        check(indicePeriodo >= 0)
        val periodosExistentes = tabela.select("tbody tr").mapNotNull {
            it.select("td").getOrNull(indicePeriodo)?.text()?.trim()?.lowercase()
        }.toSet()
        val pei = form.selectFirst("#AlunosTurmaId") != null
        // Read existing PEI assignments once, to avoid counting a student already covered.
        val atribuicoes = mutableMapOf<String, MutableSet<String>>()
        // A lista já traz "Estudante (s)" e "Período": serve quando a tela de edição não mostra os vínculos.
        val nomesPorPeriodo = mutableMapOf<String, MutableSet<String>>()
        val indiceEstudante = headers.indexOfFirst { it.lowercase().startsWith("estudante") }
        val daLista = tabela.select("tbody tr").mapNotNull { tr ->
            val id = tr.selectFirst(".checkbox_item[data-id]")?.attr("data-id")
                ?: Regex("carregarPaginaEditarPlanejamento\\((\\d+)\\)").find(tr.html())?.groupValues?.get(1) ?: return@mapNotNull null
            val tds = tr.select("td")
            val celula = tds.getOrNull(indiceEstudante)
            val nomes = when {
                celula == null -> emptyList()
                celula.select("br").isNotEmpty() -> celula.html().split(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)).map { Jsoup.parse(it).text() }
                else -> celula.text().split(Regex("\\s*[,;]\\s*"))
            }.map { normalizarSge(it) }.filter { it.isNotBlank() }
            id to (nomes to (tds.getOrNull(indicePeriodo)?.text()?.trim() ?: ""))
        }.toMap()
        if (pei) {
            val ids = tabela.select(".checkbox_item[data-id]").map { it.attr("data-id") }.distinct()
            val editLinks = tabela.select("[onclick]").mapNotNull {
                Regex("carregarPaginaEditarPlanejamento\\((\\d+)\\)").find(it.attr("onclick"))?.groupValues?.get(1)
            }.distinct()
            for (id in (ids + editLinks).distinct()) {
                val registro = Jsoup.parse(request("/PlanejamentoTurma/Editar", mapOf("id" to id, "acessoPelaTurma" to "true", "tipoDeTurma" to "0")))
                val alunos = registro.select("#AlunosTurmaId option[selected]").map { it.attr("value") }.filter { it.isNotBlank() }
                val periods = registro.select("#Periodo option[selected]").map { it.attr("value") }.ifEmpty {
                    registro.select("input#Periodo[value]").map { it.attr("value") }.filter { it.isNotBlank() }
                }
                if (alunos.isNotEmpty() && periods.isNotEmpty()) {
                    for (p in periods) atribuicoes.getOrPut(p) { mutableSetOf() }.addAll(alunos)
                    continue
                }
                val (nomes, periodoTexto) = daLista[id] ?: (emptyList<String>() to "")
                val codigosPeriodo = (0 until periodos.length()).map { periodos.getJSONObject(it) }
                    .filter { normalizarSge(it.getString("Descricao")) == normalizarSge(periodoTexto) }.map { it.get("Codigo").toString() }
                check(nomes.isNotEmpty() && codigosPeriodo.isNotEmpty()) { "Vínculos do PEI não identificados" }
                for (p in codigosPeriodo) nomesPorPeriodo.getOrPut(p) { mutableSetOf() }.addAll(nomes)
            }
        }
        var ausentes = 0
        var avisoCursando: String? = null
        val semDatas = mutableListOf<String>()
        for (i in 0 until periodos.length()) {
            val periodo = periodos.getJSONObject(i)
            val codigo = periodo.get("Codigo").toString()
            val descricao = periodo.getString("Descricao")
            val janela = SgeParsing.janelaOuNull(descricao, codigo, inicioLetivo.year) ?: janelaBimestre(descricao, t.id)
            if (janela == null) { semDatas.add("${descricao.trim().take(30)} (cód. $codigo)"); continue }
            if (janela.first.isAfter(hoje) || janela.first.isAfter(fimLetivo) || janela.second.isBefore(inicioLetivo)) continue
            val temAula = mesesComAula.any { month -> month >= YearMonth.from(janela.first) &&
                month <= YearMonth.from(janela.second) && month <= YearMonth.from(hoje) }
            if (!temAula) continue
            if (!pei) {
                if (descricao.trim().lowercase() !in periodosExistentes) ausentes++
            } else {
                val elegiveis = JSONObject(request("/PlanejamentoTurma/ObtenhaAlunosElegiveis", mapOf(
                    "planejamentoId" to "0", "turmaId" to t.id, "tipoDeRegistroPedagogicoId" to tipo,
                    "gradeEscolarId" to gradeId, "periodicidade" to periodicidade, "periodos" to codigo))).getJSONArray("alunos")
                fun campo(a: JSONObject, re: Regex) = a.keys().asSequence().firstOrNull { k -> re.containsMatchIn(k) && a.opt(k) is String }?.let { a.getString(it) }
                val lidos = (0 until elegiveis.length()).map { elegiveis.getJSONObject(it) }.map { a ->
                    SgeAreas.Elegivel(a.get("Codigo").toString(), campo(a, Regex("situa|status", RegexOption.IGNORE_CASE)), campo(a, Regex("nome|name", RegexOption.IGNORE_CASE)))
                }
                // Só estudantes cursando (Diário de Classe, "somente ativos"): transferidos e quem não aparece não contam.
                val diario = alunosParaPei(t)
                val filtro = SgeAreas.filtrarCursando(lidos, diario, atribuicoes.values.flatten(), formatoPeiConfirmado)
                if (filtro.formatoConfirmado) formatoPeiConfirmado = true
                val (alunos, conferido) = filtro.codigos to filtro.conferido
                if (!conferido && lidos.isNotEmpty()) avisoCursando = "Situação dos estudantes não conferida no Diário de Classe: PEIs contados sem o filtro de cursando."
                val nomeDe = SgeAreas.nomesDosElegiveis(lidos, diario)
                val nomesCobertos = nomesPorPeriodo[codigo] ?: emptySet()
                ausentes += (alunos - (atribuicoes[codigo] ?: emptySet())).count { nomeDe[it] !in nomesCobertos }
            }
        }
        if (semDatas.isNotEmpty()) adicionarHistorico("Períodos sem datas (${t.disciplina}): " + semDatas.joinToString(" | "))
        return Cobertura(ausentes, semDatas, periodicidade.takeIf { definida }, !definida, avisoCursando, baseUsada.takeIf { !definida }, periodicidadeDesc)
    }
    @Volatile private var bimestreZero: Boolean? = null
    /** 0 = bimestre atual (pela data de hoje); 1 a 4 = bimestre escolhido pelo usuário. */
    @Volatile var bimestreFiltro: Int = 0
    private val janelasBim = ConcurrentHashMap<String, java.util.Optional<Pair<LocalDate, LocalDate>>>()
    private fun detectarBimestreZero(turmaId: String): Boolean {
        bimestreZero?.let { return it }
        return synchronized(bimestreLock) {
            bimestreZero ?: run {
                val r = janelaDoBimestre("0", turmaId)
                if (r != null) janelasBim["$turmaId|1"] = java.util.Optional.of(r)
                (r != null).also { bimestreZero = it }
            }
        }
    }
    private fun janelaBimestreCache(turmaId: String, n: Int, zero: Boolean): Pair<LocalDate, LocalDate>? {
        val chave = "$turmaId|$n"
        janelasBim[chave]?.let { return it.orElse(null) }
        val trava = chavesLock.computeIfAbsent("bim|$chave") { Any() }
        return synchronized(trava) {
            janelasBim[chave]?.orElse(null) ?: janelaDoBimestre((if (zero) n - 1 else n).toString(), turmaId).also {
                janelasBim[chave] = java.util.Optional.ofNullable(it)
            }
        }
    }
    /** Datas do bimestre do filtro, lidas do próprio SGE. Null = sem recorte (ano inteiro). */
    fun janelaDoFiltro(turmaId: String): Pair<LocalDate, LocalDate>? {
        if (bimestreFiltro == 5) return null
        val hoje = LocalDate.now()
        val zero = detectarBimestreZero(turmaId)
        if (bimestreFiltro in 1..4) return janelaBimestreCache(turmaId, bimestreFiltro, zero) ?: error("Não encontrei as datas do ${bimestreFiltro}º bimestre no SGE")
        return (1..4).asSequence().map { janelaBimestreCache(turmaId, it, zero) }.firstOrNull { it != null && !hoje.isBefore(it.first) && !hoje.isAfter(it.second) }
    }
    private fun janelaDoBimestre(param: String, turmaId: String): Pair<LocalDate, LocalDate>? = runCatching {
        val j = JSONObject(request("/NotasFaltas/ObtenhaInicioFimParametros", mapOf("turmaId" to turmaId, "bimestre" to param, "mes" to "")))
        val f = DateTimeFormatter.ofPattern("dd/MM/uuuu")
        val a = LocalDate.parse(j.getString("dataInicio"), f); val b = LocalDate.parse(j.getString("dataFim"), f)
        if (!b.isBefore(a) && java.time.temporal.ChronoUnit.DAYS.between(a, b) in 30..140) a to b else null
    }.getOrNull()
    /** "Primeiro Bimestre" ou "1º bimestre": pede ao próprio SGE as datas do bimestre (numeração detectada uma vez). */
    private fun janelaBimestre(descricao: String, turmaId: String): Pair<LocalDate, LocalDate>? {
        val n = SgeParsing.numeroBimestre(descricao) ?: return null
        if (n !in 1..4) return null
        return janelaBimestreCache(turmaId, n, detectarBimestreZero(turmaId))
    }
}

/** Estudante da turma como aparece no Diário de Classe. [id] é o AlunoTurmaId usado na Frequência Diária. */
data class AlunoDaTurma(val id: String, val numero: String, val nome: String, val cursando: Boolean)

object SgeParsing {
    /** Estudantes do Diário de Classe (#gridFrequencia), na ordem do SGE. */
    fun alunos(html: String): List<AlunoDaTurma> {
        if (html.isBlank()) return emptyList()
        val table = Jsoup.parse(html).selectFirst("#gridFrequencia") ?: return emptyList()
        val vistos = mutableSetOf<String>()
        return table.select("tbody tr").mapNotNull { tr ->
            val c = tr.selectFirst("td.cellFrequencia[data-alunoturmaid]") ?: return@mapNotNull null
            val id = c.attr("data-alunoturmaid").trim().takeIf { it.isNotEmpty() && vistos.add(it) } ?: return@mapNotNull null
            val nome = c.attr("data-aluno").trim().takeIf { n -> n.any { it.isLetter() } }
                ?: c.attr("title").substringAfter(" - ", "").trim().takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            val situacao = tr.selectFirst("td.statusaluno")?.text()?.trim().orEmpty()
            val numero = tr.select("td:not(.cellFrequencia)").firstOrNull { it.text().trim().matches(Regex("\\d{1,3}")) }?.text()?.trim()
            AlunoDaTurma(id, numero ?: "", nome, situacao.isBlank() || situacao.contains("cursando", true))
        }.mapIndexed { i, a -> if (a.numero.isEmpty()) a.copy(numero = (i + 1).toString()) else a }
    }

    private val dateRegex = Regex("\\d{2}/\\d{2}/\\d{4}")
    private val format = DateTimeFormatter.ofPattern("dd/MM/uuuu")
    private fun date(title: String) = LocalDate.parse(dateRegex.find(title)?.value ?: error("Data ausente"), format)
    private val meses = listOf("janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro")
    fun mesesComAula(doc: Document): Set<YearMonth> {
        val cells = doc.select(".calendario .semana [data-original-title], .calendario .semana [title]")
        check(cells.isNotEmpty()) { "Datas do calendário ausentes" }
        val ano = date(cells.first()!!.attr("data-original-title").ifBlank { cells.first()!!.attr("title") }).year
        val blocosMes = doc.select(".calendario .mes")
        check(blocosMes.isNotEmpty()) { "Meses do calendário ausentes" }
        val resultado = mutableSetOf<YearMonth>()
        for (month in blocosMes) {
            val numero = meses.indexOf(month.select(".mes-titulo").text().trim().lowercase()) + 1
            check(numero in 1..12) { "Mês do calendário não reconhecido" }
            val resumo = month.selectFirst(".mes-subtitulo")?.text()?.trim().orEmpty()
            val total = Regex("(\\d+)\\s+de\\s+(\\d+)\\s+registrados", RegexOption.IGNORE_CASE)
                .find(resumo)?.groupValues?.get(2)?.toIntOrNull()
            when {
                total != null -> if (total > 0) resultado += YearMonth.of(ano, numero)
                resumo.contains("nenhum registro a ser feito", ignoreCase = true) ||
                    resumo.contains("sem dias letivos", ignoreCase = true) -> Unit
                else -> error("Resumo mensal do calendário não reconhecido")
            }
        }
        return resultado
    }
    private val ordinais = mapOf("primeiro" to 1, "segundo" to 2, "terceiro" to 3, "quarto" to 4, "i" to 1, "ii" to 2, "iii" to 3, "iv" to 4)
    private val bimNumeroAntes = Regex("(?<![\\p{L}\\d])(\\d|primeiro|segundo|terceiro|quarto|iv|iii|ii|i)\\s*[º°ªo]?\\s*[-.]?\\s*(?:bimestre|bim)(?![\\p{L}])", RegexOption.IGNORE_CASE)
    private val bimNumeroDepois = Regex("(?<![\\p{L}])(?:bimestre|bim)\\.?\\s*[-:nº°.]*\\s*(\\d|primeiro|segundo|terceiro|quarto|iv|iii|ii|i)(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)
    /** Número (1 a 4) de um período descrito como "1º Bimestre", "Bimestre 1", "II Bim." etc.; null se não reconhecido. */
    fun numeroBimestre(descricao: String): Int? {
        val bruto = (bimNumeroAntes.find(descricao) ?: bimNumeroDepois.find(descricao))?.groupValues?.get(1)?.lowercase() ?: return null
        val n = bruto.toIntOrNull() ?: ordinais[bruto] ?: return null
        return n.takeIf { it in 1..4 }
    }
    private val abreviacoes = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")
    /** Identifica a janela de datas de um período do SGE; devolve null quando o formato não é reconhecido (nunca estima). */
    fun janelaOuNull(descricao: String, codigo: String, ano: Int): Pair<LocalDate, LocalDate>? {
        val texto = descricao.trim().lowercase()
        fun mesInteiro(y: Int, m: Int): Pair<LocalDate, LocalDate>? =
            runCatching { YearMonth.of(y, m).let { it.atDay(1) to it.atEndOfMonth() } }.getOrNull()
        val anoNoTexto = Regex("\\b(20\\d{2})\\b").find(texto)?.value?.toInt()
        val mes = meses.indexOfFirst { texto.startsWith(it) }.let { i -> if (i >= 0) i + 1 else abreviacoes.indexOfFirst { texto.startsWith(it) } + 1 }
        if (mes in 1..12) return mesInteiro(anoNoTexto ?: ano, mes)
        // "13ª Semana de 2026" (cód. 202613): semana ISO 8601 (segunda a domingo). Sem isso, o código 2026NN
        // das semanas 1 a 12 seria lido como mês e as semanas 13+ ficariam sem datas.
        Regex("(\\d{1,2})\\s*[ªº°a]?\\s*semana(?:\\s+de)?\\s*(20\\d{2})?").find(texto)?.let { s ->
            val semana = s.groupValues[1].toLong(); val anoSemana = s.groupValues[2].toIntOrNull() ?: anoNoTexto ?: ano
            return runCatching {
                val segunda = LocalDate.of(anoSemana, 1, 4).with(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR, semana)
                    .with(java.time.DayOfWeek.MONDAY)
                segunda to segunda.plusDays(6)
            }.getOrNull()
        }
        Regex("(1|2|primeiro|segundo)\\s*[º°o]?\\s*semestre").find(texto)?.let { s ->
            val primeiro = s.groupValues[1].let { it == "1" || it == "primeiro" }
            return if (primeiro) LocalDate.of(ano, 1, 1) to LocalDate.of(ano, 6, 30) else LocalDate.of(ano, 7, 1) to LocalDate.of(ano, 12, 31)
        }
        val completas = dateRegex.findAll(descricao).map { LocalDate.parse(it.value, format) }.toList()
        if (completas.size >= 2) return minOf(completas[0], completas[1]) to maxOf(completas[0], completas[1])
        if (completas.isEmpty()) {
            Regex("\\b(\\d{1,2})/(20\\d{2})\\b").find(descricao)?.let { return mesInteiro(it.groupValues[2].toInt(), it.groupValues[1].toInt()) }
            Regex("\\b(20\\d{2})-(\\d{2})\\b").find(descricao)?.let { return mesInteiro(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
            Regex("^(20\\d{2})(0[1-9]|1[0-2])$").find(codigo.trim())?.let { return mesInteiro(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
            val curtas = Regex("\\b(\\d{1,2})/(\\d{1,2})\\b").findAll(descricao).toList()
            if (curtas.size == 2) return runCatching {
                val a = LocalDate.of(ano, curtas[0].groupValues[2].toInt(), curtas[0].groupValues[1].toInt())
                var b = LocalDate.of(ano, curtas[1].groupValues[2].toInt(), curtas[1].groupValues[1].toInt())
                if (b.isBefore(a)) b = b.plusYears(1)
                a to b
            }.getOrNull()
        }
        return null
    }
    fun janela(descricao: String, codigo: String, ano: Int): Pair<LocalDate, LocalDate> =
        janelaOuNull(descricao, codigo, ano)
            ?: error("Datas do período $codigo não identificadas (descrição no SGE: \"${descricao.trim().take(40)}\")")
    private val curto = DateTimeFormatter.ofPattern("dd/MM")
    private fun listaDatas(l: List<LocalDate>) =
        if (l.isEmpty()) "." else ": " + l.take(15).joinToString(", ") { it.format(curto) } + if (l.size > 15) "…" else ""
    fun conteudos(html: String, disciplina: String, hojeReal: LocalDate, janela: Pair<LocalDate, LocalDate>? = null): ResultadoModulo {
        val hoje = janela?.let { minOf(it.second, hojeReal) } ?: hojeReal
        val desde = janela?.first ?: LocalDate.MIN
        val doc = Jsoup.parse(html)
        check(doc.select(".calendario .semana").isNotEmpty()) { "Calendário ausente" }
        val regs = registrosPorDia(doc)
        val pendentes = doc.select(".calendario .semana .vermelho").mapNotNull { day ->
            val d = date(day.attr("data-original-title").ifBlank { day.attr("title") })
            val popup = Jsoup.parse(day.attr("data-content"))
            check(popup.select("tr td:first-child").isNotEmpty()) { "Componente ausente no detalhe" }
            val linhas = popup.select("tr").asSequence()
                .filter { it.selectFirst("td")?.text()?.trim().equals(disciplina, true) }.toList()
            if (d.isAfter(hoje) || d.isBefore(desde) || linhas.isEmpty()) null else {
                // Só o botão "Adicionar" (+) do próprio SGE marca aula sem conteúdo. Antes, qualquer linha sem o
                // ícone de editar contava: com um login que só pode visualizar o conteúdo dos outros, aulas já
                // registradas viravam pendência (ex.: 73 em vez de 3 numa turma).
                if (linhas.indices.any { i -> pendente(linhas[i], i, d, disciplina, regs) }) d else null
            }
        }.distinct().sorted()
        val registradas = doc.select(".calendario .semana [data-content]").flatMap { day ->
            val titulo = day.attr("data-original-title").ifBlank { day.attr("title") }
            val d = runCatching { date(titulo) }.getOrNull()
            if (d == null || d.isBefore(desde) || d.isAfter(hoje)) return@flatMap emptyList()
            Jsoup.parse(day.attr("data-content")).select("tr").mapNotNull { linha ->
                if (!linha.selectFirst("td")?.text()?.trim().equals(disciplina, true) || !comConteudo(linha)) return@mapNotNull null
                d
            }
        }.distinct().sorted()
        return ResultadoModulo(pendentes.size,
            "Dias pendentes no mapa do SGE até ${hoje.format(format)}" + listaDatas(pendentes), coberturaCompleta = true,
            datas = DatasModulo(janela?.first, hoje, pendentes, registradas))
    }
    /** Linha do mapa com o botão "Adicionar" do SGE: aula sem conteúdo registrado. */
    fun semConteudo(tr: org.jsoup.nodes.Element) =
        tr.select("i.fa-plus-circle, i.fa-plus, [onclick*=AdicionarViaMapa], button[title=Adicionar]").isNotEmpty()

    /** Linha do mapa de aula com conteúdo (botão Visualizar/Editar, mesmo sem permissão de editar). */
    fun comConteudo(tr: org.jsoup.nodes.Element) = !semConteudo(tr) &&
        tr.select("i.fa-edit, i.fa-eye, i.fa-search, [onclick*=carregarPaginaEditarConteudo], [onclick*=Visualizar]").isNotEmpty()

    /**
     * Aula pendente? 1) botão Adicionar (+) = sim; 2) botão Visualizar/Editar = não; 3) linha sem botão (o login não
     * pode lançar nem editar): compara com a aba "Listagem de Registros" — a [i]-ésima aula do componente no dia
     * está pendente se o dia tem menos de i+1 registros desse componente.
     */
    fun pendente(tr: org.jsoup.nodes.Element, i: Int, d: LocalDate, disciplina: String, regs: Map<Pair<LocalDate, String>, Int>): Boolean = when {
        semConteudo(tr) -> true
        comConteudo(tr) -> false
        else -> (regs[d to normalizarSge(disciplina)] ?: 0) <= i
    }

    /** Posição da linha entre as aulas do mesmo componente no detalhe do dia (0 = primeira). */
    private fun indiceNoDia(tr: org.jsoup.nodes.Element): Int {
        val disc = tr.selectFirst("td")?.text()?.trim().orEmpty()
        return tr.previousElementSiblings().count { it.selectFirst("td")?.text()?.trim().equals(disc, true) }
    }

    /** Aba "Listagem de Registros": quantos conteúdos registrados por (dia, componente). */
    fun registrosPorDia(doc: org.jsoup.nodes.Document): Map<Pair<LocalDate, String>, Int> {
        val r = mutableMapOf<Pair<LocalDate, String>, Int>()
        doc.select("table tbody tr").filter { it.selectFirst("b.td-situacao") != null }.forEach { tr ->
            val d = dateRegex.find(tr.selectFirst("td")?.text().orEmpty())?.value?.let { LocalDate.parse(it, format) } ?: return@forEach
            val comp = Regex("componente curricular:\\s*(.+?)\\s*(objeto|unidade|habilidade|situacao|$)").find(normalizarSge(tr.text()))
                ?.groupValues?.get(1)?.trim() ?: return@forEach
            r[d to comp] = (r[d to comp] ?: 0) + 1
        }
        return r
    }

    fun pendenciasCoordenacao(html: String, hoje: LocalDate): List<PendenciaDia> {
        val doc = Jsoup.parse(html)
        check(doc.select(".calendario .semana").isNotEmpty()) { "Calendário ausente" }
        val regs = registrosPorDia(doc)
        return doc.select(".calendario .semana .vermelho").flatMap { day ->
            val d = date(day.attr("data-original-title").ifBlank { day.attr("title") })
            if (d.isAfter(hoje)) emptyList() else Jsoup.parse(day.attr("data-content")).select("tr").mapNotNull { tr ->
                val tds = tr.select("td")
                val disc = tds.firstOrNull()?.text()?.trim().orEmpty()
                if (disc.isNotEmpty() && pendente(tr, indiceNoDia(tr), d, disc, regs))
                    PendenciaDia(d.toString(), disc, tds.getOrNull(1)?.text()?.trim().orEmpty()) else null
            }
        }.distinct().sortedWith(compareBy({ it.data }, { it.hora }))
    }

    fun frequencia(html: String, ate: LocalDate, desde: LocalDate? = null): ResultadoModulo {
        val table = Jsoup.parse(html).selectFirst("#gridFrequencia") ?: error("Grade de frequência ausente")
        val todas = table.select("thead .cabecalhoMes").map { date(it.attr("title")) }
            .filter { !it.isAfter(ate) && (desde == null || !it.isBefore(desde)) }.distinct().sorted()
        // Dia cuja única célula sem marcação é de estudante que não está "Cursando" (transferido, remanejado):
        // não é pendência do professor. Sem as células com data-dia, mantém o cabeçalho como antes.
        val soTransferidos = diasSoTransferidos(table, todas.toSet())
        val dates = todas - soTransferidos
        val nota = if (soTransferidos.isEmpty()) "" else " (${soTransferidos.size} dia(s) desconsiderado(s): só estudantes que não estão cursando sem marcação)"
        return ResultadoModulo(dates.size,
            "Dias do filtro oficial Somente Frequência Não Concluída$nota até ${ate.format(format)}" + listaDatas(dates), coberturaCompleta = true,
            datas = DatasModulo(desde, ate, dates))
    }

    /** Datas em que as células vazias pertencem só a estudantes cuja situação não é "Cursando". */
    fun diasSoTransferidos(table: org.jsoup.nodes.Element, datas: Set<LocalDate>): Set<LocalDate> {
        val vazias = mutableMapOf<LocalDate, Pair<Int, Int>>() // data -> (cursando, outros)
        var comDia = false
        table.select("tbody tr").forEach { tr ->
            val situacao = tr.selectFirst("td.statusaluno")?.text()?.trim().orEmpty()
            val cursando = situacao.isBlank() || situacao.contains("cursando", true)
            tr.select("td.cellFrequencia").forEach { c ->
                val dia = dateRegex.find(c.attr("data-dia"))?.value ?: return@forEach
                comDia = true
                val marca = c.selectFirst("font")?.text()?.trim().orEmpty()
                if (marca.isNotEmpty()) return@forEach
                val d = LocalDate.parse(dia, format)
                val (a, b) = vazias[d] ?: (0 to 0)
                vazias[d] = if (cursando) (a + 1) to b else a to (b + 1)
            }
        }
        if (!comDia) return emptySet()
        return datas.filter { d -> vazias[d]?.let { it.first == 0 && it.second > 0 } == true }.toSet()
    }
    /** Código de uma periodicidade ("bimestral", "semestral"…) no seletor do formulário de planejamento (null sem a opção). */
    fun codigoPeriodicidade(form: Document, nome: String = "bimestral"): String? {
        val raiz = normalizarSge(nome).take(7)
        return form.select("select[id~=(?i)periodicidade] option, select[name~=(?i)periodicidade] option")
            .firstOrNull { normalizarSge(it.text()).contains(raiz) && it.attr("value").isNotBlank() }?.attr("value")?.trim()
    }
    fun codigoBimestral(form: Document): String? = codigoPeriodicidade(form, "bimestral")

    fun planos(html: String): ResultadoModulo {
        val table = Jsoup.parse(html).selectFirst("#tabela_planejamentos") ?: error("Grade de planos ausente")
        val i = table.select("thead th").indexOfFirst { it.text().trim().equals("Situação", true) }
        check(i >= 0)
        val statuses = table.select("tbody tr").mapNotNull { row ->
            val cells = row.select("td")
            if (cells.size <= i) null else cells[i].text().trim()
        }
        val known = setOf("Não Enviado", "Aguardando Avaliação", "Aprovado", "Reprovado")
        check(statuses.all { s -> known.any { it.equals(s, true) } }) { "Situação desconhecida" }
        val pending = statuses.count { it.equals("Não Enviado", true) || it.equals("Reprovado", true) }
        val waiting = statuses.count { it.equals("Aguardando Avaliação", true) }
        val approved = statuses.count { it.equals("Aprovado", true) }
        return ResultadoModulo(pending, "${statuses.size} registros: $waiting aguardando avaliação; $approved aprovados. " +
            "* Somente registros existentes; planos e PEIs ainda não criados precisam de conferência de cobertura.", waiting, approved)
    }
}

/** Bimestre escolhido no Ajustes: 0 = atual (padrão), 1 a 4 = bimestre específico. */
object SgeBimestre {
    const val CHAVE = "bimestre_filtro"
    fun ler(context: android.content.Context): Int =
        context.getSharedPreferences(SgePainelStore.PREFS_NAME, android.content.Context.MODE_PRIVATE).getInt(CHAVE, 0).coerceIn(0, 5)
    fun rotulo(valor: Int): String = when (valor) { in 1..4 -> "$valor° bimestre"; 5 -> "todos os bimestres"; else -> "bimestre atual" }
    fun salvar(context: android.content.Context, valor: Int) {
        context.getSharedPreferences(SgePainelStore.PREFS_NAME, android.content.Context.MODE_PRIVATE).edit().putInt(CHAVE, valor.coerceIn(0, 5)).apply()
    }
}

/** Categoria da turma pelo nome: 3 dígitos antes do ponto = diversificada; 4 = AEE; demais = escolarização. */
fun categoriaTurma(nome: String): String {
    val digitos = Regex("^(\\d+)\\.").find(nome.trim())?.groupValues?.get(1)?.length ?: 0
    return when (digitos) { 3 -> "DIVERSIFICADA"; 4 -> "AEE"; else -> "ESCOLARIZACAO" }
}

/** Categorias incluídas na busca de turmas. Padrão: nenhuma (só Escolarização). */
object SgeEscopo {
    const val CHAVE_DIVERSIFICADA = "incluir_diversificada"
    const val CHAVE_AEE = "incluir_aee"
    private fun prefs(context: android.content.Context) =
        context.getSharedPreferences(SgePainelStore.PREFS_NAME, android.content.Context.MODE_PRIVATE)
    fun incluidas(context: android.content.Context): Set<String> = buildSet {
        if (prefs(context).getBoolean(CHAVE_DIVERSIFICADA, false)) add("DIVERSIFICADA")
        if (prefs(context).getBoolean(CHAVE_AEE, false)) add("AEE")
    }
    fun ativa(context: android.content.Context, categoria: String): Boolean = categoria in incluidas(context)
    /** Grupo sem as turmas fora do escopo permitido (usado em PDF e lote, para compartilhar). */
    fun filtrarGrupo(context: android.content.Context, g: GrupoPendencias): GrupoPendencias =
        g.copy(resultados = g.resultados.filter { permitida(context, it.turma.nome) })

    /** Turma pelo nome: entra nas listas de coordenação e de vínculos só se a categoria estiver permitida. */
    fun permitida(context: android.content.Context, nome: String): Boolean {
        val c = categoriaTurma(nome)
        return c == "ESCOLARIZACAO" || c in incluidas(context)
    }
    /**
     * Projeto Integrador fica oculto por padrão: na maioria das turmas ninguém lança chamada nem conteúdo nele,
     * e ele inflava as pendências de quem aparece vinculado. Liga em Ajustes > Turmas e bimestre.
     */
    const val CHAVE_PROJETO_INTEGRADOR = "incluir_projeto_integrador"
    fun ehProjetoIntegrador(disciplina: String) = normalizarSge(disciplina).startsWith("projeto integrador")
    fun incluiProjetoIntegrador(context: android.content.Context) = prefs(context).getBoolean(CHAVE_PROJETO_INTEGRADOR, false)
    fun salvarProjetoIntegrador(context: android.content.Context, valor: Boolean) =
        prefs(context).edit().putBoolean(CHAVE_PROJETO_INTEGRADOR, valor).apply()
    /** Componente entra nas consultas e no painel? */
    fun componentePermitido(context: android.content.Context, disciplina: String) =
        !ehProjetoIntegrador(disciplina) || incluiProjetoIntegrador(context)

    fun salvar(context: android.content.Context, categoria: String, valor: Boolean) {
        val chave = if (categoria == "AEE") CHAVE_AEE else CHAVE_DIVERSIFICADA
        prefs(context).edit().putBoolean(chave, valor).apply()
    }
}
