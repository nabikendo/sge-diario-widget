package br.to.seduc.sgediariowidget

import br.to.seduc.sgediariowidget.data.TurmaMonitorada
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

/** Mesmos casos de `desktop-next/tests/lista-turmas.test.js`: os dois arquivos têm de sair iguais. */
class SgeListaTurmasTest {
    private fun turma(id: String, nome: String, disciplina: String = "QUÍMICA", escola: String = "CEM Exemplo") = TurmaMonitorada(id, nome, escola, disciplina)

    @Test fun todasAsTurmasNumArquivoSo() {
        val listas = mapOf("1" to listOf(AlunoChamada("a", "10", "Caio  Rocha"), AlunoChamada("b", "02", "Bia Lima")),
            "2" to listOf(AlunoChamada("c", "1", "Davi \"Dado\" Reis")), "9" to listOf(AlunoChamada("z", "1", "De outra lista")))
        val r = SgeListaTurmas.gerar(listOf(turma("2", "13.02/EM.MAT"), turma("1", "13.01/EM.MAT"), turma("1", "13.01/EM.MAT", "FÍSICA"), turma("3", "13.03/EM.MAT"))) { listas[it].orEmpty() }
        assertEquals("\uFEFFNúmero;Nome;Turma\r\n2;\"Bia Lima\";\"13.01\"\r\n10;\"Caio Rocha\";\"13.01\"\r\n1;\"Davi \"\"Dado\"\" Reis\";\"13.02\"\r\n", r.csv)
        assertEquals(2 to 3, r.turmas to r.estudantes)
    }

    @Test fun nomeCurtoRepetidoUsaONomeCompletoEDepoisAEscola() {
        fun nomes(vararg t: TurmaMonitorada) = SgeListaTurmas.gerar(t.toList()) { listOf(AlunoChamada("a", "1", "Ana Souza")) }
            .csv.trim().split("\r\n").drop(1).map { it.split(";")[2] }
        assertEquals(listOf("\"13.01/EM.MAT\"", "\"13.01/EM.NOT\""), nomes(turma("1", "13.01/EM.MAT"), turma("2", "13.01/EM.NOT")))
        assertEquals(listOf("\"13.01 · Escola A\"", "\"13.01 · Escola B\""), nomes(turma("1", "13.01", escola = "Escola A"), turma("2", "13.01", escola = "Escola B")))
    }

    @Test fun semNumeroFicaEmBrancoEFormulaNaoExecuta() {
        val r = SgeListaTurmas.gerar(listOf(turma("1", "13.01"))) { listOf(AlunoChamada("a", "", "Ana Souza"), AlunoChamada("b", "7", "=1+1")) }
        assertEquals("\uFEFFNúmero;Nome;Turma\r\n7;\"'=1+1\";\"13.01\"\r\n;\"Ana Souza\";\"13.01\"\r\n", r.csv)
    }

    @Test fun semListaNaoHaArquivo() = assertEquals(ListaDeEstudantes("", 0, 0), SgeListaTurmas.gerar(listOf(turma("1", "13.01"))) { emptyList() })

    @Test fun listaNovaSubstituiAAntiga() {
        val pasta = Files.createTempDirectory("sge-lista").toFile()
        try {
            SgeListaTurmas.gravar(pasta, ListaDeEstudantes("antiga", 1, 1))
            val f = SgeListaTurmas.gravar(pasta, ListaDeEstudantes("nova", 1, 1))
            assertEquals("nova", f.readText()); assertEquals(1, pasta.listFiles()!!.size)
        } finally { pasta.deleteRecursively() }
    }
}
