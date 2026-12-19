package br.to.seduc.sgediariowidget.data

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SgeAreasTest {
    private val nc = ResultadoModulo(0, "1 registros. Cobertura não verificada: A periodicidade precisa ser definida pelo professor", coberturaCompleta = false)
    private val ok = ResultadoModulo(0, "ok", coberturaCompleta = true)
    private fun r(turma: String, disc: String, curso: ResultadoModulo) =
        ResultadoTurma(TurmaMonitorada(turma, "$turma/EM", "Escola", disc), listOf(ok, ok, ok, curso, ok), "14/12 10:00")

    @Test fun areasDaBnccSemAcentoNemMaiuscula() {
        assertEquals("Ciências Humanas", SgeAreas.area("HISTÓRIA"))
        assertEquals("Ciências Humanas", SgeAreas.area("Geografia"))
        assertEquals("Ciências da Natureza", SgeAreas.area("Química"))
        assertEquals("Linguagens", SgeAreas.area("EDUCAÇÃO FÍSICA"))
        assertEquals("Matemática", SgeAreas.area("Matemática"))
        assertNull(SgeAreas.area("Projeto de Vida"))
        assertNull(SgeAreas.area(""))
        assertEquals("Linguagens", SgeAreas.area("LÍNGUA PORTUGUESA E SUAS LITERATURAS – REDAÇÃO"))
        assertNull(SgeAreas.area("LETRAMENTO EM LINGUA PORTUGUESA"))
        assertNull(SgeAreas.area("Artesanato"))
    }

    @Test fun referenciaDoColegaDaAreaSenaoBimestralForaDaBnccNada() {
        val colegas = listOf("Matemática" to "1", "Sociologia" to "4", "Geografia" to "3", "Filosofia" to null)
        assertEquals(ReferenciaPeriodicidade("3", "Geografia"), SgeAreas.escolher("História", colegas))
        assertEquals(ReferenciaPeriodicidade(null, SgeAreas.BIMESTRAL), SgeAreas.escolher("Física", colegas))
        assertNull(SgeAreas.escolher("Projeto de Vida", colegas))
        assertEquals(ReferenciaPeriodicidade(null, SgeAreas.SEMESTRAL), SgeAreas.escolher("Física", colegas, SgeAreas.SEMESTRAL))
        assertEquals(ReferenciaPeriodicidade(null, SgeAreas.BIMESTRAL), SgeAreas.escolher("Geografia", listOf("GEOGRAFIA" to "3")))
    }

    @Test fun pedidosSoParaQuemNuncaCadastrou() {
        val resultados = listOf(
            r("1", "Geografia", ok), r("1", "História", nc), r("1", "Projeto de Vida", nc),
            r("1", "Filosofia", nc.copy(aprovados = 2))
        )
        val codigos = mapOf("Geografia" to "3")
        val p = SgeAreas.pedidos(resultados) { d, i -> if (i == 3) codigos[d] else null }
        assertEquals(listOf(SgeAreas.Pedido("História", 3, ReferenciaPeriodicidade("3", "Geografia"))), p)
        val comPei = listOf(r("2", "História", ok).let { it.copy(modulos = it.modulos.toMutableList().also { m -> m[4] = nc }) })
        assertEquals(listOf(SgeAreas.Pedido("História", 4, ReferenciaPeriodicidade(null, SgeAreas.SEMESTRAL))), SgeAreas.pedidos(comPei) { _, _ -> null })
    }

    @Test fun peiSoContaCursando() {
        val alunos = listOf(AlunoDaTurma("10", "1", "A", true), AlunoDaTurma("11", "2", "B", false), AlunoDaTurma("12", "3", "C", true))
        val f = SgeAreas.filtrarCursando(listOf("10", "11", "12", "13").map { SgeAreas.Elegivel(it) }, alunos)
        assertEquals(setOf("10", "12"), f.codigos)
        assertTrue(f.conferido)
    }

    @Test fun peiSemDiarioOuCodigosDiferentesNaoZera() {
        assertEquals(SgeAreas.FiltroPei(setOf("1"), false, false),
            SgeAreas.filtrarCursando(listOf(SgeAreas.Elegivel("1", "Cursando"), SgeAreas.Elegivel("2", "Transferido")), emptyList()))
        val diario = listOf(AlunoDaTurma("1", "1", "Ana", true), AlunoDaTurma("2", "2", "Bia", true))
        // Única elegível já transferida (cursou só o 1º semestre), com o formato confirmado: não conta.
        assertEquals(emptySet<String>(), SgeAreas.filtrarCursando(listOf(SgeAreas.Elegivel("900")), diario, formatoConfirmado = true).codigos)
        assertEquals(SgeAreas.FiltroPei(emptySet(), true, true), SgeAreas.filtrarCursando(listOf(SgeAreas.Elegivel("900")), diario, idsConhecidos = listOf("2")))
        // Sem confirmação, código que não bate pode ser só formato diferente: conta como antes, sem zerar.
        assertEquals(SgeAreas.FiltroPei(setOf("900", "901"), false, false),
            SgeAreas.filtrarCursando(listOf(SgeAreas.Elegivel("900"), SgeAreas.Elegivel("901")), diario))
        // Códigos de outro formato, mas com nome: casa pelo nome.
        assertEquals(setOf("900"), SgeAreas.filtrarCursando(listOf(SgeAreas.Elegivel("900", nome = "ANA"), SgeAreas.Elegivel("901", nome = "Carla")), diario).codigos)
    }

    @Test fun estimadoApareceNoResumoComBase() {
        val m = ResultadoModulo(4, "${SgeAreas.PREFIXO_ESTIMADO}Geografia (nenhum cadastro ainda; periodicidade bimestral). 4 documentos ausentes", coberturaCompleta = true)
        assertEquals("Geografia", m.estimadoBase)
        assertEquals("≈4", m.resumo())
        assertFalse(m.naoConfigurado)
        assertNull(ok.estimadoBase)
    }

    @Test fun codigoDaBimestralNoSeletor() {
        val form = org.jsoup.Jsoup.parse("""<select id="TipoPeriodicidade"><option value="">Selecione</option><option value="1">Mensal</option><option value="3">Bimestral</option></select>""")
        assertEquals("3", SgeParsing.codigoBimestral(form))
        assertNull(SgeParsing.codigoBimestral(org.jsoup.Jsoup.parse("""<input id="TipoPeriodicidade" value="2">""")))
        assertEquals("6", SgeParsing.codigoPeriodicidade(org.jsoup.Jsoup.parse("""<select id="TipoPeriodicidade"><option value="6">Semestral</option></select>"""), "semestral"))
    }

    @Test fun projetoIntegradorPeloNome() {
        assertTrue(SgeAreas.ehProjetoIntegrador("PROJETO INTEGRADOR"))
        assertTrue(SgeAreas.ehProjetoIntegrador("Projetos Integradores II"))
        assertFalse(SgeAreas.ehProjetoIntegrador("Projeto de Vida"))
    }

    @Test fun nomeDoElegivelPeloSgeOuPeloDiario() {
        val m = SgeAreas.nomesDosElegiveis(
            listOf(SgeAreas.Elegivel("1", nome = "Ícaro  Heitor"), SgeAreas.Elegivel("2"), SgeAreas.Elegivel("3")),
            listOf(AlunoDaTurma("2", "1", "VYTOR GABRIEL", true)))
        assertEquals("icaro heitor", m["1"])
        assertEquals("vytor gabriel", m["2"])
        assertFalse("3" in m)
    }

    @Test fun regrasCompartilhadasComOComputador() {
        val f = Fixtures.json("areas.json")

        val areas = f.getJSONArray("areas")
        for (i in 0 until areas.length()) {
            val c = areas.getJSONObject(i)
            assertEquals(c.getString("componente"), Fixtures.textoOuNulo(c, "esperado"), SgeAreas.area(c.getString("componente")))
        }

        val projetos = f.getJSONArray("projetoIntegrador")
        for (i in 0 until projetos.length()) {
            val c = projetos.getJSONObject(i)
            assertEquals(c.getString("componente"), c.getBoolean("esperado"), SgeAreas.ehProjetoIntegrador(c.getString("componente")))
        }

        val referencias = f.getJSONArray("referencia")
        for (i in 0 until referencias.length()) {
            val c = referencias.getJSONObject(i)
            val colegasJson = c.getJSONArray("colegas")
            val colegas = (0 until colegasJson.length()).map {
                val o = colegasJson.getJSONObject(it)
                o.getString("componente") to Fixtures.textoOuNulo(o, "codigo")
            }
            val padrao = if (c.has("padrao")) c.getString("padrao") else SgeAreas.BIMESTRAL
            val esperado = if (c.isNull("esperado")) null else c.getJSONObject("esperado").let {
                ReferenciaPeriodicidade(Fixtures.textoOuNulo(it, "codigo"), it.getString("base"))
            }
            assertEquals(c.optString("nome"), esperado, SgeAreas.escolher(c.getString("componente"), colegas, padrao))
        }

        val pei = f.getJSONArray("pei")
        for (i in 0 until pei.length()) {
            val c = pei.getJSONObject(i)
            val elegiveisJson = c.getJSONArray("elegiveis")
            val elegiveis = (0 until elegiveisJson.length()).map {
                val o = elegiveisJson.getJSONObject(it)
                SgeAreas.Elegivel(o.getString("codigo"), Fixtures.textoOuNulo(o, "situacao"), Fixtures.textoOuNulo(o, "nome"))
            }
            val alunosJson = c.getJSONArray("alunos")
            val alunos = (0 until alunosJson.length()).map {
                val o = alunosJson.getJSONObject(it)
                AlunoDaTurma(o.getString("id"), "", o.getString("nome"), o.getBoolean("cursando"))
            }
            val ids = c.optJSONArray("idsConhecidos")?.let { arr -> (0 until arr.length()).map { arr.getString(it) } }.orEmpty()
            val esperadoJson = c.getJSONObject("esperado")
            val codigos = esperadoJson.getJSONArray("codigos")
            val esperado = SgeAreas.FiltroPei(
                (0 until codigos.length()).map { codigos.getString(it) }.toSet(),
                esperadoJson.getBoolean("conferido"), esperadoJson.getBoolean("formatoConfirmado"),
            )
            assertEquals(c.optString("nome"), esperado, SgeAreas.filtrarCursando(elegiveis, alunos, ids, c.optBoolean("formatoConfirmado", false)))
        }

        val nomes = f.getJSONArray("nomesElegiveis")
        for (i in 0 until nomes.length()) {
            val c = nomes.getJSONObject(i)
            val elegiveisJson = c.getJSONArray("elegiveis")
            val elegiveis = (0 until elegiveisJson.length()).map {
                val o = elegiveisJson.getJSONObject(it)
                SgeAreas.Elegivel(o.getString("codigo"), nome = Fixtures.textoOuNulo(o, "nome"))
            }
            val alunosJson = c.getJSONArray("alunos")
            val alunos = (0 until alunosJson.length()).map {
                val o = alunosJson.getJSONObject(it)
                AlunoDaTurma(o.getString("id"), "", o.getString("nome"), true)
            }
            val esperadoJson = c.getJSONObject("esperado")
            val esperado = esperadoJson.keys().asSequence().associateWith { esperadoJson.getString(it) }
            assertEquals(c.optString("nome"), esperado, SgeAreas.nomesDosElegiveis(elegiveis, alunos))
        }

        val periodicidades = f.getJSONArray("periodicidade")
        for (i in 0 until periodicidades.length()) {
            val c = periodicidades.getJSONObject(i)
            val form = org.jsoup.Jsoup.parse(c.getString("html"))
            assertEquals(c.optString("nome"), Fixtures.textoOuNulo(c, "esperado"), SgeParsing.codigoPeriodicidade(form, c.optString("periodicidade", "bimestral")))
        }
    }
}
