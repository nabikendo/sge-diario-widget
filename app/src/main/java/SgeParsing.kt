package br.to.seduc.sgediariowidget.data

import org.jsoup.Jsoup
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.YearMonth
import org.jsoup.nodes.Document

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

