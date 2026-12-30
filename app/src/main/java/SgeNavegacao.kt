package br.to.seduc.sgediariowidget

import br.to.seduc.sgediariowidget.worker.SgeSyncWorker
import java.net.URL

/**
 * O que o SGE Web pode abrir dentro do app. Só o endereço oficial fica aqui, onde estão a sessão e a ponte
 * JavaScript do lançamento; o resto abre no navegador do aparelho. É a mesma regra do app de computador
 * (`desktop-next/electron/sge/constantes.js`).
 */
object SgeNavegacao {
    enum class Destino { AQUI, AQUI_COM_HTTPS, FORA }
    private val oficial = URL(SgeSyncWorker.BASE)

    private fun ler(endereco: String?): URL? = runCatching { URL(endereco) }.getOrNull()
    private fun mesmoSite(u: URL) = u.host.equals(oficial.host, ignoreCase = true) && u.userInfo == null

    /**
     * Compara protocolo, domínio e porta, nunca o começo do texto: "https://sge…com.br.outro-site.com" e
     * "https://sge…com.br@outro-site.com" começam com o endereço do SGE, mas são de outro site.
     */
    fun ehSge(endereco: String?): Boolean {
        val u = ler(endereco) ?: return false
        return u.protocol == "https" && mesmoSite(u) && (u.port == -1 || u.port == 443)
    }

    /** [paginaInteira] falso é um quadro dentro da página do SGE, que o próprio SGE escolheu mostrar. */
    fun destino(endereco: String, paginaInteira: Boolean): Destino = when (endereco.substringBefore(':').lowercase()) {
        "about", "blob", "data" -> Destino.AQUI
        "http", "https" -> when {
            !paginaInteira || ehSge(endereco) -> Destino.AQUI
            ler(endereco)?.let { it.protocol == "http" && mesmoSite(it) && it.port in setOf(-1, 80) } == true -> Destino.AQUI_COM_HTTPS
            else -> Destino.FORA
        }
        else -> Destino.FORA
    }

    /** Página de outro site já abrindo. Só http e https: as páginas de erro do próprio WebView têm esquema à parte. */
    fun outroSite(endereco: String?): Boolean =
        endereco != null && endereco.startsWith("http", ignoreCase = true) && destino(endereco, paginaInteira = true) == Destino.FORA

    fun comHttps(endereco: String): String = ler(endereco)!!.let { SgeSyncWorker.BASE + it.file + (it.ref?.let { r -> "#$r" } ?: "") }
}
