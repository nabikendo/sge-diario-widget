package br.to.seduc.sgediariowidget

import br.to.seduc.sgediariowidget.SgeNavegacao.Destino
import br.to.seduc.sgediariowidget.worker.SgeSyncWorker
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SgeNavegacaoTest {
    private val sge = SgeSyncWorker.BASE

    @Test fun paginasDoSgeFicamNoApp() {
        listOf("$sge/", "$sge/Acesso/Entrar?ReturnUrl=%2f", "https://SGE.seduc.to.pontoid.com.br/Conteudo", "$sge:443/x").forEach {
            assertThat(SgeNavegacao.ehSge(it)).isTrue()
            assertThat(SgeNavegacao.destino(it, paginaInteira = true)).isEqualTo(Destino.AQUI)
        }
    }

    @Test fun enderecoParecidoEhDeOutroSite() {
        listOf("$sge.outro-site.com/", "$sge@outro-site.com/", "https://usuario@sge.seduc.to.pontoid.com.br/", "https://seduc.to.pontoid.com.br/",
            "https://outro-site.com/?volta=$sge/", "$sge:8443/").forEach {
            assertThat(SgeNavegacao.ehSge(it)).isFalse()
            assertThat(SgeNavegacao.destino(it, paginaInteira = true)).isEqualTo(Destino.FORA)
            assertThat(SgeNavegacao.outroSite(it)).isTrue()
        }
        assertThat(SgeNavegacao.ehSge(null)).isFalse()
        assertThat(SgeNavegacao.ehSge("")).isFalse()
    }

    @Test fun linkDoSgeSemHttpsAbreComHttps() {
        val link = "http://sge.seduc.to.pontoid.com.br/Relatorio/Ver?id=3#fim"
        assertThat(SgeNavegacao.destino(link, paginaInteira = true)).isEqualTo(Destino.AQUI_COM_HTTPS)
        assertThat(SgeNavegacao.comHttps(link)).isEqualTo("$sge/Relatorio/Ver?id=3#fim")
    }

    @Test fun telefoneEmailEOutrosAplicativosAbremFora() {
        listOf("tel:6332180000", "mailto:a@b.c", "whatsapp://send").forEach {
            assertThat(SgeNavegacao.destino(it, paginaInteira = true)).isEqualTo(Destino.FORA)
        }
    }

    @Test fun quadroDentroDaPaginaEArquivoGeradoPorElaContinuam() {
        assertThat(SgeNavegacao.destino("https://maps.googleapis.com/mapa", paginaInteira = false)).isEqualTo(Destino.AQUI)
        listOf("about:blank", "blob:$sge/123", "data:text/plain,x").forEach {
            assertThat(SgeNavegacao.destino(it, paginaInteira = true)).isEqualTo(Destino.AQUI)
        }
    }

    /** Sem isto, uma página de erro sem internet voltaria ao início sem parar. */
    @Test fun paginaDeErroDoWebViewNaoContaComoOutroSite() {
        listOf("chrome-error://chromewebdata/", "about:blank", "$sge/", "http://sge.seduc.to.pontoid.com.br/", null).forEach { assertThat(SgeNavegacao.outroSite(it)).isFalse() }
    }

    @Test fun ponteDoLancamentoSoOuveOSge() {
        val recebidos = mutableListOf<ResultadoSge>()
        var url: String? = "$sge.outro-site.com/"
        val ponte = SgeBridge({ url }) { recebidos += it }
        ponte.resultado("{}")
        url = "http://sge.seduc.to.pontoid.com.br/"; ponte.resultado("{}")
        url = null; ponte.resultado("{}")
        assertThat(recebidos).isEmpty()
        url = "$sge/"; ponte.resultado("{}")
        assertThat(recebidos).hasSize(1)
    }
}
