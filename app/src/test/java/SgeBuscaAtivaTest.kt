package br.to.seduc.sgediariowidget

import br.to.seduc.sgediariowidget.data.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/** Mesmos casos de `desktop-next/tests/busca-ativa.test.js`: as duas contas têm de dar igual. */
class SgeBuscaAtivaTest {
    /** "**FFF" → uma aula por dia, a partir de 02/11; ponto = sem chamada. */
    private fun dias(id: String, marcas: String) = marcas.mapIndexedNotNull { i, m ->
        if (m == '.') null else MarcaFrequencia(id, "Aluno $id", LocalDate.of(2026, 11, 2).plusDays(i.toLong()), "QUÍMICA", 1, m)
    }
    private fun dia(d: Int) = LocalDate.of(2026, 11, d)

    @Test fun tresDiasSeguidosEntramEDoisNao() {
        val r = SgeBuscaAtiva.analisar(dias("1", "**FFF") + dias("2", "***FF") + dias("3", "*****"))
        assertEquals(listOf("1"), r.map { it.alunoId })
        assertEquals(listOf(3, dia(4), dia(6), true, false), r[0].let { listOf(it.seguidos, it.de, it.ate, it.emAndamento, it.desdeOInicio) })
        assertEquals("3 dias seguidos sem vir, desde 04/11", SgeBuscaAtiva.descrever(r[0]))
        assertEquals("3 dias seguidos sem vir", SgeBuscaAtiva.aviso(r[0]))
    }

    @Test fun presencaQuebraASequenciaEJustificadaENeutra() {
        assertTrue(SgeBuscaAtiva.analisar(dias("1", "FFFF") + MarcaFrequencia("1", "Aluno 1", dia(3), "FÍSICA", 2, '*')).isEmpty())
        val r = SgeBuscaAtiva.analisar(dias("2", "*FJFAF") + dias("3", "*JJJJJ") + dias("4", "******"))
        assertEquals(listOf("2" to 3), r.map { it.alunoId to it.seguidos })
    }

    @Test fun quemVoltouNaoEstaEmAndamento() {
        val r = SgeBuscaAtiva.analisar(dias("1", "FFF**") + dias("2", "*****")).single()
        assertFalse(r.emAndamento); assertTrue(r.desdeOInicio)
        assertEquals("3 ou mais dias seguidos sem vir, de 02/11 a 04/11", SgeBuscaAtiva.descrever(r))
        assertNull(SgeBuscaAtiva.aviso(r))
    }

    @Test fun porcentagemSoValeComDezDias() {
        val r = SgeBuscaAtiva.analisar(dias("1", "F*F*F*F*****") + dias("2", "*F**F***F***") + dias("3", "***********F"))
        assertEquals(listOf("1" to 33, "2" to 25), r.map { it.alunoId to it.percentual })
        assertEquals("Faltou a 25% das aulas (3 de 12)", SgeBuscaAtiva.descrever(r[1]))
        assertTrue(SgeBuscaAtiva.analisar(dias("1", "F*F*F*")).isEmpty())
        assertTrue(SgeBuscaAtiva.analisar(emptyList()).isEmpty())
    }

    @Test fun transferidoNaoEntra() = assertTrue(SgeBuscaAtiva.analisar(dias("9", "FFFFF") + dias("1", "*****"), setOf("9")).isEmpty())

    @Test fun textoSeparaQuemEstaSemVirAgora() {
        val t = ConsistenciaTurma("t", "13.01/EM", faltosos = SgeBuscaAtiva.analisar(dias("1", "FFF**") + dias("2", "**FFF")))
        val texto = SgeBuscaAtiva.texto(PainelConsistencia(inicio = dia(2), fim = dia(6), turmas = listOf(t))) { it }
        assertTrue(texto, texto.startsWith("Muitas faltas · 02/11 a 06/11\n\nSem vir agora\n• Aluno 2 (13.01): 3 dias"))
        assertTrue(texto, texto.contains("Para acompanhar\n• Aluno 1 (13.01)"))
        assertEquals("", SgeBuscaAtiva.texto(PainelConsistencia()) { it })
    }

    @Test fun areaDaCoordenacao() {
        assertTrue(SgeAreas.daArea("Linguagens", "REDAÇÃO")); assertTrue(SgeAreas.daArea("Ciências da Natureza", "QUÍMICA"))
        assertFalse(SgeAreas.daArea("Ciências da Natureza", "HISTÓRIA")); assertFalse(SgeAreas.daArea("Ciências da Natureza", "PROJETO DE VIDA"))
        assertTrue(SgeAreas.daArea(null, "PROJETO DE VIDA"))
        assertNull(SgeAreas.area("REDAÇÃO")) // a estimativa de periodicidade dos planos continua como era
        assertEquals(4, SgeAreas.NOMES.size)
    }

    private val conteudo = LancamentoMatriz("x", "a", "13.01/EM", "g-a", Componente.QUIMICA, "2026-12-01", "1ª", "h", "Objeto", null, null, "Aula prática",
        StatusLancamento.ENVIADO)
    private fun turma(id: String, nome: String, disciplina: String) = TurmaMonitorada(id, nome, "", disciplina)

    @Test fun copiaSoParaMesmoComponenteESerie() {
        val grades = listOf(TurmaAutomacao("b", "13.02/EM", mapOf(Componente.QUIMICA to "g-b")))
        val d = SgeCopiarConteudo.destinos(conteudo, listOf(turma("a", "13.01/EM", "QUÍMICA"), turma("b", "13.02/EM", "Química"), turma("b", "13.02/EM", "FÍSICA"),
            turma("c", "23.01/EM", "QUÍMICA"), turma("d", "Turma Alfa", "QUÍMICA")), grades)
        assertEquals(listOf("b" to "g-b", "d" to null), d.map { it.turmaId to it.grade })
        val dia = LocalDate.of(2026, 12, 2)
        val c = SgeCopiarConteudo.copia(conteudo, d[0], dia)
        assertEquals(listOf("b", "13.02/EM", "g-b", "2026-12-02", "h", "Aula prática", StatusLancamento.PENDENTE),
            listOf(c.turmaId, c.turmaDescricao, c.gradeEscolarId, c.dataIso, c.habilidadeId, c.atividadesObs, c.status))
        assertNotEquals(conteudo.id, c.id)
        assertTrue(SgeCopiarConteudo.repetido(conteudo, d[0], dia, listOf(c)))
        assertFalse(SgeCopiarConteudo.repetido(conteudo, d[0], dia.plusDays(1), listOf(c)))
    }

    @Test fun ditadoContinuaOTexto() {
        assertEquals("Aula prática de densidade", SgeDitado.juntar("", "aula prática de densidade"))
        assertEquals("Leitura do capítulo 3", SgeDitado.juntar("Leitura ", "do capítulo 3"))
        assertEquals("Leitura. Depois, exercícios", SgeDitado.juntar("Leitura.", "depois, exercícios"))
        assertEquals("Leitura", SgeDitado.juntar("Leitura", "  "))
    }
}
