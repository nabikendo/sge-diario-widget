package br.to.seduc.sgediariowidget

/**
 * Gerador de QR Code mínimo (modo byte, correção M, versões 1 a 6), escrito para o
 * "Compartilhar o app" sem adicionar biblioteca nova. Devolve a matriz de módulos
 * (true = módulo escuro), sem a margem clara — quem desenha adiciona a margem.
 * Texto maior que a capacidade da versão 6-M (106 bytes) devolve null.
 */
object SgeQr {
    // Por versão: total de codewords, codewords de correção por bloco, número de blocos,
    // centros de alinhamento e bits restantes. Nas versões 1–6 com correção M todos os
    // blocos têm o mesmo tamanho, o que simplifica o entrelaçamento.
    private data class Espec(val total: Int, val eccPorBloco: Int, val blocos: Int,
                             val alinhamento: List<Int>, val resto: Int)
    private val ESPECS = listOf(
        Espec(26, 10, 1, emptyList(), 0),
        Espec(44, 16, 1, listOf(6, 18), 7),
        Espec(70, 26, 1, listOf(6, 22), 7),
        Espec(100, 18, 2, listOf(6, 26), 7),
        Espec(134, 24, 2, listOf(6, 30), 7),
        Espec(172, 16, 4, listOf(6, 34), 7),
    )
    private fun dadosDaVersao(v: Int) = ESPECS[v - 1].let { it.total - it.eccPorBloco * it.blocos }
    /** Capacidade em bytes: cabeçalho de modo (4 bits) + tamanho (8 bits) ocupam 2 codewords. */
    fun capacidade(v: Int) = dadosDaVersao(v) - 2

    fun gerar(texto: String): Array<BooleanArray>? {
        val bytes = texto.toByteArray(Charsets.UTF_8)
        val versao = (1..6).firstOrNull { bytes.size <= capacidade(it) } ?: return null
        val dados = codewordsDeDados(bytes, dadosDaVersao(versao))
        val finais = entrelacar(dados, ESPECS[versao - 1])
        return desenhar(finais, versao)
    }

    private fun codewordsDeDados(bytes: ByteArray, totalDados: Int): IntArray {
        val bits = ArrayList<Boolean>(totalDados * 8)
        fun por(valor: Int, largura: Int) { for (i in largura - 1 downTo 0) bits.add(((valor ushr i) and 1) == 1) }
        por(0b0100, 4)               // modo byte
        por(bytes.size, 8)           // tamanho (versões 1–9)
        bytes.forEach { por(it.toInt() and 0xFF, 8) }
        por(0, minOf(4, totalDados * 8 - bits.size))          // terminador
        while (bits.size % 8 != 0) bits.add(false)            // alinhar ao byte
        val preenchimento = intArrayOf(0xEC, 0x11)
        var i = 0
        while (bits.size < totalDados * 8) { por(preenchimento[i % 2], 8); i++ }
        return IntArray(totalDados) { k ->
            var v = 0; for (b in 0..7) v = (v shl 1) or if (bits[k * 8 + b]) 1 else 0; v
        }
    }

    // ── Reed–Solomon sobre GF(256) com polinômio primitivo 0x11D ──
    private val EXP = IntArray(512); private val LOG = IntArray(256)
    init {
        var x = 1
        for (i in 0..254) { EXP[i] = x; LOG[x] = i; x = x shl 1; if (x and 0x100 != 0) x = x xor 0x11D }
        for (i in 255..511) EXP[i] = EXP[i - 255]
    }
    private fun multiplicar(a: Int, b: Int) = if (a == 0 || b == 0) 0 else EXP[LOG[a] + LOG[b]]

    private fun correcao(dados: IntArray, grau: Int): IntArray {
        // Divisor: ∏ (x − α^i), i = 0..grau−1, coeficientes do maior para o menor grau.
        var divisor = intArrayOf(1)
        for (i in 0 until grau) {
            val novo = IntArray(divisor.size + 1)
            for (j in divisor.indices) {
                novo[j] = novo[j] xor multiplicar(divisor[j], EXP[i])
                novo[j + 1] = novo[j + 1] xor divisor[j]
            }
            divisor = novo
        }
        val resto = IntArray(grau)
        for (b in dados) {
            val fator = b xor resto[0]
            System.arraycopy(resto, 1, resto, 0, grau - 1); resto[grau - 1] = 0
            for (j in 0 until grau) resto[j] = resto[j] xor multiplicar(divisor[grau - 1 - j], fator)
        }
        return resto
    }

    private fun entrelacar(dados: IntArray, espec: Espec): IntArray {
        val porBloco = dados.size / espec.blocos
        val blocos = (0 until espec.blocos).map { dados.copyOfRange(it * porBloco, (it + 1) * porBloco) }
        val correcoes = blocos.map { correcao(it, espec.eccPorBloco) }
        val saida = ArrayList<Int>(espec.total)
        for (i in 0 until porBloco) blocos.forEach { saida.add(it[i]) }
        for (i in 0 until espec.eccPorBloco) correcoes.forEach { saida.add(it[i]) }
        return saida.toIntArray()
    }

    private fun desenhar(codewords: IntArray, versao: Int): Array<BooleanArray> {
        val n = versao * 4 + 17
        val modulos = Array(n) { BooleanArray(n) }
        val funcao = Array(n) { BooleanArray(n) }
        fun por(x: Int, y: Int, escuro: Boolean) {
            if (x in 0 until n && y in 0 until n) { modulos[y][x] = escuro; funcao[y][x] = true }
        }
        // Padrões de localização (cantos) com separadores.
        fun localizador(cx: Int, cy: Int) {
            for (dy in -4..4) for (dx in -4..4) {
                val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                por(cx + dx, cy + dy, dist != 2 && dist != 4)
            }
        }
        localizador(3, 3); localizador(n - 4, 3); localizador(3, n - 4)
        // Linhas de temporização.
        for (i in 0 until n) {
            if (!funcao[6][i]) por(i, 6, i % 2 == 0)
            if (!funcao[i][6]) por(6, i, i % 2 == 0)
        }
        // Padrões de alinhamento (fora dos cantos dos localizadores).
        val centros = ESPECS[versao - 1].alinhamento
        for (cy in centros) for (cx in centros) {
            val canto = (cx == centros.first() && cy == centros.first()) ||
                (cx == centros.first() && cy == centros.last()) ||
                (cx == centros.last() && cy == centros.first())
            if (canto) continue
            for (dy in -2..2) for (dx in -2..2)
                por(cx + dx, cy + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
        }
        // Módulo escuro fixo e reserva da informação de formato.
        por(8, n - 8, true)
        for (i in 0..8) { if (!funcao[8][i]) por(i, 8, false); if (!funcao[i][8]) por(8, i, false) }
        for (i in 0..7) { por(n - 1 - i, 8, false); por(8, n - 1 - i, false) }
        // Dados em zigue-zague de duas colunas, da direita para a esquerda, pulando a coluna 6.
        val bits = ArrayList<Boolean>(codewords.size * 8 + 7)
        codewords.forEach { cw -> for (i in 7 downTo 0) bits.add(((cw ushr i) and 1) == 1) }
        repeat(ESPECS[versao - 1].resto) { bits.add(false) }
        var indice = 0
        var direita = n - 1
        var subindo = true
        while (direita >= 1) {
            if (direita == 6) direita = 5
            for (passo in 0 until n) {
                val y = if (subindo) n - 1 - passo else passo
                for (x in intArrayOf(direita, direita - 1)) {
                    if (!funcao[y][x]) {
                        var bit = if (indice < bits.size) bits[indice++] else false
                        if ((x + y) % 2 == 0) bit = !bit   // máscara 0
                        modulos[y][x] = bit
                    }
                }
            }
            direita -= 2; subindo = !subindo
        }
        // Informação de formato: correção M (00) + máscara 0, BCH e máscara fixa 0x5412.
        val formato = bitsDeFormato()
        fun bitFormato(i: Int) = ((formato ushr i) and 1) == 1
        for (i in 0..5) modulos[i][8] = bitFormato(i)
        modulos[7][8] = bitFormato(6); modulos[8][8] = bitFormato(7); modulos[8][7] = bitFormato(8)
        for (i in 9..14) modulos[8][14 - i] = bitFormato(i)
        for (i in 0..7) modulos[8][n - 1 - i] = bitFormato(i)
        for (i in 8..14) modulos[n - 15 + i][8] = bitFormato(i)
        modulos[n - 8][8] = true
        return modulos
    }

    /** 15 bits de formato para correção M e máscara 0. */
    fun bitsDeFormato(): Int {
        val dados = 0b00000
        var resto = dados
        repeat(10) { resto = (resto shl 1) xor if ((resto ushr 9) and 1 == 1) 0x537 else 0 }
        return ((dados shl 10) or (resto and 0x3FF)) xor 0x5412
    }
}
