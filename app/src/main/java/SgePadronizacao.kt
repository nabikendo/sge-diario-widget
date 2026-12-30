package br.to.seduc.sgediariowidget

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.to.seduc.sgediariowidget.data.*

/**
 * Padronização (2026-12-30): taxa de atualização, novidades da versão, diagnóstico sem
 * dados de estudantes, permissões explicadas, privacidade simples, compartilhar o app
 * (QR/link), busca global, sons/vibração e idioma. O que já existia (tema, backup,
 * biometria, atalhos, atualização por canal…) continua nos arquivos próprios.
 */

// ── Taxa de atualização (90/120 Hz quando o aparelho oferece) ──────────────────
object SgeTaxaAtualizacao {
    /** Valores gravados em "ui_taxa_atualizacao": 0 automática, 1 = 60, 2 = 90, 3 = 120 (teto). */
    val limites = listOf(0, 60, 90, 120)
    val rotulos = listOf("Automática", "60 Hz", "90 Hz", "120 Hz")

    /**
     * Escolhe a maior taxa oferecida até o teto escolhido. Economia de bateria do Android
     * ou economia de dados do app força 60 Hz (ou a menor oferecida). Sem taxas conhecidas,
     * devolve null e o sistema decide.
     */
    fun escolher(oferecidas: List<Float>, escolha: Int, economia: Boolean): Float? {
        val taxas = oferecidas.filter { it > 0f }.distinct().sorted()
        if (taxas.isEmpty()) return null
        val teto = if (economia) 60 else limites.getOrElse(escolha) { 0 }
        if (teto == 0) return taxas.last()
        return taxas.lastOrNull { it <= teto + 1f } ?: taxas.first()
    }

    fun aplicar(activity: Activity) {
        runCatching {
            val display = if (Build.VERSION.SDK_INT >= 30) activity.display
                else @Suppress("DEPRECATION") activity.windowManager.defaultDisplay
            val modos = display?.supportedModes?.toList().orEmpty()
            val atual = display?.mode
            // Só modos com a mesma resolução do atual: trocar de resolução mudaria o layout.
            val compativeis = if (atual == null) modos
                else modos.filter { it.physicalWidth == atual.physicalWidth && it.physicalHeight == atual.physicalHeight }
                    .ifEmpty { modos }
            val economia = (activity.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true ||
                SgeExtras.ler(activity).economiaDados
            val alvo = escolher(compativeis.map { it.refreshRate }, SgeUi.taxaAtualizacao, economia) ?: return
            val modo = compativeis.filter { kotlin.math.abs(it.refreshRate - alvo) < 1f }
                .maxByOrNull { it.refreshRate } ?: return
            val attrs = activity.window.attributes
            if (attrs.preferredDisplayModeId != modo.modeId) {
                attrs.preferredDisplayModeId = modo.modeId
                attrs.preferredRefreshRate = modo.refreshRate
                activity.window.attributes = attrs
            }
        }
    }
}

// ── Novidades da versão ao atualizar ───────────────────────────────────────────
object SgeNovidades {
    const val CHAVE = "ui_ultima_versao_vista"
    /** Notas por versão; a chave é o versionName exato. Versão sem nota usa o texto genérico. */
    val notas = mapOf(
        "2.28.0" to listOf(
            "Vidro de verdade na barra, no topo e nos menus (Android 13 ou mais novo).",
            "Backup com senha, em arquivo ou no Google Drive.",
            "Ao sair, o app avisa quando o SGE também encerra a sessão.",
            "Widgets mais fáceis de ler.",
            "Usa em mais de um computador? Atualize todos antes de criar a senha.",
        ),
        "2.26.0" to listOf(
            "Puxar a tela para baixo sincroniza o painel.",
            "Chave de ligar com ✓ nos ajustes.",
        ),
    )
    fun linhas(versao: String): List<String> = notas[versao] ?: listOf(
        "Correções e melhorias de estabilidade.",
        "Confira os detalhes em Ajustes → Sobre → Versões.",
    )
    /** Mostra só depois da introdução e só quando a versão mudou desde a última abertura. */
    fun deveMostrar(anterior: String?, atual: String, introducaoFeita: Boolean): Boolean =
        introducaoFeita && atual.isNotBlank() && anterior != null && anterior != atual
}

@Composable
fun NovidadesDialog(versao: String, fechar: () -> Unit) {
    AlertDialog(onDismissRequest = fechar,
        title = { Text("Novidades da versão $versao") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SgeNovidades.linhas(versao).forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { Button(onClick = fechar) { Text("Entendi") } })
}

// ── Diagnóstico exportável SEM dado de estudante (nem nome de professor/turma) ──
object SgeDiagnosticoSeguro {
    /**
     * Monta o texto só com contagens e configurações. Nenhum nome (estudante, professor,
     * turma, disciplina, escola) e nenhuma mensagem livre entra aqui — por construção,
     * não por filtro posterior.
     */
    fun formatar(versao: String, canal: String, android: Int, perfil: String,
                 resultadosPessoal: Int, resultadosCoord: Int, professores: Int, vinculos: Int,
                 pendenciasPorModulo: List<Int>, aConferirPorModulo: List<Int>,
                 tema: Int, estilo: Int, economia: EconomiaSge, extras: ExtrasSge,
                 privacidade: Boolean, fonteGrande: Boolean, altoContraste: Boolean,
                 reduzirAnimacoes: Boolean, taxa: Int): String = buildString {
        appendLine("SGE Diário · diagnóstico (sem dados de estudantes)")
        appendLine("Versão $versao · canal $canal · Android API $android · perfil $perfil")
        appendLine("Resultados guardados: diário $resultadosPessoal · coordenação $resultadosCoord")
        appendLine("Professores conhecidos: $professores · vínculos: $vinculos")
        SgeDashboard.nomes.forEachIndexed { i, nome ->
            appendLine("$nome: ${pendenciasPorModulo.getOrElse(i) { 0 }} pendência(s), ${aConferirPorModulo.getOrElse(i) { 0 }} a conferir")
        }
        appendLine("Tema $tema · cores $estilo · taxa ${SgeTaxaAtualizacao.rotulos.getOrElse(taxa) { "?" }}")
        appendLine("Economia: intervalo ${economia.horas}h · Wi-Fi ${economia.wifi} · carregando ${economia.carregando} · bateria ${economia.bateria} · dados ${extras.economiaDados}")
        appendLine("Acessibilidade: privacidade $privacidade · fonte grande $fonteGrande · contraste $altoContraste · reduzir animações $reduzirAnimacoes")
        append("Gerado no aparelho. Não contém nomes, sessão, senha nem listas de estudantes.")
    }

    fun gerar(ctx: Context): String {
        val prefs = ctx.getSharedPreferences(SgePainelStore.PREFS_NAME, Context.MODE_PRIVATE)
        val pessoal = SgePainelStore.ler(ctx).turmas
        val coord = SgeCoordStore.ler(ctx).turmas.flatMap { it.disciplinas }
        val docentes = SgeDocentesStore.ler(ctx)
        val todos = pessoal + coord
        fun soma(campo: (ResultadoModulo) -> Int) = (0..4).map { i -> todos.sumOf { r -> r.modulos.getOrNull(i)?.let(campo) ?: 0 } }
        return formatar(
            versao = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?",
            canal = canalDoApp(ctx), android = Build.VERSION.SDK_INT,
            perfil = SgeSessaoStore.perfil(ctx).titulo,
            resultadosPessoal = pessoal.size, resultadosCoord = coord.size,
            professores = docentes.professores.size, vinculos = docentes.vinculos.size,
            pendenciasPorModulo = soma { it.quantidade ?: 0 },
            aConferirPorModulo = soma { if (it.quantidade == null || !it.coberturaCompleta) 1 else 0 },
            tema = prefs.getInt("tema", 0), estilo = prefs.getInt("estilo", 0),
            economia = SgeEconomia.ler(ctx), extras = SgeExtras.ler(ctx),
            privacidade = SgeUi.privacidade, fonteGrande = SgeUi.fonteGrande,
            altoContraste = SgeUi.altoContraste, reduzirAnimacoes = SgeUi.reduzirAnimacoes,
            taxa = SgeUi.taxaAtualizacao)
    }
}

/** Canal de distribuição deste pacote; a atualização nunca troca de canal. */
fun canalDoApp(ctx: Context): String = when {
    ctx.packageName.endsWith(".teste") -> "teste"
    BuildConfig.DISTRIBUICAO_PLAY -> "Google Play"
    else -> "GitHub"
}

fun linkDoApp(ctx: Context): String =
    if (BuildConfig.DISTRIBUICAO_PLAY) "https://play.google.com/store/apps/details?id=${ctx.packageName.removeSuffix(".teste")}"
    else Creditos.VERSOES

fun compartilharTexto(ctx: Context, texto: String, titulo: String) {
    runCatching {
        ctx.startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto), titulo))
    }.onFailure { Toast.makeText(ctx, "Nenhum app para compartilhar foi encontrado.", Toast.LENGTH_LONG).show() }
}

fun copiarTextoSimples(ctx: Context, texto: String, aviso: String) {
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
        .setPrimaryClip(ClipData.newPlainText("SGE Diário", texto))
    Toast.makeText(ctx, aviso, Toast.LENGTH_SHORT).show()
}

/** Feedback: o usuário escolhe o app de envio; nada sai sem ele tocar em enviar. */
fun enviarFeedback(ctx: Context) {
    val texto = "SGE Diário — feedback\n\nDescreva o problema ou a sugestão:\n\n\n" +
        "--- diagnóstico (sem dados de estudantes) ---\n" + SgeDiagnosticoSeguro.gerar(ctx) +
        "\n\nProblemas também podem ser relatados em ${Creditos.PROBLEMAS}"
    compartilharTexto(ctx, texto, "Enviar feedback")
}

// ── Sons e vibração das notificações ───────────────────────────────────────────
/**
 * Canal de notificação conforme Ajustes → Notificações → Sons/Vibração. Com os dois
 * ligados usa o canal original (preserva o que o usuário ajustou no Android); as outras
 * combinações ganham canais próprios, porque som/vibração de canal não mudam depois de
 * criado. Devolve o id do canal a usar no builder.
 */
fun canalNotificacao(ctx: Context, base: String, nome: String): String {
    val sons = SgeUi.sons(ctx); val vibracao = SgeUi.vibracao(ctx)
    val id = when {
        sons && vibracao -> base
        !sons && !vibracao -> "${base}_silencioso"
        !sons -> "${base}_sem_som"
        else -> "${base}_sem_vibracao"
    }
    if (Build.VERSION.SDK_INT >= 26) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(id) == null) {
            val canal = NotificationChannel(id, nome, NotificationManager.IMPORTANCE_DEFAULT)
            if (!sons) canal.setSound(null, null)
            else canal.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
            canal.enableVibration(vibracao)
            if (vibracao) canal.vibrationPattern = longArrayOf(0, 200)
            nm.createNotificationChannel(canal)
        }
    }
    return id
}

// ── Idioma (pt/en) ─────────────────────────────────────────────────────────────
object SgeIdioma {
    /** 0 sistema, 1 português, 2 English. Vale para os textos em recursos (widgets etc.). */
    fun ler(ctx: Context): Int =
        ctx.getSharedPreferences(SgePainelStore.PREFS_NAME, Context.MODE_PRIVATE).getInt("ui_idioma", 0)
    fun aplicar(ctx: Context, escolha: Int) {
        ctx.getSharedPreferences(SgePainelStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt("ui_idioma", escolha).apply()
        if (Build.VERSION.SDK_INT >= 33) {
            val tags = when (escolha) { 1 -> "pt-BR"; 2 -> "en"; else -> "" }
            runCatching {
                val lm = ctx.getSystemService(android.app.LocaleManager::class.java)
                lm?.applicationLocales = if (tags.isEmpty()) android.os.LocaleList.getEmptyLocaleList()
                    else android.os.LocaleList.forLanguageTags(tags)
            }
        }
    }
}

// ── Telas ──────────────────────────────────────────────────────────────────────
@Composable private fun CartaoPadrao(titulo: String, conteudo: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(titulo.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            conteudo()
        }
    }
}

@Composable
fun TelaPermissoes() {
    val ctx = LocalContext.current
    fun concedida(nome: String) = ctx.checkSelfPermission(nome) == PackageManager.PERMISSION_GRANTED
    val linhas = buildList {
        add(Triple("Internet", "Consultar o SGE e verificar atualizações. Sem ela, o app mostra a última consulta guardada.", true))
        if (Build.VERSION.SDK_INT >= 33) add(Triple("Notificações",
            "Lembrete diário e avisos que você ligar. Pedida só quando você ativa um aviso; dá para recusar e usar o app normalmente.",
            concedida(android.Manifest.permission.POST_NOTIFICATIONS)))
        add(Triple("Biometria / bloqueio de tela", "Só se você ligar \"Proteger coordenação\". O desbloqueio fica em memória e some ao sair do app.", true))
        if (!BuildConfig.DISTRIBUICAO_PLAY) add(Triple("Instalar atualizações",
            "Só nesta versão fora da Play, para instalar a atualização que você baixar aqui. O Android pede a autorização na hora de instalar.", true))
        if (Build.VERSION.SDK_INT < 29) add(Triple("Arquivos (Downloads)",
            "Salvar em Downloads um arquivo baixado do SGE Web. Pedida só ao baixar.", concedida(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)))
        add(Triple("Conta Google (opcional)", "Só para o backup na pasta oculta do seu Drive, se você usar. Não lê seus outros arquivos.", true))
        add(Triple("O que o app NÃO pede", "Sem localização, câmera, microfone, contatos nem leitura de mensagens. O ditado por voz é do próprio Android e entrega só o texto.", true))
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Permissões, sem letra miúda.", style = MaterialTheme.typography.displaySmall)
        linhas.forEach { (titulo, texto, ok) ->
            CartaoPadrao(titulo) {
                Text(texto, style = MaterialTheme.typography.bodyMedium)
                Text(if (ok) "Situação: permitida ou não necessária agora" else "Situação: não permitida (o recurso fica desligado)",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        OutlinedButton(onClick = {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${ctx.packageName}"))) }
        }, modifier = Modifier.fillMaxWidth()) { Text("Abrir permissões no Android") }
    }
}

@Composable
fun TelaPrivacidadeSimples(abrir: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Privacidade, em resumo.", style = MaterialTheme.typography.displaySmall)
        CartaoPadrao("O essencial") {
            Text("• A senha fica na página de login do SGE; o app não a lê nem a guarda, e a sessão nunca sai deste aparelho.", style = MaterialTheme.typography.bodyMedium)
            Text("• Painéis, listas de estudantes e lançamentos ficam só neste aparelho. Sem anúncios e sem estatísticas de uso.", style = MaterialTheme.typography.bodyMedium)
            Text("• O backup (arquivo ou Drive) só sai se você pedir, pode ser protegido com uma senha sua e não leva senha do SGE, sessão nem diagnóstico.", style = MaterialTheme.typography.bodyMedium)
            Text("• Diagnóstico e feedback não contêm nome de estudante. Relatórios só saem quando você toca em compartilhar, e a cópia deles neste aparelho é apagada depois de uns 30 minutos.", style = MaterialTheme.typography.bodyMedium)
            Text("• Apagar tudo: Ajustes → Conta e dados → Apagar dados locais. Desinstalar também apaga.", style = MaterialTheme.typography.bodyMedium)
        }
        CartaoPadrao("Texto completo") {
            Text("A política completa, com retenção e contato, fica no repositório do app.", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { abrir(Creditos.REPOSITORIO + "/blob/main/PRIVACIDADE.md") }) { Text("Ler a política completa") }
        }
    }
}

@Composable
fun TelaCompartilharApp() {
    val ctx = LocalContext.current
    val link = remember { linkDoApp(ctx) }
    val qr = remember(link) { SgeQr.gerar(link) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Compartilhar o SGE Diário", style = MaterialTheme.typography.displaySmall)
        Text("Mostre o código para outro professor apontar a câmera, ou envie o link. " +
            if (BuildConfig.DISTRIBUICAO_PLAY) "O link abre a página do app na Google Play."
            else "O link abre as versões publicadas no GitHub.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (qr != null) {
            val fundo = Color.White; val tinta = Color.Black
            Canvas(Modifier.size(240.dp).semantics { contentDescription = "Código QR para baixar o SGE Diário: $link" }) {
                drawRect(fundo)
                val margem = 4
                val celula = size.minDimension / (qr.size + margem * 2)
                qr.forEachIndexed { y, linha -> linha.forEachIndexed { x, escuro ->
                    if (escuro) drawRect(tinta, Offset((x + margem) * celula, (y + margem) * celula), Size(celula + 0.5f, celula + 0.5f))
                } }
            }
        }
        Text(link, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = { compartilharTexto(ctx, "SGE Diário — acompanhe as pendências do diário do SGE: $link", "Compartilhar o app") },
            modifier = Modifier.fillMaxWidth()) { Text("Enviar link") }
        OutlinedButton(onClick = { copiarTextoSimples(ctx, link, "Link copiado") },
            modifier = Modifier.fillMaxWidth()) { Text("Copiar link") }
    }
}

/** Resultado da busca global: um grupo de um dos painéis ou um destino dos Ajustes. */
sealed interface ResultadoBuscaGlobal {
    data class Grupo(val fonte: FontePainel, val grupo: GrupoPendencias, val rotuloFonte: String) : ResultadoBuscaGlobal
    data class Ajuste(val categoria: String, val titulo: String, val resumo: String) : ResultadoBuscaGlobal
}

@Composable
fun TelaBuscaGlobal(painel: PainelSge, coord: CoordPainel, docentes: PainelDocentes,
                    aoGrupo: (FontePainel, GrupoPendencias) -> Unit, aoAjuste: (String) -> Unit) {
    var consulta by remember { mutableStateOf("") }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { foco.requestFocus() } }
    val resultados = remember(consulta, painel, coord, docentes) {
        if (consulta.isBlank()) emptyList() else {
            val nomes = SgeBusca.indiceProfessores(docentes.vinculos, docentes.locais)
            fun grupos(fonte: FontePainel, rs: List<ResultadoTurma>, rotulo: String) =
                SgeDashboard.agrupar(rs, Agrupamento.TURMA, docentes.vinculos, docentes.locais)
                    .filter { g -> SgeBusca.combina(consulta, g.titulo + " " + g.subtitulo + " " +
                        g.resultados.joinToString { it.turma.nome + " " + it.turma.disciplina + " " + nomes(it) }) }
                    .map { ResultadoBuscaGlobal.Grupo(fonte, it, rotulo) }
            val ajustes = CategoriasAjustes.filter { SgeBusca.combina(consulta, it.titulo + " " + it.resumo) }
                .map { ResultadoBuscaGlobal.Ajuste(it.id, it.titulo, it.resumo) }
            grupos(FontePainel.PESSOAL, painel.turmas, "Meu diário") +
                grupos(FontePainel.COORDENACAO, coord.turmas.flatMap { it.disciplinas }, "Coordenação") + ajustes
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(value = consulta, onValueChange = { consulta = it },
            modifier = Modifier.fillMaxWidth().focusRequester(foco), singleLine = true,
            placeholder = { Text("Buscar turma, disciplina, professor ou ajuste") },
            leadingIcon = { Icon(SgeIcons.Search, null, Modifier.size(19.dp)) },
            trailingIcon = if (consulta.isEmpty()) null else ({ IconButton(onClick = { consulta = "" }) {
                Icon(SgeIcons.Close, "Limpar busca", Modifier.size(17.dp)) } }))
        if (consulta.isBlank()) Text("A busca olha o seu diário, a coordenação e os Ajustes, só com dados já guardados neste aparelho.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else if (resultados.isEmpty()) Text("Nada encontrado para \"$consulta\".",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        resultados.forEach { r ->
            Surface(onClick = { when (r) {
                    is ResultadoBuscaGlobal.Grupo -> aoGrupo(r.fonte, r.grupo)
                    is ResultadoBuscaGlobal.Ajuste -> aoAjuste(r.categoria) } },
                color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    when (r) {
                        is ResultadoBuscaGlobal.Grupo -> {
                            Text(tituloVisivel(r.grupo), style = MaterialTheme.typography.titleSmall)
                            Text("${r.rotuloFonte} · ${subtituloVisivel(r.grupo)}", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        is ResultadoBuscaGlobal.Ajuste -> {
                            Text(r.titulo, style = MaterialTheme.typography.titleSmall)
                            Text("Ajustes · ${r.resumo}", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
