package br.to.seduc.sgediariowidget

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SgeLancamentoTest {
    @Test
    fun deduzSerieDoCodigoDaTurma() {
        assertThat(TurmaAutomacao("1", "13.02/EM.MAT-ANL - Matutino/Manhã", emptyMap()).serieDeduzida).isEqualTo("1ª")
        assertThat(TurmaAutomacao("2", "23.01/EM.MAT-ANL", emptyMap()).serieDeduzida).isEqualTo("2ª")
        assertThat(TurmaAutomacao("3", "33.03/EM.VESP-ANL", emptyMap()).serieDeduzida).isEqualTo("3ª")
    }

    @Test
    fun deduzAnoDoFundamental() {
        assertThat(TurmaAutomacao.serieDe("61.01/EF.MAT")).isEqualTo("6º ano")
        assertThat(TurmaAutomacao.serieDe("92.02 - Ensino Fundamental")).isEqualTo("9º ano")
        assertThat(TurmaAutomacao.serieDe("41.01")).isEqualTo("4º ano")
    }

    @Test
    fun turmaForaDoPadraoNaoDeduzSerie() {
        assertThat(TurmaAutomacao("4", "EJA 3º Segmento A", emptyMap()).serieDeduzida).isNull()
        assertThat(TurmaAutomacao("5", "MULTI 1ª/2ª", emptyMap()).serieDeduzida).isNull()
    }

    @Test
    fun reconheceComponenteDoSge() {
        assertThat(Componente.deTexto("QUÍMICA")).isEqualTo(Componente.QUIMICA)
        assertThat(Componente.deTexto(" Física ")).isEqualTo(Componente.FISICA)
        assertThat(Componente.deTexto("MATEMÁTICA")).isEqualTo(Componente("MATEMATICA"))
        assertThat(Componente.deTexto("LÍNGUA PORTUGUESA")!!.rotulo).isEqualTo("Língua Portuguesa")
        assertThat(Componente.deTexto("INGLÊS")).isEqualTo(Componente("LINGUA INGLESA"))
        assertThat(Componente.deTexto("PRODUÇÃO TEXTUAL")).isEqualTo(Componente("REDACAO"))
        assertThat(Componente.deTexto("  ")).isNull()
    }

    @Test
    fun normalizaIgnorandoAcentosEspacos() {
        assertThat("  Separação   de Misturas ".normalizarSge()).isEqualTo("separacao de misturas")
    }

    @Test
    fun rotuloUsaPrimeiroObjetoDoComponente() {
        val h = Habilidade("1-EM13CNT301-2", "1ª", "EM13CNT301", "Vida, Terra e Cosmos", "Construir questões…", null,
            mapOf(Componente.QUIMICA to listOf("Funções Inorgânicas: Ácidos, Bases, Sais e Óxidos")))
        assertThat(h.rotulo(Componente.QUIMICA)).isEqualTo("EM13CNT301 · Funções Inorgânicas: Ácidos, Bases, Sais e Óxidos")
        assertThat(h.rotulo(Componente.FISICA)).isEqualTo("EM13CNT301 · Construir questões…")
        assertThat(h.textoSge).isEqualTo("(EM13CNT301) Construir questões…")
    }

    @Test
    fun leAlunosDoDiarioDeClasse() {
        val html = """<table id="gridFrequencia"><tbody>
            <tr><td>1</td><td class="statusaluno">Cursando</td><td class="cellFrequencia" data-alunoturmaid="901" data-aluno="Aluno A" data-dia="01/12/2026"></td></tr>
            <tr><td>2</td><td class="statusaluno">Transferido</td><td class="cellFrequencia" data-alunoturmaid="902" data-aluno="Aluno B" data-dia="01/12/2026"></td></tr>
            </tbody></table>"""
        val a = br.to.seduc.sgediariowidget.data.SgeParsing.alunos(html)
        assertThat(a.map { it.id }).containsExactly("901", "902").inOrder()
        assertThat(a[0].nome).isEqualTo("Aluno A")
        assertThat(a[0].numero).isEqualTo("1")
        assertThat(a[1].cursando).isFalse()
    }

    @Test
    fun soInjetaNaPaginaDoSge() {
        assertThat(SgeInjetor.paginaDoSge("https://sge.seduc.to.pontoid.com.br/Diario/Index")).isTrue()
        assertThat(SgeInjetor.paginaDoSge("https://SGE.seduc.to.pontoid.com.br/")).isTrue()
        assertThat(SgeInjetor.paginaDoSge("https://sge.seduc.to.pontoid.com.br.outro-site.com/")).isFalse()
        assertThat(SgeInjetor.paginaDoSge("https://sge.seduc.to.pontoid.com.br@outro-site.com/")).isFalse()
        assertThat(SgeInjetor.paginaDoSge("https://outro-site.com/?sge.seduc.to.pontoid.com.br")).isFalse()
        assertThat(SgeInjetor.paginaDoSge("http://sge.seduc.to.pontoid.com.br/")).isFalse()
        assertThat(SgeInjetor.paginaDoSge("about:blank")).isFalse()
        assertThat(SgeInjetor.paginaDoSge(null)).isFalse()
    }
}
