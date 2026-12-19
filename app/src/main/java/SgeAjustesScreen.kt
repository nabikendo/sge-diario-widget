package br.to.seduc.sgediariowidget

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.horizontalScroll
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun TelaAjustes(tema: Int, cor: Int, versao: String, aoTema: (Int) -> Unit, aoCor: (Int) -> Unit,
    aoWidgets: () -> Unit, aoAjuda: () -> Unit, aoIntroducao: () -> Unit, aoDiagnostico: () -> Unit,
    papel: Int, aoPapel: (Int) -> Unit, lembrete: Boolean, aoLembrete: (Boolean) -> Unit,
    aoSobre: () -> Unit, aoSair: () -> Unit, aoLimpar: () -> Unit,
    aoHistorico: () -> Unit = {}, bloqueio: Boolean = false, aoBloqueio: (Boolean) -> Unit = {},
    noturna: Boolean = false, aoNoturna: (Boolean) -> Unit = {}, statusNoturno: String = "", aoEconomia: ()->Unit = {}, aoBackup: ()->Unit = {}, aoAtualizacoes: ()->Unit = {},
    horarioLembrete: String = "17:00", aoEscolherHorarioLembrete: () -> Unit = {},
    bimestre: Int = 0, aoBimestre: (Int) -> Unit = {}, aoRascunhos: () -> Unit = {}, aoPreenchimento: () -> Unit = {},
    categoria: String? = null, aoCategoria: (String?) -> Unit = {}) {
    var confirmar by remember { mutableStateOf(0) }
    var bimestreEscolhido by remember { mutableStateOf(bimestre) }
    var saude by remember { mutableStateOf(false) }
    val ctxUi = LocalContext.current
    // Tela inicial curta (só as categorias); cada categoria abre a própria página.
    AnimatedContent(targetState = categoria, label = "ajustes",
        transitionSpec = {
            SgeMotion.lateral(if (targetState != null) 1 else -1, fracaoEntra = 3, fracaoSai = 5)
        }) { cat ->
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        when (cat) {
            null -> {
                // Blocos como nos Ajustes do iPhone: o dia a dia primeiro, depois aparência e conta, por último ajuda.
                BlocosAjustes.forEach { bloco ->
                    CartaoAjustes {
                        bloco.mapNotNull { id -> CategoriasAjustes.firstOrNull { it.id == id } }.forEachIndexed { i, c ->
                            if (i > 0) DivisorAjuste()
                            LinhaAjuste(c.titulo, if (c.id == CategoriaAjustes.SOBRE) "SGE Diário $versao · atualizações" else c.resumo, c.icone) { aoCategoria(c.id) }
                        }
                    }
                }
                NotaAjustes("O aplicativo consulta os dados do SGE. Lançamentos e correções são feitos pelo usuário no próprio SGE.")
            }

            CategoriaAjustes.CONTA -> {
                GrupoAjustes("Dados") {
                    CartaoAjustes {
                        LinhaAjuste("Backup e restauração", "Salvar e recuperar dados sem senha ou sessão", SgeIcons.Export, aoBackup)
                    }
                }
                GrupoAjustes("Sessão e segurança") {
                    CartaoAjustes {
                        LinhaChave("Proteger coordenação", "Biometria ou credencial do aparelho para a coordenação, o SGE Web, os diagnósticos e os widgets.", bloqueio, aoBloqueio)
                        DivisorAjuste()
                        LinhaAjuste("Sair do SGE", "Encerra a sessão neste aparelho", SgeIcons.Globe) { confirmar = 1 }
                        DivisorAjuste()
                        LinhaAjuste("Apagar dados locais", "Painéis, histórico, vínculos e diagnósticos guardados aqui", SgeIcons.Close) { confirmar = 2 }
                    }
                }
            }

            CategoriaAjustes.SINCRONIZACAO -> {
                GrupoAjustes("Consultas") {
                    CartaoAjustes {
                        LinhaAjuste("Sincronização econômica", "Intervalo, rede, bateria e horário noturno", SgeIcons.Refresh, aoEconomia)
                        DivisorAjuste()
                        LinhaChave("Verificação noturna", "Consulta as turmas da escola no horário escolhido em Sincronização econômica. Exige o perfil Unidade escolar.", noturna, aoNoturna)
                        if (statusNoturno.isNotBlank()) Text(statusNoturno, Modifier.padding(12.dp, 0.dp, 12.dp, 10.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                GrupoAjustes("Rede") {
                    SecaoExtras(parte = PARTE_ECONOMIA)
                }
                GrupoAjustes("Turmas e bimestre") {
                    CartaoAjustes(Modifier.padding(11.dp), Arrangement.spacedBy(12.dp)) {
                        val ctxTurmas = LocalContext.current
                        Text("Escolarização (ex.: 13.01) entra sempre. As demais só se você ativar.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        listOf("DIVERSIFICADA" to "Diversificadas (ex.: 115.09)", "AEE" to "AEE (ex.: 1111.01)").forEach { (categoriaTurma, titulo) ->
                            var ativa by remember { mutableStateOf(br.to.seduc.sgediariowidget.data.SgeEscopo.ativa(ctxTurmas, categoriaTurma)) }
                            val mudarEscopo: (Boolean) -> Unit = {
                                ativa = it
                                br.to.seduc.sgediariowidget.data.SgeEscopo.salvar(ctxTurmas, categoriaTurma, it)
                                br.to.seduc.sgediariowidget.worker.SgeSyncWorker.sincronizarAgora(ctxTurmas)
                            }
                            Row(Modifier.heightIn(min = 48.dp).linhaInterruptor(ativa, aoMudar = mudarEscopo), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(titulo, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Switch(checked = ativa, onCheckedChange = null)
                            }
                        }
                        run {
                            var pi by remember { mutableStateOf(br.to.seduc.sgediariowidget.data.SgeEscopo.incluiProjetoIntegrador(ctxTurmas)) }
                            val mudarPi: (Boolean) -> Unit = {
                                pi = it
                                br.to.seduc.sgediariowidget.data.SgeEscopo.salvarProjetoIntegrador(ctxTurmas, it)
                                br.to.seduc.sgediariowidget.worker.SgeSyncWorker.sincronizarAgora(ctxTurmas)
                            }
                            Row(Modifier.heightIn(min = 48.dp).linhaInterruptor(pi, aoMudar = mudarPi), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text("Projeto Integrador", style = MaterialTheme.typography.bodyMedium)
                                    Text("Oculto por padrão. Ative para verificar chamada, conteúdo e planos dele também.",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = pi, onCheckedChange = null)
                            }
                        }
                        HorizontalDivider()
                        Text("Bimestre do painel", style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0 to "Atual", 1 to "1º", 2 to "2º", 3 to "3º", 4 to "4º", 5 to "Todos").forEach { (valor, rotulo) ->
                                FilterChip(selected = bimestreEscolhido == valor, onClick = {
                                    bimestreEscolhido = valor; aoBimestre(valor)
                                    android.widget.Toast.makeText(ctxUi, "Bimestre: $rotulo. Toque em atualizar para carregar.", android.widget.Toast.LENGTH_SHORT).show()
                                }, label = { Text(rotulo) })
                            }
                        }
                    }
                }
                GrupoAjustes("Frequência entre componentes") {
                    CartaoAjustes(Modifier.padding(11.dp), Arrangement.spacedBy(12.dp)) {
                        var periodoConsistencia by remember { mutableStateOf(br.to.seduc.sgediariowidget.data.PeriodoConsistencia.ler(ctxUi)) }
                        Text("Coordenação: período comparado ao procurar presença numa aula e falta em outra no mesmo dia. Semana é o padrão; mês e bimestre demoram mais.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            br.to.seduc.sgediariowidget.data.PeriodoConsistencia.entries.forEach { p ->
                                FilterChip(selected = periodoConsistencia == p, onClick = {
                                    periodoConsistencia = p
                                    br.to.seduc.sgediariowidget.data.PeriodoConsistencia.salvar(ctxUi, p)
                                }, label = { Text("${p.titulo} · ${p.resumo}") })
                            }
                        }
                    }
                }
            }

            CategoriaAjustes.DIARIO -> {
                GrupoAjustes("Lançamento") {
                    CartaoAjustes {
                        LinhaAjuste("Lançar aula", "Chamada e conteúdo sem internet; envie ao SGE depois", SgeIcons.Book, aoPreenchimento)
                    }
                }
                GrupoAjustes("Acompanhamento") {
                    CartaoAjustes {
                        LinhaAjuste("Histórico e ranking semanal", "Comparação por módulo nas últimas quatro semanas", SgeIcons.Clock, aoHistorico)
                    }
                }
            }

            CategoriaAjustes.NOTIFICACOES -> {
                GrupoAjustes("Alertas") {
                    SecaoExtras(parte = PARTE_ALERTAS)
                    CartaoAjustes {
                        Row(Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("Lembrete diário", style = MaterialTheme.typography.titleSmall)
                                Text("Resumo da última consulta, só quando há pendências.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = aoEscolherHorarioLembrete, modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(0.dp)) {
                                    Text("Horário: $horarioLembrete")
                                }
                            }
                            Switch(checked = lembrete, onCheckedChange = aoLembrete)
                        }
                    }
                }
            }

            CategoriaAjustes.PERSONALIZACAO -> {
                GrupoAjustes("Tela inicial") {
                    CartaoAjustes {
                        LinhaAjuste("Galeria de widgets", "Seis formatos e recortes independentes", SgeIcons.Cards, aoWidgets)
                    }
                }
                GrupoAjustes("Aparência") {
                    CartaoAjustes(Modifier.padding(11.dp), Arrangement.spacedBy(12.dp)) {
                        Text("Tema", style = MaterialTheme.typography.titleSmall)
                        Segmentado(listOf("Sistema", "Claro", "Escuro"), tema, aoTema)
                        Text("Cores", style = MaterialTheme.typography.titleSmall)
                        // Ordem na tela: Verde, Lavanda, Do sistema (valores gravados: 0, 2, 1).
                        val ordemCores = listOf(EstiloCor.VERDE, EstiloCor.LAVANDA, EstiloCor.SISTEMA)
                        Segmentado(listOf("Verde", "Lavanda", "Do sistema"), ordemCores.indexOf(cor).coerceAtLeast(0)) { aoCor(ordemCores[it]) }
                    }
                }
                GrupoAjustes("Como você usa o app") {
                    CartaoAjustes(Modifier.padding(11.dp), Arrangement.spacedBy(10.dp)) {
                        Segmentado(listOf("Ambos", "Professor", "Coordenação"), papel, aoPapel)
                        if (papel != 1) SecaoExtras(parte = PARTE_COORDENACAO)
                        Text(when (papel) { 1 -> "Mostra só o seu diário. A aba Coordenação fica oculta."
                            2 -> "Mostra só a coordenação. O seu diário pessoal fica oculto."
                            else -> "Mostra o seu diário e a coordenação." },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                GrupoAjustes("Acessibilidade e privacidade") {
                    CartaoAjustes {
                        LinhaChave("Modo privacidade", "Esconde o app nos recentes, bloqueia capturas e mostra professores só com iniciais.", SgeUi.privacidade) { SgeUi.definir(ctxUi, SgeUi.PRIVACIDADE, it) }
                        DivisorAjuste()
                        LinhaChave("Fonte maior", "Aumenta os textos do app em cerca de 30%.", SgeUi.fonteGrande) { SgeUi.definir(ctxUi, SgeUi.FONTE_GRANDE, it) }
                        DivisorAjuste()
                        LinhaChave("Alto contraste", "Textos e contornos mais fortes.", SgeUi.altoContraste) { SgeUi.definir(ctxUi, SgeUi.ALTO_CONTRASTE, it) }
                    }
                    NotaAjustes("Teclado: Ctrl+R atualiza · Ctrl+F busca · Ctrl+1 Seu diário · Ctrl+2 Coordenação.")
                }
            }

            CategoriaAjustes.AJUDA -> {
                CartaoAjustes {
                    LinhaAjuste("Como interpretar", "Módulos, estados e símbolos", SgeIcons.Info, aoAjuda)
                    DivisorAjuste()
                    LinhaAjuste("Ver introdução", "O funcionamento do app em três passos", SgeIcons.Book, aoIntroducao)
                    DivisorAjuste()
                    LinhaAjuste("Saúde do app", "Última consulta por módulo, falhas recentes e botão reparar", SgeIcons.Alert) { saude = true }
                    DivisorAjuste()
                    LinhaAjuste("Diagnóstico único", "Professor, coordenação, perfil e agendamentos em um só texto", SgeIcons.Settings, aoDiagnostico)
                }
            }

            CategoriaAjustes.SOBRE -> {
                CartaoAjustes {
                    LinhaAjuste("Atualizações do app", "Verificar, baixar e instalar por aqui", SgeIcons.Refresh, aoAtualizacoes)
                    DivisorAjuste()
                    LinhaAjuste("Versão", "SGE Diário $versao · créditos, privacidade e licenças", SgeIcons.User, aoSobre)
                }
                NotaAjustes("Atalho rápido: mantenha pressionado o ícone do app ou adicione “Meu diário” ao Painel rápido do Android.")
            }
        }
    }
    }
    if (saude) SaudeDialog { saude = false }
    if (confirmar != 0) AlertDialog(onDismissRequest = { confirmar = 0 },
        title = { Text(if (confirmar == 1) "Sair do SGE?" else "Apagar dados locais?") },
        text = { Text(if (confirmar == 1) "A sessão será encerrada neste aparelho. Você precisará entrar de novo no SGE Web."
            else "Os painéis, histórico e vínculos guardados neste aparelho serão apagados. Suas preferências são mantidas. O SGE não é alterado.") },
        confirmButton = { Button(onClick = { if (confirmar == 1) aoSair() else aoLimpar(); confirmar = 0 }) { Text(if (confirmar == 1) "Sair" else "Apagar") } },
        dismissButton = { TextButton(onClick = { confirmar = 0 }) { Text("Cancelar") } })
}

@Composable private fun LinhaChave(titulo: String, texto: String, marcado: Boolean, aoMudar: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().linhaInterruptor(marcado, aoMudar = aoMudar).padding(12.dp, 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall)
            Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = marcado, onCheckedChange = null)
    }
}

data class CategoriaAjuste(val id: String, val titulo: String, val resumo: String, val icone: ImageVector)

object CategoriaAjustes {
    const val CONTA = "conta"
    const val DIARIO = "diario"
    const val NOTIFICACOES = "notificacoes"
    const val SINCRONIZACAO = "sincronizacao"
    const val PERSONALIZACAO = "personalizacao"
    const val AJUDA = "ajuda"
    const val SOBRE = "sobre"
    fun titulo(id: String?) = CategoriasAjustes.firstOrNull { it.id == id }?.titulo
}

val CategoriasAjustes = listOf(
    CategoriaAjuste(CategoriaAjustes.DIARIO, "Diário e lançamentos", "Lançar aula (chamada e conteúdo) e histórico", SgeIcons.Book),
    CategoriaAjuste(CategoriaAjustes.SINCRONIZACAO, "Sincronização", "Intervalo, economia, turmas e bimestre", SgeIcons.Refresh),
    CategoriaAjuste(CategoriaAjustes.NOTIFICACOES, "Notificações", "Alertas de pendência e lembrete diário", SgeIcons.Alert),
    CategoriaAjuste(CategoriaAjustes.CONTA, "Conta e dados", "Backup, sessão e segurança", SgeIcons.User),
    CategoriaAjuste(CategoriaAjustes.PERSONALIZACAO, "Personalização", "Widgets, tema, uso do app e acessibilidade", SgeIcons.Cards),
    CategoriaAjuste(CategoriaAjustes.AJUDA, "Ajuda e diagnóstico", "Legendas, introdução, saúde do app e diagnóstico", SgeIcons.Info),
    CategoriaAjuste(CategoriaAjustes.SOBRE, "Sobre", "Atualizações e versão", SgeIcons.Document),
)

/** Ordem dos blocos na tela inicial dos Ajustes. */
private val BlocosAjustes = listOf(
    listOf(CategoriaAjustes.DIARIO, CategoriaAjustes.SINCRONIZACAO, CategoriaAjustes.NOTIFICACOES),
    listOf(CategoriaAjustes.PERSONALIZACAO, CategoriaAjustes.CONTA),
    listOf(CategoriaAjustes.AJUDA, CategoriaAjustes.SOBRE),
)

/** Grupo no estilo dos Ajustes do iOS/Android: título pequeno acima dos cartões. */
@Composable private fun GrupoAjustes(titulo: String, conteudo: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(titulo.uppercase(), Modifier.padding(start = 14.dp), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        conteudo()
    }
}

@Composable private fun CartaoAjustes(modifier: Modifier = Modifier.padding(8.dp),
    arranjo: Arrangement.Vertical = Arrangement.Top, conteudo: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(modifier, verticalArrangement = arranjo, content = conteudo)
    }
}

@Composable private fun DivisorAjuste() {
    HorizontalDivider(Modifier.padding(start = 48.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
}

@Composable private fun NotaAjustes(texto: String) {
    Text(texto, Modifier.padding(horizontal = 14.dp), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable private fun LinhaAjuste(titulo: String, texto: String, icone: ImageVector, abrir: () -> Unit) {
    TextButton(onClick = abrir, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp, 14.dp)) {
        Icon(icone, null, Modifier.size(23.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(SgeIcons.Chevron, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

