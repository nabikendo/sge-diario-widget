package br.to.seduc.sgediariowidget.data

import android.content.Context
import br.to.seduc.sgediariowidget.PREFS
import java.io.File

/**
 * O que "Apagar dados locais" tira do aparelho. As preferências ficam; tudo o que veio do SGE sai:
 * painéis, histórico, vínculos, listas de estudantes, chamadas e conteúdos do Lançar aula e relatórios em PDF.
 *
 * Chave nova em [SgePainelStore.PREFS_NAME] é apagada por padrão: só fica o que estiver em [preferencias].
 */
object SgeLimpeza {
    /** Filas que leem o SGE e gravam no aparelho. Uma que ficasse esperando gravaria tudo de novo depois de apagar. */
    val consultas = listOf("sge_sync_now", "sge_sync_turma", "sge_periodic_sync", "sge_coord", "sge_docentes_lista",
        "sge_docentes_horarios", "sge_coord_noturna", "sge_retry_morning", "sge_consistencia_inicio", "sge_consistencia_turmas")

    private val preferencias = SgeEconomia.chaves + setOf("tema", "estilo", "papel", "lembrete", "lembrete_minuto", "introducao_v2",
        "web_user_agent", "web_user_agent_celular", "web_computador", "coord_biometria", "coord_noturna", "coord_retry_pending",
        "sessao_geracao", "consistencia_periodo", "notificacao_consulta_oferecida", SgeEscopo.CHAVE_AREA)
    /** Aparência e privacidade da tela ("ui_") e alertas ("extras_"). */
    private val prefixos = listOf("ui_", "extras_")

    fun ehPreferencia(chave: String) = chave in preferencias || prefixos.any(chave::startsWith)

    /**
     * Chame depois de invalidar a sessão das consultas: uma leitura em andamento já não consegue gravar.
     * Devolve false se alguma parte não pôde ser apagada; as outras são apagadas mesmo assim.
     */
    fun apagar(ctx: Context): Boolean {
        val painel = ctx.getSharedPreferences(SgePainelStore.PREFS_NAME, Context.MODE_PRIVATE)
        val painelOk = painel.edit().also { e -> painel.all.keys.filterNot(::ehPreferencia).forEach { e.remove(it) } }.commit()
        // Arquivo do Lançar aula: nomes dos estudantes, faltas marcadas e conteúdos, inclusive os não enviados.
        val lancamentosOk = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        val relatoriosOk = File(ctx.cacheDir, "relatorios").deleteRecursively()
        // Os valores cifrados saíram acima; apagar a chave é a recuperação para chave
        // perdida/corrompida e garante que uma cópia antiga não volte a abrir.
        if (painelOk && lancamentosOk) SgeCifraLocal.apagarChave()
        return painelOk && lancamentosOk && relatoriosOk
    }
}
