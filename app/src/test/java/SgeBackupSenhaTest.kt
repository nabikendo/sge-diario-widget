package br.to.seduc.sgediariowidget

import br.to.seduc.sgediariowidget.data.SgeArquivoTurmas
import br.to.seduc.sgediariowidget.data.SgeBackup
import br.to.seduc.sgediariowidget.data.SgeBackupSenha
import br.to.seduc.sgediariowidget.data.SgeDriveBackup
import com.google.common.truth.Truth.assertThat
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test

class SgeBackupSenhaTest {
    private val json = SgeBackup.criar(mapOf("tema" to 2, "turmas_escola" to """[{"v":"1","t":"Turma Fictícia","tp":"0"}]"""), "2.27.0")
    private fun senha() = "senha-de-teste".toCharArray()

    @Test fun abreComASenhaENaoDeixaNadaLegivel() {
        val arquivo = SgeBackupSenha.cifrar(json, senha())
        assertThat(SgeBackupSenha.cifrado(arquivo)).isTrue()
        assertThat(arquivo.toString(Charsets.ISO_8859_1)).doesNotContain("Turma")
        assertThat(arquivo.toString(Charsets.ISO_8859_1)).doesNotContain("turmas_escola")
        assertThat(SgeBackupSenha.abrir(arquivo, senha()).dados.getInt("tema")).isEqualTo(2)
    }

    @Test fun senhaErradaOuArquivoMexidoNaoAbre() {
        val arquivo = SgeBackupSenha.cifrar(json, senha())
        assertThrows(SgeArquivoTurmas.SenhaIncorreta::class.java) { SgeBackupSenha.abrir(arquivo, "outra-senha".toCharArray()) }
        val mexido = arquivo.copyOf().also { it[it.lastIndex] = (it[it.lastIndex] + 1).toByte() }
        assertThrows(SgeArquivoTurmas.SenhaIncorreta::class.java) { SgeBackupSenha.abrir(mexido, senha()) }
    }

    @Test fun naoConfundeComBackupSemSenhaNemComListaDeTurmas() {
        val lista = SgeArquivoTurmas.cifrar("Número;Nome;Turma", senha())
        listOf(json.toByteArray(), lista, ByteArray(0), "texto\nqualquer".toByteArray()).forEach { assertThat(SgeBackupSenha.cifrado(it)).isFalse() }
        assertThrows(SgeArquivoTurmas.FormatoInvalido::class.java) { SgeBackupSenha.abrir(lista, senha()) }
        assertThrows(SgeArquivoTurmas.FormatoInvalido::class.java) { SgeArquivoTurmas.decifrar(SgeBackupSenha.cifrar(json, senha()), senha()) }
    }

    @Test fun cabeNoLimiteMesmoComOBackupNoTamanhoMaximo() {
        val maior = SgeBackupSenha.cifrar("x".repeat(SgeBackup.LIMITE), senha())
        assertThat(maior.size).isAtMost(SgeBackupSenha.LIMITE)
    }

    // ---- Google Drive de mentira: guarda os arquivos do app, o mais novo primeiro ----

    private val original = SgeDriveBackup.servidor
    @After fun voltarAoGoogle() { SgeDriveBackup.servidor = original }
    private class Drive(val recusaApagar: Boolean = false) {
        val arquivos = linkedMapOf<String, ByteArray>()
        private var proximo = 1
        fun guardar(conteudo: ByteArray) = "id${proximo++}".also { arquivos[it] = conteudo }
        private fun ok(corpo: ByteArray) = ServidorDeTeste.Resposta(200, corpo)
        fun responder(p: ServidorDeTeste.Pedido): ServidorDeTeste.Resposta {
            if (p.cabecalhos["authorization"] != "Bearer token") return ServidorDeTeste.Resposta(401)
            val caminho = p.caminho.substringBefore('?'); val id = caminho.substringAfter("/files", "").removePrefix("/")
            return when {
                p.metodo == "DELETE" -> if (recusaApagar) ServidorDeTeste.Resposta(403) else ServidorDeTeste.Resposta(if (arquivos.remove(id) != null) 204 else 404)
                p.metodo == "POST" && id.isEmpty() -> {
                    val limite = p.cabecalhos.getValue("content-type").substringAfter("boundary=")
                    val texto = p.corpo.toString(Charsets.ISO_8859_1)
                    val parte = texto.split("--$limite")[2].substringAfter("\r\n\r\n").removeSuffix("\r\n")
                    ok("""{"id":"${guardar(parte.toByteArray(Charsets.ISO_8859_1))}"}""".toByteArray())
                }
                p.metodo == "POST" -> { check(p.cabecalhos["x-http-method-override"] == "PATCH"); arquivos[id] = p.corpo; ok("{}".toByteArray()) }
                id.isEmpty() -> ok(JSONObject().put("files", JSONArray(arquivos.keys.reversed().map { JSONObject().put("id", it) })).toString().toByteArray())
                else -> arquivos[id]?.let(::ok) ?: ServidorDeTeste.Resposta(404)
            }
        }
    }
    private fun comDrive(drive: Drive, acao: () -> Unit) = ServidorDeTeste(drive::responder).use { SgeDriveBackup.servidor = it.endereco; acao() }

    /** O Drive guarda versões anteriores por semanas: a cópia sem senha tem de sair inteira, não só ser substituída. */
    @Test fun copiaComSenhaTiraDoDriveAAntigaSemSenha() {
        val drive = Drive()
        comDrive(drive) {
            SgeDriveBackup.enviar("token", json)
            assertThat(SgeDriveBackup.baixar("token").toString(Charsets.UTF_8)).isEqualTo(json)
            val cifrado = SgeBackupSenha.cifrar(json, senha())
            assertThat(SgeDriveBackup.enviarComSenha("token", cifrado)).isTrue()
            assertThat(drive.arquivos.keys).containsExactly("id2")
            assertThat(SgeDriveBackup.baixar("token")).isEqualTo(cifrado)
        }
    }

    @Test fun avisaQuandoAAntigaNaoSaiEAindaRestauraANova() {
        val drive = Drive(recusaApagar = true)
        comDrive(drive) {
            SgeDriveBackup.enviar("token", json)
            val cifrado = SgeBackupSenha.cifrar(json, senha())
            assertThat(SgeDriveBackup.enviarComSenha("token", cifrado)).isFalse()
            assertThat(SgeDriveBackup.baixar("token")).isEqualTo(cifrado)
        }
    }

    @Test fun naoApagaACopiaDoAplicativoDeComputador() {
        val drive = Drive()
        val doDesktop = drive.guardar("""{"formato":1,"origem":"desktop"}""".toByteArray())
        val semOrigem = drive.guardar("""{"formato":1}""".toByteArray())
        val doAndroid = drive.guardar(json.toByteArray())
        comDrive(drive) { assertThat(SgeDriveBackup.enviarComSenha("token", SgeBackupSenha.cifrar(json, senha()))).isTrue() }
        assertThat(drive.arquivos.keys).containsAtLeast(doDesktop, semOrigem)
        assertThat(drive.arquivos.keys).doesNotContain(doAndroid)
    }

    @Test fun semSenhaContinuaSubstituindoOMesmoArquivo() {
        val drive = Drive()
        comDrive(drive) { SgeDriveBackup.enviar("token", json); SgeDriveBackup.enviar("token", json) }
        assertThat(drive.arquivos.keys).containsExactly("id1")
    }

    @Test fun falhaAoCriarNaoMexeNaCopiaQueJaExiste() {
        val drive = Drive(); drive.guardar(json.toByteArray())
        ServidorDeTeste { p -> if (p.metodo == "POST") ServidorDeTeste.Resposta(500) else drive.responder(p) }.use {
            SgeDriveBackup.servidor = it.endereco
            assertThrows(SgeDriveBackup.Falha::class.java) { SgeDriveBackup.enviarComSenha("token", SgeBackupSenha.cifrar(json, senha())) }
        }
        assertThat(drive.arquivos.keys).containsExactly("id1")
    }

    @Test fun driveVazioAvisaQueNaoHaBackup() {
        comDrive(Drive()) { assertThrows(SgeDriveBackup.SemBackup::class.java) { SgeDriveBackup.baixar("token") } }
    }
}
