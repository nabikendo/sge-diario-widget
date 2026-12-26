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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.to.seduc.sgediariowidget.data.*
import br.to.seduc.sgediariowidget.worker.SgeConsistenciaWorker
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ptBr: Locale = Locale.forLanguageTag("pt-BR")

/** Coordenação: estudantes com presença numa aula e falta em outra no mesmo dia. */
@Composable
fun TelaConsistenciaFrequencia(docentes: PainelDocentes) {
    val ctx = LocalContext.current
    var painel by remember { mutableStateOf(SgeConsistenciaStore.ler(ctx)) }
    var periodo by remember { mutableStateOf(PeriodoConsistencia.ler(ctx)) }
    var tipo by rememberSaveable { mutableStateOf<TipoInconsistencia?>(null) }
    var previa by remember { mutableStateOf<String?>(null) }
    val formato = remember { DateTimeFormatter.ofPattern("dd/MM/uuuu") }
    LaunchedEffect(Unit) {
        while (true) {
            painel = SgeConsistenciaStore.ler(ctx)
            delay(if (painel.sincronizando) 2_000L else 6_000L)
        }
    }
    fun nome(n: String) = if (SgeUi.privacidade) SgePrivacidade.iniciais(n) else n
    val visiveis = painel.itens.filter { tipo == null || it.tipo == tipo }
    val grupos = remember(visiveis, painel.bimestres) { SgeConsistencia.agrupar(visiveis, painel.bimestres) }
    val abertos = remember { mutableStateListOf<String>() }
    val curto = remember { DateTimeFormatter.ofPattern("dd/MM") }

    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Frequência entre componentes", style = MaterialTheme.typography.headlineSmall)
                Text("Estudante com presença numa aula e falta em outra no mesmo dia. São itens a conferir, não erros confirmados.",
                    style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PeriodoConsistencia.entries.forEach { p ->
                        FilterChip(selected = periodo == p, enabled = !painel.sincronizando, onClick = {
                            periodo = p; PeriodoConsistencia.salvar(ctx, p)
                        }, label = { Text(p.titulo) })
                    }
                }
                Text("${periodo.titulo}: ${periodo.resumo}. Mês e bimestre levam mais tempo.",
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
        if (painel.turmas.any { it.faltosos != null }) item(key = "muitas-faltas") {
            CartaoMuitasFaltas(painel, ::nome) { previa = SgeBuscaAtiva.texto(painel, ::nome) }
        }
        if (painel.itens.isNotEmpty()) item {
            // Resumo numa linha e um único filtro (tipo). A turma virou agrupamento, não filtro.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val alunos = visiveis.map { it.turmaId to it.alunoId }.distinct().size
                val turmas = visiveis.map { it.turmaId }.distinct().size
                Text("${contarSge(visiveis.size, "dia a conferir", "dias a conferir")} · ${contarSge(alunos, "estudante", "estudantes")} · " +
                    contarSge(turmas, "turma", "turmas"), style = MaterialTheme.typography.titleMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = tipo == null, onClick = { tipo = null }, label = { Text("Todos") })
                    TipoInconsistencia.entries.forEach { t ->
                        val n = painel.itens.count { it.tipo == t }
                        if (n > 0) FilterChip(selected = tipo == t, onClick = { tipo = if (tipo == t) null else t }, label = { Text("${t.titulo} ($n)") })
                    }
                }
            }
        }
        grupos.forEach { b ->
            item(key = "bim-${b.numero}") {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
                    Text(b.numero?.let { "${it}º bimestre" } ?: "Fora do calendário de bimestres", Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge)
                    if (b.inicio != null && b.fim != null) Text("${b.inicio.format(curto)} a ${b.fim.format(curto)}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            b.meses.forEach { m ->
                item(key = "mes-${b.numero}-${m.mes}") {
                    Text("${m.mes.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, ptBr).replaceFirstChar { it.uppercase() }} · " +
                        contarSge(m.ocorrencias, "dia a conferir", "dias a conferir"),
                        Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(m.turmas, key = { "t-${m.mes}-${it.id}" }) { t ->
                    val chaveTurma = "${m.mes}|${t.id}"
                    CartaoTurmaConsistencia(t, chaveTurma in abertos, { if (!abertos.remove(chaveTurma)) abertos.add(chaveTurma) },
                        abertos, docentes, ::nome, formato)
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
            Text("Nenhum estudante com presença numa aula e falta em outra no mesmo dia.", style = MaterialTheme.typography.bodyMedium)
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

/** Busca ativa: quem está sem vir agora e quem já perdeu aula demais, com as mesmas chamadas da comparação. */
@Composable
private fun CartaoMuitasFaltas(painel: PainelConsistencia, nome: (String) -> String, compartilhar: () -> Unit) {
    val todos = remember(painel.turmas) {
        painel.turmas.flatMap { t -> t.faltosos.orEmpty().map { t.nome.substringBefore('/') to it } }.sortedWith { a, b -> SgeBuscaAtiva.ordem.compare(a.second, b.second) }
    }
    val (agora, acompanhar) = todos.partition { it.second.semVirAgora }
    var tudo by rememberSaveable { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Muitas faltas", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (todos.isNotEmpty()) TextButton(onClick = compartilhar) { Text("Compartilhar lista") }
            }
            if (todos.isEmpty()) Text("Ninguém com três dias seguidos sem vir, nem com um quarto das aulas perdidas, no período.", style = MaterialTheme.typography.bodyMedium)
            @Composable fun lista(titulo: String, cor: androidx.compose.ui.graphics.Color, itens: List<Pair<String, Faltoso>>, total: Int) {
                Text("$titulo ($total)", style = MaterialTheme.typography.titleSmall, color = cor)
                itens.forEach { (turma, f) ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text("${nome(f.aluno)} · $turma", style = MaterialTheme.typography.bodyMedium)
                        Text(SgeBuscaAtiva.descrever(f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (agora.isNotEmpty()) lista("Sem vir agora", MaterialTheme.colorScheme.error, agora, agora.size)
            if (acompanhar.isNotEmpty()) {
                lista("Para acompanhar", MaterialTheme.colorScheme.onSurface, if (tudo) acompanhar else acompanhar.take(5), acompanhar.size)
                if (acompanhar.size > 5) TextButton(onClick = { tudo = !tudo }) { Text(if (tudo) "Mostrar menos" else "Mostrar os outros ${acompanhar.size - 5}") }
            }
            Text("Aparece quem ficou três dias seguidos ou mais sem vir, ou perdeu 25% das aulas em pelo menos dez dias com chamada. Faltas justificadas e abonos não contam." +
                if (painel.periodo == PeriodoConsistencia.SEMANA) " Para ver a porcentagem, verifique o mês ou o bimestre." else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Uma turma no mês: fechada mostra só "N estudantes · N dias". Aberta lista os estudantes (um por linha, com o
 * número de dias); tocar num estudante mostra cada dia e o componente que destoou.
 */
@Composable
private fun CartaoTurmaConsistencia(t: GrupoTurma, aberto: Boolean, alternar: () -> Unit, abertos: MutableList<String>,
                                    docentes: PainelDocentes, nome: (String) -> String, formato: DateTimeFormatter) {
    val curto = remember { DateTimeFormatter.ofPattern("dd/MM") }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClickLabel = if (aberto) "Recolher" else "Ver estudantes", onClick = alternar)
                .semantics { stateDescription = if (aberto) "Aberto" else "Fechado" }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.nome.substringBefore('/'), style = MaterialTheme.typography.titleMedium)
                    Text("${contarSge(t.alunos.size, "estudante", "estudantes")} · ${contarSge(t.ocorrencias, "dia", "dias")}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(if (aberto) "⌃" else "⌄", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (aberto) {
                HorizontalDivider()
                t.alunos.forEachIndexed { idx, a ->
                    val chave = "${t.id}|${a.alunoId}|${a.dias.first().data.withDayOfMonth(1)}"
                    val detalhe = chave in abertos
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clickable(onClickLabel = if (detalhe) "Esconder dias" else "Ver dias") { if (!abertos.remove(chave)) abertos.add(chave) }
                        .padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(nome(a.aluno), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
                            Text("${a.dias.size}", Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (detalhe) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        a.dias.forEach { i ->
                            val acao = if (i.tipo == TipoInconsistencia.PRESENCA_ISOLADA) "Presença só em" else "Falta em"
                            val dest = i.destoantes().joinToString { x ->
                                val profs = SgeConsistencia.professores(i.turmaId, x.componente, docentes)
                                x.rotulo() + if (profs.isEmpty()) "" else " (" + profs.joinToString(" / ") { nome(it) } + ")"
                            }
                            Text("${i.data.format(curto)} · $acao $dest", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (idx < t.alunos.lastIndex) HorizontalDivider(Modifier.padding(start = 16.dp))
                }
            }
        }
    }
}
