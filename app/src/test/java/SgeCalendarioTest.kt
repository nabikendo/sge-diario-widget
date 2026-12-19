package br.to.seduc.sgediariowidget.data

import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SgeCalendarioTest {
    @After fun limpar() { SgeCalendario.letivosOficiais = null }

    @Test fun semCalendarioDaEscolaUsaAAproximacao() {
        assertFalse(SgeCalendario.util(LocalDate.of(2026, 12, 25)))  // Natal
        assertFalse(SgeCalendario.util(LocalDate.of(2026, 12, 19)))  // sábado
        assertTrue(SgeCalendario.util(LocalDate.of(2026, 12, 16)))
    }

    @Test fun calendarioDaEscolaDecideDentroDoPeriodoDele() {
        // Recesso na quarta 16/12 e sábado letivo 12/12, como o SGE pode marcar.
        SgeCalendario.letivosOficiais = setOf(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 17))
        assertTrue(SgeCalendario.util(LocalDate.of(2026, 12, 12)))   // sábado letivo
        assertFalse(SgeCalendario.util(LocalDate.of(2026, 12, 16)))  // recesso da escola
        assertTrue(SgeCalendario.util(LocalDate.of(2027, 3, 3)))     // fora do período lido: aproximação
        assertEquals(2, SgeCalendario.diasUteisEntre(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 16)))
    }

    @Test fun regrasDeCalendarioCompartilhadasComOComputador() {
        val f = Fixtures.json("calendario.json")
        val pascoa = f.getJSONArray("pascoa")
        for (i in 0 until pascoa.length()) {
            val c = pascoa.getJSONObject(i)
            assertEquals(c.getInt("ano").toString(), LocalDate.parse(c.getString("data")), SgeCalendario.pascoa(c.getInt("ano")))
        }
        val feriados = f.getJSONArray("feriados")
        for (i in 0 until feriados.length()) {
            val c = feriados.getJSONObject(i)
            val datas = c.getJSONArray("datas")
            val esperado = (0 until datas.length()).map { LocalDate.parse(datas.getString(it)) }.toSet()
            assertEquals("Feriados ${c.getInt("ano")}", esperado, SgeCalendario.feriados(c.getInt("ano")))
        }
    }
}
