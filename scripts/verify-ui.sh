#!/usr/bin/env bash
# Coleta as capturas mesmo quando um teste falha. O runner recebe um único comando.
set +e
if [[ "${SGE_UI_SMOKE:-false}" == true ]]; then
    classe=br.to.seduc.sgediariowidget.SgeUiSmokeTest
    casos="$classe#handoffRespeitaProtecaoDaCoordenacao,$classe#widgetsCompactosRenderizamDadosConhecidos,$classe#widgetDaCoordenacaoOcultaDadosQuandoProtegido,$classe#cartaoAbreDetalheDoModulo,$classe#diarioTemPeriodoEmGrupoBotaoDivididoEMenuDeAcoes,$classe#progressoEmOndaMostraAndamentoEEspera,$classe#puxarParaBaixoConsultaUmaVezENaoRepeteDuranteAConsulta,$classe#coordenacaoPermiteAgruparPorProfessor,$classe#mapaBloqueiaNovamenteAposPerderAutorizacao,br.to.seduc.sgediariowidget.SgeWidgetAtalhosTest"
    set -- "$@" "-Pandroid.testInstrumentationRunnerArguments.class=$casos"
fi
# "Boot completed" chega antes de o Android liberar o usuário; até lá, nenhuma tela do app abre.
for _ in $(seq 1 60); do
    adb shell am get-started-user-state 0 2>/dev/null | grep -q RUNNING_UNLOCKED && { echo "Celular virtual pronto."; break; }
    sleep 2
done
gradle connectedDebugAndroidTest "$@" --no-daemon --stacktrace
sge_ui_status=$?
adb pull /sdcard/Pictures/SGEPreview ./ui-previews || true
adb pull /sdcard/Download/SGEPreview ./pdf-previews || true
exit "$sge_ui_status"
