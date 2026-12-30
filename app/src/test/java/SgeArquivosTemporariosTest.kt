package br.to.seduc.sgediariowidget

import br.to.seduc.sgediariowidget.data.SgeArquivosTemporarios
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SgeArquivosTemporariosTest {
    @get:Rule val raiz = TemporaryFolder()
    private val agora = 1_800_000_000_000L
    private val minuto = 60_000L
    private fun arquivo(nome: String, minutos: Long) = File(raiz.root, nome).apply { parentFile!!.mkdirs(); writeText("Docente Fictício"); setLastModified(agora - minutos * minuto) }

    @Test fun apagaTudoOQuePassouDeMeiaHora() {
        val velhos = listOf("SGE-relatorio-1.pdf", "SGE-semanal-1.pdf", "SGE-pendencias-2026-12-30.csv", "SGE-lista-de-estudantes.csv", "SGE-lista-de-estudantes.sge-turmas")
            .map { arquivo(it, 30) }
        val novo = arquivo("SGE-relatorio-2.pdf", 29)
        assertThat(SgeArquivosTemporarios.limpar(raiz.root, agora)).isTrue()
        velhos.forEach { assertThat(it.exists()).isFalse() }
        assertThat(novo.exists()).isTrue()
        assertThat(SgeArquivosTemporarios.limpar(raiz.root, agora + minuto)).isFalse()
        assertThat(novo.exists()).isFalse()
    }

    /** Compartilhar um arquivo do lote renova o lote inteiro: a tela dele ainda oferece os outros. */
    @Test fun loteValePeloArquivoUsadoPorUltimo() {
        val zip = arquivo("lote-1/SGE-Relatorios-por-professor.zip", 90)
        val recibos = arquivo("lote-1/Recebimento-e-ciencia.pdf", 5)
        SgeArquivosTemporarios.limpar(raiz.root, agora)
        assertThat(zip.exists() && recibos.exists()).isTrue()
        SgeArquivosTemporarios.limpar(raiz.root, agora + 30 * minuto)
        assertThat(zip.parentFile!!.exists()).isFalse()
    }

    @Test fun relogioQueVoltouNaoPrendeOArquivo() {
        val futuro = arquivo("SGE-relatorio-3.pdf", -24 * 60)
        SgeArquivosTemporarios.limpar(raiz.root, agora)
        assertThat(futuro.exists()).isFalse()
    }

    @Test fun pastaQueNaoExisteNaoEhErro() {
        assertThat(SgeArquivosTemporarios.limpar(File(raiz.root, "nada"), agora)).isFalse()
    }
}
