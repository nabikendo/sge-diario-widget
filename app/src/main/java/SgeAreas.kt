package br.to.seduc.sgediariowidget.data

/** Periodicidade emprestada: [codigo] do seletor do SGE (null = bimestral do próprio seletor) e a [base] mostrada ao usuário. */
data class ReferenciaPeriodicidade(val codigo: String?, val base: String)

/**
 * Áreas da BNCC e referência de periodicidade entre componentes afins (porta de `desktop-next/electron/sge/areas.js`).
 * Coordenação: quando um professor nunca cadastrou um tipo de plano (o SGE ainda não tem a periodicidade dele),
 * a periodicidade vem de um colega da mesma área na mesma turma; sem colega, vale a bimestral.
 */
object SgeAreas {
    const val BIMESTRAL = "bimestral"
    const val PREFIXO_ESTIMADO = "Estimado · base: "
    private val areas = listOf(
        "Ciências Humanas" to setOf("historia", "geografia", "filosofia", "sociologia"),
        "Ciências da Natureza" to setOf("quimica", "fisica", "biologia", "ciencias"),
        "Linguagens" to setOf("lingua portuguesa", "portugues", "lingua inglesa", "ingles", "lingua espanhola", "espanhol", "arte", "artes", "educacao fisica"),
        "Matemática" to setOf("matematica")
    )

    /** Área da BNCC do componente, ou null (Parte Diversificada, eletivas, Projeto de Vida, AEE…). */
    fun area(componente: String): String? {
        val c = normalizarSge(componente)
        if (c.isEmpty()) return null
        return areas.firstOrNull { c in it.second }?.first
    }

    /**
     * Colega da mesma área (ordem alfabética), com periodicidade definida para o mesmo tipo de plano.
     * [colegas]: componente → código da periodicidade (null = também sem periodicidade). Null quando o componente não tem área.
     */
    fun escolher(componente: String, colegas: List<Pair<String, String?>>): ReferenciaPeriodicidade? {
        val area = area(componente) ?: return null
        val proprio = normalizarSge(componente)
        val afim = colegas.filter { (c, codigo) -> !codigo.isNullOrBlank() && area(c) == area && normalizarSge(c) != proprio }
            .minByOrNull { normalizarSge(it.first) }
        return afim?.let { ReferenciaPeriodicidade(it.second, it.first) } ?: ReferenciaPeriodicidade(null, BIMESTRAL)
    }

    /** Pedido de estimativa: disciplina [disciplina], módulo [indice] (2 a 4), com a [referencia]. */
    data class Pedido(val disciplina: String, val indice: Int, val referencia: ReferenciaPeriodicidade)

    /**
     * Disciplinas de UMA turma que precisam de estimativa: sem periodicidade e sem nenhum registro do tipo.
     * [codigo] devolve a periodicidade conhecida de (disciplina, índice) — lida agora ou guardada de consultas anteriores.
     */
    fun pedidos(resultados: List<ResultadoTurma>, codigo: (String, Int) -> String?): List<Pedido> {
        val r = mutableListOf<Pedido>()
        for (res in resultados) for (i in 2..4) {
            val m = res.modulos.getOrNull(i) ?: continue
            if (!m.naoConfigurado || m.aguardando != 0 || m.aprovados != 0) continue
            val colegas = resultados.filter { it !== res }.map { it.turma.disciplina to codigo(it.turma.disciplina, i) }
            escolher(res.turma.disciplina, colegas)?.let { r.add(Pedido(res.turma.disciplina, i, it)) }
        }
        return r
    }

    /**
     * PEI: só estudantes cursando contam. [elegiveis]: código → situação enviada pelo SGE (se houver).
     * [alunos]: Diário de Classe (id = AlunoTurmaId). Sem lista, ou com códigos que não batem com nenhum aluno,
     * não filtra (conferido = false) em vez de zerar a contagem.
     */
    fun filtrarCursando(elegiveis: List<Pair<String, String?>>, alunos: List<AlunoDaTurma>): Pair<Set<String>, Boolean> {
        val pelaSituacao = elegiveis.filter { (_, s) -> s.isNullOrBlank() || s.contains("cursando", true) }.map { it.first }
        if (alunos.isEmpty()) return pelaSituacao.toSet() to false
        val todos = alunos.map { it.id }.toSet()
        if (pelaSituacao.isNotEmpty() && pelaSituacao.none { it in todos }) return pelaSituacao.toSet() to false
        val cursando = alunos.filter { it.cursando }.map { it.id }.toSet()
        return pelaSituacao.filter { it in cursando }.toSet() to true
    }
}
