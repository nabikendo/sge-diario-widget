package br.to.seduc.sgediariowidget.data

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class SgeRelatorioMensalTest {
    private val nov = YearMonth.of(2026, 11)
    private val inicio = LocalDate.of(2026, 10, 19)
    private val lido = LocalDate.of(2026, 12, 2)
    private fun d(m: Int, dia: Int) = LocalDate.of(2026, m, dia)
    private fun datas(vararg ds: LocalDate, de: LocalDate? = inicio) =
        ResultadoModulo(ds.size, coberturaCompleta = true, datas = DatasModulo(de, lido, ds.toList()))
    private val ok = ResultadoModulo(0, coberturaCompleta = true)
    private fun r(id: String, conteudo: ResultadoModulo, freq: ResultadoModulo = datas(), plano: ResultadoModulo = ok, comp: String = "Química") =
        ResultadoTurma(TurmaMonitorada(id, "$id/EM", "Escola", comp), listOf(conteudo, freq, plano, ok, ok), "02/12 10:00")
    private fun v(id: String, prof: String, nome: String = prof, comp: String = "Química") = VinculoDocente(id, comp, DocenteRef(prof, nome))
    private fun notas(id: String, mapa: Map<String, Int>, atual: Int? = 4) =
        chaveVinculo(id, "Química").let { it to ComplementoTurma(it, id, id, "Química", notasSemLancamento = mapa, bimestreAtual = atual) }

    @Test fun contaSoOsDiasDoMes() {
        val c = SgeRelatorioMensal.contar(datas(d(10, 30), d(11, 3), d(11, 30), d(12, 1)), nov)
        assertEquals(listOf(d(11, 3), d(11, 30)), c.dias)
        assertEquals(d(11, 1) to d(11, 30), c.janela)
        assertEquals("2 dias (03, 30)", SgeRelatorioMensal.texto(c, c.janela))
    }
    @Test fun mesForaDaConsultaNuncaViraZero() {
        val set = SgeRelatorioMensal.contar(datas(), YearMonth.of(2026, 9))
        assertFalse(set.lido); assertEquals("não verificado", SgeRelatorioMensal.texto(set, null))
        assertFalse(SgeRelatorioMensal.contar(ResultadoModulo(), nov).lido)
        assertFalse(SgeRelatorioMensal.contar(ResultadoModulo(0, coberturaCompleta = true), nov).lido) // registro antigo, sem datas
        assertTrue(SgeRelatorioMensal.contar(datas(de = null), YearMonth.of(2026, 9)).lido)
    }
    @Test fun leituraParcialDoMesMostraAFaixa() {
        val c = SgeRelatorioMensal.contar(datas(d(10, 20)), YearMonth.of(2026, 10))
        assertEquals("1 dia (20), lido de 19/10 a 31/10", SgeRelatorioMensal.texto(c, d(10, 1) to d(10, 31)))
    }
    @Test fun planosENotasFicamForaDoTotalDoMes() {
        val rel = SgeRelatorioMensal.montar(listOf(r("1", datas(d(11, 3)), datas(d(11, 3), d(11, 4)), ResultadoModulo(2, coberturaCompleta = true))),
            PainelDocentes(vinculos = listOf(v("1", "a", "Ana"))), mapOf(notas("1", mapOf("Primeiro" to 0, "Terceiro" to 5, "Quarto" to 9))), nov)
        val p = rel.professores.single()
        assertEquals(listOf(1, 2, 3, 2, 5), listOf(p.conteudo, p.frequencia, p.noMes, p.planos, p.notas))
        assertEquals(listOf("3º bimestre: 5 sem nota", "4º bimestre (o último iniciado): 9 sem nota"), p.linhas.single().notas)
        assertEquals(listOf("2 planos de aula"), p.linhas.single().planos)
    }
    @Test fun separaPendentesEmDiaEAConferir() {
        val rel = SgeRelatorioMensal.montar(listOf(r("1", datas(d(11, 3))), r("2", datas(d(10, 20))), r("3", datas(), ResultadoModulo()), r("4", datas(d(11, 9)))),
            PainelDocentes(vinculos = listOf(v("1", "a", "Ana"), v("2", "b", "Bia"), v("3", "c", "Caio"))), emptyMap(), nov)
        assertEquals(listOf("Ana", "Sem professor identificado"), rel.professores.map { it.nome })
        assertEquals(listOf("Bia"), rel.semPendencia); assertEquals(listOf("Caio"), rel.aConferir)
        assertTrue(SgeRelatorioMensal.avisos(rel).any { it == "Frequência: 1 turma(s)/componente(s) sem consulta neste mês." })
    }
    @Test fun moduloNaoLidoParaNinguemViraAvisoGeral() {
        val rel = SgeRelatorioMensal.montar(listOf(r("1", datas(d(11, 3)))), PainelDocentes(vinculos = listOf(v("1", "a", "Ana"))), emptyMap(), YearMonth.of(2026, 8))
        assertTrue(rel.professores.isEmpty()); assertFalse(rel.conteudoLido); assertFalse(rel.frequenciaLida)
        assertTrue(SgeRelatorioMensal.avisos(rel).first().startsWith("Conteúdos: sem consulta que alcance este mês"))
    }
    @Test fun docenciaCompartilhadaNaoContaEmDobroNaEscola() {
        val rel = SgeRelatorioMensal.montar(listOf(r("1", datas(d(11, 3)))), PainelDocentes(vinculos = listOf(v("1", "a", "Ana"), v("1", "b", "Bia"))), emptyMap(), nov)
        assertEquals(2, rel.professores.size); assertTrue(rel.professores.all { it.compartilhado })
        assertEquals(1, rel.linhas.sumOf { it.conteudo.total })
    }
    @Test fun filtroDeProfessorMostraSoEle() {
        val rel = SgeRelatorioMensal.montar(listOf(r("1", datas(d(11, 3)))), PainelDocentes(vinculos = listOf(v("1", "a", "Ana"), v("1", "b", "Bia"))), emptyMap(), nov, "b")
        assertEquals(listOf("Bia"), rel.professores.map { it.nome })
    }
    @Test fun mesesVaoDoAtualAosDezAnteriores() {
        val m = SgeRelatorioMensal.opcoes(LocalDate.of(2026, 12, 24))
        assertEquals(YearMonth.of(2026, 12), m.first()); assertEquals(YearMonth.of(2026, 2), m.last())
        assertEquals("março de 2026", SgeRelatorioMensal.rotulo(YearMonth.of(2026, 3)))
    }
}
