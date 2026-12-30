package br.to.seduc.sgediariowidget.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Relatórios, planilhas e listas que o app gera para compartilhar. Têm dados da escola e não precisam ficar no
 * aparelho. Não dá para apagar no instante em que o menu de compartilhar fecha: o outro aplicativo (e-mail,
 * Drive, impressão) ainda pode estar lendo. Então cada arquivo vale [VALIDADE_MS] desde o último uso e sai
 * sozinho, mesmo com o app fechado.
 */
object SgeArquivosTemporarios {
    const val VALIDADE_MS = 30 * 60_000L
    private const val TRABALHO = "sge_apagar_relatorios"

    fun pasta(ctx: Context) = File(ctx.cacheDir, "relatorios")

    /** Um lote é uma pasta: vale o arquivo dela usado por último. */
    private fun ultimoUso(f: File): Long = f.walkTopDown().filter { it.isFile }.maxOfOrNull { it.lastModified() } ?: f.lastModified()

    /** Apaga o que passou da validade. Devolve true se ainda sobrou algum arquivo. */
    fun limpar(pasta: File, agora: Long = System.currentTimeMillis()): Boolean {
        // Data no futuro é relógio que voltou: sem isso, o arquivo ficaria até o relógio alcançar.
        pasta.listFiles().orEmpty().filter { ultimoUso(it) !in (agora - VALIDADE_MS + 1)..(agora + VALIDADE_MS) }.forEach { it.deleteRecursively() }
        return !pasta.listFiles().isNullOrEmpty()
    }

    /** Chame ao gerar e ao compartilhar: recomeça a contagem do arquivo e marca a hora de apagar. */
    fun usar(ctx: Context, arquivo: File) {
        arquivo.setLastModified(System.currentTimeMillis())
        WorkManager.getInstance(ctx).enqueueUniqueWork(TRABALHO, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SgeApagarRelatoriosWorker>()
                .setInitialDelay(VALIDADE_MS, TimeUnit.MILLISECONDS)
                .setBackoffCriteria(BackoffPolicy.LINEAR, VALIDADE_MS, TimeUnit.MILLISECONDS)
                .build())
    }
}

class SgeApagarRelatoriosWorker(private val ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result =
        if (SgeArquivosTemporarios.limpar(SgeArquivosTemporarios.pasta(ctx))) Result.retry() else Result.success()
}
