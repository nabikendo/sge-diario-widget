package br.to.seduc.sgediariowidget

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Servidor HTTP mínimo, só neste computador: os testes não falam com o SGE nem com o Google. */
class ServidorDeTeste(private val responder: (Pedido) -> Resposta) : Closeable {
    class Pedido(val metodo: String, val caminho: String, val cabecalhos: Map<String, String>, val corpo: ByteArray)
    class Resposta(val codigo: Int, val corpo: ByteArray = ByteArray(0), val cabecalhos: Map<String, String> = emptyMap())

    private val porta = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    val pedidos = CopyOnWriteArrayList<Pedido>()
    val endereco = "http://${porta.inetAddress.hostAddress}:${porta.localPort}"

    init {
        thread(isDaemon = true) {
            while (!porta.isClosed) runCatching {
                porta.accept().use { s ->
                    val p = ler(s.getInputStream())
                    pedidos += p
                    val r = responder(p)
                    s.getOutputStream().apply {
                        write("HTTP/1.1 ${r.codigo} Teste\r\nContent-Length: ${r.corpo.size}\r\nConnection: close\r\n".toByteArray())
                        r.cabecalhos.forEach { (k, v) -> write("$k: $v\r\n".toByteArray()) }
                        write("\r\n".toByteArray()); write(r.corpo); flush()
                    }
                }
            }
        }
    }

    private fun linha(e: InputStream): String {
        val b = ByteArrayOutputStream()
        while (true) { val n = e.read(); if (n < 0 || n == '\n'.code) break; if (n != '\r'.code) b.write(n) }
        return b.toString("UTF-8")
    }
    private fun ler(e: InputStream): Pedido {
        val (metodo, caminho) = linha(e).split(' ')
        val cabecalhos = generateSequence { linha(e).takeIf { it.isNotEmpty() } }.associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val corpo = ByteArray(cabecalhos["content-length"]?.toInt() ?: 0)
        var lidos = 0
        while (lidos < corpo.size) { val n = e.read(corpo, lidos, corpo.size - lidos); if (n < 0) break; lidos += n }
        return Pedido(metodo, caminho, cabecalhos, corpo)
    }
    override fun close() = porta.close()
}
