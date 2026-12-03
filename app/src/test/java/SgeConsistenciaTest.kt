package br.to.seduc.sgediariowidget.data

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SgeConsistenciaTest {
    private fun celula(id: String, dia: String, marca: String, aula: Int = 1) =
        """<td class="cellFrequencia" title="$dia - Aluno $id" data-alunoturmaid="$id" data-aluno="Aluno $id" data-dia="$dia  - segunda-feira">""" +
            (if (marca.isEmpty()) "" else "<b><font color=\"#000000\">$marca</font></b><sub>$aula</sub>") + "</td>"

    private fun grade(vararg linhas: String) =
        "<table id=\"gridFrequencia\"><thead><tr><th>Nº</th></tr></thead><tbody>" +
            linhas.joinToString("") { "<tr><td>1</td><td class=\"alunoNome\">Aluno</td><td>Cursando</td>$it</tr>" } + "</tbody></table>"

    @Test fun leMarcasComAulaEIgnoraCelulasVazias() {
        val m = SgeConsistencia.marcas(grade(celula("10", "23/11/2026", "*", 1) + celula("10", "23/11/2026", "F", 2) + celula("10", "24/11/2026", "")), "QUÍMICA")
        assertEquals(2, m.size)
        assertEquals(LocalDate.of(2026, 11, 23), m[0].data)
        assertEquals('F', m[1].marca)
        assertEquals(2, m[1].aula)
        assertEquals("QUÍMICA", m[0].componente)
    }

    @Test fun classificaFaltaIsoladaPresencaIsoladaEMisto() {
        fun m(id: String, comp: String, marca: Char, dia: Int = 23) =
            MarcaFrequencia(id, "Aluno $id", LocalDate.of(2026, 11, dia), comp, 1, marca)
        val marcas = listOf(
            m("1", "ARTES", '*'), m("1", "QUÍMICA", '*'), m("1", "FÍSICA", 'F'),
            m("2", "ARTES", 'F'), m("2", "QUÍMICA", 'F'), m("2", "FÍSICA", '*'),
            m("3", "ARTES", '*'), m("3", "QUÍMICA", '*'), m("3", "FÍSICA", 'F'), m("3", "HISTÓRIA", 'F'),
            m("4", "ARTES", '*'), m("4", "QUÍMICA", 'J'),
            m("5", "ARTES", '*'), m("5", "QUÍMICA", 'F', dia = 24))
        val r = SgeConsistencia.analisar("t", "13.01", marcas).associateBy { it.alunoId }
        assertEquals(3, r.size)
        assertEquals(TipoInconsistencia.FALTA_ISOLADA, r["1"]!!.tipo)
        assertEquals(listOf("FÍSICA"), r["1"]!!.destoantes().map { it.componente })
        assertEquals(TipoInconsistencia.PRESENCA_ISOLADA, r["2"]!!.tipo)
        assertEquals(listOf("FÍSICA"), r["2"]!!.destoantes().map { it.componente })
        assertEquals(TipoInconsistencia.MISTO, r["3"]!!.tipo)
        assertNull(r["4"])
        assertNull(r["5"])
    }

    @Test fun janelaPorPeriodo() {
        val hoje = LocalDate.of(2026, 12, 3)
        assertEquals(LocalDate.of(2026, 11, 27) to hoje, SgeConsistencia.janela(PeriodoConsistencia.SEMANA, hoje, null))
        assertEquals(LocalDate.of(2026, 12, 1) to hoje, SgeConsistencia.janela(PeriodoConsistencia.MES, hoje, null))
        assertEquals(LocalDate.of(2026, 10, 5) to hoje,
            SgeConsistencia.janela(PeriodoConsistencia.BIMESTRE, hoje, LocalDate.of(2026, 10, 5) to LocalDate.of(2026, 12, 18)))
    }
}
