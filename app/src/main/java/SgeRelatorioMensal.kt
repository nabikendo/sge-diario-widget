package br.to.seduc.sgediariowidget.data

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** O que a tela pede: os resultados já filtrados e o mês escolhido. */
data class PedidoMensal(val resultados: List<ResultadoTurma>, val professor: String, val mes: YearMonth,
    val escola: String, val responsavel: String, val recorte: String)

/** Dias pendentes no mês. [dias] nulo = a consulta não alcançou o mês (não verificado, nunca zero). */
data class ContagemMes(val dias: List<LocalDate>?, val de: LocalDate? = null, val ate: LocalDate? = null) {
    val lido get() = dias != null
    val total get() = dias?.size ?: 0
    val janela get() = if (de != null && ate != null) de to ate else null
}

data class LinhaMensal(val chave: String, val turma: String, val componente: String, val conteudo: ContagemMes, val frequencia: ContagemMes,
    val planos: List<String>, val totalPlanos: Int, val notas: List<String>, val totalNotas: Int) {
    val noMes get() = conteudo.total + frequencia.total
    val pendente get() = noMes + totalPlanos + totalNotas > 0
}

data class ProfessorMensal(val nome: String, val identificado: Boolean, val compartilhado: Boolean, val linhas: List<LinhaMensal>) {
    val conteudo get() = linhas.sumOf { it.conteudo.total }
    val frequencia get() = linhas.sumOf { it.frequencia.total }
    val noMes get() = conteudo + frequencia
    val planos get() = linhas.sumOf { it.totalPlanos }
    val notas get() = linhas.sumOf { it.totalNotas }
}

data class RelatorioMensal(val mes: YearMonth, val professores: List<ProfessorMensal>, val semPendencia: List<String>, val aConferir: List<String>,
    /** Todas as turmas/componentes uma única vez: a docência compartilhada não conta em dobro no total da escola. */
    val linhas: List<LinhaMensal>,
    /** Faixa de datas mais comum das consultas; a linha só repete a faixa quando a dela é outra. */
    val janelaConteudo: Pair<LocalDate, LocalDate>?, val janelaFrequencia: Pair<LocalDate, LocalDate>?,
    val consultas: Pair<LocalDate, LocalDate>?) {
    val conteudoLido get() = linhas.any { it.conteudo.lido }
    val frequenciaLida get() = linhas.any { it.frequencia.lido }
    val conteudoNaoLidos get() = linhas.count { !it.conteudo.lido }
    val frequenciaNaoLidos get() = linhas.count { !it.frequencia.lido }
}

/**
 * Relatório do mês da coordenação, por professor. Conteúdos e Frequência são contados pelos dias que o SGE devolveu;
 * planos, PEI e notas não têm dia no SGE e entram como situação na data da consulta, fora do total do mês.
 */
object SgeRelatorioMensal {
    private val curto = DateTimeFormatter.ofPattern("dd/MM")
    private val nomesMeses = listOf("janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro")

    fun rotulo(mes: YearMonth) = "${nomesMeses[mes.monthValue - 1]} de ${mes.year}"
    /** O mês atual e os dez anteriores: cobre o ano letivo inteiro em dezembro. */
    fun opcoes(hoje: LocalDate): List<YearMonth> = (0L..10L).map { YearMonth.from(hoje).minusMonths(it) }

    fun contar(m: ResultadoModulo?, mes: YearMonth): ContagemMes {
        val d = m?.datas
        if (m?.quantidade == null || d == null) return ContagemMes(null)
        val de = maxOf(d.inicio ?: mes.atDay(1), mes.atDay(1))
        val ate = minOf(d.fim, mes.atEndOfMonth())
        if (ate.isBefore(de)) return ContagemMes(null)
        return ContagemMes(d.pendentes.filter { !it.isBefore(de) && !it.isAfter(ate) }.distinct().sorted(), de, ate)
    }

    private fun linha(r: ResultadoTurma, mes: YearMonth, c: ComplementoTurma?): LinhaMensal {
        val planos = mutableListOf<String>(); var totalPlanos = 0
        listOf(Triple(2, "plano de aula", "planos de aula"), Triple(3, "plano de curso", "planos de curso"), Triple(4, "PEI", "PEIs")).forEach { (i, um, varios) ->
            val m = r.modulos.getOrNull(i); val q = m?.quantidade
            when {
                m == null || q == null -> planos.add("$um não verificado")
                m.naoConfigurado -> planos.add("$um sem periodicidade definida")
                q > 0 -> {
                    totalPlanos += q
                    planos.add("$q ${if (q == 1) um else varios}" + if (m.estimadoBase != null) " (estimado)" else if (!m.coberturaCompleta) " (parcial)" else "")
                }
                !m.coberturaCompleta -> planos.add("$um a conferir")
            }
        }
        fun bimestre(b: String) = SgeComplementos.numeroBimestre(b)?.let { "${it}º bimestre" } ?: b
        val notas = mutableListOf<String>(); var totalNotas = 0
        if (c?.notasSemLancamento == null) notas.add("notas não verificadas")
        else {
            c.notasAtrasadas().forEach { (b, n) -> totalNotas += n; notas.add("${bimestre(b)}: $n sem nota") }
            c.notasDoAtual()?.takeIf { it > 0 }?.let { notas.add("${c.bimestreAtual}º bimestre (o último iniciado): $it sem nota") }
        }
        return LinhaMensal(chaveResultado(r), r.turma.nome.substringBefore('/').trim(), r.turma.disciplina,
            contar(r.modulos.getOrNull(0), mes), contar(r.modulos.getOrNull(1), mes), planos, totalPlanos, notas, totalNotas)
    }

    private fun maisComum(cs: List<ContagemMes>) = cs.mapNotNull { it.janela }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

    fun montar(rs: List<ResultadoTurma>, docentes: PainelDocentes, complementos: Map<String, ComplementoTurma>, mes: YearMonth,
               professor: String = "", zona: ZoneId = ZoneId.systemDefault()): RelatorioMensal {
        val unicos = rs.distinctBy(::chaveResultado)
        val linhas = unicos.associate { chaveResultado(it) to linha(it, mes, complementos[chaveResultado(it)]) }
        val grupos = SgeOrganizacao.porProfessor(unicos, docentes, professor).map { g ->
            ProfessorMensal(g.titulo, true, g.compartilhado, g.resultados.map { linhas.getValue(chaveResultado(it)) }) } +
            listOf(ProfessorMensal("Sem professor identificado", false, false,
                unicos.filter { SgeOrganizacao.professores(it, docentes).isEmpty() }.map { linhas.getValue(chaveResultado(it)) }))
        val lidoC = linhas.values.any { it.conteudo.lido }; val lidoF = linhas.values.any { it.frequencia.lido }
        // Módulo que não foi lido para ninguém vira um aviso geral; aqui contam só as falhas de algumas turmas.
        fun incompleto(p: ProfessorMensal) = p.linhas.any { (lidoC && !it.conteudo.lido) || (lidoF && !it.frequencia.lido) }
        val com = grupos.filter { p -> p.linhas.any { it.pendente } }
            .map { p -> p.copy(linhas = p.linhas.filter { it.pendente }.sortedWith(compareBy({ it.turma }, { normalizarSge(it.componente) }))) }
            .sortedWith(compareBy<ProfessorMensal> { !it.identificado }.thenByDescending { it.noMes }.thenBy { normalizarSge(it.nome) })
        val sem = grupos.filter { p -> p.identificado && p.linhas.none { it.pendente } }
        val dias = unicos.flatMap { it.modulos.take(2) }.map { it.atualizadoMs }.filter { it > 0L }
            .map { Instant.ofEpochMilli(it).atZone(zona).toLocalDate() }
        return RelatorioMensal(mes, com, sem.filterNot(::incompleto).map { it.nome }, sem.filter(::incompleto).map { it.nome }, linhas.values.toList(),
            maisComum(linhas.values.map { it.conteudo }), maisComum(linhas.values.map { it.frequencia }),
            if (dias.isEmpty()) null else dias.min() to dias.max())
    }

    /** Célula do mês: "3 dias (02, 05, 08)", "—" quando não falta nada ou "não verificado". */
    fun texto(c: ContagemMes, comum: Pair<LocalDate, LocalDate>?): String {
        val dias = c.dias ?: return "não verificado"
        val base = if (dias.isEmpty()) "—" else "${dias.size} ${if (dias.size == 1) "dia" else "dias"} (${dias.joinToString(", ") { "%02d".format(it.dayOfMonth) }})"
        return if (c.janela == comum) base else "$base, lido de ${faixa(c.janela!!)}"
    }
    fun faixa(j: Pair<LocalDate, LocalDate>) = "${j.first.format(curto)} a ${j.second.format(curto)}"

    /** O que o leitor precisa saber para não ler "não verificado" como "em dia". */
    fun avisos(r: RelatorioMensal): List<String> = buildList {
        fun modulo(nome: String, janela: Pair<LocalDate, LocalDate>?, naoLidos: Int) {
            if (janela == null) add("$nome: sem consulta que alcance este mês. Em Ajustes, Turmas e bimestre, escolha o bimestre do mês e verifique as turmas de novo.")
            else {
                add("$nome: consultados de ${faixa(janela)}.")
                if (naoLidos > 0) add("$nome: $naoLidos turma(s)/componente(s) sem consulta neste mês.")
            }
        }
        modulo("Conteúdos", r.janelaConteudo, r.conteudoNaoLidos)
        modulo("Frequência", r.janelaFrequencia, r.frequenciaNaoLidos)
        add("Planos, PEI e notas não têm dia no SGE: mostram a situação na última consulta e ficam fora do total do mês. O total de notas conta estudantes ativos sem nota em bimestre anterior ao último iniciado.")
        if (r.professores.any { it.compartilhado }) add("Docência compartilhada aparece para cada docente vinculado, mas conta uma vez no total da escola.")
    }
}
