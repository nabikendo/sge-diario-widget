package br.to.seduc.sgediariowidget

import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationRequest.Biometric
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultLauncher
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.biometric.compose.rememberAuthenticationLauncher
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Desbloqueio da coordenação com a Biometric Compose 1.4.0: o pedido sai direto
 * do composable, sem FragmentActivity. O desbloqueio é apenas em memória; não
 * se grava um estado autenticado em preferências.
 */
class CoordProtecao(private val context: Context) {
    private var sucesso: (() -> Unit)? = null
    private var launcher: AuthenticationResultLauncher? = null

    /** Liga o launcher ao ciclo de vida da tela; chamar no topo do setContent. */
    @Composable
    fun Ligar() {
        launcher = rememberAuthenticationLauncher { resultado ->
            when (resultado) {
                is AuthenticationResult.Success -> { val acao = sucesso; sucesso = null; acao?.invoke() }
                is AuthenticationResult.Error -> {
                    sucesso = null
                    if (resultado.errorCode !in setOf(BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED))
                        Toast.makeText(context, resultado.errString, Toast.LENGTH_LONG).show()
                }
                is AuthenticationResult.CustomFallbackSelected -> sucesso = null
            }
        }
    }

    fun autenticar(acao: () -> Unit) {
        if (sucesso != null) return
        val lancador = launcher
        if (lancador == null) {
            Toast.makeText(context, "Não foi possível iniciar a autenticação.", Toast.LENGTH_LONG).show(); return
        }
        // Android 11+: biometria forte ou credencial do aparelho (PIN/padrão/senha).
        // Android 9/10: essa combinação não existe; fica só a biometria forte,
        // com o botão Cancelar do próprio sistema.
        val tipos = if (Build.VERSION.SDK_INT >= 30) BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            else BiometricManager.Authenticators.BIOMETRIC_STRONG
        if (BiometricManager.from(context).canAuthenticate(tipos) != BiometricManager.BIOMETRIC_SUCCESS) {
            Toast.makeText(context, if (Build.VERSION.SDK_INT >= 30) "Configure biometria ou bloqueio de tela no aparelho para usar esta opção."
                else "Cadastre uma biometria no aparelho para usar esta opção no Android 9 ou 10.", Toast.LENGTH_LONG).show(); return
        }
        sucesso = acao
        val pedido = if (Build.VERSION.SDK_INT >= 30) {
            AuthenticationRequest.biometricRequest("Desbloquear coordenação", Biometric.Fallback.DeviceCredential) {
                setSubtitle("Confirme sua identidade neste aparelho")
                setMinStrength(Biometric.Strength.Class3())
            }
        } else {
            AuthenticationRequest.biometricRequest("Desbloquear coordenação") {
                setSubtitle("Confirme sua identidade neste aparelho")
                setMinStrength(Biometric.Strength.Class3())
            }
        }
        try { lancador.launch(pedido) } catch (e: Exception) {
            sucesso = null
            Toast.makeText(context, "Não foi possível iniciar a autenticação.", Toast.LENGTH_LONG).show()
        }
    }
}
@Composable fun TelaCoordenacaoProtegida(desbloquear: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(SgeIcons.User, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
        Text("Coordenação protegida", style = MaterialTheme.typography.headlineSmall)
        Text("Confirme sua identidade para acessar a coordenação e a sessão do SGE Web. O app bloqueia novamente ao ir para segundo plano.", style = MaterialTheme.typography.bodyMedium)
        Button(onClick = desbloquear) { Text("Desbloquear") }
    }
}
