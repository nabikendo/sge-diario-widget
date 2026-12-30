package br.to.seduc.sgediariowidget

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry

/** Foto da tela inteira. O Android virtual às vezes devolve null quando está ocupado: tenta de novo antes de falhar. */
internal fun fotoDaJanela(): Bitmap {
    repeat(10) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { foto -> return foto }
        SystemClock.sleep(500)
    }
    error("O Android não entregou a foto da tela")
}
