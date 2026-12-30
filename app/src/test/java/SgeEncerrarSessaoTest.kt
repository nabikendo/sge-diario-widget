package br.to.seduc.sgediariowidget

import br.to.seduc.sgediariowidget.SgeEncerrarSessao.Pedido
import br.to.seduc.sgediariowidget.worker.SgeSyncWorker
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SgeEncerrarSessaoTest {
    private val sge = SgeSyncWorker.BASE
    private fun lido(url: String, post: Boolean = false) = SgeEncerrarSessao.ler("""{"url":"$url","post":$post,"campos":{"__token":"abc"}}""")

    @Test fun leOQueAPaginaOferece() {
        assertThat(lido("$sge/Acesso/Sair", post = true)).isEqualTo(Pedido("$sge/Acesso/Sair", true, mapOf("__token" to "abc")))
    }

    @Test fun semBotaoDeSairNaoHaPedido() {
        listOf(null, "null", "", "\"texto\"", "{}").forEach { assertThat(SgeEncerrarSessao.ler(it)).isNull() }
    }

    /** O pedido leva a sessão: para outro endereço, ela vazaria. */
    @Test fun enderecoDeForaOuDeLoginEhDescartado() {
        listOf("$sge.outro-site.com/Acesso/Sair", "http://sge.seduc.to.pontoid.com.br/Acesso/Sair", "$sge/Acesso/Entrar").forEach { assertThat(lido(it)).isNull() }
    }

    /** Servidor que guarda a sessão e a esquece quando [saida] é chamada. */
    private fun servidor(saida: String?, metodo: String = "GET"): ServidorDeTeste {
        var aberta = true
        return ServidorDeTeste { p ->
            val dono = p.cabecalhos["cookie"] == "sessao=1"
            when {
                p.caminho == saida && p.metodo == metodo && dono -> { aberta = false; ServidorDeTeste.Resposta(302, cabecalhos = mapOf("Location" to "/")) }
                p.caminho == "/" && !(aberta && dono) -> ServidorDeTeste.Resposta(302, cabecalhos = mapOf("Location" to "/Acesso/Entrar?ReturnUrl=%2f"))
                else -> ServidorDeTeste.Resposta(200, "ok".toByteArray())
            }
        }
    }

    @Test fun confirmaQuandoOServidorEsqueceASessao(): Unit = servidor("/Acesso/Sair").use { s ->
        assertThat(SgeEncerrarSessao.encerrar(Pedido("${s.endereco}/Acesso/Sair", false, emptyMap()), "sessao=1", "agente", s.endereco)).isTrue()
        assertThat(s.pedidos.map { "${it.metodo} ${it.caminho}" }).containsExactly("GET /Acesso/Sair", "GET /").inOrder()
        assertThat(s.pedidos.map { it.cabecalhos["user-agent"] }.toSet()).containsExactly("agente")
    }

    @Test fun formularioVaiPorPostComOsCamposDaPagina(): Unit = servidor("/Conta/LogOff", "POST").use { s ->
        assertThat(SgeEncerrarSessao.encerrar(Pedido("${s.endereco}/Conta/LogOff", true, mapOf("__token" to "abc")), "sessao=1", "agente", s.endereco)).isTrue()
        assertThat(s.pedidos.first().corpo.toString(Charsets.UTF_8)).isEqualTo("__token=abc")
    }

    @Test fun naoConfirmaSeASessaoContinuaValendoOuSemInternet() {
        servidor(saida = null).use { s ->
            assertThat(SgeEncerrarSessao.encerrar(Pedido("${s.endereco}/Acesso/Sair", false, emptyMap()), "sessao=1", "agente", s.endereco)).isFalse()
        }
        val desligado = ServidorDeTeste { ServidorDeTeste.Resposta(200) }.also { it.close() }.endereco
        assertThat(SgeEncerrarSessao.encerrar(Pedido("$desligado/Acesso/Sair", false, emptyMap()), "sessao=1", "agente", desligado)).isFalse()
    }
}
