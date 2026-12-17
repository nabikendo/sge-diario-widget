SGE Diário 2.20.1

### Desktop
- **Aula sem descrição com o campo totalmente vazio:** se o SGE omitir o campo Atividades/Observações por estar vazio, a aula continua contando como sem descrição. No Projeto Integrador (que usa "Tipo" e "Descrição"), registro sem o campo não é contado, para não gerar alarme falso.
- **Relatório diz por que algo não foi verificado:** no lugar de só "Não verificado", aparece o motivo, por exemplo "esta turma não tem esse tipo de plano no SGE (nada a fazer)" ou "o SGE não respondeu na leitura; sincronize de novo".
- **Confirmações na janela do app:** zerar e apagar o histórico agora perguntam numa janela do próprio app, como o Enviar ao SGE.
- **Mac:** novo processo para anexar os instaladores do Mac a uma versão já publicada, quando o build do Mac fica preso na fila do GitHub.

- **Tipos de turma pelo cadastro do SGE:** o app passa a ler o "Tipo de Turma" da tela Turmas do SGE em vez de adivinhar pelo número de dígitos. Antes, as turmas de AEE (116.01, 116.02) eram tratadas como Parte Diversificada, e a de Jornada Ampliada (1111.01) como AEE. Se o perfil não puder abrir essa tela, vale o último tipo lido ou a regra antiga.
- **Nova opção "Incluir turmas de Jornada Ampliada"** (tipo Alternativa no SGE), em Configurações › Geral, desligada por padrão e separada do AEE.

### Android
- Sem mudanças (igual à 2.20.0).
