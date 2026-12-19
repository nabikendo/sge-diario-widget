package br.to.seduc.sgediariowidget

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import br.to.seduc.sgediariowidget.data.EstadoGrupo
import br.to.seduc.sgediariowidget.data.SgeDashboard
import br.to.seduc.sgediariowidget.widget.TipoWidget

@Composable internal fun LinhaExplicacao(icone: ImageVector, titulo: String, texto: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.Top) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
            Icon(icone, null, Modifier.padding(11.dp).size(21.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall)
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
@Composable internal fun EstadoExplicado(estado: EstadoGrupo, texto: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EmblemaEstado(estado)
        Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable
fun TelaAjuda() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(19.dp)) {
        Text("Leia seu diário\ncom segurança.", style = MaterialTheme.typography.displaySmall)
        Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(17.dp)) {
                EstadoExplicado(EstadoGrupo.PENDENTE, "Há pendências conhecidas. Abra o cartão para ver o módulo e o detalhe informado na consulta.")
                EstadoExplicado(EstadoGrupo.CONFERIR, "A consulta não cobre todos os dados. Isso não confirma ausência de pendências.")
                EstadoExplicado(EstadoGrupo.EM_DIA, "Todos os cinco módulos têm contagem verificada, cobertura completa e nenhuma pendência.")
                EstadoExplicado(EstadoGrupo.SEM_DADOS, "A turma aparece na lista da escola, mas ainda não tem uma consulta concluída.")
            }
        }
        Text("Uma turma pode ter pendências conhecidas e também dados a conferir. Por isso, ela pode aparecer nos dois contadores da visão geral.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Os cinco módulos", style = MaterialTheme.typography.titleLarge)
        SgeDashboard.nomes.forEachIndexed { i, nome ->
            LinhaExplicacao(iconeModulo(i), nome, SgeDashboard.descricoes[i])
        }
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text("Símbolos e avaliação", style = MaterialTheme.typography.titleMedium)
                Text("—  Não verificado: nenhuma contagem é confirmada.\n\n*  Cobertura parcial: o valor conhecido pode aumentar quando o restante dos dados for conferido. Até 0* continua a conferir.\n\nAguardando avaliação: o documento está na etapa de avaliação e não conta como pendência de envio do professor.\n\nAprovado: documento aprovado pelo fluxo do SGE.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text("Agrupamento por professor", style = MaterialTheme.typography.titleLarge)
        Text("O app usa os vínculos do horário do SGE ou os vínculos locais que você informa. As consultas continuam sendo da turma e do componente. Docentes que compartilham um vínculo aparecem juntos para não duplicar o mesmo resultado. A autoria individual de cada registro não é inferida.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Dados e sincronização", style = MaterialTheme.typography.titleLarge)
        Text("Os painéis ficam no aparelho e mostram a última consulta. Conexão, sessão expirada e mudanças de perfil podem impedir uma atualização. A sincronização do diário pessoal é solicitada a cada duas horas; o Android define quando a tarefa realmente roda. As verificações da coordenação e dos vínculos são iniciadas por você.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable
fun TelaWidgets(adicionar: (TipoWidget) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Seu diário,\nà primeira vista.", style = MaterialTheme.typography.displaySmall)
        Text("Cada widget tem sua própria configuração. Escolha a origem, o agrupamento e um recorte específico no botão Ajustar do widget.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TipoWidget.values().forEach { tipo ->
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tipo.titulo, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
                            Text(tipo.tamanho, Modifier.padding(8.dp), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text("PRÉVIA ILUSTRATIVA", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(when(tipo) { TipoWidget.RESUMO -> "Turmas pendentes  ·  A conferir"
                                TipoWidget.FOCO -> "Turma selecionada  ·  Anterior / Próxima"
                                TipoWidget.PROFESSORES -> "Professor selecionado"
                                TipoWidget.COMPONENTES -> "Componente selecionado"
                                TipoWidget.COORDENACAO -> "Visão da escola"; else -> "Suas turmas" }, style = MaterialTheme.typography.titleSmall)
                            Text("Conteúdos   Frequência   Planos   PEI", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text(tipo.descricao, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { adicionar(tipo) }) { Icon(SgeIcons.Plus, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text("Adicionar widget") }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Na tela bloqueada", style = MaterialTheme.typography.titleMedium)
                Text("Comece por Resumo do diário para uma leitura discreta, ou Cartão em foco para acompanhar uma turma. A opção Ocultar nomes é útil nessa área. A disponibilidade, os gestos e o tamanho dependem do aparelho e de seu host de widgets; em Galaxy, pode ser necessário usar o LockStar.", style = MaterialTheme.typography.bodyMedium)
                Text("O app não mantém uma tela sobre o bloqueio e não exige permissão de sobreposição.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

