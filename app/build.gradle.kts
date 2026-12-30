plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// ── Versão obrigatória em release ────────────────────────────────────────────
val versaoArquivo: String? by lazy {
    val f = rootProject.file("release/versao.txt")
    if (f.exists()) f.readText().trim().takeIf { it.isNotBlank() } else null
}
val versaoFinal: String = (findProperty("versao") as String?)
    ?: versaoArquivo
    ?: ""
val codigoFinal: Int = (findProperty("codigo") as String?)?.toIntOrNull()
    ?: versaoFinal.replace(Regex("[^0-9]"), "").take(6).toIntOrNull()
    ?: 0

val distribuicaoPlay = providers.gradleProperty("distribuicaoPlay").map(String::toBoolean).getOrElse(false)

// Chave do canal de teste: no GitHub vem dos segredos TESTE_* (ver docs/publicacao.md).
// Sem ela, o Android usa a chave de depuração local de cada máquina, que serve só para testar ali.
val chaveTeste: String? = System.getenv("TESTE_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }

android {
    namespace = "br.to.seduc.sgediariowidget"
    // O Compose 1.13 exige compilar com o 37.1. O targetSdk continua 37: o comportamento do app não muda.
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "br.to.seduc.sgediariowidget"
        minSdk = 26
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = codigoFinal
        versionName = versaoFinal
    }

    sourceSets["main"].manifest.srcFile("../AndroidManifest.xml")
    sourceSets["main"].res.srcDirs("src/main/res")
    if (distribuicaoPlay) {
        sourceSets["release"].manifest.srcFile("src/play/AndroidManifest.xml")
    }

    signingConfigs {
        if (chaveTeste != null) {
            create("teste") {
                storeFile = file(chaveTeste)
                storePassword = System.getenv("TESTE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("TESTE_KEY_ALIAS")
                keyPassword = System.getenv("TESTE_KEYSTORE_PASSWORD")
            }
        }
        create("release") {
            val arquivo = System.getenv("KEYSTORE_FILE")
            if (arquivo != null) {
                storeFile = file(arquivo)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
                    ?.takeIf { it.isNotBlank() }
                    ?: System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "DISTRIBUICAO_PLAY", "false")
            applicationIdSuffix = ".teste"
            resValue("string", "app_name", "SGE Diário (teste)")
            if (chaveTeste != null) signingConfig = signingConfigs.getByName("teste")
        }
        release {
            buildConfigField("boolean", "DISTRIBUICAO_PLAY", distribuicaoPlay.toString())
            require(versaoFinal.isNotBlank()) {
                "Versão não definida. Passe -Pversao=X.Y ou crie release/versao.txt."
            }
            require(codigoFinal > 0) {
                "Código de versão inválido ($codigoFinal). Passe -Pcodigo=N (N > 0)."
            }
            resValue("string", "app_name", "SGE Diário")
            // R8 desligado de novo: a 2.16.0 (primeira com R8) fechava sozinha em aparelhos reais.
            // Só religar depois de testar o APK de produção num celular (widget, Lançar aula, backup no Google).
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true; resValues = true; buildConfig = true }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

// Keystore obrigatório em release: verificado no momento da tarefa, não da configuração.
// O AGP 9 avalia todos os buildTypes na fase de configuração; o require diferido aqui
// falha alto antes de gravar o APK, sem quebrar assembleDebug em máquina sem keystore.
afterEvaluate {
    tasks.matching { it.name.startsWith("package") && it.name.contains("Release") }.configureEach {
        doFirst {
            require(System.getenv("KEYSTORE_FILE") != null) {
                "KEYSTORE_FILE não definido. " +
                "Build de release sem keystore geraria APK não assinado. " +
                "Use assembleDebug ou defina KEYSTORE_BASE64 no CI."
            }
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.glance:glance-material3:1.2.0")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("org.jsoup:jsoup:1.17.2")
    implementation("com.google.android.gms:play-services-auth:21.3.0")

    androidTestImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    // Espresso 3.7.0: as versões antigas (vindas do ui-test-junit4) chamam InputManager.getInstance, que não existe no Android 37.
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("com.google.truth:truth:1.4.4")
    testImplementation("io.mockk:mockk:1.13.12")
}
