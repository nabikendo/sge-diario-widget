package br.to.seduc.sgediariowidget

import android.content.ContentValues
import android.graphics.Bitmap
import android.provider.MediaStore
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import br.to.seduc.sgediariowidget.data.*
import br.to.seduc.sgediariowidget.worker.SgeSyncWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** O que só um Android de verdade confere: janelas de senha, a cifra do sistema, o WebView e o agendador. */
@RunWith(AndroidJUnit4::class)
class SgeSegurancaNoAparelhoTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentacao = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = instrumentacao.targetContext

    private fun foto(nome: String) {
        compose.waitForIdle()
        val uri = checkNotNull(ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$nome.png"); put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SGEPreview")
        }))
        checkNotNull(ctx.contentResolver.openOutputStream(uri)).use { check(instrumentacao.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test fun criarBackupSoComSenhaRepetidaIgual() {
        val pedidos = mutableListOf<String?>()
        compose.setContent { SgeTema(1) { DialogoCriarBackup(nuvem = true, aoCriar = { pedidos += it?.concatToString() }, aoCancelar = { pedidos += "cancelou" }) } }
        compose.onNodeWithText("Senha (mín. 8 caracteres)").performTextInput("segredo123")
        compose.onNodeWithText("Repita a senha").performTextInput("segredo12")
        compose.onNodeWithText("Enviar com senha").assertIsNotEnabled()
        compose.onNodeWithText("Repita a senha").performTextInput("3")
        foto("backup-criar-com-senha")
        compose.onNodeWithText("Enviar com senha").assertIsEnabled().performClick()
        compose.onNodeWithText("Sem senha").performClick()
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(listOf("segredo123", null, "cancelou"), pedidos)
    }

    @Test fun backupComSenhaAbreNoAparelhoEAvisaSenhaErrada() {
        val arquivo = SgeBackupSenha.cifrar(SgeBackup.criar(mapOf("tema" to 2), "2.27.0"), "segredo123".toCharArray())
        var errada by mutableStateOf(false)
        var aberto: SgeBackup.Validado? = null
        compose.setContent { SgeTema(1) { DialogoAbrirBackup(errada, aoAbrir = { senha ->
            try { aberto = SgeBackupSenha.abrir(arquivo, senha) } catch (_: SgeArquivoTurmas.SenhaIncorreta) { errada = true }
        }, aoCancelar = {}) } }
        compose.onNodeWithText("Senha do backup").performTextInput("segredo12")
        compose.onNodeWithText("Abrir").performClick()
        compose.onNodeWithText("Senha incorreta", substring = true).assertIsDisplayed()
        foto("backup-senha-errada")
        assertNull(aberto)
        compose.onNodeWithText("Senha do backup").performTextInput("3")
        compose.onNodeWithText("Abrir").performClick()
        compose.waitForIdle()
        assertEquals(2, aberto?.dados?.getInt("tema"))
    }

    /** Abre a página no endereço do SGE, sem internet: o conteúdo é este texto. */
    private fun lerSaida(corpo: String): SgeEncerrarSessao.Pedido? {
        val pronto = CountDownLatch(1); var bruto: String? = null
        instrumentacao.runOnMainSync {
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.blockNetworkLoads = true
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) { view.evaluateJavascript(SgeEncerrarSessao.SCRIPT) { bruto = it; pronto.countDown() } }
                }
                loadDataWithBaseURL(SgeSyncWorker.BASE + "/", "<html><body>$corpo</body></html>", "text/html", "utf-8", null)
            }
        }
        assertTrue("o WebView não respondeu", pronto.await(30, TimeUnit.SECONDS))
        return SgeEncerrarSessao.ler(bruto)
    }

    @Test fun sairUsaOBotaoDaPaginaDoSge() {
        assertEquals(SgeEncerrarSessao.Pedido(SgeSyncWorker.BASE + "/Acesso/Sair", false, emptyMap()), lerSaida("<a href='/Acesso/Sair'>Sair</a>"))
        assertEquals(SgeEncerrarSessao.Pedido(SgeSyncWorker.BASE + "/Conta/LogOff", true, mapOf("t" to "1")),
            lerSaida("<form method='post' action='/Conta/LogOff'><input type='hidden' name='t' value='1'></form>"))
        assertNull(lerSaida("<a href='https://outro.example/Acesso/Sair'>Sair</a>"))
    }

    @Test fun compartilharMarcaAHoraDeApagar() {
        val arquivo = File(SgeArquivosTemporarios.pasta(ctx).apply { mkdirs() }, "SGE-teste.pdf").apply { writeText("x"); setLastModified(1L) }
        SgeArquivosTemporarios.usar(ctx, arquivo)
        assertTrue(System.currentTimeMillis() - arquivo.lastModified() < 60_000L)
        val trabalho = WorkManager.getInstance(ctx).getWorkInfosForUniqueWork("sge_apagar_relatorios").get().singleOrNull()
        assertNotNull(trabalho)
        assertEquals(WorkInfo.State.ENQUEUED, trabalho!!.state)
        assertTrue(SgeArquivosTemporarios.limpar(SgeArquivosTemporarios.pasta(ctx)))
        arquivo.delete()
    }
}
