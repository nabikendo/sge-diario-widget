package br.to.seduc.sgediariowidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class SgeHandoffTest {
    @Test fun semanaValidaViraDataDoCalendario() {
        assertEquals(LocalDate.of(2026, 12, 14), lerSemanaHandoff("2026-12-14"))
    }

    @Test fun valoresInvalidosOuForaDoIntervaloViramNulo() {
        assertNull(lerSemanaHandoff(null))
        assertNull(lerSemanaHandoff("14/12/2026"))  // 10 caracteres, mas formato errado
        assertNull(lerSemanaHandoff("2026-13-01"))  // mês que não existe
        assertNull(lerSemanaHandoff("2026-12-1"))   // curto demais
        assertNull(lerSemanaHandoff("1999-12-31"))  // antes de 2000
    }
}
