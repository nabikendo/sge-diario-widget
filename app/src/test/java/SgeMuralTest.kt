package br.to.seduc.sgediariowidget.data

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** HTML fictício: o Mural real estava vazio quando a tela foi mapeada, então os formatos abaixo são suposições. */
class SgeMuralTest {
    private fun json(html: String) = JSONObject().put("success", true).put("html", html).toString()
    private val pub = OrigemMural.PUBLICACAO

    private val comIds = """
        <div id="listagem">
          <div class="panel" data-id="12"><h4>Reunião pedagógica</h4><small>Publicado em 18/12/2026 às 14:30</small>
            <span class="autor">Pessoa Fictícia</span><p>Sexta, 20/12/2026, às 8h.<br>Tragam os diários.</p><button>Curtir</button></div>
          <div class="panel" data-id="11"><h4>Prazo das notas</h4><small>10/12/2026</small><p>O sistema fecha dia 18.</p><a href="/Arquivo/Baixar/9">Anexo</a></div>
        </div>"""

    @Test fun separaPublicacoesComIdentificador() {
        val l = SgeMural.ler(json(comIds), pub)
        assertTrue(l.reconhecido)
        assertEquals(listOf("PUBLICACAO:12", "PUBLICACAO:11"), l.recados.map { it.id })
        val r = l.recados.first()
        assertEquals("Reunião pedagógica", r.titulo)
        assertEquals("18/12/2026 às 14:30", r.data) // não a data que está no meio do texto
        assertEquals("Pessoa Fictícia", r.autor)
        assertEquals("Sexta, 20/12/2026, às 8h.\nTragam os diários.", r.texto)
        assertFalse(r.temLink)
        assertTrue(l.recados[1].temLink)
    }

    @Test fun separaPorClasseEPorBlocoGenerico() {
        val classe = "<ul><li class='publicacao'><b>Aviso A</b><p>Texto do aviso A</p></li><li class='publicacao'><b>Aviso B</b><p>Texto do aviso B</p></li></ul>"
        assertEquals(listOf("Aviso A", "Aviso B"), SgeMural.ler(classe, pub).recados.map { it.titulo })
        // Um painel só envolvendo os cartões: as publicações são os cartões de dentro.
        val generico = "<div class='panel'><div class='card'><h5>Um</h5><p>Primeiro texto</p></div><div class='card'><h5>Dois</h5><p>Segundo texto</p></div></div>"
        assertEquals(listOf("Um", "Dois"), SgeMural.ler(json(generico), pub).recados.map { it.titulo })
    }

    @Test fun formatoDesconhecidoMostraOTextoInteiroEAvisa() {
        val l = SgeMural.ler(json("<div><p>Recado sem marcação conhecida.</p><p>Segunda linha.</p></div>"), pub)
        assertFalse(l.reconhecido)
        assertEquals("Recado sem marcação conhecida.\nSegunda linha.", l.recados.single().texto)
        // Um bloco conhecido que cobre só um pedaço do texto não pode esconder o resto.
        val parcial = SgeMural.ler("<div class='alert'>Dica</div><div>Um recado bem mais comprido, fora de qualquer bloco conhecido pelo app.</div>", pub)
        assertFalse(parcial.reconhecido)
        assertTrue(parcial.recados.single().texto.contains("bem mais comprido"))
    }

    @Test fun muralSemRecados() {
        listOf(json(""), "", json("<div class='alert'>Nenhuma publicação encontrada.</div>"), "<p>Não há recados.</p>").forEach {
            val l = SgeMural.ler(it, pub)
            assertTrue(it, l.recados.isEmpty()); assertTrue(it, l.reconhecido)
        }
        assertEquals(1, SgeMural.ler("<div class='alert'>Não há aula na sexta.</div>", pub).recados.size)
    }

    @Test fun respostaRecusadaOuSemHtmlNaoViraMuralVazio() {
        assertThrows(IllegalStateException::class.java) { SgeMural.ler("""{"success":false,"html":""}""", pub) }
        assertFalse(SgeMural.ler("""{"success":true,"dados":[]}""", pub).reconhecido)
    }

    @Test fun estruturaNaoTemTextosNemNumeros() {
        val e = SgeMural.ler(json(comIds), pub).estrutura
        assertTrue(e, e.contains("div.panel[data-id]"))
        listOf("Reunião", "Fictícia", "Tragam", "Anexo", "Baixar", "12").forEach { assertFalse(it, e.contains(it)) }
    }

    @Test fun falhaMantemOsRecadosEOsLidos() {
        val lida = SgeMural.ler(json(comIds), pub)
        val p1 = SgeMural.atualizar(PainelMural(), mapOf(pub to lida, OrigemMural.AUTOMATICO to SgeMural.ler(json(""), OrigemMural.AUTOMATICO)), 10L)
        assertEquals(2, p1.novos.size); assertEquals("", p1.erro)
        val lido = p1.copy(lidos = setOf("PUBLICACAO:11"))
        val p2 = SgeMural.atualizar(lido, mapOf(pub to null, OrigemMural.AUTOMATICO to null), 20L)
        assertEquals(2, p2.recados.size); assertEquals(10L, p2.atualizadoMs); assertTrue(p2.erro.isNotBlank())
        val p3 = SgeMural.atualizar(lido, mapOf(pub to null, OrigemMural.AUTOMATICO to SgeMural.ler(json(""), OrigemMural.AUTOMATICO)), 30L)
        assertEquals(listOf("PUBLICACAO:12"), p3.novos.map { it.id }); assertTrue(p3.erro.isNotBlank())
        assertEquals(p3, SgeMural.deJson(SgeMural.json(p3)))
        assertEquals(PainelMural(), SgeMural.deJson(null))
    }

    @Test fun muralFicaForaDoBackup() = assertFalse(SgeMuralStore.KEY in SgeBackup.chaves)
}
