package br.to.seduc.sgediariowidget.data

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Dias úteis: com o calendário da escola lido do SGE ([letivosOficiais]), vale ele (recessos e sábados letivos
 * incluídos). Sem ele, a aproximação: ignora sábados, domingos e feriados nacionais e do Tocantins.
 */
object SgeCalendario {
    private val cache = HashMap<Int, Set<LocalDate>>()
    fun pascoa(ano: Int): LocalDate {
        val a = ano % 19; val b = ano / 100; val c = ano % 100; val d = b / 4; val e = b % 4
        val f = (b + 8) / 25; val g = (b - f + 1) / 3; val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4; val k = c % 4; val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val mes = (h + l - 7 * m + 114) / 31; val dia = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(ano, mes, dia)
    }
    fun feriados(ano: Int): Set<LocalDate> = cache.getOrPut(ano) {
        val p = pascoa(ano)
        val fixos = listOf(1 to 1, 18 to 3, 21 to 4, 1 to 5, 7 to 9, 8 to 9, 5 to 10, 12 to 10, 2 to 11, 15 to 11, 20 to 11, 25 to 12)
            .map { (dia, mes) -> LocalDate.of(ano, mes, dia) }
        (fixos + listOf(p.minusDays(48), p.minusDays(47), p.minusDays(2), p.plusDays(60))).toSet()
    }
    /** Dias letivos do calendário da escola (Calendário Escolar do SGE), quando já lidos nesta execução. */
    @Volatile var letivosOficiais: Set<LocalDate>? = null

    fun util(d: LocalDate): Boolean {
        // Dentro do período coberto pelo calendário oficial, ele decide; fora dele (ex.: outro ano), a aproximação.
        val oficial = letivosOficiais?.takeIf { it.isNotEmpty() }
        if (oficial != null && !d.isBefore(oficial.min()) && !d.isAfter(oficial.max())) return d in oficial
        return d.dayOfWeek != DayOfWeek.SATURDAY && d.dayOfWeek != DayOfWeek.SUNDAY && d !in feriados(d.year)
    }
    /** Dias úteis transcorridos depois de [desde], até [ate] (inclusive). */
    fun diasUteisEntre(desde: LocalDate, ate: LocalDate): Int {
        var n = 0; var d = desde.plusDays(1)
        while (!d.isAfter(ate)) { if (util(d)) n++; d = d.plusDays(1) }
        return n
    }
}
