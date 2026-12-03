package br.to.seduc.sgediariowidget

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.to.seduc.sgediariowidget.data.*
import java.text.SimpleDateFormat
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

private val diaCurtoComp = DateTimeFormatter.ofPattern("dd/MM")
private val nomesBimestre = mapOf("Primeiro" to "1º", "Segundo" to "2º", "Terceiro" to "3º", "Quarto" to "4º")

/** Bloco "Mais do SGE" de um componente, mostrado nos detalhes da turma. */
@Composable
fun CartaoComplemento(c: ComplementoTurma, professores: List<String> = emptyList()) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${c.turma.substringBefore('/')} · ${c.componente}", style = MaterialTheme.typography.titleSmall)
            if (professores.isNotEmpty()) Text(professores.joinToString(" · ") { if (SgeUi.privacidade) SgePrivacidade.iniciais(it) else it },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val bim = c.bimestreAtual
            c.resumo?.takeIf { !it.vazio }?.let { r ->
                val texto = if (bim != null && r.previstosPorBimestre[bim] != null)
                    "Resumo do SGE (${bim}º bimestre): ${r.registradosPorBimestre[bim] ?: 0} de ${r.previstosPorBimestre[bim]} conteúdos registrados, ${r.faltantesPorBimestre[bim] ?: 0} faltando."
                else "Resumo do SGE: ${r.registrados ?: 0} de ${r.previstos ?: 0} conteúdos registrados, ${r.faltantes ?: 0} faltando."
                Text(texto, style = MaterialTheme.typography.bodyMedium)
            }
            c.situacao?.takeIf { it.total > 0 }?.let { s ->
                val partes = buildList {
                    if (s.naoEnviados > 0) add("${s.naoEnviados} não enviado(s)")
                    if (s.reprovados > 0) add("${s.reprovados} reprovado(s)")
                    if (s.aguardando > 0) add("${s.aguardando} aguardando avaliação")
                    add("${s.aprovados} aprovado(s)")
                }
                Text("Conteúdos registrados: " + partes.joinToString(", ") + ".", style = MaterialTheme.typography.bodyMedium,
                    color = if (s.naoEnviados + s.reprovados > 0) corAlerta() else MaterialTheme.colorScheme.onSurface)
            }
            c.notasSemLancamento?.let { notas ->
                val atrasadas = c.notasAtrasadas()
                if (atrasadas.isNotEmpty()) Text("Notas não lançadas em bimestre encerrado: " +
                    atrasadas.entries.joinToString { "${nomesBimestre[it.key] ?: it.key} bimestre, ${it.value} estudante(s)" } + ".",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                c.notasDoAtual()?.let { n ->
                    Text(if (n == 0) "Notas do ${bim}º bimestre: todas lançadas." else "Notas do ${bim}º bimestre: $n estudante(s) ainda sem nota (bimestre em andamento).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (atrasadas.isEmpty() && c.notasDoAtual() == null && notas.isNotEmpty() && notas.values.all { it == 0 })
                    Text("Notas: todas lançadas.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            }
            if (c.periodicidade.isNotEmpty()) Text("Periodicidade no SGE: " + c.periodicidade.entries.joinToString { "${rotuloTipo(it.key)} ${it.value}" } + ".",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (c.foraDoCalendario.isNotEmpty()) Text("Pendências em dia não letivo no calendário da escola: " +
                c.foraDoCalendario.joinToString { it.format(diaCurtoComp) } + ". Confira com a secretaria antes de cobrar.",
                style = MaterialTheme.typography.bodySmall, color = corAlerta())
            else if (!c.calendarioLido) Text("Calendário da escola não lido nesta consulta.", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun rotuloTipo(t: String) = when {
    t.startsWith("PEI", true) -> "PEI"
    t.contains("CURSO", true) -> "plano de curso"
    else -> "plano de aula"
}

/** Coordenação: turmas ordenadas pelos conteúdos faltantes do bimestre atual (Resumo de Registros do SGE). */
@Composable
fun TelaFilaFaltantes(docentes: PainelDocentes) {
    val ctx = LocalContext.current
    val todos = remember { SgeComplementosStore.todos(ctx).values.toList() }
    val coord = remember { SgeCoordStore.ler(ctx) }
    val chavesCoord = remember(coord) { coord.turmas.flatMap { t -> t.disciplinas.map(::chaveResultado) }.toSet() }
    val itens = remember(todos, chavesCoord) { todos.filter { it.chave in chavesCoord && it.resumo?.vazio == false } }
    fun faltantes(c: ComplementoTurma) = c.bimestreAtual?.let { c.resumo?.faltantesPorBimestre?.get(it) } ?: c.resumo?.faltantes ?: 0
    val porTurma = remember(itens) {
        itens.groupBy { it.turmaId }.map { (_, cs) -> cs.first().turma to cs.sortedByDescending(::faltantes) }
            .sortedByDescending { (_, cs) -> cs.sumOf(::faltantes) }
    }
    var soComFaltas by remember { mutableStateOf(true) }
    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Fila por conteúdos faltantes", style = MaterialTheme.typography.headlineSmall)
                Text("Usa o Resumo de Registros do próprio SGE (aba do Conteúdo Aplicado), no bimestre em andamento. Atualiza a cada verificação das turmas.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = soComFaltas, onClick = { soComFaltas = true }, label = { Text("Com faltantes") })
                    FilterChip(selected = !soComFaltas, onClick = { soComFaltas = false }, label = { Text("Todos") })
                }
                if (porTurma.isEmpty()) Text("Verifique as turmas na Coordenação para montar a fila.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        items(porTurma.filter { (_, cs) -> !soComFaltas || cs.any { faltantes(it) > 0 } }, key = { it.second.first().turmaId }) { (turma, cs) ->
            Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${turma.substringBefore('/')} · ${cs.sumOf(::faltantes)} faltando", style = MaterialTheme.typography.titleMedium)
                    cs.filter { !soComFaltas || faltantes(it) > 0 }.forEach { c ->
                        val profs = SgeComplementos.professores(c.turmaId, c.componente, docentes)
                            .map { if (SgeUi.privacidade) SgePrivacidade.iniciais(it) else it }
                        Text("• ${c.componente}: ${faltantes(c)}" + if (profs.isEmpty()) " · professor não identificado" else " · " + profs.joinToString(" / "),
                            style = MaterialTheme.typography.bodyMedium, color = if (faltantes(c) > 0) corAlerta() else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

/** Professor: quadro de horário completo lido do SGE na última sincronização. */
@Composable
fun TelaMeuHorario() {
    val ctx = LocalContext.current
    val (ms, aulas) = remember { SgeComplementosStore.horario(ctx) }
    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Meu horário", style = MaterialTheme.typography.headlineSmall)
            Text(if (ms > 0) "Lido do SGE em ${SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR")).format(Date(ms))}. Sincronize o diário para atualizar."
                else "Sincronize o diário no perfil Servidor para ler o horário.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val dias = aulas.groupBy { it.dia }
        items(dias.keys.toList(), key = { it }) { dia ->
            Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(dia.ifBlank { "Dia" }, style = MaterialTheme.typography.titleMedium)
                    dias.getValue(dia).forEach { a ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(a.horario, Modifier.widthIn(min = 110.dp), style = MaterialTheme.typography.bodyMedium)
                            Column {
                                Text(a.componente, style = MaterialTheme.typography.bodyMedium)
                                Text(a.turma, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
