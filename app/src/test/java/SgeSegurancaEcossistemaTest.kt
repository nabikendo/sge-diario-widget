package br.to.seduc.sgediariowidget

import br.to.seduc.sgediariowidget.data.Agrupamento
import br.to.seduc.sgediariowidget.data.GrupoPendencias
import br.to.seduc.sgediariowidget.data.ResultadoModulo
import br.to.seduc.sgediariowidget.data.ResultadoTurma
import br.to.seduc.sgediariowidget.data.SgeArquivoTurmas
import br.to.seduc.sgediariowidget.data.SgeCifra
import br.to.seduc.sgediariowidget.data.SgePonte
import br.to.seduc.sgediariowidget.data.TurmaMonitorada
import br.to.seduc.sgediariowidget.widget.SgeWidgetPrivacidade
import java.nio.file.Files
import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SgeSegurancaEcossistemaTest {
    private fun chave() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    // ---- Item 1: cifra em repouso (núcleo puro; Keystore é do aparelho/CI) ----

    @Test fun cifraIdaEVoltaSemNomeEmClaro() {
        val claro = """{"1":{"alunos":[{"id":"a","numero":"1","nome":"Estudante Fictício"}]}}"""
        val cifrado = SgeCifra.cifrar(chave(), "sge_lancamento_matriz|alunos_turma_v1", claro)
        assertTrue(SgeCifra.cifrado(cifrado))
        assertFalse(cifrado.contains("Estudante"))
        // mesma chave/contexto abre; o teste usa outra instância via variável abaixo
    }

    @Test fun cifraAbreComMesmaChaveEContexto() {
        val k = chave()
        val cifrado = SgeCifra.cifrar(k, "prefs|chamadas_offline_v1", "[{\"faltas\":[\"a\"]}]")
        assertEquals("[{\"faltas\":[\"a\"]}]", SgeCifra.decifrar(k, "prefs|chamadas_offline_v1", cifrado))
    }

    @Test fun cifraNaoAbreEmOutroContextoNemAdulterada() {
        val k = chave()
        val cifrado = SgeCifra.cifrar(k, "prefs|alunos_turma_v1", "segredo")
        assertThrows(Exception::class.java) { SgeCifra.decifrar(k, "prefs|chamadas_offline_v1", cifrado) }
        val adulterado = cifrado.dropLast(4) + "AAAA"
        assertThrows(Exception::class.java) { SgeCifra.decifrar(k, "prefs|alunos_turma_v1", adulterado) }
        assertThrows(Exception::class.java) { SgeCifra.decifrar(chave(), "prefs|alunos_turma_v1", cifrado) }
    }

    @Test fun migracaoEhIdempotenteNoFormato() {
        // Valor já cifrado é reconhecido e não deve ser cifrado de novo pela migração.
        val cifrado = SgeCifra.cifrar(chave(), "p|k", "x")
        assertTrue(SgeCifra.cifrado(cifrado))
        assertFalse(SgeCifra.cifrado("""{"alunos":[]}"""))
        assertFalse(SgeCifra.cifrado(null))
    }

    // ---- Item 2: arquivo de turmas cifrado com senha ----

    @Test fun arquivoTurmasIdaEVolta() {
        val csv = "\uFEFFNúmero;Nome;Turma\r\n1;\"Estudante Fictício\";\"13.01\"\r\n"
        val arquivo = SgeArquivoTurmas.cifrar(csv, "senha-de-teste".toCharArray())
        assertFalse(arquivo.toString(Charsets.UTF_8).contains("Estudante"))
        assertEquals(csv, SgeArquivoTurmas.decifrar(arquivo, "senha-de-teste".toCharArray()))
        val cabecalho = arquivo.toString(Charsets.UTF_8).substringBefore('\n')
        assertTrue(cabecalho.contains("\"formato\":\"sge-turmas-cifrado\""))
        assertTrue(cabecalho.contains("\"versao\":1"))
    }

    @Test fun arquivoTurmasSenhaErradaEAdulterado() {
        val arquivo = SgeArquivoTurmas.cifrar("csv", "senha-certa-1".toCharArray())
        assertThrows(SgeArquivoTurmas.SenhaIncorreta::class.java) {
            SgeArquivoTurmas.decifrar(arquivo, "senha-errada-1".toCharArray())
        }
        val adulterado = arquivo.copyOf().also { it[it.lastIndex] = (it[it.lastIndex] + 1).toByte() }
        assertThrows(SgeArquivoTurmas.SenhaIncorreta::class.java) {
            SgeArquivoTurmas.decifrar(adulterado, "senha-certa-1".toCharArray())
        }
        assertThrows(SgeArquivoTurmas.FormatoInvalido::class.java) {
            SgeArquivoTurmas.decifrar("Número;Nome;Turma".toByteArray(), "senha-certa-1".toCharArray())
        }
        assertThrows(IllegalArgumentException::class.java) {
            SgeArquivoTurmas.cifrar("csv", "curta".toCharArray())
        }
    }

    @Test fun gravarCifradoApagaCsvEmClaro() {
        val pasta = Files.createTempDirectory("sge-turmas").toFile()
        try {
            SgeListaTurmas.gravar(pasta, ListaDeEstudantes("em claro", 1, 1))
            val f = SgeListaTurmas.gravarCifrado(pasta, ListaDeEstudantes("csv", 1, 1), "senha-de-teste".toCharArray())
            assertEquals("SGE-lista-de-estudantes.sge-turmas", f.name)
            assertEquals(listOf(f.name), pasta.listFiles()!!.map { it.name })
            assertEquals("csv", SgeArquivoTurmas.decifrar(f.readBytes(), "senha-de-teste".toCharArray()))
        } finally { pasta.deleteRecursively() }
    }

    // ---- Item 3: widgets e privacidade ----

    private fun grupo(chave: String, titulo: String, subtitulo: String) =
        GrupoPendencias(chave, titulo, subtitulo, emptyList(), setOf("1"))

    @Test fun widgetOcultarNomesSempreVence() {
        val g = grupo("professor:9", "Professora Fictícia", "13.01 · Química")
        assertEquals("Recorte 1", SgeWidgetPrivacidade.titulo(g, 0, ocultarNomes = true, privacidade = false))
        assertEquals("Recorte 1", SgeWidgetPrivacidade.titulo(g, 0, ocultarNomes = true, privacidade = true))
        assertNull(SgeWidgetPrivacidade.subtitulo(g, ocultarNomes = true, privacidade = true))
    }

    @Test fun widgetPrivacidadeGlobalUsaIniciaisDeProfessor() {
        val g = grupo("professor:9", "Professora Fictícia Silva", "13.01")
        assertEquals("P. F. S.", SgeWidgetPrivacidade.titulo(g, 0, ocultarNomes = false, privacidade = true))
        assertEquals("Professora Fictícia Silva", SgeWidgetPrivacidade.titulo(g, 0, ocultarNomes = false, privacidade = false))
        val compartilhada = grupo("professor:9+8", "Docência compartilhada", "Ana Fictícia · Bruno Fictício")
        assertEquals("Docência compartilhada", SgeWidgetPrivacidade.titulo(compartilhada, 0, false, true))
        assertEquals("A. F. · B. F.", SgeWidgetPrivacidade.subtitulo(compartilhada, false, true))
        val turma = grupo("turma:1", "13.01", "Química")
        assertEquals("13.01", SgeWidgetPrivacidade.titulo(turma, 0, false, true))
    }

    // ---- Itens 4 e 5: ponte título+contagem e deep links ----

    @Test fun ponteSoTituloEContagens() {
        fun turma(id: String, pendente: Int?) = ResultadoTurma(
            TurmaMonitorada(id, "13.0$id", "Escola", "Química"),
            listOf(ResultadoModulo(pendente, coberturaCompleta = pendente != null)) +
                List(4) { ResultadoModulo(0, coberturaCompleta = true) }, "hoje")
        val r = SgePonte.resumo(listOf(turma("1", 2), turma("2", 0), turma("3", null)),
            chamadasPendentes = 1, sessaoAtiva = true, sincronizando = false)
        assertEquals(1, r.turmasPendentes)
        assertEquals(1, r.turmasAConferir)
        assertEquals(3, r.totalTurmas)
        assertEquals(1, r.chamadasPendentes)
        assertFalse(r.titulo.contains("13.0"))
        assertTrue(r.titulo.contains("1 turma"))
    }

    @Test fun deepLinkSoDestinosDeNavegacao() {
        assertEquals("diario", SgePonte.destinoDe("sge-diario", "abrir", "/diario"))
        assertEquals("lancar-aula", SgePonte.destinoDe("sge-diario", "abrir", "/lancar-aula"))
        assertEquals("chamada", SgePonte.destinoDe("sge-diario", "abrir", "/chamada"))
        assertEquals("coordenacao", SgePonte.destinoDe("sge-diario", "abrir", "/coordenacao"))
        assertNull(SgePonte.destinoDe("sge-diario", "abrir", "/sincronizar"))
        assertNull(SgePonte.destinoDe("sge-diario", "abrir", "/enviar-chamada"))
        assertNull(SgePonte.destinoDe("sge-diario", "widget", "/diario"))
        assertNull(SgePonte.destinoDe("https", "abrir", "/diario"))
        assertNull(SgePonte.destinoDe(null, null, null))
        assertEquals(Agrupamento.TURMA, Agrupamento.valueOf("TURMA"))
    }

    /** Com o nome fixo, o app de teste (outra chave) não instala num celular que já tem o oficial. */
    @Test fun permissaoDaPonteAcompanhaOAplicativo() {
        val manifesto = listOf(java.io.File("../AndroidManifest.xml"), java.io.File("AndroidManifest.xml")).first { it.exists() }.readText()
        val nomes = Regex("\"([^\"]*)\\.permission\\.PONTE_ECOSSISTEMA\"").findAll(manifesto).map { it.groupValues[1] }.toList()
        assertEquals(listOf("\${applicationId}", "\${applicationId}"), nomes)
    }
}
