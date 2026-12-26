package br.to.seduc.sgediariowidget.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

/**
 * Mural Informativo do SGE (menu Mural Informativo, rota /muralinformativo). A tela carrega duas listas por AJAX;
 * o app faz as mesmas duas consultas, só de leitura. O HTML de uma publicação ainda não foi visto com o Mural cheio,
 * por isso a leitura é tolerante: se não reconhecer os blocos, mostra o texto inteiro e avisa, em vez de esconder.
 */
enum class OrigemMural(val rotulo: String, val rota: String, val params: Map<String, String>) {
    PUBLICACAO("Publicação", "/MuralInformativo/CarregarListagemDePublicacoes", mapOf("ultimoIdCarregado" to "0")),
    AUTOMATICO("Aviso automático", "/MuralInformativo/CarregarOcorrenciasAutomaticas", emptyMap()),
}

data class RecadoMural(val id: String, val origem: OrigemMural, val titulo: String, val texto: String,
    val autor: String = "", val data: String = "", val temLink: Boolean = false)

/** [reconhecido] = false quando o texto veio inteiro, sem separar as publicações. [estrutura] nunca tem textos do Mural. */
data class LeituraMural(val recados: List<RecadoMural>, val reconhecido: Boolean, val estrutura: String)

data class PainelMural(val recados: List<RecadoMural> = emptyList(), val lidos: Set<String> = emptySet(), val atualizadoMs: Long = 0L,
    val erro: String = "", val reconhecido: Boolean = true, val estrutura: String = "") {
    val novos: List<RecadoMural> get() = recados.filter { it.id !in lidos }
}

object SgeMural {
    private const val QUEBRA = "\uE000"
    private const val LIMITE_TEXTO = 4000
    private val tagsDeBloco = setOf("div", "li", "article", "section", "tr", "blockquote")
    private val atributosDeId = listOf("data-publicacaoid", "data-publicacao-id", "data-idpublicacao", "data-id-publicacao",
        "data-ocorrenciaid", "data-ocorrencia-id", "data-id")
    private val idDeItem = Regex("^(publicacao|post|postagem|ocorrencia|recado|aviso|mural)[-_]?(\\d+)$", RegexOption.IGNORE_CASE)
    private val classeDeItem = Regex("^((item|card|box|bloco|panel)[-_]?)?(publicacao|post|postagem|ocorrencia|recado|aviso)([-_]?(item|card|box|bloco|panel))?$", RegexOption.IGNORE_CASE)
    private val classesGenericas = setOf("panel", "card", "well", "jarviswidget", "media", "timeline-item", "message", "list-group-item", "alert")
    private val dataHora = Regex("\\d{2}/\\d{2}/\\d{4}(\\s*(às|as|-)?\\s*\\d{2}:\\d{2})?")
    private val publicadoEm = Regex("(?:publicad|postad|enviad|cadastrad)[oa] em:?\\s*(\\d{2}/\\d{2}/\\d{4}(?:\\s*(?:às|as|-)?\\s*\\d{2}:\\d{2})?)", RegexOption.IGNORE_CASE)
    private val publicadoPor = Regex("(?:publicad|postad|enviad)[oa] por:?\\s*([^\\n\\d]{2,80})", RegexOption.IGNORE_CASE)
    private val vazio = Regex("^(nao ha|nao existem?|nao foram encontrad\\w+|nenhum\\w?|sem)\\s+(\\w+\\s+){0,2}(publicac\\w*|recados?|avisos?|ocorrenc\\w*|informativos?|registros?|mensage\\w*|noticias?)\\b")

    /** Lê a resposta de uma das duas consultas (JSON com "html" ou o HTML direto). */
    fun ler(resposta: String, origem: OrigemMural): LeituraMural {
        val t = resposta.trim()
        val json = if (t.startsWith("{")) runCatching { JSONObject(t) }.getOrNull() else null
        val html = if (json == null) t else if (json.isNull("html")) "" else json.optString("html")
        if (json != null && html.isBlank()) {
            val recusou = listOf("success", "sucesso").any { json.has(it) && !json.optBoolean(it, true) }
            check(!recusou) { "O SGE não devolveu o Mural." }
        }
        val raiz = Jsoup.parse(html).body()
        val chaves = json?.keys()?.asSequence()?.joinToString(",")?.let { "json{$it}\n" }.orEmpty()
        val estrutura = origem.name + ": " + chaves + estrutura(raiz)
        limpar(raiz)
        val texto = raiz.text().trim()
        // JSON sem o campo "html" é um formato que o app não conhece; "html" vazio é Mural sem recados.
        if (texto.isEmpty()) return LeituraMural(emptyList(), json == null || json.has("html"), estrutura)
        if (texto.length <= 120 && vazio.containsMatchIn(normalizarSge(texto))) return LeituraMural(emptyList(), true, estrutura)
        val blocos = blocos(raiz)
        val recados = (blocos ?: listOf(raiz)).map { recado(it, origem) }.filter { it.titulo.isNotBlank() || it.texto.isNotBlank() }
        return LeituraMural(recados.distinctBy { it.id }, blocos != null, estrutura)
    }

    private fun limpar(raiz: Element) {
        raiz.select("script,style,link,meta,noscript,template,input,select,textarea,button,svg,.modal,.dropdown-menu,.hidden,.hide,[class*=comentario],[id*=comentario]").remove()
    }

    /** Blocos das publicações, do sinal mais forte ao mais genérico; null se nenhum cobre a maior parte do texto. */
    private fun blocos(raiz: Element): List<Element>? {
        val total = raiz.text().length
        val candidatos = raiz.select("*").filter { it !== raiz && it.normalName() in tagsDeBloco && it.text().isNotBlank() }
        val sinais = listOf<(Element) -> Boolean>(
            { e -> atributosDeId.any { e.attr(it).isNotBlank() } || idDeItem.matches(e.id()) },
            { e -> e.classNames().any { classeDeItem.matches(it) } },
            { e -> e.normalName() == "article" || e.classNames().any { it.lowercase() in classesGenericas } })
        return sinais.firstNotNullOfOrNull { sinal ->
            separar(candidatos.filter(sinal)).takeIf { l -> l.isNotEmpty() && l.sumOf { it.text().length } * 10 >= total * 6 }
        }
    }

    private fun externos(l: List<Element>) = l.filter { e -> e.parents().none { p -> l.any { it === p } } }

    /** Fica com os blocos de fora; se houver um só envolvendo vários, os de dentro é que são as publicações. */
    private fun separar(l: List<Element>): List<Element> {
        val fora = externos(l)
        val unico = fora.singleOrNull() ?: return fora
        val dentro = externos(l.filter { it !== unico })
        return if (dentro.size >= 2 && dentro.sumOf { it.text().length } * 10 >= unico.text().length * 6) dentro else fora
    }

    private fun primeiro(e: Element, seletor: String, limite: Int): String =
        e.select(seletor).map { it.text().trim() }.firstOrNull { it.length in 2..limite }.orEmpty()

    private fun recado(bloco: Element, origem: OrigemMural): RecadoMural {
        val linhas = linhas(bloco)
        val completo = linhas.joinToString("\n")
        val autor = primeiro(bloco, "[class*=autor],[class*=author],[class*=usuario],[class*=username],[class*=user-name],[class*=remetente]", 80)
            .ifBlank { publicadoPor.find(completo)?.groupValues?.get(1)?.trim()?.removeSuffix(" em").orEmpty() }
        // Só vale como data de publicação a que está num elemento de data; datas no meio do texto são do assunto.
        val data = bloco.select("time,[class*=data],[class*=date],[class*=hora],small,.text-muted").firstNotNullOfOrNull { dataHora.find(it.text())?.value }
            ?: publicadoEm.find(completo)?.groupValues?.get(1).orEmpty()
        val titulo = bloco.select("h1,h2,h3,h4,h5,h6,.panel-title,.card-title,[class*=titulo],strong,b").map { it.text().trim() }
            .firstOrNull { it.length in 2..160 && it != autor && !dataHora.matches(it) }.orEmpty()
        val repetidas = setOf(titulo, autor, data).filter { it.isNotBlank() }
        val texto = linhas.filterNot { l -> l in repetidas || dataHora.matches(l) || l.length <= 120 && Regex("^(publicad|postad|enviad)[oa] (por|em)\\b", RegexOption.IGNORE_CASE).containsMatchIn(l) }
            .joinToString("\n").take(LIMITE_TEXTO)
        val numero = atributosDeId.firstNotNullOfOrNull { a -> bloco.attr(a).trim().takeIf { it.isNotEmpty() } } ?: idDeItem.find(bloco.id())?.groupValues?.get(2)
        val id = origem.name + ":" + (numero ?: Integer.toHexString("$titulo|$texto|$data".hashCode()))
        val temLink = bloco.select("a[href^=http],a[download],a[href*=nexo],a[href*=ownload],a[href*=rquivo],[onclick*=nexo],[onclick*=ownload]").isNotEmpty()
        return RecadoMural(id, origem, titulo, texto, autor, data, temLink)
    }

    /** Texto com as quebras de linha dos blocos e dos <br>. */
    private fun linhas(e: Element): List<String> {
        val c = e.clone()
        c.select("br").forEach { it.after(TextNode(QUEBRA)) }
        c.select("p,div,li,tr,h1,h2,h3,h4,h5,h6,blockquote,section,article,header,footer").forEach { it.prependText(QUEBRA); it.appendText(QUEBRA) }
        return c.text().split(QUEBRA).map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** Esqueleto do HTML (marcações, classes e nomes de atributos), sem nenhum texto do Mural: serve para ajustar a leitura. */
    fun estrutura(raiz: Element): String {
        val sb = StringBuilder(); var n = 0
        fun semNumeros(s: String) = s.replace(Regex("\\d"), "9").take(60)
        fun visitar(e: Element, nivel: Int) {
            if (n >= 120 || nivel > 10) return
            n++
            sb.append(" ".repeat(nivel)).append(e.normalName())
            if (e.id().isNotBlank()) sb.append('#').append(semNumeros(e.id()))
            e.classNames().filter { it.isNotBlank() }.take(5).forEach { sb.append('.').append(semNumeros(it)) }
            val atributos = e.attributes().map { it.key }.filter { it != "id" && it != "class" && it != "style" }.take(8)
            if (atributos.isNotEmpty()) sb.append(atributos.joinToString(",", "[", "]"))
            e.ownText().trim().length.takeIf { it > 0 }?.let { sb.append(" t").append(it) }
            sb.append('\n')
            e.children().forEach { visitar(it, nivel + 1) }
        }
        raiz.children().forEach { visitar(it, 0) }
        return sb.toString().ifBlank { "(vazio)\n" }
    }

    /** Junta a leitura nova com a anterior. Consulta que falhou (null) mantém os recados que já estavam no aparelho. */
    fun atualizar(antigo: PainelMural, lidas: Map<OrigemMural, LeituraMural?>, agora: Long): PainelMural {
        val ok = lidas.values.filterNotNull()
        if (ok.isEmpty()) return antigo.copy(erro = "Não foi possível ler o Mural na última sincronização.")
        val recados = OrigemMural.entries.flatMap { o -> lidas[o]?.recados ?: antigo.recados.filter { it.origem == o } }
        val ids = recados.map { it.id }.toSet()
        return PainelMural(recados, antigo.lidos.filter { it in ids }.toSet(), agora,
            if (ok.size < OrigemMural.entries.size) "Uma parte do Mural não respondeu na última sincronização." else "",
            ok.all { it.reconhecido }, ok.joinToString("\n") { it.estrutura })
    }

    fun json(p: PainelMural): String = JSONObject().put("ms", p.atualizadoMs).put("erro", p.erro).put("ok", p.reconhecido).put("estrutura", p.estrutura)
        .put("lidos", JSONArray(p.lidos.toList()))
        .put("recados", JSONArray().also { a -> p.recados.forEach { r ->
            a.put(JSONObject().put("id", r.id).put("o", r.origem.name).put("t", r.titulo).put("x", r.texto).put("a", r.autor).put("d", r.data).put("l", r.temLink))
        } }).toString()

    fun deJson(texto: String?): PainelMural = runCatching {
        val j = JSONObject(texto ?: return PainelMural())
        val l = j.getJSONArray("lidos"); val r = j.getJSONArray("recados")
        PainelMural((0 until r.length()).map { i -> r.getJSONObject(i).let {
            RecadoMural(it.getString("id"), OrigemMural.valueOf(it.getString("o")), it.optString("t"), it.optString("x"), it.optString("a"), it.optString("d"), it.optBoolean("l"))
        } }, (0 until l.length()).map { l.getString(it) }.toSet(), j.optLong("ms"), j.optString("erro"), j.optBoolean("ok", true), j.optString("estrutura"))
    }.getOrDefault(PainelMural())
}

/** Fica só neste aparelho: não entra no backup (arquivo ou Drive) e sai em "Apagar dados locais". */
object SgeMuralStore {
    const val KEY = "mural_v1"
    fun prefs(ctx: Context) = ctx.getSharedPreferences(SgePainelStore.PREFS_NAME, Context.MODE_PRIVATE)
    fun ler(ctx: Context): PainelMural = SgeMural.deJson(prefs(ctx).getString(KEY, null))
    private fun gravar(ctx: Context, p: PainelMural) { prefs(ctx).edit().putString(KEY, SgeMural.json(p)).apply() }

    @Synchronized fun gravarLeitura(ctx: Context, lidas: Map<OrigemMural, LeituraMural?>) {
        SgeSessaoStore.gravarSeAtual(ctx) { gravar(ctx, SgeMural.atualizar(ler(ctx), lidas, System.currentTimeMillis())) }
    }

    @Synchronized fun marcarLidos(ctx: Context) {
        val p = ler(ctx)
        if (p.novos.isNotEmpty()) gravar(ctx, p.copy(lidos = p.recados.map { it.id }.toSet()))
    }
}
