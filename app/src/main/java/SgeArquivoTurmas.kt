package br.to.seduc.sgediariowidget.data

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/**
 * Arquivo de turmas cifrado com senha, para levar a lista de estudantes ao Atlas e ao EducLib
 * sem mandar nome de aluno em claro por mensagem. Formato completo em `docs/arquivo-turmas-cifrado.md`.
 *
 * Resumo: primeira linha é um cabeçalho JSON (formato, versão, KDF, iterações, salt e IV em
 * Base64), seguida de `\n` e do texto cifrado AES-256-GCM. A chave vem da senha por
 * PBKDF2-HMAC-SHA256; o cabeçalho inteiro entra como AAD, então mexer nele invalida o arquivo.
 * O conteúdo em claro é exatamente o CSV `Número;Nome;Turma` que os dois apps já importam.
 * A senha nunca é guardada: quem chama apaga o CharArray depois de usar.
 */
object SgeArquivoTurmas {
    const val EXTENSAO = "sge-turmas"
    const val FORMATO = "sge-turmas-cifrado"
    const val VERSAO = 1
    const val ITERACOES = 600_000
    const val SENHA_MINIMA = 8
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val LIMITE_BYTES = 16 * 1024 * 1024

    class SenhaIncorreta : Exception("Senha incorreta ou arquivo adulterado.")
    class FormatoInvalido(mensagem: String) : Exception(mensagem)

    private fun derivar(senha: CharArray, salt: ByteArray, iteracoes: Int): SecretKeySpec {
        val spec = PBEKeySpec(senha, salt, iteracoes, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    /** [formato] e [conteudo] mudam só no backup com senha ([SgeBackupSenha]), que usa a mesma cifra. */
    fun cifrar(csv: String, senha: CharArray, formato: String = FORMATO, conteudo: String = "csv-numero-nome-turma"): ByteArray {
        require(senha.size >= SENHA_MINIMA) { "A senha precisa de pelo menos $SENHA_MINIMA caracteres." }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cabecalho = JSONObject()
            .put("formato", formato).put("versao", VERSAO)
            .put("kdf", "PBKDF2-HMAC-SHA256").put("iteracoes", ITERACOES)
            .put("cifra", "AES-256-GCM")
            .put("salt", Base64.getEncoder().encodeToString(salt))
            .put("iv", Base64.getEncoder().encodeToString(iv))
            .put("conteudo", conteudo)
            .toString()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, derivar(senha, salt, ITERACOES), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(cabecalho.toByteArray(Charsets.UTF_8))
        return cabecalho.toByteArray(Charsets.UTF_8) + '\n'.code.toByte() +
            cipher.doFinal(csv.toByteArray(Charsets.UTF_8))
    }

    /** Devolve o conteúdo em claro. Senha errada e adulteração caem em [SenhaIncorreta] (o GCM não distingue). */
    fun decifrar(arquivo: ByteArray, senha: CharArray, formato: String = FORMATO): String {
        if (arquivo.size > LIMITE_BYTES) throw FormatoInvalido("Arquivo maior que o limite permitido.")
        val quebra = arquivo.indexOf('\n'.code.toByte())
        if (quebra <= 0 || quebra == arquivo.lastIndex) throw FormatoInvalido("Arquivo sem cabeçalho do formato.")
        val cabecalhoBytes = arquivo.copyOfRange(0, quebra)
        val cabecalho = runCatching { JSONObject(cabecalhoBytes.toString(Charsets.UTF_8)) }
            .getOrElse { throw FormatoInvalido("Cabeçalho ilegível.") }
        if (cabecalho.optString("formato") != formato) throw FormatoInvalido("Não é o arquivo cifrado do SGE esperado aqui.")
        if (cabecalho.optInt("versao", -1) != VERSAO) throw FormatoInvalido("Versão do formato não suportada.")
        if (cabecalho.optString("kdf") != "PBKDF2-HMAC-SHA256" || cabecalho.optString("cifra") != "AES-256-GCM")
            throw FormatoInvalido("Algoritmos não suportados neste arquivo.")
        val iteracoes = cabecalho.optInt("iteracoes", 0)
        // Teto contra arquivo forjado pedindo iterações absurdas para travar quem abre.
        if (iteracoes !in 100_000..2_000_000) throw FormatoInvalido("Iterações fora do intervalo aceito.")
        val salt = runCatching { Base64.getDecoder().decode(cabecalho.getString("salt")) }
            .getOrElse { throw FormatoInvalido("Salt ilegível.") }
        val iv = runCatching { Base64.getDecoder().decode(cabecalho.getString("iv")) }
            .getOrElse { throw FormatoInvalido("IV ilegível.") }
        if (salt.size !in 8..64 || iv.size != IV_BYTES) throw FormatoInvalido("Salt ou IV com tamanho inesperado.")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, derivar(senha, salt, iteracoes), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(cabecalhoBytes)
        return try {
            cipher.doFinal(arquivo.copyOfRange(quebra + 1, arquivo.size)).toString(Charsets.UTF_8)
        } catch (_: AEADBadTagException) {
            throw SenhaIncorreta()
        }
    }
}
