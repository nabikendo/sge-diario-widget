package br.to.seduc.sgediariowidget

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import br.to.seduc.sgediariowidget.data.SgePainelStore
import br.to.seduc.sgediariowidget.data.SgePonte

/**
 * Ponte somente leitura para o Synand (ver `docs/ponte-ecossistema.md`).
 *
 * Exportado apenas para quem tem a permissão de assinatura
 * `br.to.seduc.sgediariowidget.permission.PONTE_ECOSSISTEMA` (declarada no manifesto): na
 * prática, apps assinados com a mesma chave do SGE Diário. Devolve uma linha de título +
 * contagens do diário pessoal; nenhum nome de estudante, professor ou turma atravessa a ponte,
 * e escrita é recusada. Quem consome pode registrar um ContentObserver na URI: o app avisa
 * com notifyChange quando o painel pessoal é salvo.
 */
class SgePonteProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        if (uri.pathSegments != listOf(SgePonte.CAMINHO_RESUMO)) return null
        val ctx = context ?: return null
        val painel = SgePainelStore.ler(ctx)
        val chamadas = SgeChamadasStore.ler(ctx).count { it.status != StatusLancamento.ENVIADO }
        val r = SgePonte.resumo(painel.turmas, chamadas, painel.sessaoAtiva, painel.sincronizando)
        return MatrixCursor(arrayOf("titulo", "turmas_pendentes", "turmas_a_conferir", "total_turmas",
            "chamadas_pendentes", "sessao_ativa", "sincronizando")).apply {
            addRow(arrayOf(r.titulo, r.turmasPendentes, r.turmasAConferir, r.totalTurmas,
                r.chamadasPendentes, if (r.sessaoAtiva) 1 else 0, if (r.sincronizando) 1 else 0))
            setNotificationUri(ctx.contentResolver, uri)
        }
    }

    override fun getType(uri: Uri): String? =
        if (uri.pathSegments == listOf(SgePonte.CAMINHO_RESUMO))
            "vnd.android.cursor.item/vnd.br.to.seduc.sgediariowidget.ponte-resumo" else null

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Ponte somente leitura.")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Ponte somente leitura.")

    override fun update(uri: Uri, values: ContentValues?, selection: String?,
                        selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Ponte somente leitura.")
}
