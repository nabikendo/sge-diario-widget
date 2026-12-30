package br.to.seduc.sgediariowidget.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Backup na pasta oculta do aplicativo no Google Drive (appDataFolder).
 * O app só enxerga o que ele mesmo gravou; nada aparece no Drive do usuário.
 * O conteúdo é o mesmo JSON de [SgeBackup], sem senha, cookies ou sessão do SGE, cifrado se a pessoa quis senha.
 */
object SgeDriveBackup {
    const val ESCOPO = "https://www.googleapis.com/auth/drive.appdata"
    const val ARQUIVO = "sge-diario-backup.json"
    /** Só os testes trocam, por um servidor local. */
    internal var servidor = "https://www.googleapis.com"
    private val api get() = "$servidor/drive/v3/files"
    private val upload get() = "$servidor/upload/drive/v3/files"

    class SemBackup : Exception("Nenhum backup do SGE Diário foi encontrado no Google Drive desta conta.")
    class Falha(val codigo: Int) : IOException("Erro $codigo do Google Drive")

    private fun conexao(url: String, token: String, metodo: String = "GET"): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            // HttpURLConnection não aceita PATCH; o Google aceita o método por cabeçalho.
            requestMethod = if (metodo == "PATCH") "POST" else metodo
            if (metodo == "PATCH") setRequestProperty("X-HTTP-Method-Override", "PATCH")
            setRequestProperty("Authorization", "Bearer $token")
            connectTimeout = 15_000
            readTimeout = 30_000
        }

    private fun checar(c: HttpURLConnection) {
        if (c.responseCode !in 200..299) throw Falha(c.responseCode)
    }

    /** O mais recente primeiro: se uma cópia antiga não pôde ser apagada, a nova é que vale. */
    private fun procurarIds(token: String): List<String> {
        val q = URLEncoder.encode("name='$ARQUIVO'", "UTF-8")
        val c = conexao("$api?spaces=appDataFolder&q=$q&orderBy=${URLEncoder.encode("modifiedTime desc", "UTF-8")}&fields=files(id)&pageSize=20", token)
        try {
            checar(c)
            val corpo = c.inputStream.use { it.readBytesLimitados(64 * 1024) }.toString(Charsets.UTF_8)
            val arquivos = JSONObject(corpo).getJSONArray("files")
            return List(arquivos.length()) { arquivos.getJSONObject(it).getString("id") }
        } finally {
            c.disconnect()
        }
    }

    private fun enviarCorpo(c: HttpURLConnection, tipo: String, corpo: ByteArray) {
        try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", tipo)
            c.setFixedLengthStreamingMode(corpo.size)
            c.outputStream.use { it.write(corpo) }
            checar(c)
            c.inputStream.use { it.readBytesLimitados(64 * 1024) }
        } finally {
            c.disconnect()
        }
    }

    /** Cria o arquivo na primeira vez e o substitui nas seguintes (um único backup por conta). */
    fun enviar(token: String, json: String) {
        val conteudo = json.toByteArray(Charsets.UTF_8)
        require(conteudo.size <= SgeBackup.LIMITE) { "Backup maior que 10 MB." }
        val id = procurarIds(token).firstOrNull()
        if (id == null) criar(token, conteudo, "application/json")
        else enviarCorpo(conexao("$upload/$id?uploadType=media&fields=id", token, "PATCH"), "application/json", conteudo)
    }

    /**
     * Substituir o conteúdo não basta aqui: o Drive guarda as versões anteriores de um arquivo por uns 30 dias, e a
     * anterior pode ser a cópia sem senha. Por isso cria um arquivo novo e só depois apaga os antigos, inteiros.
     * Devolve false se a cópia nova foi enviada, mas alguma antiga continuou no Drive.
     */
    fun enviarComSenha(token: String, cifrado: ByteArray): Boolean {
        require(cifrado.size <= SgeBackupSenha.LIMITE) { "Backup maior que 10 MB." }
        val antigos = procurarIds(token)
        criar(token, cifrado, "application/octet-stream")
        return antigos.map { id -> runCatching { doDesktop(baixarId(token, id)) || apagar(token, id) }.getOrDefault(false) }.all { it }
    }

    private fun criar(token: String, conteudo: ByteArray, tipo: String) {
        val limite = "sge-diario-" + System.nanoTime()
        val meta = JSONObject().put("name", ARQUIVO).put("parents", JSONArray().put("appDataFolder")).toString()
        val corpo = ByteArrayOutputStream().apply {
            write("--$limite\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n".toByteArray(Charsets.UTF_8))
            write("--$limite\r\nContent-Type: $tipo\r\n\r\n".toByteArray(Charsets.UTF_8))
            write(conteudo)
            write("\r\n--$limite--".toByteArray(Charsets.UTF_8))
        }.toByteArray()
        enviarCorpo(conexao("$upload?uploadType=multipart&fields=id", token, "POST"), "multipart/related; boundary=$limite", corpo)
    }

    /** O app de computador já usou este mesmo nome; a cópia dele não é nossa para apagar (ver docs/backup.md). */
    private fun doDesktop(conteudo: ByteArray): Boolean = runCatching { JSONObject(conteudo.toString(Charsets.UTF_8)) }.getOrNull()
        ?.let { it.optString("origem") == "desktop" || it.optInt("formato") == 1 } == true

    private fun apagar(token: String, id: String): Boolean {
        val c = conexao("$api/$id", token, "DELETE")
        try { return c.responseCode in 200..299 || c.responseCode == 404 } finally { c.disconnect() }
    }

    /** Devolve o conteúdo do backup; a senha, a validação e a confirmação ficam com quem chama. */
    fun baixar(token: String): ByteArray = baixarId(token, procurarIds(token).firstOrNull() ?: throw SemBackup())

    private fun baixarId(token: String, id: String): ByteArray {
        val c = conexao("$api/$id?alt=media", token)
        try {
            checar(c)
            return c.inputStream.use { it.readBytesLimitados(SgeBackupSenha.LIMITE) }
        } finally {
            c.disconnect()
        }
    }
}
