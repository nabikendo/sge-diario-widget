package br.to.seduc.sgediariowidget

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import br.to.seduc.sgediariowidget.data.*
import java.io.File
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** PDF A4 do mês para a coordenação: quadro da escola e pendências por professor. Sem nomes de estudantes nem credenciais. */
object SgeRelatorioMensalPdf {
    private const val L = 36f
    private const val W = 523f
    private const val LIMITE = 782f
    private val TEXTO = Color.rgb(35, 39, 47)
    private val CINZA = Color.rgb(105, 111, 123)
    private val AZUL = Color.rgb(39, 103, 217)
    private val VERMELHO = Color.rgb(200, 45, 45)
    private val VERDE = Color.rgb(24, 128, 72)
    private val LINHA = Color.rgb(222, 226, 234)

    fun criar(pasta: File, r: RelatorioMensal, escola: String, responsavel: String, recorte: String): File {
        pasta.mkdirs()
        pasta.listFiles()?.filter { it.name.startsWith("SGE-") && it.lastModified() < System.currentTimeMillis() - 86_400_000L }?.forEach { it.delete() }
        val arquivo = File(pasta, "SGE-Relatorio-do-mes-${r.mes}.pdf")
        try { arquivo.outputStream().use { escrever(it, r, escola, responsavel, recorte) }; return arquivo }
        catch (e: Exception) { arquivo.delete(); throw e }
    }

    fun escrever(saida: OutputStream, r: RelatorioMensal, escola: String, responsavel: String, recorte: String, agora: LocalDateTime = LocalDateTime.now()) {
        // Duas passadas: a primeira só conta as páginas, para o rodapé "página 1 de 4".
        val contador = PdfDocument()
        val total = try { desenhar(contador, r, escola, responsavel, recorte, agora, 0) } finally { contador.close() }
        val pdf = PdfDocument()
        try { desenhar(pdf, r, escola, responsavel, recorte, agora, total); pdf.writeTo(saida) } finally { pdf.close() }
    }

    private fun desenhar(pdf: PdfDocument, r: RelatorioMensal, escola: String, responsavel: String, recorte: String, agora: LocalDateTime, total: Int): Int {
        val tinta = Paint(Paint.ANTI_ALIAS_FLAG)
        var numero = 0; var y = 0f; var pagina: PdfDocument.Page? = null
        lateinit var canvas: Canvas
        fun estilo(tamanho: Float, negrito: Boolean = false, cor: Int = TEXTO) {
            tinta.textSize = tamanho; tinta.color = cor; tinta.style = Paint.Style.FILL
            tinta.typeface = Typeface.create("sans-serif", if (negrito) Typeface.BOLD else Typeface.NORMAL)
        }
        fun quebrar(t: String, largura: Float): List<String> {
            val saida = mutableListOf<String>(); var atual = ""
            for (p in t.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
                val cand = if (atual.isEmpty()) p else "$atual $p"
                if (tinta.measureText(cand) <= largura) { atual = cand; continue }
                if (atual.isNotEmpty()) saida.add(atual)
                var resto = p
                while (tinta.measureText(resto) > largura) {
                    val n = tinta.breakText(resto, true, largura, null).coerceAtLeast(1)
                    saida.add(resto.take(n)); resto = resto.drop(n)
                }
                atual = resto
            }
            if (atual.isNotEmpty()) saida.add(atual)
            return saida
        }
        fun rodape() { pagina?.let { p ->
            estilo(9f, cor = CINZA)
            canvas.drawText("SGE Diário · somente leitura · página $numero" + if (total > 0) " de $total" else "", L, 811f, tinta)
            pdf.finishPage(p); pagina = null
        } }
        fun nova() {
            rodape(); numero++
            pagina = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, numero).create()).also { canvas = it.canvas }
            estilo(11f, true, AZUL); canvas.drawText("SGE DIÁRIO  /  COORDENAÇÃO", L, 40f, tinta)
            tinta.color = LINHA; canvas.drawRect(L, 47f, L + W, 48f, tinta)
            y = 66f
        }
        fun paragrafo(t: String, tamanho: Float = 9f, cor: Int = CINZA, negrito: Boolean = false) {
            estilo(tamanho, negrito, cor)
            quebrar(t, W).forEach { l ->
                if (y + tamanho > LIMITE) { nova(); estilo(tamanho, negrito, cor) }
                canvas.drawText(l, L, y + tamanho, tinta); y += tamanho + 4f
            }
        }
        /** Linha de tabela com quebra de texto por coluna. [aDireita] = colunas numéricas. */
        fun altura(cols: List<List<String>>, larguras: FloatArray, negritas: Set<Int>, tamanho: Float): Pair<List<List<String>>, Float> {
            val quebradas = cols.mapIndexed { i, ls -> estilo(tamanho, i in negritas); ls.flatMap { quebrar(it, larguras[i] - 10f) } }
            return quebradas to (quebradas.maxOf { it.size }.coerceAtLeast(1) * (tamanho + 2.6f) + 8f)
        }
        fun linha(quebradas: List<List<String>>, h: Float, larguras: FloatArray, tamanho: Float, aDireita: Set<Int> = emptySet(), negritas: Set<Int> = emptySet(),
                  cores: Map<Int, Int> = emptyMap(), fundo: Int? = null) {
            if (fundo != null) { tinta.style = Paint.Style.FILL; tinta.color = fundo; canvas.drawRect(L, y, L + W, y + h, tinta) }
            var x = L
            quebradas.forEachIndexed { i, ls ->
                ls.forEachIndexed { k, t ->
                    estilo(tamanho, i in negritas, cores[i] ?: TEXTO)
                    val px = if (i in aDireita) x + larguras[i] - 5f - tinta.measureText(t) else x + 5f
                    canvas.drawText(t, px, y + 4f + tamanho + k * (tamanho + 2.6f), tinta)
                }
                x += larguras[i]
            }
            tinta.color = LINHA; canvas.drawRect(L, y + h - .6f, L + W, y + h, tinta)
            y += h
        }

        try {
            nova()
            paragrafo("Pendências do diário em ${SgeRelatorioMensal.rotulo(r.mes)}", 19f, TEXTO, true)
            val consulta = r.consultas?.let { (a, b) -> val f = DateTimeFormatter.ofPattern("dd/MM/uuuu")
                if (a == b) " · consultas de ${a.format(f)}" else " · consultas de ${a.format(f)} a ${b.format(f)}" }.orEmpty()
            paragrafo("Relatório para a coordenação · gerado em ${agora.format(DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm"))}$consulta")
            if (escola.isNotBlank()) paragrafo("Unidade escolar: $escola")
            if (responsavel.isNotBlank()) paragrafo("Responsável: $responsavel")
            if (recorte.isNotBlank()) paragrafo("Recorte: $recorte")
            y += 6f

            // Quadro de números da escola (cada turma/componente uma vez).
            val comMes = r.professores.count { it.identificado && it.noMes > 0 }
            val caixas = listOf(
                Triple(if (r.conteudoLido) r.linhas.sumOf { it.conteudo.total } else null, "dias sem", "conteúdo"),
                Triple(if (r.frequenciaLida) r.linhas.sumOf { it.frequencia.total } else null, "dias sem", "frequência"),
                Triple(comMes.takeIf { r.conteudoLido || r.frequenciaLida }, "professores com", "pendência no mês"),
                Triple(r.linhas.sumOf { it.totalPlanos }, "planos e PEI", "pendentes*"),
                Triple(r.linhas.sumOf { it.totalNotas }, "notas", "em aberto*"))
            val larg = (W - 4 * 8f) / 5f
            caixas.forEachIndexed { i, (n, a, b) ->
                val x = L + i * (larg + 8f); val cor = when { n == null -> CINZA; n > 0 -> VERMELHO; else -> VERDE }
                tinta.style = Paint.Style.FILL; tinta.color = cor; tinta.alpha = 26
                canvas.drawRoundRect(RectF(x, y, x + larg, y + 58f), 8f, 8f, tinta); tinta.alpha = 255
                estilo(19f, true, cor); canvas.drawText(n?.toString() ?: "—", x + 8f, y + 25f, tinta)
                estilo(8f, cor = TEXTO); canvas.drawText(a, x + 8f, y + 39f, tinta); canvas.drawText(b, x + 8f, y + 49f, tinta)
            }
            y += 68f

            if (r.professores.isEmpty()) paragrafo("Nenhuma pendência encontrada no que foi verificado.", 11f, TEXTO)
            else {
                val lq = floatArrayOf(191f, 66f, 66f, 66f, 72f, 62f); val nums = setOf(1, 2, 3, 4, 5)
                fun cab() { val (q, h) = altura(listOf("Professor(a)", "Conteúdos", "Frequência", "Total no mês", "Planos e PEI*", "Notas*").map { listOf(it) }, lq, (0..5).toSet(), 8.5f)
                    linha(q, h, lq, 8.5f, nums, (0..5).toSet(), (0..5).associateWith { CINZA }, Color.rgb(236, 240, 247)) }
                cab()
                r.professores.forEach { p ->
                    val cols = listOf(p.nome, if (r.conteudoLido) "${p.conteudo}" else "—", if (r.frequenciaLida) "${p.frequencia}" else "—", "${p.noMes}", "${p.planos}", "${p.notas}")
                    val (q, h) = altura(cols.map { listOf(it) }, lq, setOf(3), 9.5f)
                    if (y + h > LIMITE) { nova(); cab() }
                    linha(q, h, lq, 9.5f, nums, setOf(3), mapOf(3 to if (p.noMes > 0) VERMELHO else CINZA))
                }
            }
            y += 8f
            SgeRelatorioMensal.avisos(r).forEach { a -> paragrafo(if (a.startsWith("Planos, PEI")) "* $a" else a, 8.5f) }
            if (r.aConferir.isNotEmpty()) { y += 4f; paragrafo("A conferir (sem pendência, mas com consulta incompleta): ${r.aConferir.joinToString(", ")}.") }
            if (r.semPendencia.isNotEmpty()) { y += 4f; paragrafo("Sem pendência no que foi verificado: ${r.semPendencia.joinToString(", ")}.") }

            // Detalhe por professor.
            val ld = floatArrayOf(132f, 122f, 122f, 147f)
            fun cabDetalhe() { val (q, h) = altura(listOf("Turma e componente", "Conteúdos no mês", "Frequência no mês", "Planos, PEI e notas*").map { listOf(it) }, ld, (0..3).toSet(), 8.5f)
                linha(q, h, ld, 8.5f, negritas = (0..3).toSet(), cores = (0..3).associateWith { CINZA }, fundo = Color.rgb(236, 240, 247)) }
            r.professores.forEach { p ->
                val linhas = p.linhas.map { l -> altura(listOf(listOf(l.turma, l.componente), listOf(SgeRelatorioMensal.texto(l.conteudo, r.janelaConteudo)),
                    listOf(SgeRelatorioMensal.texto(l.frequencia, r.janelaFrequencia)), (l.planos + l.notas).ifEmpty { listOf("—") }), ld, emptySet(), 9f) }
                // O nome nunca fica sozinho no pé da página: precisa caber com o cabeçalho e a primeira linha.
                if (y + 62f + linhas.first().second > LIMITE) nova() else y += 16f
                paragrafo(p.nome, 12.5f, TEXTO, true)
                paragrafo("${contarSge(p.noMes, "pendência", "pendências")} no mês" + if (p.compartilhado) " · inclui docência compartilhada" else "", 9f, if (p.noMes > 0) VERMELHO else CINZA)
                y += 2f
                cabDetalhe()
                linhas.forEach { (q, h) ->
                    if (y + h > LIMITE) { nova(); paragrafo("${p.nome} (continuação)", 10f, CINZA); y += 2f; cabDetalhe() }
                    linha(q, h, ld, 9f)
                }
            }
        } finally { rodape() }
        return numero
    }
}
