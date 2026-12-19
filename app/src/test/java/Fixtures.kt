package br.to.seduc.sgediariowidget.data

import org.json.JSONObject
import java.io.File

/** Casos compartilhados entre os testes do Android e do computador (`fixtures/` na raiz do repositório). */
object Fixtures {
    fun json(nome: String): JSONObject {
        val arquivo = listOf(File("fixtures", nome), File("../fixtures", nome)).firstOrNull { it.isFile }
            ?: error("Fixture não encontrada: fixtures/$nome")
        return JSONObject(arquivo.readText(Charsets.UTF_8))
    }

    fun textoOuNulo(o: JSONObject, campo: String): String? = if (o.isNull(campo)) null else o.getString(campo)
}
