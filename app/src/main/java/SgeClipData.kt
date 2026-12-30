package br.to.seduc.sgediariowidget

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle

/**
 * Configura o ClipData de um Intent sem quebrar o encadeamento.
 *
 * `Intent.setClipData` retorna Unit, por isso definimos a propriedade dentro de `apply`
 * e retornamos o próprio Intent.
 *
 * USO:
 * val intent = Intent(Intent.ACTION_SEND).apply {
 *     type = "application/pdf"
 *     setClipDataSafely(uri, label = "Relatório SGE Diário", mimeType = "application/pdf")
 *     addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
 * }
 */
fun Intent.setClipDataSafely(
    uri: Uri,
    label: CharSequence = "Compartilhamento",
    mimeType: String = "*/*"
): Intent {
    this.clipData = ClipData(label, arrayOf(mimeType), ClipData.Item(uri)).also { marcarCompartilhamento(it) }
    return this
}

/**
 * Versão para múltiplos URIs (ex.: ZIP com PDFs). Lista vazia não altera o Intent.
 */
fun Intent.setClipDataMultipleSafely(
    uris: List<Uri>,
    label: CharSequence = "Compartilhamento",
    mimeType: String = "*/*"
): Intent {
    val primeiro = uris.firstOrNull() ?: return this
    val clip = ClipData(label, arrayOf(mimeType), ClipData.Item(primeiro))
    uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
    marcarCompartilhamento(clip)
    this.clipData = clip
    return this
}

/**
 * Marca o ClipData com um extra próprio. `ClipDescription.setExtras` existe apenas na API 29+,
 * e o minSdk do app é 26; em versões anteriores o ClipData segue sem a marca.
 */
private fun marcarCompartilhamento(clip: ClipData) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        clip.description.extras = PersistableBundle().apply { putBoolean("SGE_Diario_Share", true) }
    }
}
