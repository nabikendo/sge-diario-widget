package br.to.seduc.sgediariowidget.data

/**
 * Ponte de leitura para o ecossistema (Synand): título + contagens, nunca nome de estudante,
 * professor ou turma. Contrato completo em `docs/ponte-ecossistema.md`.
 */
data class ResumoPonte(
    val titulo: String,
    val turmasPendentes: Int,
    val turmasAConferir: Int,
    val totalTurmas: Int,
    val chamadasPendentes: Int,
    val sessaoAtiva: Boolean,
    val sincronizando: Boolean
)

object SgePonte {
    /** Autoridade do ContentProvider (o applicationId entra na frente no manifesto). */
    const val CAMINHO_RESUMO = "resumo"
    const val PERMISSAO = "br.to.seduc.sgediariowidget.permission.PONTE_ECOSSISTEMA"

    fun resumo(turmas: List<ResultadoTurma>, chamadasPendentes: Int, sessaoAtiva: Boolean, sincronizando: Boolean): ResumoPonte {
        val grupos = SgeDashboard.agrupar(turmas, Agrupamento.TURMA)
        val pendentes = grupos.count { it.estado == EstadoGrupo.PENDENTE }
        val conferir = grupos.count { it.estado == EstadoGrupo.CONFERIR || it.estado == EstadoGrupo.SEM_DADOS }
        val titulo = when {
            sincronizando -> "SGE Diário: atualizando"
            grupos.isEmpty() -> "SGE Diário: sem consulta"
            pendentes > 0 -> "SGE Diário: $pendentes turma(s) com pendências"
            conferir > 0 -> "SGE Diário: $conferir turma(s) a conferir"
            else -> "SGE Diário: em dia"
        }
        return ResumoPonte(titulo, pendentes, conferir, grupos.size, chamadasPendentes.coerceAtLeast(0), sessaoAtiva, sincronizando)
    }

    /**
     * Destinos de deep link `sge-diario://abrir/<destino>` que outro app (Synand) pode disparar.
     * Só navegação: nenhum destino sincroniza, envia chamada ou mexe na sessão do SGE, e a
     * coordenação continua atrás da proteção biométrica quando ela está ligada.
     */
    val destinos = setOf("diario", "lancar-aula", "chamada", "coordenacao")

    /** Extrai o destino de uma URI já separada em esquema/autoridade/caminho; null fora da lista. */
    fun destinoDe(esquema: String?, autoridade: String?, caminho: String?): String? {
        if (esquema != "sge-diario" || autoridade != "abrir") return null
        val destino = caminho?.trim('/')?.lowercase() ?: return null
        return destino.takeIf { it in destinos }
    }
}
