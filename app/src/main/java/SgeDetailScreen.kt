package br.to.seduc.sgediariowidget

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.unit.dp
import br.to.seduc.sgediariowidget.data.*
import java.time.LocalDateTime
import java.util.UUID

@Composable
fun TelaDetalhes(grupo: GrupoPendencias, fonte: FontePainel, docentes: PainelDocentes,
    aoAtualizar: () -> Unit, aoAbrirSge: () -> Unit, aoVincular: (ResultadoTurma) -> Unit, aoCompartilhar: () -> Unit, aoPdf: () -> Unit = {}, aoPdfContato: () -> Unit = {}, aoCsv: () -> Unit = {}, moduloInicial: Int = -1,
    mudancas: List<MudancaModulo> = emptyList(), aoAtalhoSge: (ResultadoTurma, Int) -> Unit = { _, _ -> }) {
    var menuCompartilhar by remember { mutableStateOf(false) }
    val ctxDetalhe = androidx.compose.ui.platform.LocalContext.current
    Box(Modifier.fillMaxSize()) {
    val vidro = vidroLigado()
    val fundo = rememberFundoVidro()
    val lista = rememberLazyListState()
    val topo = LocalEstadoTopo.current
    val rolado by remember { derivedStateOf { lista.firstVisibleItemIndex > 0 || lista.firstVisibleItemScrollOffset > 8 } }
    val porBaixo = LocalEspacoTopo.current > 0.dp
    LaunchedEffect(rolado, porBaixo) { if (porBaixo) topo.rolado = rolado }
    LazyColumn(Modifier.fillMaxSize().fundoVidro(fundo, vidro), lista, contentPadding = PaddingValues(20.dp, 12.dp + LocalEspacoTopo.current, 20.dp, 104.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { CabecalhoMenta(grupo) }
        if (grupo.compartilhado || grupo.vinculoLocal) item {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
                Text(if (grupo.compartilhado) "Docência compartilhada: os mesmos registros da turma e do componente são exibidos uma vez. O app não identifica qual docente é responsável por cada documento."
                    else "Este agrupamento inclui vínculos informados localmente por você. A alteração organiza o app e não modifica o SGE.",
                    Modifier.padding(15.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (grupo.resultados.isEmpty()) item {
            MensagemVazia("Turma ainda sem consulta", "Verifique esta turma para mostrar conteúdos, frequência e planejamentos.", "Verificar turma", aoAtualizar)
        } else {
            item { Text("PENDÊNCIAS POR MÓDULO", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(grupo.modulos.sortedBy { if (it.indice == moduloInicial) -1 else it.indice }, key = { it.indice }) { modulo ->
                CartaoModulo(grupo, modulo, moduloInicial, mudancas, aoAbrirSge, aoAtalhoSge,
                    professores = if (fonte == FontePainel.COORDENACAO) { r -> SgeComplementos.professores(r.turma.id, r.turma.disciplina, docentes) } else null)
            }
            val complementos = SgeComplementosStore.todos(ctxDetalhe)
            val desteGrupo = grupo.resultados.mapNotNull { complementos[chaveResultado(it)] }
            if (desteGrupo.isNotEmpty()) {
                item { Text("MAIS DO SGE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(desteGrupo, key = { "comp:${it.chave}" }) { c ->
                    CartaoComplemento(c, if (fonte == FontePainel.COORDENACAO) SgeComplementos.professores(c.turmaId, c.componente, docentes) else emptyList())
                }
            }
        }
        if (fonte == FontePainel.COORDENACAO && grupo.resultados.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Vínculos docentes", style = MaterialTheme.typography.titleMedium)
                    Text("O horário do SGE fornece os professores. Você pode ajustar os vínculos apenas neste aparelho.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(grupo.resultados, key = { "vinculo:${chaveResultado(it)}" }) { r ->
                val ps = docentes.locais[chaveResultado(r)] ?: docentes.vinculos.filter {
                    chaveVinculo(it.turmaId, it.componente) == chaveResultado(r)
                }.map { it.docente }.distinctBy { it.id }
                val local = docentes.locais.containsKey(chaveResultado(r))
                val diagnosticos = docentes.diagnosticos.filter { d ->
                    (d.componente.isBlank() || normalizarSge(d.componente) == normalizarSge(r.turma.disciplina)) &&
                        (d.candidatos.any { it.first == r.turma.id } || (d.candidatos.isEmpty() &&
                            normalizarSge(d.turmaHorario) == normalizarSge(r.turma.nome.substringBefore('/'))))
                }
                Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("${r.turma.nome.substringBefore('/')} · ${r.turma.disciplina}", style = MaterialTheme.typography.titleSmall)
                        Text(ps.joinToString(" · ") { it.nome }.ifBlank { "Professor não identificado" }, style = MaterialTheme.typography.bodyMedium)
                        Text(when { local -> "Origem: ajuste local"; ps.isNotEmpty() -> "Origem: horário do SGE"; else -> "Origem: sem vínculo identificado" },
                            style = MaterialTheme.typography.labelSmall, color = if (local) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!local) diagnosticos.forEach { d ->
                            val candidatos = d.candidatos.joinToString(" · ") { it.second }.ifBlank { "nenhuma turma reconhecida" }
                            Text("Revisão manual (${when (d.tipo) { "ambiguo" -> "nome ambíguo"; "componente_ausente" -> "componente ausente"; else -> "sem correspondência" }}): $candidatos. O app não escolheu automaticamente.",
                                style = MaterialTheme.typography.bodySmall, color = corAlerta())
                        }
                        TextButton(onClick = { aoVincular(r) }) { Icon(SgeIcons.Link, null, Modifier.size(15.dp)); Spacer(Modifier.width(5.dp)); Text("Ajustar vínculo") }
                    }
                }
            }
        }
        item {
            Text("Em dia exige cobertura completa. Aguardando avaliação não é pendência de envio. Para corrigir registros, use o próprio SGE.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    // Barra flutuante com as ações desta turma. Corrigiu algo no SGE? Sincronizar reconsulta só ela.
    val tinta = tintaVidro(MaterialTheme.colorScheme.background.luminance() < .5f)
    val barra = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 14.dp)
    HorizontalFloatingToolbar(expanded = true, modifier = if (vidro && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) barra.vidroReal(fundo, { 60.dp }, { tinta }) else barra,
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(toolbarContainerColor = if (vidro) Color.Transparent else MaterialTheme.colorScheme.surface, toolbarContentColor = MaterialTheme.colorScheme.onSurface),
        expandedShadowElevation = if (vidro) 0.dp else 6.dp) {
        TextButton(onClick = aoAtualizar, Modifier.weight(1f, fill = false).heightIn(min = 48.dp).semantics {
            contentDescription = if (grupo.turmaIds.size == 1) "Sincronizar esta turma" else "Sincronizar"
        }, contentPadding = PaddingValues(horizontal = 14.dp)) {
            Icon(SgeIcons.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
            Text("Sincronizar", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(onClick = aoAbrirSge, Modifier.weight(1f, fill = false).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
            Icon(SgeIcons.Link, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Abrir SGE", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            IconButton(onClick = { menuCompartilhar = true }, enabled = grupo.resultados.isNotEmpty(), modifier = Modifier.size(48.dp)) {
                Icon(SgeIcons.Export, "Compartilhar", Modifier.size(20.dp))
            }
            MenuVidro(menuCompartilhar, { menuCompartilhar = false }) {
                DropdownMenuItem(text = { Text("Texto / WhatsApp") }, onClick = { menuCompartilhar = false; aoCompartilhar() })
                DropdownMenuItem(text = { Text("Relatório em PDF") }, onClick = { menuCompartilhar = false; aoPdf() })
                DropdownMenuItem(text = { Text("PDF para contato") }, onClick = { menuCompartilhar = false; aoPdfContato() })
                DropdownMenuItem(text = { Text("Planilha (CSV)") }, onClick = { menuCompartilhar = false; aoCsv() })
            }
        }
    }
    }
}

private val diaCurto = DateTimeFormatter.ofPattern("dd/MM")
private fun rotuloDia(d: LocalDate) = d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale("pt", "BR")).replace(".", "").replaceFirstChar { it.uppercase() } + " " + d.format(diaCurto)

@Composable private fun PilulaMenta(texto: String) {
    Surface(color = TintaMenta.copy(alpha = .1f), shape = CircleShape) {
        Text(texto, Modifier.padding(horizontal = 11.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall, color = TintaMenta)
    }
}

/** Cabeçalho em verde-menta com os totais da turma e o mapa dos últimos cinco dias úteis. */
@Composable private fun CabecalhoMenta(grupo: GrupoPendencias) {
    val totalPend = grupo.modulos.sumOf { it.quantidade ?: 0 }
    val modsPend = grupo.modulos.count { (it.quantidade ?: 0) > 0 }
    val consulta = grupo.resultados.map { it.atualizado }.filter { it.isNotBlank() }.lastOrNull()
    val horas = remember(grupo) { SgeIdade.maisAntigaPorModulo(grupo.resultados, LocalDateTime.now()) }
    val dias = remember(grupo) { SgeMapaDias.montar(grupo.resultados, LocalDate.now()) }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(RaioHero))
        .background(Brush.linearGradient(listOf(MentaClaro, MentaMedio), start = Offset(0f, 0f), end = Offset(900f, 900f)))) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            val rotuloPendencias = if (modsPend > 0) {
                contarSge(modsPend, "módulo", "módulos") + " com pendência"
            } else {
                nomeEstado(grupo.estado)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PilulaMenta(rotuloPendencias)
                if (totalPend > 0) PilulaMenta("$totalPend no total")
            }
            Text(tituloVisivel(grupo), style = MaterialTheme.typography.displaySmall, color = TintaMenta)
            Text(subtituloVisivel(grupo), style = MaterialTheme.typography.bodyMedium, color = TintaMentaSuave)
            consulta?.let {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(SgeIcons.Clock, null, Modifier.size(15.dp), tint = TintaMentaSuave)
                    Text("Consulta da turma: $it", style = MaterialTheme.typography.bodySmall, color = TintaMentaSuave)
                }
            }
            horas?.let { h ->
                Text("Dados mais antigos: ${SgeIdade.texto(h)}${if (h >= 24) " · confira no SGE antes de agir" else ""}",
                    style = MaterialTheme.typography.labelMedium, color = if (h >= 24) StatusPendenteMenta else TintaMentaSuave)
            }
            if (dias.isNotEmpty()) Surface(color = Color.White.copy(alpha = .62f), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("MAPA DO SGE · ${rotuloDia(dias.first().data)} a ${rotuloDia(dias.last().data)}", style = MaterialTheme.typography.labelSmall,
                        color = TintaMentaSuave, letterSpacing = 1.sp)
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val colunas = if (maxWidth < 420.dp) 3 else dias.size
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            dias.chunked(colunas).forEach { linha ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    linha.forEach { d ->
                                        val (fundo, tinta, rotulo) = when (d.situacao) {
                                            SgeMapaDias.Situacao.PENDENTE -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, "Pendente")
                                            SgeMapaDias.Situacao.PARCIAL -> Triple(MaterialTheme.colorScheme.surfaceVariant, corAlerta(), "Parcial")
                                            SgeMapaDias.Situacao.REGULAR -> Triple(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer, "Regular")
                                        }
                                        Surface(Modifier.weight(1f).semantics(mergeDescendants = true) {
                                            contentDescription = "${rotuloDia(d.data)}: ${rotulo.lowercase()}"
                                        }, color = fundo, shape = RoundedCornerShape(14.dp)) {
                                            Column(Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 9.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(d.data.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale("pt", "BR")).replace(".", "").replaceFirstChar { it.uppercase() },
                                                    style = MaterialTheme.typography.labelSmall, color = tinta)
                                                Text(d.data.format(diaCurto), style = MaterialTheme.typography.labelMedium, color = tinta)
                                                Text(rotulo, style = MaterialTheme.typography.bodySmall, color = tinta)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Text("Verde: regular · Âmbar: parcial · Vermelho: dia pendente no mapa do SGE", style = MaterialTheme.typography.labelSmall, color = TintaMentaSuave)
                }
            }
        }
    }
}

@Composable private fun corAtualidade(horas: Long): Color = when (SgeIdade.faixa(horas)) {
    SgeIdade.Faixa.RECENTE -> MaterialTheme.colorScheme.tertiary
    SgeIdade.Faixa.MEDIA -> corAlerta()
    SgeIdade.Faixa.ANTIGA -> MaterialTheme.colorScheme.error
}

@Composable private fun CartaoModulo(grupo: GrupoPendencias, resumo: ResumoModulo, moduloInicial: Int = -1, mudancas: List<MudancaModulo> = emptyList(), aoAbrirSge: () -> Unit = {}, aoAtalhoSge: (ResultadoTurma, Int) -> Unit = { _, _ -> },
    professores: ((ResultadoTurma) -> List<String>)? = null) {
    var escolherTurma by remember { mutableStateOf(false) }
    val candidatos = remember(grupo, resumo) { grupo.resultados.filter { (it.modulos.getOrNull(resumo.indice)?.quantidade ?: 0) > 0 }.ifEmpty { grupo.resultados } }
    var aberto by rememberSaveable(grupo.chave, resumo.indice, moduloInicial) { mutableStateOf(resumo.indice == moduloInicial || (resumo.quantidade ?: 0) > 0) }
    val estado = when { (resumo.quantidade ?: 0) > 0 -> EstadoGrupo.PENDENTE
        !resumo.completa -> EstadoGrupo.CONFERIR; else -> EstadoGrupo.EM_DIA }
    // Pendência de frequência em rosa, de conteúdo e demais módulos em âmbar; sem pendência segue a cor da situação.
    val cor = if ((resumo.quantidade ?: 0) > 0) (if (resumo.indice == 1) MaterialTheme.colorScheme.error else corAlerta()) else corEstado(estado)
    val datas = remember(grupo) {
        if (resumo.indice <= 1) grupo.resultados.flatMap { r -> r.modulos.getOrNull(resumo.indice)?.let { SgeMapaDias.diasPendentes(it.detalhe).second }.orEmpty() }.distinct().sorted() else emptyList()
    }
    val etiquetaDatas = when { datas.isEmpty() -> null; datas.size == 1 -> "Dia ${datas[0].format(diaCurto)}"
        else -> datas.take(3).joinToString(", ") { it.format(diaCurto) } + if (datas.size > 3) "…" else "" }
    Surface(modifier = Modifier.animateContentSize(SgeMotion.mola()),
        color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large,
        border = BorderStroke(.6.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column {
            Column(Modifier.fillMaxWidth().padding(19.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.fillMaxWidth().clickable(
                    onClickLabel = "${if (aberto) "Recolher" else "Expandir"} detalhes de ${SgeDashboard.nomes[resumo.indice]}",
                    role = Role.Button,
                ) { aberto = !aberto }.semantics {
                    stateDescription = if (aberto) "Expandido" else "Recolhido"
                }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(color = cor.copy(alpha = .15f), shape = RoundedCornerShape(16.dp)) {
                            Icon(iconeModulo(resumo.indice), null, Modifier.padding(11.dp).size(23.dp), tint = cor)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(SgeDashboard.nomes[resumo.indice], style = MaterialTheme.typography.titleMedium)
                            Text(if (resumo.naoConfigurado) "Não configurado" else if (resumo.quantidade == null) "Não verificado" else "${resumo.valor()} ${resumo.unidade()} ${if (resumo.quantidade == 1) "pendente" else "pendentes"}",
                                style = MaterialTheme.typography.bodyMedium, color = if (resumo.naoConfigurado) MaterialTheme.colorScheme.onSurfaceVariant else cor)
                        }
                        etiquetaDatas?.let { Surface(color = cor.copy(alpha = .15f), shape = CircleShape) {
                            Text(it, Modifier.padding(horizontal = 9.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = cor)
                        } }
                        Icon(SgeIcons.Chevron, null,
                            Modifier.size(17.dp).rotate(if (aberto) 270f else 90f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(SgeDashboard.descricoes[resumo.indice], style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (resumo.naoConfigurado) Text("O professor ainda não definiu a periodicidade no SGE; não há como saber quantos documentos deveriam existir.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else if (!resumo.completa) Text(if (resumo.quantidade == null) "A consulta não confirma uma contagem para este módulo."
                        else "* Parte dos dados não está conferida. O valor conhecido pode aumentar.",
                        style = MaterialTheme.typography.bodySmall, color = corAlerta())
                    if (resumo.aguardando > 0) Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small) {
                        Text("${resumo.aguardando} aguardando avaliação · fora das pendências", Modifier.padding(9.dp),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    if (resumo.aprovados > 0) Text("${resumo.aprovados} documento(s) aprovado(s)", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val referencia = remember(grupo) { grupo.resultados.mapNotNull { r -> r.modulos.getOrNull(resumo.indice)?.let { SgeMapaDias.diasPendentes(it.detalhe).first } }.maxOrNull() }
                val ultimaConsulta = grupo.resultados.map { it.atualizado }.filter { it.isNotBlank() }.lastOrNull()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(when {
                        resumo.indice == 0 && referencia != null -> "Mapa do SGE até ${referencia.format(diaCurto)}"
                        resumo.indice == 0 -> "Mapa do SGE"
                        ultimaConsulta != null -> "Consulta $ultimaConsulta · horário aproximado"
                        else -> "Sem horário de consulta"
                    }, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { if (candidatos.size == 1) aoAtalhoSge(candidatos[0], resumo.indice) else if (candidatos.isEmpty()) aoAbrirSge() else escolherTurma = true }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text(if ((resumo.quantidade ?: 0) > 0) when (resumo.indice) { 0 -> "Registrar aula →"; 1 -> "Concluir chamada →"; 2 -> "Abrir plano de aula →"; 3 -> "Abrir plano de curso →"; else -> "Abrir PEI →" } else "Abrir no SGE →",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (escolherTurma) AlertDialog(onDismissRequest = { escolherTurma = false },
                confirmButton = { TextButton(onClick = { escolherTurma = false }) { Text("Cancelar") } },
                title = { Text("Abrir ${SgeDashboard.nomes[resumo.indice]} no SGE") },
                text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                    candidatos.forEach { r -> TextButton(onClick = { escolherTurma = false; aoAtalhoSge(r, resumo.indice) }) {
                        Text("${r.turma.nome} • ${r.turma.disciplina}", maxLines = 2) } }
                } })
            AnimatedVisibility(visible = aberto, enter = fadeIn(SgeMotion.padrao(SgeMotion.PADRAO - 60, atraso = 60)),
                exit = fadeOut(SgeMotion.padrao(SgeMotion.RAPIDA - 20))) {
                Column(Modifier.padding(start = 19.dp, end = 19.dp, bottom = 19.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    grupo.resultados.forEach { r ->
                        val m = r.modulos.getOrNull(resumo.indice) ?: ResultadoModulo()
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("${r.turma.nome.substringBefore('/')} · ${r.turma.disciplina}", style = MaterialTheme.typography.titleSmall)
                            professores?.invoke(r)?.let { ps ->
                                Text(if (ps.isEmpty()) "Professor não identificado" else "Professor: " + ps.joinToString(" / ") { if (SgeUi.privacidade) SgePrivacidade.iniciais(it) else it },
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            val rotuloConsulta = when {
                                m.naoConfigurado -> "Não configurado"
                                m.quantidade == null -> "Não verificado"
                                m.estimadoBase != null -> "Estimado · base: ${m.estimadoBase}"
                                !m.coberturaCompleta -> "Parcial (*)"
                                else -> "Verificado"
                            }
                            val corConsulta = when {
                                m.naoConfigurado -> MaterialTheme.colorScheme.onSurfaceVariant
                                m.quantidade == null -> MaterialTheme.colorScheme.error
                                m.estimadoBase != null || !m.coberturaCompleta -> corAlerta()
                                else -> MaterialTheme.colorScheme.tertiary
                            }
                            Surface(color = corConsulta.copy(alpha = .15f), shape = MaterialTheme.shapes.small) {
                                Text(rotuloConsulta, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = corConsulta)
                            }
                            val idade = m.atualizadoMs.takeIf { it > 0L }?.let { SgeIdade.horas(it) }
                                ?: SgeIdade.horas(r.atualizado, LocalDateTime.now())
                            if (m.atualizadoMs > 0L && idade != null) {
                                Text("Módulo consultado em ${SgeIdade.dataHora(m.atualizadoMs)} · ${SgeIdade.texto(idade)}",
                                    style = MaterialTheme.typography.labelSmall, color = corAtualidade(idade))
                            } else if (r.atualizado.isNotBlank() && idade != null) {
                                Text("Consulta da turma: ${r.atualizado} · horário aproximado do módulo · ${SgeIdade.texto(idade)}",
                                    style = MaterialTheme.typography.labelSmall, color = corAtualidade(idade))
                            }
                            if ((m.quantidade ?: 0) > 0 && idade != null && idade >= 24) Text("Pendência registrada em dado antigo; confirme no SGE antes de agir.",
                                style = MaterialTheme.typography.bodySmall, color = corAtualidade(idade))
                            mudancas.firstOrNull { it.turmaId == r.turma.id && it.indice == resumo.indice && it.delta != 0 }?.let { variacao ->
                                val melhorou = variacao.delta < 0
                                Text("Desde a consulta anterior: ${variacao.anterior} → ${variacao.atual} · ${if (melhorou) "melhorou ${kotlin.math.abs(variacao.delta)}" else "aumentou ${variacao.delta}"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (melhorou) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error)
                            }
                            SelectionContainer { Text(m.detalhe, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VinculoDialog(resultado: ResultadoTurma, dados: PainelDocentes, cancelar: () -> Unit,
    salvar: (List<DocenteRef>?) -> Unit) {
    val iniciais = dados.locais[chaveResultado(resultado)] ?: dados.vinculos.filter {
        chaveVinculo(it.turmaId, it.componente) == chaveResultado(resultado)
    }.map { it.docente }.distinctBy { it.id }
    var opcoes by remember { mutableStateOf((dados.opcoesDocentes() + iniciais).distinctBy { it.id }) }
    var ids by remember { mutableStateOf(iniciais.map { it.id }.toSet()) }
    var busca by remember { mutableStateOf("") }
    var nomeNovo by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = cancelar, title = { Text("Vincular professor") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${resultado.turma.nome.substringBefore('/')} · ${resultado.turma.disciplina}", style = MaterialTheme.typography.bodyMedium)
                Text("Escolha um ou mais docentes. Este ajuste só organiza os dados neste aparelho.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(busca, { busca = it }, singleLine = true, label = { Text("Buscar professor") })
                LazyColumn(Modifier.heightIn(min = 40.dp, max = 220.dp)) {
                    items(opcoes.filter { normalizarSge(it.nome).contains(normalizarSge(busca)) }, key = { it.id }) { p ->
                        Row(Modifier.fillMaxWidth().linhaCaixa(p.id in ids) { checked -> ids = if (checked) ids + p.id else ids - p.id }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(p.id in ids, null)
                            Column {
                                Text(p.nome, style = MaterialTheme.typography.bodyMedium)
                                if (opcoes.count { normalizarSge(it.nome) == normalizarSge(p.nome) } > 1)
                                    Text("Identificação ${p.id.takeLast(6)}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                OutlinedTextField(nomeNovo, { nomeNovo = it }, singleLine = true, label = { Text("Adicionar nome local") })
                TextButton(enabled = nomeNovo.isNotBlank() && opcoes.none { normalizarSge(it.nome) == normalizarSge(nomeNovo) }, onClick = {
                    val p = DocenteRef("local:${UUID.randomUUID()}", nomeNovo.trim())
                    opcoes = opcoes + p; ids = ids + p.id; nomeNovo = ""
                }) { Icon(SgeIcons.Plus, null, Modifier.size(15.dp)); Spacer(Modifier.width(5.dp)); Text("Adicionar à seleção") }
                if (nomeNovo.isNotBlank() && opcoes.any { normalizarSge(it.nome) == normalizarSge(nomeNovo) }) Text("Este nome já está na lista. Marque o professor acima.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { salvar(null) }) { Text("Usar vínculos do SGE") }
            }
        }, confirmButton = { Button(onClick = { salvar(opcoes.filter { it.id in ids }) }) { Text("Salvar vínculo") } },
        dismissButton = { TextButton(onClick = cancelar) { Text("Cancelar") } })
}
