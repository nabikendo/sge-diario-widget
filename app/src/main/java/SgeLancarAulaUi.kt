package br.to.seduc.sgediariowidget

import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import br.to.seduc.sgediariowidget.data.SgeBuscaAtiva
import br.to.seduc.sgediariowidget.data.SgePainelStore
import br.to.seduc.sgediariowidget.data.SgePrivacidade
import br.to.seduc.sgediariowidget.data.TurmaMonitorada
import br.to.seduc.sgediariowidget.data.contarSge
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/*
 * "Lançar aula": uma tela só para chamada e conteúdo, feita para funcionar sem internet.
 *  1. Escolha a aula (turma e dia).
 *  2. Toque em quem faltou: a lista de estudantes já está no aparelho (baixada sozinha na sincronização do perfil Servidor).
 *  3. Se quiser, registre o conteúdo com a Matriz de Recomposição (todas as áreas, EF e EM).
 *  4. Guarde. Quando tiver internet, um toque em "Enviar ao SGE" lança tudo (com confirmação).
 */

private val PtBrAula: Locale = Locale.forLanguageTag("pt-BR")
private val FormatoAula = DateTimeFormatter.ofPattern("EEE, dd/MM", PtBrAula)
private val FormaAula = RoundedCornerShape(14.dp)

/** Uma aula do professor: turma + componente, como no painel. */
private data class AulaTurma(val turma: TurmaMonitorada) {
    val chave get() = turma.id + "|" + turma.disciplina
    val nomeCurto get() = turma.nome.substringBefore('/').trim()
    val componente get() = Componente.deTexto(turma.disciplina)
}

/** Linha da lista "Para enviar": chamada e conteúdo do mesmo dia e turma ficam juntos. */
private data class ItemEnvio(val dataIso: String, val turmaId: String, val turma: String, val componente: String,
                             val chamada: ChamadaOffline?, val conteudo: LancamentoMatriz?)

@Composable
fun TelaLancarAula(aoAbrirSge: () -> Unit) {
    val ctx = LocalContext.current
    val aulas = remember {
        SgePainelStore.ler(ctx).turmas.map { AulaTurma(it.turma) }.distinctBy { it.chave }
            .sortedWith(compareBy({ it.nomeCurto }, { it.turma.disciplina }))
    }
    var versao by remember { mutableIntStateOf(0) }   // recarrega listas guardadas
    var aula by remember { mutableStateOf(aulas.firstOrNull()) }
    var data by remember { mutableStateOf(LocalDate.now()) }

    // Chamada
    val alunos = remember(aula, versao) { aula?.let { SgeChamadasStore.alunos(ctx, it.turma.id) }.orEmpty() }
    val faltosos = remember(aula, versao) { aula?.let { SgeChamadasStore.faltosos(ctx, it.turma.id) }.orEmpty() }
    val baixadaEm = remember(aula, versao) { aula?.let { SgeChamadasStore.alunosAtualizadosMs(ctx, it.turma.id) } ?: 0L }
    var faltas by remember(aula, data) { mutableStateOf(setOf<String>()) }
    var fazerChamada by remember(aula) { mutableStateOf(true) }

    // Conteúdo
    val turmaAuto = remember(aula, versao) { aula?.let { a -> SgeTurmasAutomacao.ler(ctx).firstOrNull { it.id == a.turma.id } } }
    var serie by remember(aula) { mutableStateOf(aula?.let { TurmaAutomacao.serieDe(it.turma.nome) }) }
    var habilidade by remember(aula) { mutableStateOf<Habilidade?>(null) }
    var objetos by remember(aula) { mutableStateOf(listOf<String>()) }
    var atividades by remember(aula, data) { mutableStateOf("") }
    var verConteudo by remember(aula) { mutableStateOf(false) }

    var aviso by remember { mutableStateOf<String?>(null) }
    var confirmarTudo by remember { mutableStateOf(false) }

    val componente = aula?.componente
    val grade = componente?.let { turmaAuto?.grades?.get(it) }
    val habilidades = remember(serie, componente) {
        if (serie == null || componente == null) emptyList() else SgeMatriz.para(ctx, serie!!, componente)
    }
    val itens = remember(versao) { itensParaEnviar(ctx) }
    val pendentes = remember(versao) { SgeEnvioSge.pendentes(ctx) }
    val listaTurmas = remember(versao) { SgeListaTurmas.ler(ctx) }
    fun nome(n: String) = if (SgeUi.privacidade) SgePrivacidade.iniciais(n) else n

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Lançar aula", style = MaterialTheme.typography.displaySmall)
                Text("Funciona sem internet. Marque as faltas, registre o conteúdo e guarde. Depois, com internet, " +
                    "um toque em Enviar ao SGE lança tudo.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (pendentes > 0) item {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("$pendentes para enviar", style = MaterialTheme.typography.titleMedium)
                        Text("Guardados neste aparelho", style = MaterialTheme.typography.bodySmall)
                    }
                    Button(onClick = { confirmarTudo = true }) { Text("Enviar ao SGE") }
                }
            }
        }

        if (aulas.isEmpty()) item {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Suas turmas ainda não estão no aparelho", style = MaterialTheme.typography.titleMedium)
                    Text("Entre no SGE no perfil Servidor e sincronize uma vez. O app guarda as turmas e as listas de " +
                        "estudantes sozinho.", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = aoAbrirSge) { Text("Abrir SGE") }
                }
            }
        } else {
            // ── 1. Qual aula ──
            item {
                Passo(1, "Qual aula?") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        aulas.forEach { a ->
                            PilulaFiltro(a == aula, { aula = a; aviso = null }) {
                                Text("${a.nomeCurto} · ${a.componente?.rotulo ?: a.turma.disciplina}", maxLines = 1)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val hoje = LocalDate.now()
                        PilulaFiltro(data == hoje, { data = hoje }) { Text("Hoje") }
                        PilulaFiltro(data == hoje.minusDays(1), { data = hoje.minusDays(1) }) { Text("Ontem") }
                        CampoData("Outro dia", data, Modifier.weight(1f)) { data = it }
                    }
                }
            }

            // ── 2. Chamada ──
            item {
                Passo(2, "Chamada") {
                    when {
                        alunos.isEmpty() -> {
                            Text("A lista de estudantes desta turma ainda não chegou. Ela é baixada sozinha quando o app " +
                                "sincroniza no perfil Servidor.", style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = {
                                val a = aula ?: return@TextButton
                                aoAbrirSge()
                                SgeAutomacaoHost.executar(ctx) { inj ->
                                    SgeEnvioSge.baixarAlunos(ctx, inj, a.turma.id, data.toString()).also { versao++ }
                                }
                            }, contentPadding = PaddingValues(0.dp)) { Text("Baixar agora pelo SGE") }
                        }
                        !fazerChamada -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Sem chamada nesta aula.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { fazerChamada = true }) { Text("Fazer chamada") }
                        }
                        else -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Toque em quem faltou", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text("${contarSge(alunos.size - faltas.size, "presente", "presentes")} · ${contarSge(faltas.size, "falta", "faltas")}",
                                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                                    color = if (faltas.isEmpty()) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error)
                            }
                            alunos.forEach { a ->
                                val falta = a.id in faltas
                                Surface(shape = FormaAula,
                                    color = if (falta) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
                                    // Caixa de seleção para o leitor de tela: marcada = faltou.
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        .toggleable(value = falta, role = Role.Checkbox) { faltas = if (falta) faltas - a.id else faltas + a.id }
                                        .semantics { stateDescription = if (falta) "Faltou" else "Presente" }) {
                                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(a.numero, Modifier.width(30.dp), style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Column(Modifier.weight(1f)) {
                                            Text(nome(a.nome), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            faltosos[a.id]?.let { SgeBuscaAtiva.aviso(it) }?.let {
                                                Text(it, style = MaterialTheme.typography.bodySmall,
                                                    color = if (falta) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.error)
                                            }
                                        }
                                        Text(if (falta) "Faltou" else "Presente", style = MaterialTheme.typography.labelLarge,
                                            color = if (falta) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
                                    }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val dia = if (baixadaEm > 0) java.time.Instant.ofEpochMilli(baixadaEm).atZone(java.time.ZoneId.systemDefault())
                                    .toLocalDate().format(DateTimeFormatter.ofPattern("dd/MM")) else "?"
                                Text("Lista do SGE de $dia", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = { fazerChamada = false; faltas = emptySet() }) { Text("Não fazer chamada") }
                            }
                        }
                    }
                }
            }

            // ── 3. Conteúdo ──
            item {
                Passo(3, "Conteúdo (opcional)") {
                    if (!verConteudo) {
                        OutlinedButton(onClick = { verConteudo = true }, shape = FormaAula, modifier = Modifier.fillMaxWidth()) {
                            Text("Registrar o conteúdo com a Matriz")
                        }
                    } else {
                        if (serie == null || aula?.let { TurmaAutomacao.serieDe(it.turma.nome) } == null) {
                            DropdownCampo("Ano ou série da turma", SgeMatriz.series(ctx), serie, { if (it.endsWith("ª")) "$it série (EM)" else it },
                                comBusca = false) { serie = it; habilidade = null; objetos = emptyList() }
                        }
                        DropdownCampo(
                            rotulo = "Habilidade" + (componente?.let { " de ${it.rotulo}" } ?: "") + (serie?.let { " · $it" } ?: ""),
                            opcoes = habilidades, selecionado = habilidade,
                            textoDe = { h -> h.rotulo(componente ?: Componente.QUIMICA) + (h.bimestre?.let { " · ${it}º bim." } ?: "") },
                            habilitado = habilidades.isNotEmpty(), comBusca = true,
                            textoVazio = "Nada encontrado. Busque pelo código (ex.: EM13CNT101) ou por uma palavra.",
                        ) { habilidade = it; objetos = emptyList() }
                        if (serie != null && habilidades.isEmpty()) {
                            Text("A Matriz não tem habilidades de ${componente?.rotulo ?: "este componente"} para $serie.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        habilidade?.let { h ->
                            Text(h.texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4, overflow = TextOverflow.Ellipsis)
                            val lista = componente?.let { h.objetos[it] } ?: h.objetos.values.flatten()
                            if (lista.isNotEmpty()) {
                                Text(if (objetos.size < 2) "Objetos de conhecimento (até 2)" else "Objetos de conhecimento: 2 escolhidos. Desmarque um para trocar.",
                                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                lista.forEach { o ->
                                    val marcado = o in objetos
                                    // Com 2 escolhidos, os outros ficam desativados (antes, o 3º desmarcava o mais antigo sem avisar).
                                    val podeMarcar = marcado || objetos.size < 2
                                    Surface(shape = FormaAula,
                                        color = if (marcado) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                            .toggleable(value = marcado, enabled = podeMarcar, role = Role.Checkbox) {
                                                objetos = if (marcado) objetos - o else objetos + o
                                            }) {
                                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(if (marcado) "✓" else "○", Modifier.width(22.dp).clearAndSetSemantics { },
                                                color = if (marcado) MaterialTheme.colorScheme.primary else if (podeMarcar) MaterialTheme.colorScheme.outline
                                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                                            Text(o, style = MaterialTheme.typography.bodyMedium,
                                                color = if (podeMarcar) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                                        }
                                    }
                                }
                            }
                        }
                        OutlinedTextField(value = atividades, onValueChange = { atividades = it },
                            label = { Text("O que foi feito na aula") }, minLines = 3, shape = FormaAula, modifier = Modifier.fillMaxWidth())
                        BotaoDitar({ falado -> atividades = SgeDitado.juntar(atividades, falado) }) { aviso = it }
                        if (aula != null && grade == null) {
                            Text("Para enviar o conteúdo desta turma, sincronize o diário uma vez no perfil Servidor.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            // ── Guardar ──
            item {
                val temChamada = fazerChamada && alunos.isNotEmpty()
                val temConteudo = verConteudo && habilidade != null && atividades.isNotBlank() && grade != null && serie != null
                val falta = when {
                    verConteudo && habilidade == null && atividades.isNotBlank() -> "Escolha a habilidade para guardar o conteúdo."
                    verConteudo && habilidade != null && atividades.isBlank() -> "Escreva o que foi feito na aula."
                    !temChamada && !temConteudo -> "Faça a chamada ou registre o conteúdo."
                    else -> null
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(enabled = falta == null, shape = FormaAula, modifier = Modifier.fillMaxWidth().height(54.dp), onClick = {
                        val a = aula ?: return@Button
                        val partes = mutableListOf<String>()
                        if (temChamada) {
                            SgeChamadasStore.adicionar(ctx, ChamadaOffline(UUID.randomUUID().toString(), a.turma.id, a.turma.nome,
                                a.turma.disciplina, data.toString(), faltas.toList()))
                            partes += "chamada (${faltas.size} falta(s))"
                        }
                        if (temConteudo) {
                            SgeLancamentosStore.adicionar(ctx, LancamentoMatriz(UUID.randomUUID().toString(), a.turma.id, a.turma.nome,
                                grade!!, componente!!, data.toString(), serie!!, habilidade!!.id, objetos.getOrNull(0), objetos.getOrNull(1),
                                null, atividades.trim()))
                            partes += "conteúdo"
                        }
                        faltas = emptySet(); atividades = ""; habilidade = null; objetos = emptyList(); verConteudo = false
                        aviso = "Guardado: " + partes.joinToString(" e ") + ". Envie ao SGE quando tiver internet."
                        versao++
                    }) { Text("Guardar aula") }
                    (falta?.takeIf { aula != null && (verConteudo || alunos.isNotEmpty()) } ?: aviso)?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall,
                            color = if (falta != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // ── Guardados ──
        if (itens.isNotEmpty()) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Aulas guardadas", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (itens.any { it.enviado() }) TextButton(onClick = {
                    SgeChamadasStore.limparEnviadas(ctx); SgeLancamentosStore.limparEnviados(ctx); versao++
                }) { Text("Limpar enviadas") }
            }
        }
        items(itens, key = { it.dataIso + it.turmaId + it.componente + (it.chamada?.id ?: "") + (it.conteudo?.id ?: "") }) { i ->
            CartaoAulaGuardada(i, aulas.map { it.turma }, aoCopiar = { versao++ }) {
                i.chamada?.let { SgeChamadasStore.remover(ctx, it.id) }
                i.conteudo?.let { SgeLancamentosStore.remover(ctx, it.id) }
                versao++
            }
        }

        // ── As mesmas listas, para os outros apps ──
        if (listaTurmas.estudantes > 0) item { CartaoListaTurmas(listaTurmas) }
    }

    if (confirmarTudo) ConfirmarEnvio(SgeEnvioSge.pendentes(ctx), { confirmarTudo = false }) {
        confirmarTudo = false; aoAbrirSge()
        SgeAutomacaoHost.executar(ctx) { inj -> SgeEnvioSge.enviarTudo(ctx, inj).also { versao++ } }
    }
}

private fun ItemEnvio.enviado() = (chamada == null || chamada.status == StatusLancamento.ENVIADO) &&
    (conteudo == null || conteudo.status == StatusLancamento.ENVIADO)

private fun itensParaEnviar(ctx: android.content.Context): List<ItemEnvio> {
    val chamadas = SgeChamadasStore.ler(ctx)
    val conteudos = SgeLancamentosStore.ler(ctx).toMutableList()
    val r = chamadas.map { c ->
        val comp = Componente.deTexto(c.componente)
        val par = conteudos.firstOrNull { it.turmaId == c.turmaId && it.dataIso == c.dataIso && it.componente == comp }
        if (par != null) conteudos.remove(par)
        ItemEnvio(c.dataIso, c.turmaId, c.turma, comp?.rotulo ?: c.componente, c, par)
    } + conteudos.map { ItemEnvio(it.dataIso, it.turmaId, it.turmaDescricao, it.componente.rotulo, null, it) }
    return r.sortedWith(compareBy<ItemEnvio> { it.enviado() }.thenByDescending { it.dataIso })
}

@Composable
private fun Passo(numero: Int, titulo: String, conteudo: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary) {
                    Text("$numero", Modifier.padding(horizontal = 9.dp, vertical = 2.dp), color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelLarge)
                }
                Text(titulo, style = MaterialTheme.typography.titleMedium)
            }
            conteudo()
        }
    }
}

@Composable
private fun CartaoAulaGuardada(i: ItemEnvio, turmas: List<TurmaMonitorada>, aoCopiar: () -> Unit, excluir: () -> Unit) {
    val ctx = LocalContext.current
    var copiando by remember { mutableStateOf(false) }
    var copiado by remember { mutableStateOf<String?>(null) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val dia = runCatching { LocalDate.parse(i.dataIso).format(FormatoAula) }.getOrDefault(i.dataIso)
            Text("$dia · ${i.turma.substringBefore('/')} · ${i.componente}", style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            i.chamada?.let { c -> LinhaStatus("Chamada · ${c.faltas.size} falta(s)", c.status, c.erro) }
            i.conteudo?.let { l ->
                val cod = remember(l.habilidadeId) { SgeMatriz.porId(ctx, l.habilidadeId)?.codigo ?: "" }
                LinhaStatus("Conteúdo · $cod", l.status, l.erro)
            }
            copiado?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            if (copiando && i.conteudo != null) CopiarConteudo(i.conteudo, turmas, { copiando = false }) { nomes ->
                copiando = false; copiado = "Conteúdo copiado para ${nomes.joinToString()}."; aoCopiar()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (i.conteudo != null && !copiando) TextButton(onClick = { copiando = true; copiado = null }, contentPadding = PaddingValues(0.dp)) { Text("Copiar para outra turma") }
                TextButton(onClick = excluir, contentPadding = PaddingValues(0.dp)) { Text("Excluir") }
            }
        }
    }
}

/** Escolha das turmas e do dia de cada uma. Só o conteúdo é copiado: a chamada é sempre da turma. */
@Composable
private fun CopiarConteudo(conteudo: LancamentoMatriz, turmas: List<TurmaMonitorada>, fechar: () -> Unit, copiado: (List<String>) -> Unit) {
    val ctx = LocalContext.current
    val destinos = remember(conteudo, turmas) { SgeCopiarConteudo.destinos(conteudo, turmas, SgeTurmasAutomacao.ler(ctx)) }
    val dias = remember { mutableStateMapOf<String, LocalDate>() } // turma escolhida -> dia da aula
    var aviso by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        if (destinos.isEmpty()) Text("Você não tem outra turma com este componente e esta série.", style = MaterialTheme.typography.bodyMedium)
        else Text("Para quais turmas, e em que dia?", style = MaterialTheme.typography.labelLarge)
        destinos.forEach { d ->
            val marcada = d.turmaId in dias
            val curto = d.nome.substringBefore('/').trim()
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = marcada, enabled = d.grade != null, role = Role.Checkbox) {
                aviso = null
                if (marcada) dias.remove(d.turmaId) else dias[d.turmaId] = runCatching { LocalDate.parse(conteudo.dataIso) }.getOrDefault(LocalDate.now())
            }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = marcada, onCheckedChange = null, enabled = d.grade != null)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(curto, style = MaterialTheme.typography.bodyMedium)
                    val nota = if (d.grade == null) "Sincronize o diário uma vez para poder copiar para esta turma." else if (d.serie == null) "Confira se é a mesma série." else null
                    nota?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            dias[d.turmaId]?.let { dia -> CampoData("Dia da aula na $curto", dia, Modifier.fillMaxWidth()) { aviso = null; dias[d.turmaId] = it } }
        }
        aviso?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (destinos.isNotEmpty()) Button(enabled = dias.isNotEmpty(), onClick = {
                val escolhidas = destinos.filter { it.turmaId in dias }
                val guardados = SgeLancamentosStore.ler(ctx)
                val repetidas = escolhidas.filter { SgeCopiarConteudo.repetido(conteudo, it, dias.getValue(it.turmaId), guardados) }
                if (repetidas.isNotEmpty()) aviso = repetidas.joinToString { it.nome.substringBefore('/').trim() } +
                    " já tem conteúdo guardado nesse dia. Escolha outro dia ou exclua o que está guardado."
                else {
                    escolhidas.forEach { SgeLancamentosStore.adicionar(ctx, SgeCopiarConteudo.copia(conteudo, it, dias.getValue(it.turmaId))) }
                    copiado(escolhidas.map { it.nome.substringBefore('/').trim() })
                }
            }) { Text(if (dias.size > 1) "Copiar para ${dias.size} turmas" else "Copiar") }
            TextButton(onClick = fechar) { Text("Fechar") }
        }
    }
}

@Composable
private fun LinhaStatus(texto: String, status: String, erro: String?) {
    val (rotulo, cor) = when (status) {
        StatusLancamento.ENVIADO -> "Lançado no SGE" to Color(0xFF34C759)
        StatusLancamento.PREENCHIDO -> "Preenchido, falta salvar" to Color(0xFFFF9500)
        StatusLancamento.ERRO -> "Não foi" to Color(0xFFFF3B30)
        else -> "No aparelho" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(texto, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Surface(shape = RoundedCornerShape(50), color = cor.copy(alpha = .14f)) {
            Text(rotulo, color = cor, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
        }
    }
    erro?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
}
