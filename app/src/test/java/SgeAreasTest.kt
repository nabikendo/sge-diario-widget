package br.to.seduc.sgediariowidget.data

import org.junit.Assert.*
import org.junit.Test

class SgeAreasTest {
    private val nc = ResultadoModulo(0, "1 registros. Cobertura não verificada: A periodicidade precisa ser definida pelo professor", coberturaCompleta = false)
    private val ok = ResultadoModulo(0, "ok", coberturaCompleta = true)
    private fun r(turma: String, disc: String, curso: ResultadoModulo) =
        ResultadoTurma(TurmaMonitorada(turma, "$turma/EM", "Escola", disc), listOf(ok, ok, ok, curso, ok), "14/12 10:00")

    @Test fun areasDaBnccSemAcentoNemMaiuscula() {
        assertEquals("Ciências Humanas", SgeAreas.area("HISTÓRIA"))
        assertEquals("Ciências Humanas", SgeAreas.area("Geografia"))
        assertEquals("Ciências da Natureza", SgeAreas.area("Química"))
        assertEquals("Linguagens", SgeAreas.area("EDUCAÇÃO FÍSICA"))
        assertEquals("Matemática", SgeAreas.area("Matemática"))
        assertNull(SgeAreas.area("Projeto de Vida"))
        assertNull(SgeAreas.area(""))
    }

    @Test fun referenciaDoColegaDaAreaSenaoBimestralForaDaBnccNada() {
        val colegas = listOf("Matemática" to "1", "Sociologia" to "4", "Geografia" to "3", "Filosofia" to null)
        assertEquals(ReferenciaPeriodicidade("3", "Geografia"), SgeAreas.escolher("História", colegas))
        assertEquals(ReferenciaPeriodicidade(null, SgeAreas.BIMESTRAL), SgeAreas.escolher("Física", colegas))
        assertNull(SgeAreas.escolher("Projeto de Vida", colegas))
        assertEquals(ReferenciaPeriodicidade(null, SgeAreas.SEMESTRAL), SgeAreas.escolher("Física", colegas, SgeAreas.SEMESTRAL))
        assertEquals(ReferenciaPeriodicidade(null, SgeAreas.BIMESTRAL), SgeAreas.escolher("Geografia", listOf("GEOGRAFIA" to "3")))
    }

    @Test fun pedidosSoParaQuemNuncaCadastrou() {
        val resultados = listOf(
            r("1", "Geografia", ok), r("1", "História", nc), r("1", "Projeto de Vida", nc),
            r("1", "Filosofia", nc.copy(aprovados = 2))
        )
        val codigos = mapOf("Geografia" to "3")
        val p = SgeAreas.pedidos(resultados) { d, i -> if (i == 3) codigos[d] else null }
        assertEquals(listOf(SgeAreas.Pedido("História", 3, ReferenciaPeriodicidade("3", "Geografia"))), p)
        val comPei = listOf(r("2", "História", ok).let { it.copy(modulos = it.modulos.toMutableList().also { m -> m[4] = nc }) })
        assertEquals(listOf(SgeAreas.Pedido("História", 4, ReferenciaPeriodicidade(null, SgeAreas.SEMESTRAL))), SgeAreas.pedidos(comPei) { _, _ -> null })
    }

    @Test fun peiSoContaCursando() {
        val alunos = listOf(AlunoDaTurma("10", "1", "A", true), AlunoDaTurma("11", "2", "B", false), AlunoDaTurma("12", "3", "C", true))
        val (codigos, conferido) = SgeAreas.filtrarCursando(listOf("10" to null, "11" to null, "12" to null, "13" to null), alunos)
        assertEquals(setOf("10", "12"), codigos)
        assertTrue(conferido)
    }

    @Test fun peiSemDiarioOuCodigosDiferentesNaoZera() {
        assertEquals(setOf("1") to false, SgeAreas.filtrarCursando(listOf("1" to "Cursando", "2" to "Transferido"), emptyList()))
        // Única elegível já transferida (cursou só o 1º semestre): não aparece no diário e não conta.
        assertEquals(emptySet<String>() to true, SgeAreas.filtrarCursando(listOf("900" to null), listOf(AlunoDaTurma("1", "1", "A", true))))
    }

    @Test fun estimadoApareceNoResumoComBase() {
        val m = ResultadoModulo(4, "${SgeAreas.PREFIXO_ESTIMADO}Geografia (nenhum cadastro ainda; periodicidade bimestral). 4 documentos ausentes", coberturaCompleta = true)
        assertEquals("Geografia", m.estimadoBase)
        assertEquals("≈4", m.resumo())
        assertFalse(m.naoConfigurado)
        assertNull(ok.estimadoBase)
    }

    @Test fun codigoDaBimestralNoSeletor() {
        val form = org.jsoup.Jsoup.parse("""<select id="TipoPeriodicidade"><option value="">Selecione</option><option value="1">Mensal</option><option value="3">Bimestral</option></select>""")
        assertEquals("3", SgeParsing.codigoBimestral(form))
        assertNull(SgeParsing.codigoBimestral(org.jsoup.Jsoup.parse("""<input id="TipoPeriodicidade" value="2">""")))
        assertEquals("6", SgeParsing.codigoPeriodicidade(org.jsoup.Jsoup.parse("""<select id="TipoPeriodicidade"><option value="6">Semestral</option></select>"""), "semestral"))
    }
}
