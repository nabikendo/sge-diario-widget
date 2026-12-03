package br.to.seduc.sgediariowidget

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.to.seduc.sgediariowidget.data.*
import br.to.seduc.sgediariowidget.worker.SgeConsistenciaWorker
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter

/** Coordenação: estudantes com presença numa aula e falta em outra no mesmo dia. */
@Composable
fun TelaConsistenciaFrequencia(docentes: PainelDocentes) {
    val ctx = LocalContext.current
    var painel by remember { mutableStateOf(SgeConsistenciaStore.ler(ctx)) }
    var periodo by remember { mutableStateOf(PeriodoConsistencia.ler(ctx)) }
    var tipo by rememberSaveable { mutableStateOf<TipoInconsistencia?>(null) }
    var turma by rememberSaveable { mutableStateOf<String?>(null) }
    var previa by remember { mutableStateOf<String?>(null) }
    val formato = remember { DateTimeFormatter.ofPattern("dd/MM/uuuu") }
    LaunchedEffect(Unit) {
        while (true) {
            painel = SgeConsistenciaStore.ler(ctx)
            delay(if (painel.sincronizando) 2_000L else 6_000L)
        }
    }
    fun nome(n: String) = if (SgeUi.privacidade) SgePrivacidade.iniciais(n) else n
    val visiveis = painel.itens.filter { (tipo == null || it.tipo == tipo) && (turma == null || it.turmaId == turma) }

    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Frequência entre componentes", style = MaterialTheme.typography.headlineSmall)
                Text("Procura estudantes com presença numa aula e falta em outra no mesmo dia. São itens a conferir, não erros confirmados.",
                    style = MaterialTheme.typography.bodyMedium)
                Text("Período", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PeriodoConsistencia.entries.forEach { p ->
                        FilterChip(selected = periodo == p, enabled = !painel.sincronizando, onClick = {
                            periodo = p; PeriodoConsistencia.salvar(ctx, p)
                        }, label = { Text("${p.titulo} · ${p.resumo}") })
                    }
                }
                Text("O padrão pode ser mudado em Ajustes → Sincronização. Mês e bimestre levam mais tempo.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (painel.sincronizando) OutlinedButton(onClick = { SgeConsistenciaWorker.cancelar(ctx); painel = SgeConsistenciaStore.ler(ctx) }) { Text("Cancelar") }
                    else Button(onClick = { SgeConsistenciaWorker.verificar(ctx); painel = SgeConsistenciaStore.ler(ctx) }) { Text("Verificar") }
                    Button(enabled = visiveis.isNotEmpty(), onClick = {
                        previa = SgeConsistencia.texto(visiveis, painel, docentes, ::nome)
                    }) { Text("Compartilhar") }
                }
                if (painel.sincronizando) {
                    val feitas = painel.turmas.size
                    if (painel.total > 0) LinearProgressIndicator(progress = { feitas.toFloat() / painel.total }, modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Text(painel.mensagem, style = MaterialTheme.typography.bodyMedium)
                if (painel.inicio != null && painel.fim != null)
                    Text("Consultado: ${painel.inicio!!.format(formato)} a ${painel.fim!!.format(formato)} · ${painel.periodo.titulo}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (painel.itens.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = tipo == null, onClick = { tipo = null }, label = { Text("Todos (${painel.itens.size})") })
                    TipoInconsistencia.entries.forEach { t ->
                        val n = painel.itens.count { it.tipo == t }
                        FilterChip(selected = tipo == t, onClick = { tipo = t }, label = { Text("${t.titulo} ($n)") })
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = turma == null, onClick = { turma = null }, label = { Text("Todas as turmas") })
                    painel.turmas.filter { it.itens.isNotEmpty() }.sortedBy { it.nome }.forEach { t ->
                        FilterChip(selected = turma == t.id, onClick = { turma = t.id }, label = { Text("${t.nome} (${t.itens.size})") })
                    }
                }
            }
        }
        items(visiveis, key = { "${it.turmaId}|${it.alunoId}|${it.data}" }) { i ->
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${i.turma} · ${i.data.format(formato)}", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(nome(i.aluno), style = MaterialTheme.typography.titleMedium)
                    Text("${i.tipo.titulo}: ${i.tipo.explicacao}", style = MaterialTheme.typography.bodyMedium)
                    val destoa = i.destoantes().joinToString("\n") { a ->
                        val profs = SgeConsistencia.professores(i.turmaId, a.componente, docentes)
                        "• ${a.rotulo()}" + if (profs.isEmpty()) "" else " – " + profs.joinToString(" / ") { nome(it) }
                    }
                    Text((if (i.tipo == TipoInconsistencia.PRESENCA_ISOLADA) "Presença em:\n" else "Falta em:\n") + destoa,
                        style = MaterialTheme.typography.bodyMedium)
                    Text("Presenças: ${i.presencas.joinToString { it.rotulo() }}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Faltas: ${i.faltas.joinToString { it.rotulo() }}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        val incompletas = painel.turmas.filter { it.erro != null || it.falhas.isNotEmpty() }
        if (incompletas.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Leitura incompleta", style = MaterialTheme.typography.titleSmall)
                incompletas.forEach { t ->
                    Text("• ${t.nome}: " + (t.erro ?: "componentes não lidos: ${t.falhas.joinToString()}"), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (!painel.sincronizando && painel.turmas.isNotEmpty() && painel.itens.isEmpty()) item {
            Text("Nenhuma diferença encontrada no período.", style = MaterialTheme.typography.bodyMedium)
        }
        item {
            Text("Justificadas (J) e abonos (A) não entram na comparação. Atraso, saída antecipada e atividade externa explicam parte dos itens. " +
                "O app só lê o Diário de Classe; correções são feitas pelo professor no SGE.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    previa?.let { texto ->
        AlertDialog(onDismissRequest = { previa = null }, title = { Text("Compartilhar") },
            text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) { Text(texto) } },
            confirmButton = { TextButton(onClick = {
                runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto), "Compartilhar")) }
                previa = null
            }) { Text("Enviar texto") } },
            dismissButton = { TextButton(onClick = { previa = null }) { Text("Fechar") } })
    }
}
