package br.to.seduc.sgediariowidget

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import br.to.seduc.sgediariowidget.widget.coresWidget
import br.to.seduc.sgediariowidget.widget.medidasFoco
import br.to.seduc.sgediariowidget.widget.medidasResumo
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Os widgets usam letras de 9 a 12 sp: toda cor de texto precisa de contraste de 4,5:1 sobre o fundo e sobre o cartão. */
class SgeWidgetCoresTest {
    private fun fundo(nome: String): Color {
        val xml = File("src/main/res/drawable/$nome.xml").readText()
        return Color(("FF" + Regex("<solid android:color=\"#([0-9A-Fa-f]{6})\"").find(xml)!!.groupValues[1]).toLong(16))
    }
    private fun contraste(a: Color, b: Color): Float {
        val (claro, escuro) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (claro + .05f) / (escuro + .05f)
    }

    @Test fun textosDoWidgetTemContrasteNosDoisTemas() {
        for (escuro in listOf(false, true)) {
            val c = coresWidget(escuro)
            val tema = if (escuro) "escuro" else "claro"
            for (base in listOf("widget_fundo_$tema", "widget_cartao_$tema")) {
                mapOf("texto" to c.texto, "secundário" to c.secundario, "acento" to c.acento, "pendente" to c.pendente, "conferir" to c.conferir, "em dia" to c.ok)
                    .forEach { (nome, cor) ->
                        val valor = contraste(cor, fundo(base))
                        assertTrue("$nome sobre $base: $valor", valor >= 4.5f)
                    }
            }
        }
    }

    @Test fun resumoPequenoLargaOsAtalhosAntesDosNumeros() {
        val doisPorDois = medidasResumo(170f)
        assertFalse(doisPorDois.atalhos); assertFalse(doisPorDois.emDia); assertFalse(doisPorDois.curto)
        assertTrue(medidasResumo(130f).curto); assertFalse(medidasResumo(130f).minimo); assertTrue(medidasResumo(110f).minimo)
        assertTrue(medidasResumo(200f).atalhos); assertTrue(medidasResumo(260f).emDia)
        assertEquals(listOf(20, 29, 36), listOf(130f, 170f, 220f).map { medidasResumo(it).numero })
    }

    @Test fun focoPequenoJuntaAsLinhasParaOsNumerosCaberem() {
        val quatroPorDois = medidasFoco(340f, 180f)
        assertFalse(quatroPorDois.completo); assertTrue(quatroPorDois.curto); assertTrue(quatroPorDois.estado); assertTrue(quatroPorDois.cinco)
        assertEquals(1, quatroPorDois.linhasTitulo)
        assertFalse(medidasFoco(150f, 180f).cinco)
        // Letra grande do Android: a altura útil diminui, e o estado sai antes dos números.
        assertFalse(medidasFoco(340f / 1.3f, 180f / 1.3f).estado)
        assertEquals(2, medidasFoco(340f, 260f).linhasTitulo); assertTrue(medidasFoco(340f, 320f).completo); assertFalse(medidasFoco(340f, 300f).completo)
    }
}
