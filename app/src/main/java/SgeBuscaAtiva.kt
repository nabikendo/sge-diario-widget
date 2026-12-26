package br.to.seduc.sgediariowidget.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Estudante que está faltando muito. [seguidos] é a maior sequência de dias sem vir, de [de] a [ate];
 * [emAndamento] diz se ela chega à última chamada da turma, e [desdeOInicio] se já vinha de antes do período lido
 * (então são "pelo menos" tantos dias). [percentual] é a parte das aulas do período com falta sem justificativa.
 */
data class Faltoso(
    val alunoId: String, val aluno: String, val seguidos: Int, val de: LocalDate?, val ate: LocalDate?,
    val emAndamento: Boolean, val desdeOInicio: Boolean, val aulas: Int, val faltas: Int, val percentual: Int, val passouDoPercentual: Boolean
) {
    val sequencia get() = seguidos >= SgeBuscaAtiva.LIMITE_SEGUIDOS
    val semVirAgora get() = emAndamento && sequencia

    fun json(): JSONObject = JSONObject().put("al", alunoId).put("n", aluno).put("s", seguidos).put("de", de?.toString()).put("ate", ate?.toString())
        .put("and", emAndamento).put("ini", desdeOInicio).put("au", aulas).put("f", faltas).put("p", percentual).put("pp", passouDoPercentual)

    companion object {
        fun ler(o: JSONObject) = Faltoso(o.getString("al"), o.optString("n"), o.optInt("s"), dia(o, "de"), dia(o, "ate"),
            o.optBoolean("and"), o.optBoolean("ini"), o.optInt("au"), o.optInt("f"), o.optInt("p"), o.optBoolean("pp"))
        private fun dia(o: JSONObject, chave: String) = o.optString(chave).takeIf { it.isNotBlank() && it != "null" }?.let(LocalDate::parse)
        fun lista(itens: List<Faltoso>) = JSONArray().also { a -> itens.forEach { a.put(it.json()) } }
        fun lerLista(a: JSONArray?): List<Faltoso>? = a?.let { (0 until it.length()).map { i -> ler(it.getJSONObject(i)) } }
    }
}

/**
 * Busca ativa (porta de `analisarFaltosos`, em `desktop-next/electron/sge/complementos.js`): quem está sumindo das aulas,
 * pelas chamadas já lançadas no Diário de Classe. Um dia conta como falta quando nenhuma aula tem presença e pelo menos
 * uma tem F; dia só com J (justificada) ou A (abono) é neutro: não soma nem interrompe a sequência. Só leitura.
 */
object SgeBuscaAtiva {
    const val LIMITE_SEGUIDOS = 3
    /** A LDB (art. 24, VI) exige 75% de presença: 25% de faltas é o máximo do ano. */
    const val LIMITE_PERCENTUAL = 25
    /** Com poucos dias lidos, a porcentagem engana: só vale a sequência. */
    const val MINIMO_DE_DIAS = 10
    private val curto = DateTimeFormatter.ofPattern("dd/MM")

    /** [fora]: quem o Diário lista mas não está mais cursando a turma (transferido, remanejado). */
    fun analisar(todas: List<MarcaFrequencia>, fora: Set<String> = emptySet()): List<Faltoso> {
        val marcas = todas.filter { it.alunoId !in fora }
        val ultimoDia = marcas.maxOfOrNull { it.data } ?: return emptyList()
        return marcas.groupBy { it.alunoId }.mapNotNull { (id, doAluno) ->
            val dias = doAluno.groupBy { it.data }.toSortedMap()
            var atual = emptyList<LocalDate>(); var maior = emptyList<LocalDate>()
            var soFaltou = true; var maiorDesdeOInicio = false
            dias.forEach { (dia, ms) ->
                if (ms.any { it.marca == '*' }) { atual = emptyList(); soFaltou = false }
                else if (ms.any { it.marca == 'F' }) {
                    atual = atual + dia
                    if (atual.size >= maior.size) { maior = atual; maiorDesdeOInicio = soFaltou } // empate: vale a mais recente
                }
            }
            val faltas = doAluno.count { it.marca == 'F' }
            val passou = dias.size >= MINIMO_DE_DIAS && faltas * 100 >= doAluno.size * LIMITE_PERCENTUAL
            if (maior.size < LIMITE_SEGUIDOS && !passou) return@mapNotNull null
            Faltoso(id, doAluno.first().aluno, maior.size, maior.firstOrNull(), maior.lastOrNull(),
                emAndamento = atual.isNotEmpty() && atual.last() == maior.last() && ultimoDia in dias,
                desdeOInicio = maiorDesdeOInicio, aulas = doAluno.size, faltas = faltas,
                percentual = Math.round(faltas * 100f / doAluno.size), passouDoPercentual = passou)
        }.sortedWith(ordem)
    }

    /** Quem está sem vir agora primeiro; depois, as sequências e as porcentagens maiores. */
    val ordem: Comparator<Faltoso> = compareByDescending<Faltoso> { it.semVirAgora }.thenByDescending { it.seguidos }
        .thenByDescending { it.percentual }.thenBy { normalizarSge(it.aluno) }

    /** "6 dias seguidos sem vir, desde 26/11 · faltou a 32% das aulas (48 de 150)". */
    fun descrever(f: Faltoso): String = listOfNotNull(
        if (f.sequencia) dias(f) + if (f.emAndamento) ", desde ${f.de?.format(curto)}" else ", de ${f.de?.format(curto)} a ${f.ate?.format(curto)}" else null,
        if (f.passouDoPercentual) "faltou a ${f.percentual}% das aulas (${f.faltas} de ${f.aulas})" else null
    ).joinToString(" · ").replaceFirstChar { it.uppercase() }

    /** Aviso curto ao lado do estudante na chamada; null quando não há o que avisar. */
    fun aviso(f: Faltoso): String? = when {
        f.semVirAgora -> dias(f)
        f.passouDoPercentual -> "Faltou a ${f.percentual}% das aulas"
        else -> null
    }
    private fun dias(f: Faltoso) = "${f.seguidos}${if (f.desdeOInicio) " ou mais" else ""} dias seguidos sem vir"

    /** Texto para mandar à equipe da busca ativa. Vazio quando não há ninguém. */
    fun texto(painel: PainelConsistencia, nome: (String) -> String): String {
        val todos = painel.turmas.flatMap { t -> t.faltosos.orEmpty().map { t.nome.substringBefore('/') to it } }
        if (todos.isEmpty()) return ""
        val (agora, acompanhar) = todos.partition { it.second.semVirAgora }
        return buildString {
            appendLine("Muitas faltas · ${painel.inicio?.format(curto).orEmpty()} a ${painel.fim?.format(curto).orEmpty()}")
            listOf("Sem vir agora" to agora, "Para acompanhar" to acompanhar).filter { it.second.isNotEmpty() }.forEach { (titulo, lista) ->
                appendLine(); appendLine(titulo)
                lista.sortedWith { a, b -> ordem.compare(a.second, b.second) }.forEach { (turma, f) -> appendLine("• ${nome(f.aluno)} ($turma): ${descrever(f)}") }
            }
            appendLine()
            append("Só contam faltas sem justificativa, nas chamadas já lançadas no SGE. Confira antes de falar com a família.")
        }
    }
}
