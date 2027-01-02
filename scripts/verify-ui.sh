#!/usr/bin/env bash
# Coleta as capturas mesmo quando um teste falha. O runner recebe um único comando.
# Quando falha, diz no registro QUAL teste caiu e por quê (anotação do GitHub),
# em vez de deixar só o "exit code 1" genérico do passo.
set +e
if [[ "${SGE_UI_SMOKE:-false}" == true ]]; then
    classe=br.to.seduc.sgediariowidget.SgeUiSmokeTest
    casos="$classe#handoffRespeitaProtecaoDaCoordenacao,$classe#widgetsCompactosRenderizamDadosConhecidos,$classe#widgetDaCoordenacaoOcultaDadosQuandoProtegido,$classe#cartaoAbreDetalheDoModulo,$classe#diarioTemPeriodoEmGrupoBotaoDivididoEMenuDeAcoes,$classe#progressoEmOndaMostraAndamentoEEspera,$classe#puxarParaBaixoConsultaUmaVezENaoRepeteDuranteAConsulta,$classe#coordenacaoPermiteAgruparPorProfessor,$classe#mapaBloqueiaNovamenteAposPerderAutorizacao,br.to.seduc.sgediariowidget.SgeWidgetAtalhosTest,br.to.seduc.sgediariowidget.SgeSegurancaNoAparelhoTest"
    set -- "$@" "-Pandroid.testInstrumentationRunnerArguments.class=$casos"
fi

anotar_erro() {
    local titulo="$1" texto="$2"
    texto="${texto//%/%25}"
    texto="${texto//$'\r'/}"
    texto="${texto//$'\n'/%0A}"
    echo "::error title=${titulo}::${texto}"
}

esperar_desbloqueio() {
    # "Boot completed" chega antes de o Android liberar o usuário; até lá, nenhuma tela do app abre.
    for _ in $(seq 1 90); do
        adb shell am get-started-user-state 0 2>/dev/null | grep -q RUNNING_UNLOCKED && { echo "Celular virtual pronto."; return 0; }
        sleep 2
    done
    return 1
}

if ! esperar_desbloqueio; then
    anotar_erro "Emulador não desbloqueou" "O Android virtual não chegou a RUNNING_UNLOCKED em 3 minutos; nenhum teste rodou. Estado: $(adb get-state 2>&1)"
    adb logcat -d -b crash -t 80
    exit 1
fi

registro_testes="$(mktemp)"
gradle connectedDebugAndroidTest "$@" --no-daemon --stacktrace 2>&1 | tee "$registro_testes"
sge_ui_status=${PIPESTATUS[0]}

if [[ $sge_ui_status -ne 0 ]]; then
    resumo="$(python3 - <<'PY'
import glob, xml.etree.ElementTree as ET
linhas = []
for caminho in sorted(glob.glob("app/build/outputs/androidTest-results/connected/**/TEST-*.xml", recursive=True)):
    try:
        raiz = ET.parse(caminho).getroot()
    except Exception:
        continue
    for caso in raiz.iter("testcase"):
        for falha in list(caso):
            if falha.tag in ("failure", "error"):
                msg = (falha.get("message") or falha.text or "").strip().splitlines()
                linhas.append(f"{caso.get('classname')}#{caso.get('name')}: {msg[0] if msg else falha.tag}")
print("\n".join(linhas[:10]))
PY
)"
    if [[ -n "$resumo" ]]; then
        echo "=== testes que falharam ==="
        echo "$resumo"
        anotar_erro "Testes de tela que falharam" "$resumo"
    else
        motivo="$(grep -iE 'device.*(offline|not found|disconnected)|instrumentation.*(failed|crashed)|Process crashed|System has crashed|no tests found|INSTALL_FAILED|Failure calling service' "$registro_testes" | tail -5)"
        echo "=== nenhum relatório de teste; provável queda do emulador ==="
        echo "${motivo:-sem linha conhecida no registro}"
        anotar_erro "Emulador caiu antes do relatório" "${motivo:-connectedDebugAndroidTest saiu com código $sge_ui_status sem gerar relatório de testes}"
    fi
    echo "=== quedas registradas pelo Android ==="
    adb logcat -d -b crash -t 80
    adb logcat -d -b system,main | grep -iE "watchdog|FATAL EXCEPTION IN SYSTEM|lowmemorykiller.*system|system_server.*(died|exit|kill)" | tail -30
fi
adb pull /sdcard/Pictures/SGEPreview ./ui-previews || true
adb pull /sdcard/Download/SGEPreview ./pdf-previews || true
exit "$sge_ui_status"
