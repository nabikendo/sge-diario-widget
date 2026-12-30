package br.to.seduc.sgediariowidget

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import org.junit.Assume.assumeTrue
import android.content.ContentValues
import android.provider.MediaStore
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import android.content.res.Configuration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.compose
import br.to.seduc.sgediariowidget.widget.*
import kotlinx.coroutines.runBlocking
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.to.seduc.sgediariowidget.data.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SgeUiSmokeTest {
    @get:Rule val compose = createComposeRule()
    private fun resultado(id: String, disciplina: String, pendente: Int, parcial: Boolean = false) = ResultadoTurma(
        TurmaMonitorada(id, "$id/EM", "Escola de demonstração", disciplina),
        listOf(ResultadoModulo(pendente, "Conteúdos pendentes: 24/10 e 27/10. Dados ilustrativos.", coberturaCompleta = !parcial),
            ResultadoModulo(1, "Frequência não concluída: 28/10. Dados ilustrativos.", coberturaCompleta = true),
            ResultadoModulo(0, "Documentos consultados nos períodos iniciados.", aguardando = 3, coberturaCompleta = true),
            ResultadoModulo(0, "Plano de curso conferido.", coberturaCompleta = true),
            ResultadoModulo(0, "Nenhuma pendência verificada.", coberturaCompleta = true)), "01/11 10:30")
    private val rs get() = listOf(resultado("13.01", "Química", 2), resultado("23.01", "Física", 0, true))
    private val coord get() = CoordPainel(rs.map { CoordTurma(it.turma.id, it.turma.nome, listOf(it), atualizado = it.atualizado) }, "Duas turmas consultadas. Dados ilustrativos.")
    private val docentes get() = PainelDocentes(listOf(DocenteRef("exemplo", "Docente de exemplo")), rs.map {
        VinculoDocente(it.turma.id, it.turma.disciplina, DocenteRef("exemplo", "Docente de exemplo")) })
    private fun content(body: @Composable () -> Unit) {
        compose.setContent { SgeTema(1) { Column(Modifier.fillMaxSize()) {
            Text("PRÉVIA · DADOS ILUSTRATIVOS", Modifier.padding(horizontal = 12.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall)
            Box(Modifier.weight(1f)) { body() }
        } } }
    }
    private fun foto(nome: String, janela: Boolean = false) {
        compose.waitForIdle()
        val resolver = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
        val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$nome.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SGEPreview")
        }))
        checkNotNull(resolver.openOutputStream(uri)).use {
            val bitmap = if (janela) InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() else compose.onRoot().captureToImage().asAndroidBitmap()
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
    @Test fun handoffRespeitaProtecaoDaCoordenacao() {
        content {
            val context = LocalContext.current
            val web = remember { WebView(context) }
            val pedido = remember { PedidoHandoff(ContextoHandoff(1, semana = LocalDate.of(2026, 11, 9))) }
            DisposableEffect(web) { onDispose { web.destroy() } }
            AppDiario(web, PainelSge(rs), coord, docentes, emptyList(), false, null, 1, 0, "teste",
                aoTema = {}, aoCor = {}, aoIntroduzido = {}, aoSincronizarPessoal = {}, aoVerificarTurmas = {},
                aoCarregarTurmas = {}, aoAtualizarDocentes = {}, aoCopiarDiagnostico = {}, aoCopiarPagina = {},
                aoSalvarVinculo = { _, _ -> }, aoAdicionarWidget = {}, aoCompartilhar = { _, _ -> },
                aoWebVisivel = {}, bloqueioCoord = true, pedidoHandoff = pedido)
        }
        compose.onNodeWithText("Coordenação protegida").assertIsDisplayed()
        compose.onNodeWithText("Docente de exemplo").assertDoesNotExist()
    }

    @Test fun cartaoAbreDetalheDoModulo() {
        content {
            val context = LocalContext.current
            val web = remember { WebView(context).apply { loadData("<html><body>SGE de demonstração</body></html>", "text/html", "utf-8") } }
            DisposableEffect(web) { onDispose { web.destroy() } }
            AppDiario(web, PainelSge(rs, "Duas turmas consultadas. Dados ilustrativos."), coord, docentes,
                rs.map { it.turma.id to it.turma.nome }, false, null, 1, 0, "prévia ilustrativa",
                aoTema = {}, aoCor = {}, aoIntroduzido = {}, aoSincronizarPessoal = {}, aoVerificarTurmas = {},
                aoCarregarTurmas = {}, aoAtualizarDocentes = {}, aoCopiarDiagnostico = {}, aoCopiarPagina = {},
                aoSalvarVinculo = { _, _ -> }, aoAdicionarWidget = {}, aoCompartilhar = { _, _ -> }, aoWebVisivel = {})
        }
        foto("01-painel")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("13.01"))
        foto("01b-cartoes")
        compose.onNodeWithText("13.01").performClick()
        compose.onAllNodesWithText("PENDÊNCIAS POR MÓDULO")[0].assertExists()
        foto("02-detalhes")
        // Barra flutuante da turma: sincronizar, abrir o SGE e compartilhar, inclusive em planilha.
        compose.onNodeWithContentDescription("Sincronizar esta turma").assertIsDisplayed()
        compose.onNodeWithText("Abrir SGE").assertIsDisplayed()
        compose.onNodeWithContentDescription("Compartilhar").performClick()
        compose.onNodeWithText("Planilha (CSV)").assertIsDisplayed()
        foto("02b-menu-compartilhar", janela = true)
    }
    @Test fun diarioTemPeriodoEmGrupoBotaoDivididoEMenuDeAcoes() {
        val pedidos = mutableListOf<String>()
        content {
            TelaCartoes(FontePainel.PESSOAL, PainelSge(rs, "Consulta ilustrativa."), CoordPainel(), docentes, rs.map { it.turma.id to it.turma.nome },
                Agrupamento.TURMA, {}, {}, { pedidos += "tudo" }, {}, {}, {}, {}, aoHorario = { pedidos += "horario" }, aoHistorico = {}, aoLembrete = {},
                aoMatriz = { pedidos += "aula" }, aoSincronizarRapido = { pedidos += "rapida" })
        }
        // Período: uma escolha só, com o nome inteiro para o leitor de tela.
        fun opcao(nome: String) = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton) and hasContentDescription(nome)
        listOf("Bimestre atual", "1º bimestre", "4º bimestre", "Ano inteiro").forEach { compose.onNode(opcao(it)).assertIsDisplayed() }
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true) and hasContentDescription("bimestre", substring = true, ignoreCase = true)).assertCountEquals(1)
        // Botão dividido: o toque consulta tudo; a seta oferece a verificação rápida.
        compose.onNodeWithContentDescription("Atualizar diário").performClick()
        compose.onNodeWithContentDescription("Outras formas de atualizar").performClick()
        foto("09-botao-dividido", janela = true)
        compose.onNodeWithText("Rápida: só conteúdo e chamada").performClick()
        // Menu do botão +: abre, fecha ao tocar fora e leva à ação.
        compose.onNodeWithText("Lançar aula").assertDoesNotExist()
        compose.onNodeWithContentDescription("Mais ações").performClick()
        listOf("Lembrete", "Histórico", "Meu horário", "Lançar aula").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        foto("10-menu-de-acoes")
        compose.onNodeWithText("Lançar aula").performClick()
        compose.onNodeWithText("Lançar aula").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("tudo", "rapida", "aula"), pedidos) }
    }
    @Test fun puxarParaBaixoConsultaUmaVezENaoRepeteDuranteAConsulta() {
        var pedidos = 0
        var consultando by mutableStateOf(false)
        content {
            TelaCartoes(FontePainel.PESSOAL, PainelSge(rs, "Consulta ilustrativa.", sincronizando = consultando), CoordPainel(), docentes, rs.map { it.turma.id to it.turma.nome },
                Agrupamento.TURMA, {}, {}, { pedidos++; consultando = true }, {}, {}, {}, {})
        }
        val lista = compose.onNode(hasScrollToIndexAction())
        // Rolar para cima ou puxar só um pouco não consulta nada.
        lista.performTouchInput { swipe(center, center + androidx.compose.ui.geometry.Offset(0f, viewConfiguration.touchSlop * 2), 200) }
        compose.runOnIdle { assertEquals(0, pedidos) }
        // Segura no fim para a foto pegar a forma de espera, e solta.
        lista.performTouchInput { down(topCenter + androidx.compose.ui.geometry.Offset(0f, 40f)); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, height * .06f)) } }
        foto("12-puxar-para-atualizar")
        lista.performTouchInput { up() }
        compose.runOnIdle { assertEquals(1, pedidos) }
        // Com a consulta em andamento, puxar de novo não faz outro pedido.
        lista.performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(1, pedidos) }
        compose.mainClock.advanceTimeBy(1_000) // a forma no alto some logo depois que a consulta começa
        compose.runOnIdle { consultando = false }
        lista.performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(2, pedidos) }
    }
    @Test fun progressoEmOndaMostraAndamentoEEspera() {
        content { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            BarraOndulada(.45f, mostrarPercentual = true, rotuloInicio = "Início", rotuloFim = "Escola inteira")
            BarraOndulada(.45f, ativo = false)
            BarraOndulada(null)
            CarregandoFormas()
            Segmentado(listOf("Meu diário", "Coordenação"), 1) {}
            MensagemVazia("Seu diário começa aqui", "Entre com o perfil Servidor no SGE Web.", "Abrir SGE Web")
        } }
        compose.onNodeWithText("45%").assertIsDisplayed()
        compose.onNodeWithContentDescription("Carregando").assertExists()
        foto("11-progresso")
    }
    @Test fun coordenacaoPermiteAgruparPorProfessor() {
        content {
            var por by remember { mutableStateOf(Agrupamento.TURMA) }
            TelaCartoes(FontePainel.COORDENACAO, PainelSge(), coord, docentes, rs.map { it.turma.id to it.turma.nome },
                por, { por = it }, {}, {}, {}, {}, {}, {})
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Professores"))
        compose.onNodeWithText("Professores").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Docente de exemplo"))
        compose.onNodeWithText("Docente de exemplo").assertIsDisplayed()
        foto("03-coordenacao-professor")
    }
    @Test fun introducaoExplicaEstadosEConclui() {
        var terminou = false
        content { TelaIntroducao { terminou = true } }
        foto("04-introducao")
        compose.onNodeWithText("Continuar").performClick()
        compose.onNodeWithText("Continuar").performClick()
        compose.onNodeWithText("Conectar ao SGE").assertIsDisplayed().performClick()
        compose.runOnIdle { check(terminou) }
    }
    @Test fun galeriaTemOsSeisFormatos() {
        content { TelaWidgets {} }
        compose.onNodeWithText("Resumo do diário").assertExists()
        compose.onNodeWithText("Por professor").assertExists()
        compose.onNodeWithText("Cartão em foco").assertExists()
        foto("05-galeria-widgets")
    }
    @OptIn(ExperimentalGlanceApi::class)
    @Test fun widgetsCompactosRenderizamDadosConhecidos() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        SgePainelStore.salvar(context, PainelSge(rs, "Dados ilustrativos."))
        val resumo = runBlocking { ResumoGlanceWidget().compose(context, size = DpSize(170.dp, 170.dp)) }
        val foco = runBlocking { FocoGlanceWidget().compose(context, size = DpSize(340.dp, 180.dp)) }
        lateinit var quadroResumo: FrameLayout
        lateinit var quadroFoco: FrameLayout
        content {
            Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text("Widgets compactos", style = MaterialTheme.typography.headlineMedium)
                Text("Resumo do diário · 2 × 2", style = MaterialTheme.typography.labelLarge)
                AndroidView(factory = { c -> FrameLayout(c).apply { addView(resumo.apply(c, this)); quadroResumo = this } }, modifier = Modifier.size(170.dp))
                Text("Cartão em foco · 4 × 2", style = MaterialTheme.typography.labelLarge)
                AndroidView(factory = { c -> FrameLayout(c).apply { addView(foco.apply(c, this)); quadroFoco = this } }, modifier = Modifier.width(340.dp).height(180.dp))
            }
        }
        compose.onNodeWithText("Widgets compactos").assertIsDisplayed()
        val cortados = mutableListOf<String>()
        fun conferir(v: android.view.View) {
            if (v is android.widget.TextView && v.text.isNotBlank()) {
                val visivel = android.graphics.Rect().let { if (v.getGlobalVisibleRect(it)) it.height() else 0 }
                if (visivel < v.layout.height) cortados += "${v.text} ($visivel de ${v.layout.height})"
            }
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) conferir(v.getChildAt(i))
        }
        foto("06-widgets-compactos")
        compose.runOnIdle {
            conferir(quadroResumo); check(cortados.isEmpty()) { "Texto cortado no resumo 2 × 2: $cortados" }
            conferir(quadroFoco); check(cortados.isEmpty()) { "Texto cortado no cartão em foco 4 × 2: $cortados" }
        }
    }

    @Composable private fun appExemplo(bloqueio: Boolean = false, liberada: Boolean = false, desbloquear: () -> Unit = {}, papel: Int = 0) {
        val context = LocalContext.current
        val web = remember { WebView(context).apply { loadData("<html><body>SGE de demonstração</body></html>", "text/html", "utf-8") } }
        DisposableEffect(web) { onDispose { web.destroy() } }
        AppDiario(web, PainelSge(rs, "Consulta ilustrativa."), coord, docentes, rs.map { it.turma.id to it.turma.nome },
            false, null, 1, 0, "prévia ilustrativa",
            aoTema = {}, aoCor = {}, aoIntroduzido = {}, aoSincronizarPessoal = {}, aoVerificarTurmas = {},
            aoCarregarTurmas = {}, aoAtualizarDocentes = {}, aoCopiarDiagnostico = {}, aoCopiarPagina = {},
            aoSalvarVinculo = { _, _ -> }, aoAdicionarWidget = {}, aoCompartilhar = { _, _ -> }, aoWebVisivel = {},
            papel = papel, perfil = PerfilSge.COORDENACAO, bloqueioCoord = bloqueio, coordDesbloqueada = liberada, aoDesbloquear = desbloquear)
    }
    @Test fun dockExpoeAbasComDescricoesAcessiveisESelecaoAtualizada() {
        content {
            val compacto = Configuration(LocalConfiguration.current).apply {
                screenWidthDp = 411
                screenHeightDp = 800
            }
            CompositionLocalProvider(LocalConfiguration provides compacto) { appExemplo() }
        }
        fun aba(rotulo: String) = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasContentDescription(rotulo)
        compose.onNode(aba("Meu diário")).assertIsDisplayed().assertIsSelected()
        compose.onNode(aba("Coordenação")).assertIsDisplayed().assertIsNotSelected()
        compose.onNode(aba("SGE Web")).assertIsDisplayed().assertIsNotSelected()

        compose.onNode(aba("Coordenação")).performClick()
        compose.onNode(aba("Coordenação")).assertIsSelected()
        compose.onNode(aba("Meu diário")).assertIsNotSelected()
    }
    @Test fun coordenacaoProtegidaNaoExibeDadosAntesDeAutenticar() {
        var liberada by mutableStateOf(false)
        content { appExemplo(bloqueio = true, liberada = liberada, desbloquear = { liberada = true }, papel = 2) }
        compose.onNodeWithText("Coordenação protegida").assertIsDisplayed()
        compose.onNodeWithText("13.01").assertDoesNotExist()
        foto("07-coordenacao-protegida")
        compose.onNodeWithText("Desbloquear").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("13.01"))
        compose.onNodeWithText("13.01").assertExists()
        compose.runOnIdle { liberada = false }
        compose.onNodeWithText("13.01").assertDoesNotExist()
    }
    @Test fun tabletMantemListaAoTrocarDetalhes() {
        assumeTrue(InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration.screenWidthDp >= 840)
        content { appExemplo() }
        compose.onNodeWithText("Escolha um cartão").assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("13.01"))
        compose.onNodeWithText("13.01").performClick()
        compose.onNodeWithText("PENDÊNCIAS POR MÓDULO").assertExists()
        compose.onNodeWithText("Meu diário").assertExists()
        // O nome da tela fica só na lista: o topo não repete.
        compose.onAllNodesWithText("Diário").assertCountEquals(1)
        foto("08-tablet-lista-detalhe")
        compose.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("23.01"))
        compose.onNodeWithText("23.01").performClick()
        compose.onAllNodesWithText("23.01").assertCountEquals(2)
    }
    @Test fun historicoPreservaCoberturaNaoVerificada() {
        val hoje = LocalDate.of(2026, 11, 1)
        val r = rs.first().copy(modulos = rs.first().modulos.mapIndexed { i, m -> if (i == 2) ResultadoModulo() else m })
        val dias = SgeHistorico.registrar(emptyList(), FontePainel.PESSOAL, listOf(r), hoje)
        content { TelaHistorico(dias, FontePainel.PESSOAL, {}, false, {}, hoje) }
        compose.onNodeWithText("Plano de aula: —", substring = true).assertExists()
        foto("09-historico")
    }
    @Test fun relatorioPdfPaginaEAcessoPeloFileProvider() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val registros = (1..36).map { resultado(it.toString(), "Química", 2, it == 2) }
        val g = SgeDashboard.agrupar(registros, Agrupamento.COMPONENTE).single().copy(titulo = "Docente de exemplo · relatório de demonstração")
        val arquivo = SgeRelatorioPdf.criar(File(ctx.cacheDir, "relatorios"), g, FontePainel.COORDENACAO)
        PdfRenderer(ParcelFileDescriptor.open(arquivo, ParcelFileDescriptor.MODE_READ_ONLY)).use { check(it.pageCount >= 3) }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.arquivos", arquivo)
        ctx.contentResolver.openInputStream(uri)!!.use { val inicio = ByteArray(4); check(it.read(inicio) == 4 && String(inicio) == "%PDF") }
        val resolver = ctx.contentResolver
        val destino = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "relatorio-professor-exemplo.pdf")
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/SGEPreview")
        })!!
        resolver.openOutputStream(destino)!!.use { out -> arquivo.inputStream().use { it.copyTo(out) } }
    }

    @OptIn(ExperimentalGlanceApi::class)
    @Test fun widgetDaCoordenacaoOcultaDadosQuandoProtegido() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ctx.getSharedPreferences(SgePainelStore.PREFS_NAME, android.content.Context.MODE_PRIVATE)
        SgeCoordStore.salvar(ctx, coord); SgeDocentesStore.salvar(ctx, docentes)
        prefs.edit().putBoolean("coord_biometria", true).commit()
        try {
            val rv = runBlocking { ProfessorGlanceWidget().compose(ctx, size = DpSize(340.dp, 240.dp)) }
            lateinit var painel: FrameLayout
            content { AndroidView(factory = { c -> FrameLayout(c).apply { painel = this; addView(rv.apply(c, this)) } }, modifier = Modifier.width(340.dp).height(240.dp)) }
            compose.runOnIdle {
                fun textos(v: android.view.View): List<String> = when(v) {
                    is android.widget.TextView -> listOf(v.text.toString())
                    is android.view.ViewGroup -> (0 until v.childCount).flatMap { textos(v.getChildAt(it)) }
                    else -> emptyList()
                }
                val texto = textos(painel).joinToString(" ")
                check(texto.contains("Coordenação protegida")); check(!texto.contains("Docente de exemplo")); check(!texto.contains("13.01"))
            }
            foto("10-widget-protegido")
        } finally { prefs.edit().remove("coord_biometria").commit() }
    }

    @Test fun mapaDaEscolaMostraModulosEAbreCelula() {
        var selecionado = -1
        content { TelaMapa(rs,rs.map { it.turma.id to it.turma.nome },docentes,FiltroAvancado(),emptyMap(),{},{}) { _,m->selecionado=m } }
        compose.onNodeWithText("Mapa da escola").assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction() and hasTestTag("mapa-lista")).performScrollToNode(hasText("13.01"))
        foto("11-mapa-escola")
        compose.onAllNodesWithText("2")[0].performClick()
        compose.runOnIdle { check(selecionado==0) }
    }
    @Test fun loteMostraRecorteEProfessoresAntesDeGerar() {
        var quantidade=0
        content { TelaLote(rs,docentes,FiltroAvancado(),emptyMap(),{}) { gs,_,_,_->quantidade=gs.size } }
        foto("12-relatorios-lote")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Gerar 1 relatório(s) e recibos"))
        compose.onNodeWithText("Gerar 1 relatório(s) e recibos").performClick()
        compose.runOnIdle { check(quantidade==1) }
    }
    @Test fun filtrosAvancadosAplicamModuloESituacao() {
        var aplicado=FiltroAvancado()
        content { FiltrosDialog(FiltroAvancado(modulo=0,estado=2),rs,emptyMap(),docentes,{}) { aplicado=it } }
        compose.onNodeWithText("Aplicar filtros").performClick()
        compose.runOnIdle { check(aplicado.modulo==0 && aplicado.estado==2) }
    }
    @Test fun loteGeraZipPDFsIndividuaisERecibosPaginados() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val grupos=SgeOrganizacao.porProfessor(rs,docentes)
        val longo = grupos.single().copy(titulo="Nome de professor muito longo ".repeat(8),resultados=(1..36).map { resultado(it.toString(),"Componente de demonstração com descrição extensa ".repeat(4),2) },compartilhado=true)
        val reciboLongo=File(ctx.cacheDir,"recibo-longo.pdf")
        reciboLongo.outputStream().use { SgeRelatorioPdf.escreverGrupos(it,listOf(longo),FontePainel.COORDENACAO,recibos=true,escola="Escola ".repeat(25),responsavel="Responsável ".repeat(20),recorte="Recorte selecionado ".repeat(20)) }
        PdfRenderer(ParcelFileDescriptor.open(reciboLongo,ParcelFileDescriptor.MODE_READ_ONLY)).use { check(it.pageCount==1) }
        val lote=SgeRelatoriosLote.criar(File(ctx.cacheDir,"relatorios"),grupos,"Escola de demonstração","Coordenação de exemplo","Todos · dados ilustrativos")
        java.util.zip.ZipFile(lote.zip).use { z ->
            check(z.size() >= grupos.size + 3) { "ZIP com ${z.size()} arquivo(s), esperados ao menos ${grupos.size + 3}" }
            check(z.getEntry("Recebimento-e-ciencia.pdf") != null) { "Recibo ausente no ZIP" }
            check(z.getEntry("SGE-Resumo-para-reuniao.csv") != null) { "CSV de reunião ausente no ZIP" }
        }
        PdfRenderer(ParcelFileDescriptor.open(lote.recibos,ParcelFileDescriptor.MODE_READ_ONLY)).use { check(it.pageCount==grupos.size) }
        // O resumo e o recibo podem caber na mesma página; o PDF de recibos separado acima garante uma folha por grupo.
        PdfRenderer(ParcelFileDescriptor.open(lote.impressao,ParcelFileDescriptor.MODE_READ_ONLY)).use { check(it.pageCount>=grupos.size) }
        listOf(lote.impressao,lote.recibos).forEach { arquivo->
            val uri=ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME,arquivo.name);put(MediaStore.Downloads.MIME_TYPE,"application/pdf");put(MediaStore.Downloads.RELATIVE_PATH,"Download/SGEPreview")
            })!!
            ctx.contentResolver.openOutputStream(uri)!!.use { out->arquivo.inputStream().use { it.copyTo(out) } }
        }
    }
    @Test fun backupRestauraAtomicamenteSemTrocarProtecaoOuSessao() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val prefs=ctx.getSharedPreferences(SgePainelStore.PREFS_NAME,0)
        val original=prefs.all
        try {
            SgePainelStore.salvar(ctx,PainelSge(rs));prefs.edit().putBoolean("coord_biometria",true).putString("web_user_agent","agente-local").commit()
            val b=SgeBackup.validar(SgeBackup.criar(prefs.all,"1.8"))
            prefs.edit().remove("painel_v2").commit();SgeBackup.restaurar(ctx,b)
            check(SgePainelStore.ler(ctx).turmas.size==2);check(prefs.getBoolean("coord_biometria",false));check(prefs.getString("web_user_agent","")=="agente-local")
            val contextoAntigo=SgeSessaoStore.contextoConsulta(ctx)
            SgeSessaoStore.invalidar(ctx)
            runBlocking(contextoAntigo) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { SgePainelStore.salvar(ctx,PainelSge()) } }
            check(SgePainelStore.ler(ctx).turmas.size==2) // resposta atrasada não apaga o backup restaurado

            val invalido=org.json.JSONObject(SgeBackup.criar(prefs.all,"1.8"));invalido.getJSONObject("dados").put("sge_cookies","proibido")
            val antes=prefs.getString("painel_v2","");check(runCatching{ SgeBackup.validar(invalido.toString()) }.isFailure);check(antes==prefs.getString("painel_v2",""))
        } finally { val e=prefs.edit().clear(); original.forEach { (k,v)->when(v) {is String->e.putString(k,v);is Boolean->e.putBoolean(k,v);is Int->e.putInt(k,v);is Long->e.putLong(k,v)} };e.commit() }
    }
    @Test fun atualizadorValidaAPKSignedRealERejeitaDowngradeOuHashDiferente() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val apk=File(ctx.applicationInfo.sourceDir)
        val info=ctx.packageManager.getPackageInfo(ctx.packageName,android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
        // Hash em pedacos, como o app faz: ler o APK inteiro (14 MB) estoura o heap de 16 MB do emulador API 29.
        val md=java.security.MessageDigest.getInstance("SHA-256")
        apk.inputStream().use { e -> val buf=ByteArray(32768); while(true){ val n=e.read(buf); if(n<0) break; md.update(buf,0,n) } }
        val hash=md.digest().joinToString("") { "%02x".format(it) }
        val o=OfertaAtualizacao(ctx.packageName,info.versionName.orEmpty(),info.longVersionCode,29,"teste.apk",apk.length(),hash,"https://github.com/nabikendo/sge-diario-widget/releases/download/latest/teste.apk")
        check(runCatching{ SgeValidadorApk.validar(ctx,apk,o) }.isFailure) // mesma versão: recusa reinstalar/downgrade
        val anterior=ctx.packageManager.getPackageInfo(ctx.packageName,android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES).apply { setLongVersionCode(info.longVersionCode-1) }
        SgeValidadorApk.validar(ctx,apk,o,anterior)
        check(runCatching{ SgeValidadorApk.validar(ctx,apk,o.copy(sha256="0".repeat(64)),anterior) }.isFailure)
        check(runCatching{ SgeValidadorApk.validar(ctx,apk,o.copy(pacote="outro.pacote"),anterior) }.isFailure)
    }
    @Test fun mapaBloqueiaNovamenteAposPerderAutorizacao() {
        var liberada by mutableStateOf(true)
        content { appExemplo(bloqueio=true,liberada=liberada,papel=2) }
        compose.onNodeWithContentDescription("Mais ações").performClick()
        compose.onNodeWithText("Mapa da escola").performClick()
        compose.onNodeWithText("Organizar escola, série e turno").assertExists()
        compose.runOnIdle { liberada=false }
        compose.onNodeWithText("Coordenação protegida").assertIsDisplayed()
        compose.onNodeWithText("Organizar escola, série e turno").assertDoesNotExist()
    }

    @Test fun diagnosticoUnicoIncluiOsDoisPaineisSemCopiarCredenciais() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val prefs=ctx.getSharedPreferences(SgePainelStore.PREFS_NAME,0)
        SgePainelStore.salvar(ctx,PainelSge(rs,mensagem="Consulta pessoal de exemplo"));SgeCoordStore.salvar(ctx,coord)
        prefs.edit().putString("sge_cookies","SEGREDO-NAO-COPIAR").commit()
        try { val texto=SgeDiagnosticoUnico.gerar(ctx);check(texto.contains("Professor: Consulta pessoal de exemplo"));check(texto.contains("Coordenação: Duas turmas consultadas"));check(!texto.contains("SEGREDO-NAO-COPIAR")) }
        finally { prefs.edit().remove("sge_cookies").commit() }
    }
    @Test fun atualizacaoOfereceBaixarOuMaisTardeSemInstalarSozinha() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val prefs=ctx.getSharedPreferences("sge_atualizacoes",0)
        val info=ctx.packageManager.getPackageInfo(ctx.packageName,0)
        prefs.edit().clear().putString("oferta",OfertaAtualizacao(ctx.packageName,"Próxima versão · exemplo",info.longVersionCode+1,29,"SGE.apk",16*1024*1024,"a".repeat(64),"https://github.com/nabikendo/sge-diario-widget/releases/download/latest/SGE.apk","Exemplo de aviso de atualização.").json()).commit()
        try {
            val a=SgeAtualizador(ctx).apply { aberto=true }
            content { AtualizacoesDialog(a) { error("Não deve instalar automaticamente") } }
            compose.onNodeWithText("Baixar atualização").assertIsDisplayed()
            foto("13-atualizacao-app", janela = true)
            compose.onNodeWithText("Mais tarde").performClick()
            compose.runOnIdle { check(!a.aberto && prefs.getLong("adiar_ate",0)>System.currentTimeMillis() && prefs.getLong("download",-1)==-1L) }
        } finally { prefs.edit().clear().commit() }
    }


    @Test fun frequenciaEntreComponentesAgrupaPorBimestreMesETurma() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        fun it(tid: String, t: String, aid: String, a: String, d: String, tipo: TipoInconsistencia = TipoInconsistencia.FALTA_ISOLADA) =
            Inconsistencia(tid, t, aid, a, LocalDate.parse(d), tipo, listOf(AulaMarcada("QUÍMICA", 2)), listOf(AulaMarcada("FÍSICA", 1), AulaMarcada("BIOLOGIA", 3)))
        val itens13 = listOf(it("t1", "13.01/EM", "a1", "Aluno A", "2026-11-05"), it("t1", "13.01/EM", "a1", "Aluno A", "2026-11-12"),
            it("t1", "13.01/EM", "a2", "Aluno B", "2026-10-21", TipoInconsistencia.MISTO))
        val itens23 = listOf(it("t2", "23.01/EM", "a3", "Aluno C", "2026-11-06"))
        SgeConsistenciaStore.salvar(ctx, PainelConsistencia(PeriodoConsistencia.BIMESTRE, LocalDate.of(2026, 10, 19), LocalDate.of(2026, 12, 3),
            listOf(ConsistenciaTurma("t1", "13.01/EM", itens13, 8), ConsistenciaTurma("t2", "23.01/EM", itens23, 8)), mensagem = "Duas turmas verificadas. Dados ilustrativos.",
            bimestres = listOf(JanelaBimestre(4, LocalDate.of(2026, 10, 19), LocalDate.of(2026, 12, 18)))))
        content { TelaConsistenciaFrequencia(PainelDocentes()) }
        compose.onNodeWithText("4º bimestre").assertIsDisplayed()
        compose.onNodeWithText("Novembro", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Outubro", substring = true).assertExists()
        compose.onNodeWithText("Aluno A").assertDoesNotExist()
        foto("frequencia-componentes-fechada")
        compose.onAllNodesWithText("13.01")[0].performClick()
        compose.onNodeWithText("Aluno A").assertIsDisplayed().performClick()
        compose.onNodeWithText("05/11", substring = true).assertIsDisplayed()
        foto("frequencia-componentes-aberta")
    }

    @Test fun muitasFaltasSeparaQuemEstaSemVirAgora() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val sumido = Faltoso("a5", "Aluno E", 6, LocalDate.of(2026, 11, 26), LocalDate.of(2026, 12, 3), true, false, 150, 48, 32, true)
        val voltou = Faltoso("a1", "Aluno A", 3, LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 5), false, false, 150, 17, 11, false)
        SgeConsistenciaStore.salvar(ctx, PainelConsistencia(PeriodoConsistencia.BIMESTRE, LocalDate.of(2026, 10, 19), LocalDate.of(2026, 12, 3),
            listOf(ConsistenciaTurma("t1", "13.01/EM", componentes = 8, faltosos = listOf(sumido, voltou))), mensagem = "Dados ilustrativos."))
        assertEquals(listOf(sumido, voltou), SgeConsistenciaStore.ler(ctx).turmas.single().faltosos)
        content { TelaConsistenciaFrequencia(PainelDocentes()) }
        compose.onNodeWithText("Muitas faltas").assertIsDisplayed()
        compose.onNodeWithText("Sem vir agora (1)").assertIsDisplayed()
        compose.onNodeWithText("6 dias seguidos sem vir, desde 26/11", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Para acompanhar (1)").assertExists()
        foto("muitas-faltas")
        compose.onNodeWithText("Compartilhar lista").performClick()
        compose.onNodeWithText("Confira antes de falar com a família.", substring = true).assertExists()
    }

    // Achada pelo que ela é, e não pelo título: ao rolar, o título sai da tela e a lista não seria mais encontrada.
    private val listaDaTela = hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    @Test fun lancarAulaCopiaConteudoEAvisaFaltas() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val a = resultado("13.01", "QUÍMICA", 2); val b = resultado("13.02", "QUÍMICA", 0)
        SgePainelStore.salvar(ctx, PainelSge(listOf(a, b)))
        SgeTurmasAutomacao.registrar(ctx, b.turma.id, b.turma.nome, mapOf(Componente.QUIMICA to "9"))
        SgeChamadasStore.salvarAlunos(ctx, a.turma.id, listOf(AlunoChamada("901", "1", "Aluno A")))
        SgeChamadasStore.salvarFaltosos(ctx, a.turma.id, listOf(Faltoso("901", "Aluno A", 4, null, null, true, false, 8, 4, 50, false)))
        SgeLancamentosStore.ler(ctx).forEach { SgeLancamentosStore.remover(ctx, it.id) }
        SgeLancamentosStore.adicionar(ctx, LancamentoMatriz("c1", a.turma.id, a.turma.nome, "8", Componente.QUIMICA, "2026-12-01",
            TurmaAutomacao.serieDe(a.turma.nome) ?: "1ª", "h1", null, null, null, "Aula prática"))
        content { TelaLancarAula {} }
        compose.onNodeWithText("4 dias seguidos sem vir").assertIsDisplayed()
        compose.onNode(listaDaTela).performScrollToNode(hasText("Copiar para outra turma"))
        compose.onNodeWithText("Copiar para outra turma").performClick()
        compose.onNode(listaDaTela).performScrollToNode(hasText("Fechar"))
        compose.onNodeWithText("Para quais turmas, e em que dia?").assertExists()
        compose.onNode(hasText("13.02") and isToggleable()).performClick()
        foto("copiar-conteudo")
        compose.onNodeWithText("Copiar").performScrollTo().performClick()
        assertEquals(setOf(a.turma.id, b.turma.id), SgeLancamentosStore.ler(ctx).map { it.turmaId }.toSet())
    }

    @Test fun lancarAulaMostraListaGuardadaEMarcaFalta() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        SgePainelStore.salvar(ctx, PainelSge(listOf(resultado("13.01", "QUÍMICA", 2))))
        SgeChamadasStore.salvarAlunos(ctx, "13.01", listOf(AlunoChamada("901", "1", "Aluno A"), AlunoChamada("902", "2", "Aluno B")))
        content { TelaLancarAula {} }
        compose.onNodeWithText("Lançar aula").assertIsDisplayed()
        compose.onNodeWithText("Aluno A").assertIsDisplayed().performClick()
        compose.onNodeWithText("Faltou").assertIsDisplayed()
        compose.onNodeWithText("1 presente · 1 falta").assertIsDisplayed()
        foto("lancar-aula")
        // A mesma lista vai para o Atlas e o EducLib, só depois de confirmar.
        compose.onNode(listaDaTela).performScrollToNode(hasText("Compartilhar lista"))
        compose.onNodeWithText("(2 estudantes de 1 turma)", substring = true).assertExists()
        compose.onNodeWithText("Compartilhar lista").performClick()
        compose.onNodeWithText("nome completo de 2 estudantes de 1 turma", substring = true).assertExists()
        compose.onNodeWithText("Cancelar").performClick()
    }
}
