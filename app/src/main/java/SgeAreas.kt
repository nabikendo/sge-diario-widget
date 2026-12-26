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
    const val SEMESTRAL = "semestral"
    const val PREFIXO_ESTIMADO = "Estimado · base: "
    private val areas = listOf(
        "Ciências Humanas" to setOf("historia", "geografia", "filosofia", "sociologia"),
        "Ciências da Natureza" to setOf("quimica", "fisica", "biologia", "ciencias"),
        "Linguagens" to setOf("lingua portuguesa", "portugues", "lingua inglesa", "ingles", "lingua espanhola", "espanhol", "arte", "artes", "educacao fisica"),
        "Matemática" to setOf("matematica")
    )

    /** Projeto integrador (ex.: "PROJETO INTEGRADOR", "Projetos Integradores II"): só o Plano de curso é cobrado. */
    fun ehProjetoIntegrador(componente: String) = Regex("projetos? integrador").containsMatchIn(normalizarSge(componente))

    /** Área da BNCC do componente, ou null (Parte Diversificada, eletivas, Projeto de Vida, AEE…). */
    fun area(componente: String): String? {
        val c = normalizarSge(componente)
        if (c.isEmpty()) return null
        // Pelo começo do nome: "Língua Portuguesa e suas Literaturas – Redação" é Linguagens; "Letramento em Língua Portuguesa" não.
        return areas.firstOrNull { (_, nomes) -> nomes.any { c == it || c.startsWith("$it ") } }?.first
    }

    /** Áreas que a coordenação pode escolher, na ordem da tela. */
    val NOMES = listOf("Linguagens", "Matemática", "Ciências da Natureza", "Ciências Humanas")

    /** Área para a escolha da coordenação: a da BNCC, e Redação (que o SGE lista à parte) em Linguagens. */
    fun areaDaCoordenacao(componente: String): String? = area(componente)
        ?: "Linguagens".takeIf { Regex("^(redacao|producao (textual|de texto))").containsMatchIn(normalizarSge(componente)) }

    /** O componente é da área escolhida? Sem área escolhida (null), todos são. */
    fun daArea(area: String?, componente: String) = area == null || areaDaCoordenacao(componente) == area

    /**
     * Colega da mesma área (ordem alfabética), com periodicidade definida para o mesmo tipo de plano.
     * [colegas]: componente → código da periodicidade (null = também sem periodicidade). Null quando o componente não tem área.
     */
    fun escolher(componente: String, colegas: List<Pair<String, String?>>, padrao: String = BIMESTRAL): ReferenciaPeriodicidade? {
        val area = area(componente) ?: return null
        val proprio = normalizarSge(componente)
        val afim = colegas.filter { (c, codigo) -> !codigo.isNullOrBlank() && area(c) == area && normalizarSge(c) != proprio }
            .minByOrNull { normalizarSge(it.first) }
        return afim?.let { ReferenciaPeriodicidade(it.second, it.first) } ?: ReferenciaPeriodicidade(null, padrao)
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
            // PEI (índice 4) é semestral na rede; planos de aula e de curso, bimestrais.
            escolher(res.turma.disciplina, colegas, if (i == 4) SEMESTRAL else BIMESTRAL)?.let { r.add(Pedido(res.turma.disciplina, i, it)) }
        }
        return r
    }

    /** Estudante elegível ao PEI como o SGE devolve: código, situação e nome (quando vierem). */
    data class Elegivel(val codigo: String, val situacao: String? = null, val nome: String? = null)
    data class FiltroPei(val codigos: Set<String>, val conferido: Boolean, val formatoConfirmado: Boolean)

    /** Código do elegível -> nome normalizado (o que o SGE mandar, ou o do Diário de Classe com o mesmo código). */
    fun nomesDosElegiveis(elegiveis: List<Elegivel>, alunos: List<AlunoDaTurma>): Map<String, String> {
        val doDiario = alunos.associate { it.id to it.nome }
        return elegiveis.mapNotNull { e ->
            val nome = e.nome?.takeIf { it.isNotBlank() } ?: doDiario[e.codigo]
            nome?.takeIf { it.isNotBlank() }?.let { e.codigo to normalizarSge(it) }
        }.toMap()
    }

    /**
     * PEI: só estudantes cursando contam. Cada elegível é procurado no Diário de Classe (id = AlunoTurmaId) pelo código
     * e, se o SGE mandar o nome, também pelo nome. Transferidos e quem não aparece no diário não contam, mesmo que tenham
     * cursado um período anterior, desde que o formato dos códigos esteja confirmado: algum elegível (desta ou de outra
     * turma, [formatoConfirmado]) ou algum estudante de PEI já cadastrado ([idsConhecidos]) bate com o diário. Sem essa
     * confirmação, um código que não bate pode ser só formato diferente: conta como antes (conferido = false), sem zerar.
     */
    fun filtrarCursando(elegiveis: List<Elegivel>, alunos: List<AlunoDaTurma>, idsConhecidos: Collection<String> = emptyList(),
        formatoConfirmado: Boolean = false): FiltroPei {
        val pelaSituacao = elegiveis.filter { it.situacao.isNullOrBlank() || it.situacao.contains("cursando", true) }
        val todos = pelaSituacao.map { it.codigo }.toSet()
        if (alunos.isEmpty()) return FiltroPei(todos, false, formatoConfirmado)
        val porId = alunos.associateBy { it.id }
        val porNome = alunos.filter { it.nome.isNotBlank() }.associateBy { normalizarSge(it.nome) }
        var peloId = false
        val achados = pelaSituacao.map { e ->
            porId[e.codigo]?.also { peloId = true } ?: e.nome?.takeIf { it.isNotBlank() }?.let { porNome[normalizarSge(it)] }
        }
        val confirmado = formatoConfirmado || peloId || idsConhecidos.any { it in porId }
        if (!confirmado && achados.none { it != null } && pelaSituacao.isNotEmpty()) return FiltroPei(todos, false, false)
        return FiltroPei(pelaSituacao.filterIndexed { i, _ -> achados[i]?.cursando == true }.map { it.codigo }.toSet(), true, confirmado)
    }
}
