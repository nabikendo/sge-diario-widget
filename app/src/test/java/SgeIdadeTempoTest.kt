package br.to.seduc.sgediariowidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class SgeIdadeTempoTest {
    private val agora = LocalDateTime.of(2026, 11, 2, 15, 0)
    private val agoraMs = 1_000_000_000_000L
    private val hora = 3_600_000L

    private fun resultado(id: String, atualizado: String) =
        ResultadoTurma(TurmaMonitorada(id, "$id/EM", "Escola", "Química"), List(5) { ResultadoModulo(0, "") }, atualizado)

    @Test fun idadeDeTimestampEmHorasInteiras() {
        assertEquals(5L, SgeIdade.horas(agoraMs - 5 * hora, agoraMs))
        assertEquals("meia hora ainda conta como 0 h", 0L, SgeIdade.horas(agoraMs - 30 * 60_000L, agoraMs))
    }

    @Test fun timestampZeradoOuNoFuturoNaoViramIdadeNegativa() {
        assertNull(SgeIdade.horas(0L, agoraMs))
        assertEquals(0L, SgeIdade.horas(agoraMs + 2 * hora, agoraMs))
    }

    @Test fun maisRecenteEAMenorIdadeDoGrupo() {
        val rs = listOf(resultado("1", "02/11 14:00"), resultado("2", "01/11 09:00"))
        assertEquals(1L, SgeIdade.maisRecente(rs, agora))
        assertEquals(30L, SgeIdade.maisAntiga(rs, agora))
    }

    @Test fun grupoSemDataLegivelNaoTemIdade() {
        assertNull(SgeIdade.maisRecente(listOf(resultado("1", "sem data")), agora))
        assertNull(SgeIdade.maisAntiga(emptyList(), agora))
    }
}
