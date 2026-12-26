package br.to.seduc.sgediariowidget.data

import android.content.Context
import android.content.SharedPreferences
import br.to.seduc.sgediariowidget.AlunoChamada
import br.to.seduc.sgediariowidget.ChamadaOffline
import br.to.seduc.sgediariowidget.SgeChamadasStore
import br.to.seduc.sgediariowidget.SgeEnvioSge
import br.to.seduc.sgediariowidget.textoApagarDados
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SgeLimpezaTest {
    @get:Rule val pasta = TemporaryFolder()

    private val arquivos = mutableMapOf<String, PrefsEmMemoria>()
    private fun prefs(nome: String) = arquivos.getOrPut(nome) { PrefsEmMemoria() }
    private val ctx by lazy {
        mockk<Context>().also { c ->
            every { c.getSharedPreferences(any<String>(), any()) } answers { prefs(firstArg()) }
            every { c.cacheDir } returns pasta.root
        }
    }
    private val painel get() = prefs(SgePainelStore.PREFS_NAME)
    private fun tudoGuardado() = arquivos.values.joinToString { it.all.toString() }

    @Test fun apagaNomesDeEstudantesChamadasEPdfs() {
        SgeChamadasStore.salvarAlunos(ctx, "13.01", listOf(AlunoChamada("901", "1", "Estudante Fictício")))
        SgeChamadasStore.adicionar(ctx, ChamadaOffline("c1", "13.01", "13.01", "Química", "2026-12-01", listOf("901")))
        painel.edit().putString("consistencia_frequencia_v1", "Estudante Fictício").putString("painel_v2", "Docente Fictício").commit()
        val pdf = File(pasta.root, "relatorios/turma.pdf").apply { parentFile!!.mkdirs(); writeText("Docente Fictício") }

        assertThat(SgeLimpeza.apagar(ctx)).isTrue()

        assertThat(tudoGuardado()).doesNotContain("Fictício")
        assertThat(SgeChamadasStore.alunos(ctx, "13.01")).isEmpty()
        assertThat(SgeChamadasStore.ler(ctx)).isEmpty()
        assertThat(SgeEnvioSge.pendentes(ctx)).isEqualTo(0)
        assertThat(pdf.exists()).isFalse()
    }

    @Test fun mantemPreferencias() {
        painel.edit().putInt("tema", 2).putBoolean("ui_privacidade", true).putBoolean("extras_economia_dados", true)
            .putInt("economia_horas", 6).putBoolean("coord_biometria", true).putLong("sessao_geracao", 7L)
            .putString(SgeEscopo.CHAVE_AREA, "Linguagens").putString("chave_nova_com_dados", "x").commit()

        SgeLimpeza.apagar(ctx)

        assertThat(painel.all.keys).containsExactly("tema", "ui_privacidade", "extras_economia_dados", "economia_horas",
            "coord_biometria", "sessao_geracao", SgeEscopo.CHAVE_AREA)
    }

    @Test fun leituraEmAndamentoNaoGravaDeNovoDepoisDeApagar(): Unit = runBlocking {
        withContext(SgeSessaoStore.contextoConsulta(ctx)) {
            SgeChamadasStore.salvarAlunos(ctx, "13.01", listOf(AlunoChamada("901", "1", "Estudante Fictício")))
            assertThat(SgeChamadasStore.alunos(ctx, "13.01")).hasSize(1)
            SgeSessaoStore.invalidar(ctx)
            SgeLimpeza.apagar(ctx)
            SgeChamadasStore.salvarAlunos(ctx, "13.01", listOf(AlunoChamada("901", "1", "Estudante Fictício")))
        }
        assertThat(SgeChamadasStore.alunos(ctx, "13.01")).isEmpty()
        // Uma consulta nova, pedida depois, volta a gravar.
        withContext(SgeSessaoStore.contextoConsulta(ctx)) {
            SgeChamadasStore.salvarAlunos(ctx, "13.01", listOf(AlunoChamada("902", "2", "Outro Fictício")))
        }
        assertThat(SgeChamadasStore.alunos(ctx, "13.01").map { it.id }).containsExactly("902")
    }

    @Test fun avisaSobreLancamentosNaoEnviados() {
        assertThat(textoApagarDados(0)).doesNotContain("Atenção")
        assertThat(textoApagarDados(1)).contains("1 lançamento ainda não foi enviado")
        assertThat(textoApagarDados(3)).contains("3 lançamentos ainda não foram enviados")
    }
}

/** SharedPreferences em memória: o suficiente para conferir o que fica guardado. */
private class PrefsEmMemoria : SharedPreferences {
    private val dados = mutableMapOf<String, Any?>()
    override fun getAll(): MutableMap<String, *> = dados.toMutableMap()
    override fun getString(key: String, def: String?) = dados[key] as String? ?: def
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, def: MutableSet<String>?) = dados[key] as MutableSet<String>? ?: def
    override fun getInt(key: String, def: Int) = dados[key] as Int? ?: def
    override fun getLong(key: String, def: Long) = dados[key] as Long? ?: def
    override fun getFloat(key: String, def: Float) = dados[key] as Float? ?: def
    override fun getBoolean(key: String, def: Boolean) = dados[key] as Boolean? ?: def
    override fun contains(key: String) = key in dados
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val mudancas = mutableListOf<() -> Unit>()
        private fun por(k: String, v: Any?) = apply { mudancas += { dados[k] = v } }
        override fun putString(key: String, v: String?) = por(key, v)
        override fun putStringSet(key: String, v: MutableSet<String>?) = por(key, v)
        override fun putInt(key: String, v: Int) = por(key, v)
        override fun putLong(key: String, v: Long) = por(key, v)
        override fun putFloat(key: String, v: Float) = por(key, v)
        override fun putBoolean(key: String, v: Boolean) = por(key, v)
        override fun remove(key: String) = apply { mudancas += { dados.remove(key) } }
        override fun clear() = apply { mudancas.add(0) { dados.clear() } }
        override fun commit(): Boolean { mudancas.forEach { it() }; mudancas.clear(); return true }
        override fun apply() { commit() }
    }
}
