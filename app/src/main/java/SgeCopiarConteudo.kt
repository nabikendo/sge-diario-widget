package br.to.seduc.sgediariowidget

import br.to.seduc.sgediariowidget.data.TurmaMonitorada
import java.time.LocalDate
import java.util.UUID

/** Turma para onde um conteúdo guardado pode ir. [grade] null = o app ainda não leu o código do componente nessa turma. */
data class DestinoCopia(val turmaId: String, val nome: String, val grade: String?, val serie: String?)

/** Copiar o conteúdo de uma aula guardada para outras turmas. Só o conteúdo: a chamada é sempre da turma. */
object SgeCopiarConteudo {
    /**
     * As outras turmas do professor com o mesmo componente e a mesma série (a habilidade da Matriz é de uma série só).
     * Turma cuja série o nome não informa também entra, para o professor conferir.
     */
    fun destinos(conteudo: LancamentoMatriz, turmas: List<TurmaMonitorada>, grades: List<TurmaAutomacao>): List<DestinoCopia> =
        turmas.filter { it.id != conteudo.turmaId && Componente.deTexto(it.disciplina) == conteudo.componente }.distinctBy { it.id }
            .map { t -> DestinoCopia(t.id, t.nome, grades.firstOrNull { it.id == t.id }?.grades?.get(conteudo.componente), TurmaAutomacao.serieDe(t.nome)) }
            .filter { it.serie == null || it.serie == conteudo.serie }.sortedBy { it.nome }

    /** Já há conteúdo guardado deste componente nessa turma e dia? O app não sobrescreve. */
    fun repetido(conteudo: LancamentoMatriz, destino: DestinoCopia, dia: LocalDate, guardados: List<LancamentoMatriz>) =
        guardados.any { it.turmaId == destino.turmaId && it.dataIso == dia.toString() && it.componente == conteudo.componente }

    fun copia(conteudo: LancamentoMatriz, destino: DestinoCopia, dia: LocalDate) = conteudo.copy(
        id = UUID.randomUUID().toString(), turmaId = destino.turmaId, turmaDescricao = destino.nome, gradeEscolarId = requireNotNull(destino.grade),
        dataIso = dia.toString(), status = StatusLancamento.PENDENTE, erro = null, criadoEm = System.currentTimeMillis())
}
