package br.to.seduc.sgediariowidget.data

import java.time.LocalDate
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test

class SgeComplementosTest {
    private val resumoHtml = """
        <div class="card color-previstos"><div class="card-section"><h4>Total:</h4><p><strong>80 conteúdos aplicados</strong></p></div>
          <div class="card-section"><h4>Por período:</h4><ul><li>1º Bimestre: 18</li><li>4º Bimestre: 19</li></ul></div>
          <div class="card-section"><h4>Por componente:</h4><ul><li><span>QUÍMICA:</span><span> 80</span></li><li><span>PROJETO INTEGRADOR I:</span><span> 178</span></li></ul></div></div>
        <div class="card color-registrados"><div class="card-section"><h4>Total:</h4><p><strong>71 conteúdos aplicados</strong></p></div>
          <div class="card-section"><h4>Por período:</h4><ul><li>1º Bimestre: 18 / 18 (100%)</li><li>4º Bimestre: 10 / 19 (52,63%)</li></ul></div></div>
        <div class="card color-faltantes"><div class="card-section"><h4>Total:</h4><p><strong>4 conteúdos aplicados</strong></p></div>
          <div class="card-section"><h4>Por período:</h4><ul><li>1º Bimestre: 0</li><li>4º Bimestre: 4</li></ul></div>
          <div class="card-section"><h4>Por componente:</h4><ul><li><span>QUÍMICA:</span> <span>4</span></li><li><span>ARTES:</span> <span>0</span></li><li><span>PROJETO INTEGRADOR I:</span> <span>162</span></li></ul></div></div>
        <table><tbody>
          <tr><td>02/02/2026</td><td>Componente Curricular: QUÍMICA OBJETO DE CONHECIMENTO x</td><td><p>Situação: <b class="td-situacao">Aprovado</b></p></td></tr>
          <tr><td>03/02/2026</td><td>Componente Curricular: QUÍMICA OBJETO DE CONHECIMENTO y</td><td><p>Situação: <b class="td-situacao">Reprovado</b></p></td></tr>
          <tr><td>04/02/2026</td><td>Componente Curricular: ARTES OBJETO DE CONHECIMENTO z</td><td><p>Situação: <b class="td-situacao">Não Enviado</b></p></td></tr>
        </tbody></table>"""

    @Test fun leResumoDeRegistros() {
        val r = SgeComplementos.resumo(resumoHtml)!!
        assertEquals(80, r.previstos); assertEquals(71, r.registrados); assertEquals(4, r.faltantes)
        assertEquals(19, r.previstosPorBimestre[4]); assertEquals(10, r.registradosPorBimestre[4]); assertEquals(4, r.faltantesPorBimestre[4])
        assertEquals(4, r.faltantesPorComponente["QUÍMICA"])
    }

    @Test fun resumoDoComponenteNaoUsaOTotalDaTurma() {
        val r = SgeComplementos.resumo(resumoHtml)!!
        assertEquals(Triple(80, null, 4), r.doComponente("Química"))
        assertEquals(162, r.doComponente("PROJETO INTEGRADOR I")!!.third)
        assertNull(r.doComponente("MATEMÁTICA"))
    }

    @Test fun projetoIntegradorFicaOcultoPorPadrao() {
        assertTrue(SgeEscopo.ehProjetoIntegrador("PROJETO INTEGRADOR I"))
        assertTrue(SgeEscopo.ehProjetoIntegrador("Projeto Integrador II"))
        assertFalse(SgeEscopo.ehProjetoIntegrador("MATEMÁTICA"))
    }

    @Test fun contaSituacaoDoComponente() {
        val q = SgeComplementos.situacao(resumoHtml, "QUÍMICA")!!
        assertEquals(1, q.aprovados); assertEquals(1, q.reprovados); assertEquals(0, q.naoEnviados)
        assertEquals(1, SgeComplementos.situacao(resumoHtml)!!.naoEnviados)
    }

    @Test fun notasSoDeEstudantesAtivos() {
        val html = """<table><tbody>
            <tr data-ativo="True"><td class="nota notaTerceiro" data-bimestre="Terceiro">7,0</td><td class="nota notaQuarto nota-nao-lancada" data-bimestre="Quarto"></td></tr>
            <tr data-ativo="True"><td class="nota notaTerceiro nota-nao-lancada" data-bimestre="Terceiro"></td><td class="nota notaQuarto nota-nao-lancada" data-bimestre="Quarto"></td></tr>
            <tr data-ativo="False"><td class="nota notaTerceiro nota-nao-lancada" data-bimestre="Terceiro"></td><td class="nota notaQuarto nota-nao-lancada" data-bimestre="Quarto"></td></tr>
            </tbody></table>"""
        val n = SgeComplementos.notasSemLancamento(html)!!
        assertEquals(1, n["Terceiro"]); assertEquals(2, n["Quarto"])
        val c = ComplementoTurma("k", "1", "13.01", "QUÍMICA", notasSemLancamento = n, bimestreAtual = 4)
        assertEquals(mapOf("Terceiro" to 1), c.notasAtrasadas())
        assertEquals(2, c.notasDoAtual())
    }

    @Test fun calendarioDiasLetivosEPeriodicidadeEHorario() {
        val cal = """<table><tr><td class="editavel" data-data="02/02/2026"><div><u>2</u></div></td>
            <td class="editavel" data-data="03/02/2026"><div>3</div></td></tr></table>"""
        assertEquals(setOf(LocalDate.of(2026, 2, 2)), SgeComplementos.diasLetivos(cal))
        val pag = Jsoup.parse("""<select id="CalendarioId"><option value=""></option><option value="1">1 CALENDÁRIO PADRÃO 2026</option><option value="2">CALENDÁRIO 2026 - ESCOLA</option></select>""")
        assertEquals("2", SgeComplementos.calendarioDaEscola(pag))
        assertEquals("quinzenal", SgeComplementos.periodicidade(listOf("1ª Quinzena [02/02 a 16/02/2026 - 11 dias letivos]")))
        assertEquals("mensal", SgeComplementos.periodicidade(listOf("Fevereiro de 2026")))
        val h = SgeComplementos.quadroHorario("""<table><thead><tr><th>Segunda</th></tr></thead><tbody>
            <tr><td>07:00 às 07:50</td><td>QUÍMICA</td><td>13.01/EM.MAT-ANL</td></tr></tbody></table>""")
        assertEquals(listOf(AulaHorario("Segunda", "07:00 às 07:50", "QUÍMICA", "13.01/EM.MAT-ANL")), h)
    }

    @Test fun quadroHorarioIgnoraLinhasIncompletasEDeVariosDias() {
        val h = SgeComplementos.quadroHorario("""
            <table><thead><tr><th>Segunda</th></tr></thead><tbody>
              <tr><td>07:00 às 07:50</td><td>QUÍMICA</td><td>13.01/EM.MAT-ANL</td></tr>
              <tr><td>07:50 às 08:40</td><td>FÍSICA</td></tr>
              <tr><td>08:40 às 09:30</td><td>BIOLOGIA</td><td>13.02</td></tr>
            </tbody></table>
            <table><thead><tr><th>Terça</th></tr></thead><tbody>
              <tr><td>07:00 às 07:50</td><td>QUÍMICA</td><td>13.01</td></tr>
              <tr><td>Reunião</td><td>Coordenação</td><td>-</td></tr>
            </tbody></table>""")
        assertEquals(listOf(
            AulaHorario("Segunda", "07:00 às 07:50", "QUÍMICA", "13.01/EM.MAT-ANL"),
            AulaHorario("Segunda", "08:40 às 09:30", "BIOLOGIA", "13.02"),
            AulaHorario("Terça", "07:00 às 07:50", "QUÍMICA", "13.01"),
        ), h)
    }

    @Test fun quadroHorarioSemTabelaDevolveListaVazia() {
        assertEquals(emptyList<AulaHorario>(), SgeComplementos.quadroHorario("<html><body>Sem quadro de horário</body></html>"))
        assertEquals(emptyList<AulaHorario>(), SgeComplementos.quadroHorario(""))
    }

    @Test fun frequenciaDesconsideraDiaComSoTransferidoSemMarcacao() {
        fun cel(dia: String, marca: String) = """<td class="cellFrequencia" data-dia="$dia - segunda-feira">""" +
            (if (marca.isEmpty()) "" else "<b><font>$marca</font></b>") + "</td>"
        val html = """<table id="gridFrequencia"><thead><tr><th class="cabecalhoMes" title="23/11/2026">Seg</th>
            <th class="cabecalhoMes" title="24/11/2026">Ter</th></tr></thead><tbody>
            <tr><td class="statusaluno">Cursando</td>${cel("23/11/2026", "*")}${cel("24/11/2026", "")}</tr>
            <tr><td class="statusaluno">Transferido De Turma</td>${cel("23/11/2026", "")}${cel("24/11/2026", "")}</tr>
            </tbody></table>"""
        val r = SgeParsing.frequencia(html, LocalDate.of(2026, 11, 30))
        assertEquals(1, r.quantidade)
        assertEquals(listOf(LocalDate.of(2026, 11, 24)), r.datas!!.pendentes)
        assertEquals(listOf(LocalDate.of(2026, 11, 24)), SgeMapaDias.diasPendentes(r.detalhe).second)
    }
}
