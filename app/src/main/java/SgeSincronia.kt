package br.to.seduc.sgediariowidget.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Sincronização com o SGE Diário Desktop pela pasta privada do Drive. Cada app grava só o próprio arquivo e lê o do outro:
 * aqui o arquivo do computador é traduzido para o formato do celular e, módulo a módulo, vale a leitura mais recente do
 * SGE. Comparar pelo horário da leitura (e não do envio) deixa a fusão repetível: sincronizar duas vezes não muda nada.
 * O caminho inverso está em `desktop-next/electron/sincroniaNucleo.js`.
 */
object SgeSincronia {
    /** Preferência "Sincronizar ao abrir o app" (deste aparelho; não entra no backup). */
    const val AUTOMATICA = "drive_sincronia_auto"
    private const val FOLGA_RELOGIO_MS = 10 * 60_000L // leitura "do futuro" além disto é relógio errado: ignora
    private val PLANOS = listOf("planoAula", "planoCurso", "pei") // módulos 2 a 4
    private val completa = DateTimeFormatter.ofPattern("dd/MM/uuuu")
    private val curta = DateTimeFormatter.ofPattern("dd/MM")

    enum class Situacao { ATUALIZADO, SEM_NOVIDADE, OUTRO_PROFESSOR, OCUPADO, CANCELADO }
    data class FusaoPainel(val painel: PainelSge, val mudou: Boolean, val outroProfessor: Boolean = false)
    data class FusaoCoord(val painel: CoordPainel, val docentes: PainelDocentes, val mudou: Boolean)

    /** Grava neste aparelho o que o computador leu depois. A sessão do SGE, os rascunhos e as preferências não mudam. */
    fun aplicar(ctx: Context, texto: String, agora: Long = System.currentTimeMillis()): Situacao {
        val raiz = JSONObject(texto)
        require(raiz.optString("origem") == "desktop") { "Formato de backup incompatível." }
        var situacao = Situacao.CANCELADO // sair ou limpar os dados durante o download invalida a gravação
        SgeSessaoStore.gravarSeAtual(ctx) {
            val pessoal = SgePainelStore.ler(ctx); val escola = SgeCoordStore.ler(ctx)
            situacao = if (pessoal.sincronizando || escola.sincronizando) Situacao.OCUPADO else {
                val filtro = SgeBimestre.ler(ctx)
                val permitida = { nome: String, componente: String -> SgeEscopo.permitida(ctx, nome) && SgeEscopo.componentePermitido(ctx, componente) }
                val p = fundirPainel(pessoal, raiz.optJSONObject("painel"), filtro, agora, permitida)
                if (p.outroProfessor) Situacao.OUTRO_PROFESSOR else {
                    val c = fundirCoord(escola, SgeDocentesStore.ler(ctx), raiz.optJSONObject("coordenacao"), filtro, agora, permitida)
                    if (p.mudou) { SgePainelStore.salvar(ctx, p.painel); SgeResolvidas.limpar(ctx) }
                    if (c.mudou) { SgeCoordStore.salvar(ctx, c.painel); SgeDocentesStore.salvar(ctx, c.docentes) }
                    if (p.mudou || c.mudou) Situacao.ATUALIZADO else Situacao.SEM_NOVIDADE
                }
            }
        }
        return situacao
    }

    /**
     * Painel do professor. [filtro] é o bimestre escolhido nos Ajustes (0 = atual): o computador guarda só o atual, então
     * com outro bimestre na tela os dias de Conteúdo e Chamada daqui ficam como estão.
     * Nenhuma turma em comum é sinal de conta do Google dividida com outra pessoa: nada é misturado.
     */
    fun fundirPainel(local: PainelSge, pc: JSONObject?, filtro: Int, agora: Long, permitida: (String, String) -> Boolean): FusaoPainel {
        val lista = pc?.optJSONArray("turmas")?.objetos().orEmpty()
            .filter { it.optString("id").isNotBlank() && it.optString("disciplina").isNotBlank() }
        if (lista.isEmpty()) return FusaoPainel(local, false)
        val doPc = lista.associateBy { chaveVinculo(it.getString("id"), it.getString("disciplina")) }
        if (local.turmas.isNotEmpty() && local.turmas.none { chaveResultado(it) in doPc }) return FusaoPainel(local, false, outroProfessor = true)
        val janela = janela(pc?.optJSONObject("bimestre"))
        fun lidos(t: JSONObject) = modulosDoPc(t.optJSONObject("modulos") ?: JSONObject(), janela, filtro == 0, agora)

        val atuais = local.turmas.map { r -> doPc[chaveResultado(r)]?.let { fundir(r, lidos(it)) } ?: r }
        val conhecidas = local.turmas.map(::chaveResultado).toSet()
        val lidoAqui = local.turmas.maxOfOrNull { r -> r.modulos.maxOfOrNull { it.atualizadoMs } ?: 0L } ?: 0L
        // Turma que só o computador tem: entra se a leitura dele é a mais nova (senão, pode ser uma turma que a pessoa deixou).
        val novas = doPc.filterKeys { it !in conhecidas }.values.mapNotNull { t ->
            val nome = t.optString("nome"); val componente = t.getString("disciplina")
            if (!permitida(nome, componente)) return@mapNotNull null
            val modulos = lidos(t)
            if (modulos.maxOf { it?.atualizadoMs ?: 0L } <= lidoAqui) return@mapNotNull null
            fundir(vazia(TurmaMonitorada(t.getString("id"), nome, t.optString("escola"), componente)), modulos)
        }
        val turmas = atuais + novas
        if (turmas == local.turmas) return FusaoPainel(local, false)
        val quando = turmas.maxOf { r -> r.modulos.maxOf { it.atualizadoMs } }
        return FusaoPainel(local.copy(turmas = turmas, mudancas = SgeComparacao.calcular(local.turmas, turmas),
            mensagem = "Dados do computador recebidos. Última leitura do SGE: ${SgeIdade.dataHora(quando)}."), true)
    }

    /**
     * Coordenação. O computador lê a escola inteira de uma vez e guarda só quem tem pendência; por isso um componente que
     * não aparece lá está em dia no Conteúdo Aplicado, e só nele (Chamada e planos podem não ter sido lidos).
     */
    fun fundirCoord(local: CoordPainel, docentes: PainelDocentes, pc: JSONObject?, filtro: Int, agora: Long, permitida: (String, String) -> Boolean): FusaoCoord {
        val igual = FusaoCoord(local, docentes, false)
        val ms = instante(pc?.optString("atualizadoEm"), agora) ?: return igual
        val turmasPc = pc?.optJSONArray("turmas")?.objetos().orEmpty().filter { it.optString("id").isNotBlank() }
        if (turmasPc.isEmpty()) return igual
        val idPorNome = turmasPc.associate { it.optString("nome") to it.getString("id") }
        val itens = linkedMapOf<String, JSONObject>()
        val nomes = mutableMapOf<String, String>() // chave -> componente como o SGE escreve
        val professores = mutableMapOf<String, DocenteRef>()
        pc?.optJSONArray("professores")?.objetos().orEmpty().forEach { p ->
            val ref = DocenteRef(p.optString("id"), p.optString("nome"))
            fun guardar(turmaId: String, componente: String, item: JSONObject) {
                val chave = chaveVinculo(turmaId, componente)
                itens[chave] = item; nomes[chave] = componente
                if (ref.id.isNotBlank()) professores[chave] = ref
            }
            p.optJSONArray("itens")?.objetos().orEmpty().forEach { guardar(it.optString("turmaId"), it.optString("componente"), it) }
            p.optJSONArray("emDia")?.objetos().orEmpty().forEach { e -> idPorNome[e.optString("turma")]?.let { id -> guardar(id, e.optString("componente"), JSONObject()) } }
        }
        val janela = janela(pc?.optJSONObject("bimestre"))
        val porId = local.turmas.associateBy { it.id }
        val lidas = turmasPc.mapNotNull { t ->
            val id = t.getString("id"); val nome = t.optString("nome")
            val antes = porId[id]
            val conteudoLido = t.optString("erro").let { it.isBlank() || it == "null" } && filtro == 0
            val daqui = antes?.disciplinas.orEmpty()
            val chavesDaqui = daqui.map(::chaveResultado).toSet()
            val deLa = nomes.filterKeys { it.startsWith("$id|") && it !in chavesDaqui }.values
                .filter { permitida(nome, it) }.map { vazia(TurmaMonitorada(id, nome, "", it)) }
            val disciplinas = (daqui + deLa).map { r ->
                val item = itens[chaveResultado(r)]
                // Projeto Integrador fica oculto por padrão no computador: a ausência dele não quer dizer "em dia".
                val conteudo = if (conteudoLido && (item != null || !SgeEscopo.ehProjetoIntegrador(r.turma.disciplina)))
                    dias(0, noPeriodo(item?.optJSONArray("datas"), janela), janela, ms) else null
                val chamada = item?.optJSONArray("chamada")?.takeIf { filtro == 0 }?.let { dias(1, datas(it), janela, ms) }
                fundir(r, listOf(conteudo, chamada) + PLANOS.map { planoDaEscola(item, it, ms) })
            }
            if (disciplinas.isEmpty() || disciplinas == daqui) return@mapNotNull null
            // "Verificada em" é a da consulta mais antiga da turma: a fila automática ainda relê o que ficou para trás.
            val tudoLido = disciplinas.minOf { r -> r.modulos.minOf { it.atualizadoMs } }
            val erro = antes?.erro.takeIf { disciplinas.any { r -> r.modulos.any { it.quantidade == null } } }
            CoordTurma(id, antes?.nome ?: nome, disciplinas, erro, SgeIdade.dataHora(ms), maxOf(antes?.atualizadoMs ?: 0L, tudoLido))
        }.associateBy { it.id }
        if (lidas.isEmpty()) return igual
        val turmas = local.turmas.map { lidas[it.id] ?: it } + lidas.values.filter { it.id !in porId }
        // Professor de cada componente: completa só o que este aparelho ainda não sabe.
        val sabidos = docentes.vinculos.map { chaveVinculo(it.turmaId, it.componente) }.toSet() + docentes.locais.keys
        val novos = turmas.flatMap { it.disciplinas }.filter { chaveResultado(it) !in sabidos }
            .mapNotNull { r -> professores[chaveResultado(r)]?.let { VinculoDocente(r.turma.id, r.turma.disciplina, it) } }
        return FusaoCoord(local.copy(turmas = turmas, mudancas = SgeComparacao.calcular(local.turmas.flatMap { it.disciplinas }, turmas.flatMap { it.disciplinas }),
            mensagem = "Dados do computador recebidos. Leitura da escola: ${SgeIdade.dataHora(ms)}."),
            if (novos.isEmpty()) docentes else docentes.copy(vinculos = docentes.vinculos + novos, professores = (docentes.professores + novos.map { it.docente }).distinctBy { it.id }), true)
    }

    private fun vazia(t: TurmaMonitorada) = ResultadoTurma(t, List(5) { ResultadoModulo() }, "")

    /** Módulo que falhou aqui aceita qualquer leitura boa; o que foi lido só cede para uma leitura mais nova. */
    private fun fundir(r: ResultadoTurma, doPc: List<ResultadoModulo?>): ResultadoTurma {
        val modulos = (0..4).map { i ->
            val daqui = r.modulos.getOrNull(i) ?: ResultadoModulo(); val deLa = doPc[i]
            if (deLa == null || daqui.quantidade != null && deLa.atualizadoMs <= daqui.atualizadoMs) daqui
            // O computador manda só a quantidade de dias já registrados; as datas que este aparelho conhece continuam valendo.
            else deLa.copy(datas = deLa.datas?.let { d -> d.copy(registradas = daqui.datas?.registradas.orEmpty().filter { it !in d.pendentes }) })
        }
        return if (modulos == r.modulos) r else r.copy(modulos = modulos, atualizado = SgeIdade.dataHora(modulos.maxOf { it.atualizadoMs }))
    }

    private fun modulosDoPc(m: JSONObject, janela: Pair<LocalDate, LocalDate>?, bimestreAtual: Boolean, agora: Long): List<ResultadoModulo?> {
        fun lido(chave: String): Pair<JSONObject, Long>? {
            val j = m.optJSONObject(chave)?.takeIf { !it.has("erro") && !it.optBoolean("indisponivel") } ?: return null
            return instante(j.optString("lidoEm"), agora)?.let { j to it }
        }
        fun diasDe(indice: Int, chave: String, lista: String) = if (!bimestreAtual) null else lido(chave)?.let { (j, ms) ->
            j.optJSONArray(lista)?.let { dias(indice, datas(it), janela, ms) }
        }
        return listOf(diasDe(0, "conteudo", "pendentes"), diasDe(1, "frequencia", "datas")) +
            PLANOS.map { chave -> lido(chave)?.let { (j, ms) -> plano(j, ms) } }
    }

    /** Mesmo texto da consulta feita aqui: o mapa de dias e a conferência semanal também leem o detalhe. */
    private fun dias(indice: Int, pendentes: List<LocalDate>, janela: Pair<LocalDate, LocalDate>?, ms: Long): ResultadoModulo {
        val dia = diaDe(ms)
        val fim = janela?.let { minOf(it.second, dia) } ?: dia
        val origem = if (indice == 0) "Dias pendentes no mapa do SGE até " else "Dias do filtro oficial Somente Frequência Não Concluída até "
        val lista = if (pendentes.isEmpty()) "." else ": " + pendentes.take(15).joinToString(", ") { it.format(curta) } + if (pendentes.size > 15) "…" else "."
        return ResultadoModulo(pendentes.size, "$origem${fim.format(completa)}$lista Lido no computador.", coberturaCompleta = true,
            atualizadoMs = ms, datas = DatasModulo(janela?.first, fim, pendentes))
    }

    private fun plano(j: JSONObject, ms: Long): ResultadoModulo? {
        val pendentes = j.optInt("pendentes", -1).takeIf { it >= 0 } ?: return null
        val aguardando = j.optInt("aguardando"); val aprovados = j.optInt("aprovados")
        val falha = j.textoOuNulo("coberturaErro")
        val ausentes = if (j.isNull("ausentes")) null else j.optInt("ausentes")
        val parcial = j.optBoolean("parcial")
        val detalhe = when {
            falha != null -> "$pendentes não enviados/reprovados; $aguardando aguardando avaliação; $aprovados aprovados. Lido no computador. Cobertura não verificada: $falha"
            j.optBoolean("naoSeAplica") -> j.textoOuNulo("detalhe") ?: "Não se aplica a este componente."
            else -> (ausentes?.let { "$it documentos ausentes; ${(pendentes - it).coerceAtLeast(0)} não enviados/reprovados; " } ?: "$pendentes documentos pendentes; ") +
                "$aguardando aguardando avaliação; $aprovados aprovados. Lido no computador." + if (parcial) " Há períodos sem datas identificadas e não contados. Valor parcial." else ""
        }
        return ResultadoModulo(pendentes, detalhe, aguardando, aprovados, coberturaCompleta = falha == null && !parcial, atualizadoMs = ms)
    }

    /** Coordenação: do plano o computador guarda só o número, o motivo de não ter lido e a base da estimativa. */
    private fun planoDaEscola(item: JSONObject?, chave: String, ms: Long): ResultadoModulo? {
        val planos = item?.optJSONObject("planos") ?: return null
        val aviso = item.optJSONObject("planosAviso")?.textoOuNulo(chave)
        if (planos.isNull(chave)) return aviso?.takeIf { it.contains("periodicidade precisa ser definida", true) }
            ?.let { ResultadoModulo(0, "Lido no computador. Cobertura não verificada: $it", atualizadoMs = ms) }
        val n = planos.optInt(chave, -1).takeIf { it >= 0 } ?: return null
        val base = item.optJSONObject("planosEstimado")?.textoOuNulo(chave)?.substringAfter("base: ", "")?.takeIf { it.isNotBlank() }
        val estimado = base?.let { "${SgeAreas.PREFIXO_ESTIMADO}$it (nenhum cadastro ainda; periodicidade de referência). " }.orEmpty()
        return ResultadoModulo(n, "$estimado$n documentos pendentes. Lido no computador." + (aviso?.let { " Cobertura não verificada: $it" } ?: ""),
            coberturaCompleta = aviso == null, atualizadoMs = ms)
    }

    private fun instante(texto: String?, agora: Long): Long? =
        runCatching { Instant.parse(texto.orEmpty()).toEpochMilli() }.getOrNull()?.takeIf { it in 1..(agora + FOLGA_RELOGIO_MS) }
    private fun diaDe(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    private fun janela(j: JSONObject?): Pair<LocalDate, LocalDate>? =
        runCatching { LocalDate.parse(j!!.getString("inicio")) to LocalDate.parse(j.getString("fim")) }.getOrNull()
    private fun datas(a: JSONArray?): List<LocalDate> =
        (0 until (a?.length() ?: 0)).mapNotNull { i -> runCatching { LocalDate.parse(a!!.getString(i)) }.getOrNull() }.distinct().sorted()
    private fun noPeriodo(a: JSONArray?, janela: Pair<LocalDate, LocalDate>?) = datas(a).filter { janela == null || it in janela.first..janela.second }
    private fun JSONArray.objetos(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
    private fun JSONObject.textoOuNulo(chave: String): String? = if (isNull(chave)) null else optString(chave).takeIf { it.isNotBlank() }
}
