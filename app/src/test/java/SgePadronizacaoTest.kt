package br.to.seduc.sgediariowidget

import br.to.seduc.sgediariowidget.data.EconomiaSge
import br.to.seduc.sgediariowidget.data.ExtrasSge
import br.to.seduc.sgediariowidget.data.SgeBackup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SgePadronizacaoTest {
    @Test fun taxaEscolheMaiorAteOTeto() {
        val oferecidas = listOf(60f, 90f, 120f)
        assertEquals(120f, SgeTaxaAtualizacao.escolher(oferecidas, 0, false))
        assertEquals(60f, SgeTaxaAtualizacao.escolher(oferecidas, 1, false))
        assertEquals(90f, SgeTaxaAtualizacao.escolher(oferecidas, 2, false))
        assertEquals(120f, SgeTaxaAtualizacao.escolher(oferecidas, 3, false))
        // Aparelho só 60 Hz: qualquer escolha fica em 60.
        assertEquals(60f, SgeTaxaAtualizacao.escolher(listOf(60f), 3, false))
        // Taxas reais costumam vir como 59.94/119.88.
        assertEquals(119.88f, SgeTaxaAtualizacao.escolher(listOf(59.94f, 119.88f), 3, false))
        assertEquals(59.94f, SgeTaxaAtualizacao.escolher(listOf(59.94f, 119.88f), 2, false))
    }

    @Test fun taxaEconomiaForca60() {
        assertEquals(60f, SgeTaxaAtualizacao.escolher(listOf(60f, 90f, 120f), 0, true))
        assertEquals(60f, SgeTaxaAtualizacao.escolher(listOf(60f, 120f), 3, true))
        assertNull(SgeTaxaAtualizacao.escolher(emptyList(), 0, false))
    }

    @Test fun novidadesSoAoAtualizarDepoisDaIntroducao() {
        assertTrue(SgeNovidades.deveMostrar("2.25.0", "2.26.0", true))
        assertFalse(SgeNovidades.deveMostrar("2.26.0", "2.26.0", true))
        assertFalse(SgeNovidades.deveMostrar(null, "2.26.0", true))       // primeira instalação
        assertFalse(SgeNovidades.deveMostrar("2.25.0", "2.26.0", false))  // introdução ainda aberta
        assertTrue(SgeNovidades.linhas("2.26.0").isNotEmpty())
        assertTrue(SgeNovidades.linhas("9.9.9").isNotEmpty())             // genérico
    }

    @Test fun diagnosticoSeguroSoTemContagens() {
        val texto = SgeDiagnosticoSeguro.formatar(
            versao = "2.26.0", canal = "GitHub", android = 35, perfil = "Servidor",
            resultadosPessoal = 12, resultadosCoord = 40, professores = 30, vinculos = 55,
            pendenciasPorModulo = listOf(3, 2, 1, 0, 0), aConferirPorModulo = listOf(0, 1, 0, 0, 2),
            tema = 3, estilo = 1, economia = EconomiaSge(), extras = ExtrasSge(),
            privacidade = true, fonteGrande = false, altoContraste = true,
            reduzirAnimacoes = false, taxa = 2)
        assertTrue(texto.contains("sem dados de estudantes"))
        assertTrue(texto.contains("diário 12"))
        assertTrue(texto.contains("90 Hz"))
        // Nenhum campo de nome existe na assinatura; o texto não inventa nomes.
        assertFalse(texto.contains("Maria"))
    }

    @Test fun backupLevaConfiguracoesNovasETemaAmoled() {
        val valores = mapOf<String, Any>(
            "tema" to 3, "ui_privacidade" to true, "ui_reduzir_animacoes" to true,
            "ui_sons" to false, "ui_vibracao" to true, "ui_taxa_atualizacao" to 2,
            "ui_idioma" to 2, "extras_so_meu" to true, "extras_dias_antiga" to 15,
            "lembrete_minuto" to 1020, "web_computador" to false)
        val validado = SgeBackup.validar(SgeBackup.criar(valores, "2.26.0"))
        assertEquals(3, validado.dados.getInt("tema"))
        assertTrue(validado.dados.getBoolean("ui_privacidade"))
        assertEquals(2, validado.dados.getInt("ui_taxa_atualizacao"))
        assertEquals(1020, validado.dados.getInt("lembrete_minuto"))
    }

    @Test fun backupRecusaConfiguracaoForaDaFaixa() {
        val texto = SgeBackup.criar(mapOf("tema" to 9), "2.26.0")
        assertTrue(runCatching { SgeBackup.validar(texto) }.isFailure)
        val texto2 = SgeBackup.criar(mapOf("ui_taxa_atualizacao" to 7), "2.26.0")
        assertTrue(runCatching { SgeBackup.validar(texto2) }.isFailure)
    }

    @Test fun qrFormatoETamanho() {
        // Bits de formato conhecidos: correção M, máscara 0.
        assertEquals(0x5412, SgeQr.bitsDeFormato())
        val qr = SgeQr.gerar("https://github.com/nabikendo/sge-diario-widget/releases")
        assertNotNull(qr)
        qr!!
        // 55 bytes cabem na versão 4 (62), matriz 33×33.
        assertEquals(33, qr.size)
        // Localizador do canto superior esquerdo: borda escura, anel claro, miolo 3×3 escuro.
        assertTrue(qr[0][0] && qr[0][6] && qr[6][0] && qr[6][6])
        assertFalse(qr[1][1])
        assertTrue(qr[3][3])
        // Módulo escuro fixo.
        assertTrue(qr[qr.size - 8][8])
        assertNull(SgeQr.gerar("x".repeat(200)))
    }
}
