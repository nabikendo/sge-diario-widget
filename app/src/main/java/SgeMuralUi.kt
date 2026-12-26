package br.to.seduc.sgediariowidget

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.to.seduc.sgediariowidget.data.*
import br.to.seduc.sgediariowidget.worker.SgeSyncWorker
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Mural guardado no aparelho; acompanha a leitura feita em segundo plano. */
@Composable
private fun lembrarMural(): State<PainelMural> {
    val ctx = LocalContext.current
    val estado = remember { mutableStateOf(SgeMuralStore.ler(ctx)) }
    DisposableEffect(ctx) {
        val prefs = SgeMuralStore.prefs(ctx)
        val ouvinte = SharedPreferences.OnSharedPreferenceChangeListener { _, chave ->
            if (chave == null || chave == SgeMuralStore.KEY) estado.value = SgeMuralStore.ler(ctx)
        }
        prefs.registerOnSharedPreferenceChangeListener(ouvinte)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(ouvinte) }
    }
    return estado
}

/** Meu diário: linha do Mural com a quantidade de recados novos. */
@Composable
fun CartaoMural(aoAbrir: () -> Unit) {
    val mural by lembrarMural()
    val novos = mural.novos.size
    val situacao = when {
        mural.atualizadoMs == 0L -> "Sincronize para ler os recados"
        novos > 0 -> contarSge(novos, "recado novo", "recados novos")
        mural.recados.isEmpty() -> "Nenhum recado"
        else -> "Nenhum recado novo"
    }
    Surface(onClick = aoAbrir, shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(SgeIcons.Info, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text("Mural do SGE", style = MaterialTheme.typography.labelLarge)
                Text(situacao, style = MaterialTheme.typography.bodySmall,
                    color = if (novos > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(SgeIcons.Chevron, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Recados do Mural Informativo. Abrir a tela marca todos como lidos neste aparelho (nada muda no SGE). */
@Composable
fun TelaMural(aoAbrirSge: () -> Unit) {
    val ctx = LocalContext.current
    val mural by lembrarMural()
    var novosNestaVisita by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(mural.recados) {
        novosNestaVisita = novosNestaVisita + mural.novos.map { it.id }
        SgeMuralStore.marcarLidos(ctx)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Mural do SGE", style = MaterialTheme.typography.headlineSmall)
            Text(if (mural.atualizadoMs > 0) "Lido do SGE em ${SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR")).format(Date(mural.atualizadoMs))}. Mostra as publicações mais recentes."
                else "Sincronize o diário no perfil Servidor para ler os recados.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (mural.erro.isNotBlank()) Text(mural.erro, style = MaterialTheme.typography.bodySmall, color = corAlerta())
        }
        if (!mural.reconhecido) item {
            Surface(shape = MaterialTheme.shapes.medium, color = corAlerta().copy(alpha = .12f)) {
                Text("O app ainda não reconhece o formato do Mural. Os recados podem aparecer juntos ou incompletos: confira no SGE Web.",
                    Modifier.fillMaxWidth().padding(14.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (mural.atualizadoMs > 0 && mural.recados.isEmpty() && mural.reconhecido) item {
            Text("Nenhum recado no Mural.", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
        }
        items(mural.recados, key = { it.id }) { r -> CartaoRecado(r, r.id in novosNestaVisita) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = aoAbrirSge, modifier = Modifier.fillMaxWidth()) { Text("Abrir o Mural no SGE Web") }
                if (mural.estrutura.isNotBlank()) TextButton(onClick = {
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("mural", mural.estrutura))
                    Toast.makeText(ctx, "Formato do Mural copiado, sem os textos", Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.fillMaxWidth()) { Text("Copiar formato do Mural (sem os textos)") }
            }
        }
    }
}

@Composable
private fun CartaoRecado(r: RecadoMural, novo: Boolean) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(listOf(if (novo) "Novo" else "", r.origem.rotulo, r.data).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = if (novo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (r.titulo.isNotBlank()) Text(r.titulo, style = MaterialTheme.typography.titleMedium)
                    if (r.texto.isNotBlank()) Text(r.texto, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (r.autor.isNotBlank()) Text(if (SgeUi.privacidade) SgePrivacidade.iniciais(r.autor) else r.autor,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (r.temLink) Text("Tem link ou anexo: abra no SGE Web para ver.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Leva o SGE Web à tela do Mural, pela mesma função do menu do SGE. Só age se a página aberta for do SGE. */
fun abrirMuralNoSge(web: WebView) {
    val atual = web.url?.let(Uri::parse) ?: return
    val sge = Uri.parse(SgeSyncWorker.BASE)
    if (atual.scheme != sge.scheme || atual.host != sge.host) return
    web.evaluateJavascript("(function(){if(typeof CarregarPaginaAjaxIgnorandoVisaoProfessor==='function')CarregarPaginaAjaxIgnorandoVisaoProfessor('/muralinformativo');})()", null)
}
