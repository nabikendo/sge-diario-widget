package br.to.seduc.sgediariowidget.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import br.to.seduc.sgediariowidget.PREFS
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Cifra em repouso dos dados de estudantes guardados em SharedPreferences + JSON.
 *
 * Inventário (2.26.0) de onde nome/falta de estudante ficava em claro:
 * - `sge_lancamento_matriz` / `alunos_turma_v1`: número, nome e faltosos por turma;
 * - `sge_lancamento_matriz` / `chamadas_offline_v1`: faltas marcadas (ids) por turma/data;
 * - `sge_diario_prefs` / `consistencia_frequencia_v1`: inconsistências com id e nome do estudante.
 * Painéis, vínculos docentes e histórico guardam turma/professor (sem estudante) e o backup
 * portátil já não inclui nenhuma das três chaves acima.
 *
 * O armazenamento não muda: o mesmo valor String passa a ser `sge-cifrado-v1:` + Base64(IV||texto
 * cifrado), AES-256-GCM com chave do Android Keystore (nunca sai do aparelho, sem exigir
 * biometria para não travar widgets e workers). O AAD amarra o valor ao arquivo e à chave,
 * então um valor copiado para outra chave não decifra.
 *
 * Migração: valor antigo em claro é cifrado na primeira leitura (e em [SgeCifraLocal.migrar],
 * chamado na abertura do app), só depois de decifrar e conferir que volta igual; se algo falhar,
 * o valor original fica intacto. É idempotente: valor já cifrado não é tocado.
 *
 * Falha de decifração (chave perdida/corrompida): nada é apagado nem sobrescrito, a leitura
 * degrada para o padrão de quem chamou e um aviso fica registrado para a interface mostrar.
 * A recuperação é "Apagar dados locais" (que também apaga a chave) e sincronizar de novo.
 */
object SgeCifra {
    const val PREFIXO = "sge-cifrado-v1:"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    fun cifrado(valor: String?): Boolean = valor?.startsWith(PREFIXO) == true

    fun cifrar(chave: SecretKey, contexto: String, claro: String): String {
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, chave, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(contexto.toByteArray(Charsets.UTF_8))
        val dados = iv + cipher.doFinal(claro.toByteArray(Charsets.UTF_8))
        return PREFIXO + Base64.getEncoder().encodeToString(dados)
    }

    /** Lança exceção se o valor não for deste formato, estiver adulterado ou for de outro contexto. */
    fun decifrar(chave: SecretKey, contexto: String, valor: String): String {
        require(cifrado(valor)) { "Valor não está no formato cifrado." }
        val dados = Base64.getDecoder().decode(valor.removePrefix(PREFIXO))
        require(dados.size > IV_BYTES) { "Valor cifrado curto demais." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, chave, GCMParameterSpec(TAG_BITS, dados.copyOfRange(0, IV_BYTES)))
        cipher.updateAAD(contexto.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(dados.copyOfRange(IV_BYTES, dados.size)).toString(Charsets.UTF_8)
    }
}

object SgeCifraLocal {
    private const val ALIAS = "sge_dados_estudantes_v1"
    private const val CHAVE_AVISO = "cifra_aviso_v1"
    private val trava = Any()
    @Volatile private var chaveCache: SecretKey? = null

    /** (arquivo de preferências, chave) com dado de estudante. */
    val alvos: List<Pair<String, String>> = listOf(
        PREFS to "alunos_turma_v1",
        PREFS to "chamadas_offline_v1",
        SgePainelStore.PREFS_NAME to "consistencia_frequencia_v1"
    )

    data class ResultadoMigracao(val migrados: Int, val jaCifrados: Int, val falhas: Int)

    private fun contexto(prefsNome: String, chave: String) = "$prefsNome|$chave"

    private fun chave(): SecretKey {
        chaveCache?.let { return it }
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existente = (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        val chave = existente ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
            generateKey()
        }
        chaveCache = chave
        return chave
    }

    /** Há um aviso de cifra para mostrar (falha ao cifrar/decifrar). Não apaga nada sozinho. */
    fun aviso(ctx: Context): Boolean =
        ctx.getSharedPreferences(SgePainelStore.PREFS_NAME, Context.MODE_PRIVATE).getBoolean(CHAVE_AVISO, false)

    private fun registrarAviso(ctx: Context) {
        val prefs = ctx.getSharedPreferences(SgePainelStore.PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(CHAVE_AVISO, false)) prefs.edit().putBoolean(CHAVE_AVISO, true).apply()
    }

    /**
     * Lê o valor em claro. Valor legado em claro é devolvido e migrado na hora; valor cifrado
     * ilegível devolve [padrao] sem tocar no que está guardado.
     */
    fun ler(ctx: Context, prefsNome: String, chave: String, padrao: String?): String? = synchronized(trava) {
        val prefs = ctx.getSharedPreferences(prefsNome, Context.MODE_PRIVATE)
        val bruto = prefs.getString(chave, null) ?: return@synchronized padrao
        if (!SgeCifra.cifrado(bruto)) {
            migrarValor(ctx, prefsNome, chave, bruto)
            return@synchronized bruto
        }
        runCatching { SgeCifra.decifrar(chave(), contexto(prefsNome, chave), bruto) }
            .onFailure { registrarAviso(ctx) }
            .getOrDefault(padrao)
    }

    /** true quando há valor cifrado guardado que este aparelho não consegue decifrar. */
    fun ilegivel(ctx: Context, prefsNome: String, chave: String): Boolean = synchronized(trava) {
        val bruto = ctx.getSharedPreferences(prefsNome, Context.MODE_PRIVATE).getString(chave, null)
        SgeCifra.cifrado(bruto) &&
            runCatching { SgeCifra.decifrar(chave(), contexto(prefsNome, chave), bruto!!) }.isFailure
    }

    /**
     * Grava cifrado. Se o valor atual está cifrado e ilegível, recusa sobrescrever (devolve
     * false) para não destruir o que talvez ainda seja recuperável. Se cifrar falhar, grava em
     * claro e registra o aviso: perder a chamada marcada seria pior, e a próxima leitura tenta
     * migrar de novo.
     */
    fun gravar(ctx: Context, prefsNome: String, chave: String, claro: String, commit: Boolean = false): Boolean =
        synchronized(trava) {
            val prefs = ctx.getSharedPreferences(prefsNome, Context.MODE_PRIVATE)
            val atual = prefs.getString(chave, null)
            if (SgeCifra.cifrado(atual) &&
                runCatching { SgeCifra.decifrar(chave(), contexto(prefsNome, chave), atual!!) }.isFailure) {
                registrarAviso(ctx)
                return@synchronized false
            }
            val valor = runCatching { SgeCifra.cifrar(chave(), contexto(prefsNome, chave), claro) }
                .onFailure { registrarAviso(ctx) }
                .getOrDefault(claro)
            val editor = prefs.edit().putString(chave, valor)
            if (commit) editor.commit() else { editor.apply(); true }
        }

    /** Cifra um valor legado conferindo a volta antes de gravar; falha deixa o original intacto. */
    private fun migrarValor(ctx: Context, prefsNome: String, chave: String, claro: String): Boolean {
        if (claro.isEmpty()) return true
        val cifrado = runCatching {
            val c = SgeCifra.cifrar(chave(), contexto(prefsNome, chave), claro)
            check(SgeCifra.decifrar(chave(), contexto(prefsNome, chave), c) == claro)
            c
        }.onFailure { registrarAviso(ctx) }.getOrNull() ?: return false
        val prefs = ctx.getSharedPreferences(prefsNome, Context.MODE_PRIVATE)
        // Só troca se ninguém gravou outro valor entretanto.
        if (prefs.getString(chave, null) != claro) return false
        return prefs.edit().putString(chave, cifrado).commit().also { if (!it) registrarAviso(ctx) }
    }

    /** Migra todas as chaves de estudante. Idempotente; pode rodar a cada abertura. */
    fun migrar(ctx: Context): ResultadoMigracao = synchronized(trava) {
        var migrados = 0; var jaCifrados = 0; var falhas = 0
        alvos.forEach { (prefsNome, chave) ->
            val bruto = ctx.getSharedPreferences(prefsNome, Context.MODE_PRIVATE).getString(chave, null)
            when {
                bruto == null || bruto.isEmpty() -> Unit
                SgeCifra.cifrado(bruto) -> jaCifrados++
                migrarValor(ctx, prefsNome, chave, bruto) -> migrados++
                else -> falhas++
            }
        }
        ResultadoMigracao(migrados, jaCifrados, falhas)
    }

    /**
     * Apaga a chave do Keystore. Só faz sentido junto de "Apagar dados locais", quando os
     * valores cifrados já foram removidos: é a recuperação para uma chave perdida/corrompida.
     */
    fun apagarChave() {
        synchronized(trava) {
            chaveCache = null
            runCatching {
                KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS)
            }
        }
    }
}
