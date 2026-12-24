package br.to.seduc.sgediariowidget.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** O arquivo do computador no formato que `desktop-next/electron/nuvem.js` grava. */
class SgeSincroniaTest {
    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli()
    private val agora = ms("2026-11-20T18:00:00Z")
    private val bimestre = """{"numero":4,"inicio":"2026-10-05","fim":"2026-12-18"}"""
    private val tudo = { _: String, _: String -> true }
    private val semOcultas = { nome: String, componente: String -> categoriaTurma(nome) == "ESCOLARIZACAO" && !SgeEscopo.ehProjetoIntegrador(componente) }
    private fun d(s: String) = LocalDate.parse(s)
    private fun m(n: Int?, em: String?, dias: List<String>? = null, registradas: List<String> = emptyList()) = ResultadoModulo(n, "daqui", coberturaCompleta = n != null,
        atualizadoMs = em?.let(::ms) ?: 0L, datas = dias?.let { DatasModulo(d("2026-10-05"), d("2026-11-20"), it.map(::d), registradas.map(::d)) })
    private fun r(id: String, componente: String, vararg ms: ResultadoModulo) = ResultadoTurma(TurmaMonitorada(id, "13.01/EM", "CEJLS", componente), ms.toList() + List(5 - ms.size) { ResultadoModulo() }, "20/11 08:00")
    private fun turmaPc(id: String, componente: String, modulos: String, nome: String = "13.01/EM") = """{"id":"$id","nome":"$nome","escola":"CEJLS","disciplina":"$componente","modulos":$modulos}"""
    private fun painelPc(vararg turmas: String, bim: String = bimestre) = JSONObject("""{"versao":2,"atualizadoEm":"2026-11-20T15:00:00.000Z","bimestre":$bim,"turmas":[${turmas.joinToString(",")}]}""")
    private val conteudoPc = """{"conteudo":{"pendentes":["2026-11-12"],"registradas":7,"lidoEm":"2026-11-20T15:00:00.000Z"},"frequencia":{"datas":["2026-11-09"],"lidoEm":"2026-11-20T09:00:00.000Z"}}"""

    @Test fun leituraMaisNovaVenceModuloAModulo() {
        val local = PainelSge(listOf(r("1", "Química", m(2, "2026-11-20T12:00:00Z", listOf("2026-11-10", "2026-11-12"), listOf("2026-11-03")), m(0, "2026-11-20T12:00:00Z", emptyList()))))
        val f = SgeSincronia.fundirPainel(local, painelPc(turmaPc("1", "QUÍMICA", conteudoPc)), 0, agora, tudo)
        val (conteudo, chamada) = f.painel.turmas.single().modulos
        assertTrue(f.mudou)
        assertEquals(1, conteudo.quantidade); assertTrue(conteudo.coberturaCompleta)
        assertEquals(DatasModulo(d("2026-10-05"), d("2026-11-20"), listOf(d("2026-11-12")), listOf(d("2026-11-03"))), conteudo.datas)
        assertEquals(listOf(d("2026-11-12")), SgeMapaDias.diasPendentes(conteudo.detalhe).second) // o mapa de dias lê o detalhe
        assertEquals("a chamada lida aqui é mais nova", 0, chamada.quantidade)
        assertFalse(SgeSincronia.fundirPainel(f.painel, painelPc(turmaPc("1", "QUÍMICA", conteudoPc)), 0, agora, tudo).mudou)
    }

    @Test fun outroBimestreEscolhidoNoCelularMantemOsDiasDaqui() {
        val local = PainelSge(listOf(r("1", "Química", m(5, "2026-11-20T08:00:00Z", listOf("2026-05-04")))))
        val pc = painelPc(turmaPc("1", "Química", """{"conteudo":{"pendentes":[],"lidoEm":"2026-11-20T15:00:00.000Z"},"pei":{"pendentes":1,"aguardando":2,"aprovados":3,"ausentes":1,"parcial":false,"lidoEm":"2026-11-20T15:00:00.000Z"}}"""))
        val modulos = SgeSincronia.fundirPainel(local, pc, 2, agora, tudo).painel.turmas.single().modulos
        assertEquals(5, modulos[0].quantidade)
        assertEquals(listOf(1, 2, 3), listOf(modulos[4].quantidade, modulos[4].aguardando, modulos[4].aprovados)) // planos não dependem do bimestre
    }

    @Test fun falhaNoComputadorRelogioAdiantadoEPeriodicidade() {
        val local = PainelSge(listOf(r("1", "Química", m(1, "2026-11-20T08:00:00Z", listOf("2026-11-10")), m(null, "2026-11-20T16:00:00Z"))))
        val pc = painelPc(turmaPc("1", "Química", """{"conteudo":{"erro":"tempo","lidoEm":"2026-11-20T15:00:00.000Z"},"frequencia":{"datas":[],"lidoEm":"2026-11-20T09:00:00.000Z"},
            "planoAula":{"pendentes":9,"lidoEm":"2026-12-20T15:00:00.000Z"},"planoCurso":{"pendentes":0,"ausentes":null,"coberturaErro":"A periodicidade precisa ser definida pelo professor","lidoEm":"2026-11-20T15:00:00.000Z"},
            "pei":{"indisponivel":true,"lidoEm":"2026-11-20T15:00:00.000Z"}}"""))
        val modulos = SgeSincronia.fundirPainel(local, pc, 0, agora, tudo).painel.turmas.single().modulos
        assertEquals(1, modulos[0].quantidade)
        assertEquals("a consulta daqui falhou: vale a do computador", 0, modulos[1].quantidade)
        assertNull(modulos[2].quantidade)
        assertTrue(modulos[3].naoConfigurado)
        assertNull(modulos[4].quantidade)
    }

    @Test fun turmaNovaRespeitaOEscopoEContaDeOutraPessoaNaoMistura() {
        val local = PainelSge(listOf(r("1", "Química", m(0, "2026-11-20T08:00:00Z", emptyList()))))
        val pc = painelPc(turmaPc("1", "Química", "{}"), turmaPc("2", "Física", conteudoPc, "33.03/EM"), turmaPc("3", "Eletiva", conteudoPc, "115.01/EM"), turmaPc("4", "Projeto Integrador", conteudoPc))
        assertEquals(listOf("1", "2"), SgeSincronia.fundirPainel(local, pc, 0, agora, semOcultas).painel.turmas.map { it.turma.id })
        val outro = SgeSincronia.fundirPainel(local, painelPc(turmaPc("77", "Arte", conteudoPc)), 0, agora, tudo)
        assertTrue(outro.outroProfessor); assertFalse(outro.mudou); assertEquals(local, outro.painel)
        // Aparelho novo: recebe tudo o que o computador tem.
        assertEquals(1, SgeSincronia.fundirPainel(PainelSge(), painelPc(turmaPc("1", "Química", conteudoPc)), 0, agora, tudo).painel.turmas.single().modulos[0].quantidade)
        assertFalse(SgeSincronia.fundirPainel(local, null, 0, agora, tudo).mudou)
    }

    @Test fun painelRecebidoPassaNaValidacaoDoBackup() {
        val f = SgeSincronia.fundirPainel(PainelSge(), painelPc(turmaPc("1", "Química", conteudoPc), bim = "null"), 0, agora, tudo)
        val raw = JSONObject().put("turmas", JSONArray(f.painel.turmas.map { it.json() })).toString()
        assertEquals(1, SgeBackup.validar(SgeBackup.criar(mapOf("painel_v2" to raw), "2.23")).resultados)
        assertNull(f.painel.turmas.single().modulos[0].datas!!.inicio)
    }

    private val escolaPc = JSONObject("""{"versao":4,"atualizadoEm":"2026-11-20T15:00:00.000Z","bimestre":$bimestre,"detalhes":{"chamada":true,"planos":true},
        "turmas":[{"id":"1","nome":"13.01/EM","dias":2},{"id":"2","nome":"13.02/EM","dias":0,"erro":"tempo"}],
        "professores":[{"id":"a","nome":"Ana","emDia":[{"turma":"13.01/EM","componente":"Física"}],"itens":[{"turmaId":"1","turma":"13.01/EM","componente":"Química",
          "datas":["2026-05-04","2026-11-12"],"chamada":["2026-11-12","2026-11-13"],"planos":{"planoAula":2,"planoCurso":null,"pei":null},
          "planosAviso":{"planoCurso":"A periodicidade precisa ser definida pelo professor"},"planosEstimado":{"planoAula":"estimado · base: Biologia"}}]}]}""")

    @Test fun coordenacaoTraduzItensDoComputador() {
        val f = SgeSincronia.fundirCoord(CoordPainel(), PainelDocentes(), escolaPc, 0, agora, tudo)
        assertTrue(f.mudou)
        val turma = f.painel.turmas.single() // a 13.02 falhou no computador e não tem componente conhecido
        val quimica = turma.disciplinas.single { it.turma.disciplina == "Química" }.modulos
        assertEquals("só o bimestre atual", listOf(d("2026-11-12")), quimica[0].datas!!.pendentes)
        assertEquals(2, quimica[1].quantidade)
        assertEquals("Biologia", quimica[2].estimadoBase); assertEquals(2, quimica[2].quantidade)
        assertTrue(quimica[3].naoConfigurado); assertNull(quimica[4].quantidade)
        val fisica = turma.disciplinas.single { it.turma.disciplina == "Física" }.modulos
        assertEquals(0, fisica[0].quantidade); assertNull("chamada não confirmada não vira zero", fisica[1].quantidade)
        assertEquals(setOf("Ana"), f.docentes.vinculos.map { it.docente.nome }.toSet()); assertEquals(2, f.docentes.vinculos.size)
        assertEquals("turma com módulo por ler continua na fila", 0L, turma.atualizadoMs)
        assertFalse(SgeSincronia.fundirCoord(f.painel, f.docentes, escolaPc, 0, agora, tudo).mudou)
    }

    @Test fun coordenacaoZeraConteudoDeQuemSaiuDaListaEPreservaOQueNaoFoiLido() {
        fun local(em: String) = CoordPainel(listOf(CoordTurma("1", "13.01/EM", listOf(
            r("1", "Arte", m(3, em, listOf("2026-11-10", "2026-11-11", "2026-11-12")), m(1, em, listOf("2026-11-10"))),
            r("1", "Projeto Integrador", m(4, em, listOf("2026-11-10")))), atualizadoMs = ms(em)),
            CoordTurma("2", "13.02/EM", listOf(r("2", "Arte", m(2, em, listOf("2026-11-10", "2026-11-11")))))))
        val f = SgeSincronia.fundirCoord(local("2026-11-20T08:00:00Z"), PainelDocentes(), escolaPc, 0, agora, tudo).painel
        val (arte, projeto) = f.turmas[0].disciplinas
        assertEquals(listOf(0, 1), arte.modulos.take(2).map { it.quantidade })
        assertEquals(4, projeto.modulos[0].quantidade)
        assertEquals("a 13.02 falhou no computador", 2, f.turmas[1].disciplinas.single().modulos[0].quantidade)
        assertEquals(3, SgeSincronia.fundirCoord(local("2026-11-20T16:00:00Z"), PainelDocentes(), escolaPc, 0, agora, tudo).painel.turmas[0].disciplinas[0].modulos[0].quantidade)
    }
}
