# Primeiros passos

O SGE Diário mostra o que falta lançar no diário do SGE 3.0 (Seduc-TO). As telas abaixo usam dados fictícios.

Ainda não instalou? Veja [Como instalar](instalar.md).

## 1. Entrar no SGE

Abra o app e clique em **Entrar no SGE**. A página do SGE abre dentro do app e você faz o login do jeito de sempre. **O app nunca vê nem guarda a sua senha**: ele guarda só a sessão, neste computador.

![Primeira tela do app, com o botão Entrar no SGE](imagens/app-1-entrar.png)

O app reconhece sozinho se o seu perfil é **Servidor** (professor) ou **Unidade escolar** (coordenação) e monta o menu certo. Para trocar de perfil, use **Configurações → Conta e dados**.

## 2. Para o professor

![Home do professor: números do bimestre, turmas que precisam de atenção e aulas de hoje](imagens/app-2-home.png)

- **Home:** os números do bimestre, as turmas que precisam de atenção e, em telas largas, as aulas de hoje e de amanhã com o que falta em cada uma. Toque numa turma para ver o detalhe.
- **Sincronizar:** o botão do topo lê o SGE de novo. A setinha ao lado tem a **Verificação rápida**, que atualiza só conteúdo e chamada em poucos segundos. O app também sincroniza sozinho (a cada 30 minutos, por padrão).
- **Semana:** as aulas de hoje e de amanhã e o que está esperando há mais tempo.

![Semana: aulas de hoje e de amanhã, e as pendências mais antigas](imagens/app-3-semana.png)

- **Turmas:** todas as turmas, com filtros (pendentes, em dia, não lidas) e por tipo de pendência. O botão direito num cartão abre um menu com *Abrir no SGE* e *Lançar aula*.
- **Lançar aula:** marque as faltas e registre o conteúdo, mesmo sem internet. Depois, **Enviar ao SGE** lança tudo, e só depois da sua confirmação.
  - **Muitas faltas:** quem está há três dias seguidos ou mais sem vir, ou já perdeu 25% das aulas dos últimos 30 dias, aparece com um aviso ao lado do nome. Conta só o que já está lançado no SGE, no seu componente.
  - **Copiar para outra turma:** num conteúdo guardado, escolha as turmas e o dia de cada uma. Só vai para turma do mesmo componente e da mesma série; a chamada nunca é copiada.
  - **Ditar:** no celular, use o botão **Ditar por voz**. No Windows, clique no campo e aperte **Windows + H**; no Mac, use **Editar → Iniciar Ditado**. Quem ouve é o sistema, não o app. Confira o texto antes de guardar.
- **Relatórios:** a prévia do que sai e a exportação em PDF ou planilha, do bimestre que estiver escolhido.
- **Levar as turmas para o Atlas e o EducLib:** um arquivo com número, nome e turma dos seus estudantes. No computador, fica em *Relatórios → Salvar lista*; no celular, no fim de *Lançar aula*. No Atlas, importe em *Turma*; no EducLib, em *Importar alunos*. Use o arquivo como ele saiu, sem abrir e salvar no Excel, que pode trocar `13.01` por uma data.

Cada pendência diz o que falta: *dias sem conteúdo*, *dias sem chamada*, *aulas sem descrição* (o campo Atividades/Observações está vazio), *planos de aula*, *planos de curso* e *PEI*.

## 3. Para a coordenação

![Visão geral da escola: pendências por professor, turma e componente](imagens/app-4-coordenacao.png)

- **Visão geral:** o total da escola no bimestre, quem melhorou e quem piorou desde a semana passada, e quem está em dia (por ordem de quem zerou primeiro).
- **Professores, Turmas e Componentes:** as mesmas pendências, agrupadas de cada jeito. Dá para escolher o bimestre ou o ano letivo.
- **Frequência → Muitas faltas:** *Sem vir agora* (três dias seguidos ou mais, até a última chamada da turma) e *Para acompanhar* (já voltou, ou perdeu 25% das aulas em pelo menos dez dias com chamada). Falta justificada e abono não contam. A LDB pede 75% de presença no ano (art. 24, VI); a lista ajuda a agir antes, mas confira no SGE antes de falar com a família.
- **Área que você coordena:** em *Configurações → Coordenação* (no celular, em *Ajustes*), escolha a área para ver e ler só os componentes dela. É só o que o app mostra: não é uma trava, e no site do SGE nada muda.
- **Componentes → Habilidades por área** (no computador): compara as habilidades registradas pelos componentes da mesma área no bimestre atual.
- **Mensagens de cobrança:** uma mensagem curta por professor, pronta para colar no WhatsApp. O app não envia nada.
- **Relatórios:** PDF por professor, um PDF para cada professor, lista geral e planilha, com uma prévia na tela.
- **Antes de começar:** clique em **Ler a escola**. Planos e PEI só são lidos se você ligar a opção em *Configurações → Coordenação* (a primeira leitura pode levar alguns minutos).

## 4. Deixar do seu jeito

![Configurações: cor do tema](imagens/app-5-temas.png)

Em **Configurações → Aparência**, escolha a cor do tema (Lavanda, Oceano, Floresta, Pôr do sol ou Grafite) e o modo claro, escuro ou escuro OLED.

Em **Configurações → Geral**, escolha quais turmas entram (Parte Diversificada, AEE, Jornada Ampliada e Projeto Integrador ficam desligadas até você ligar) e o que o app confere (aulas sem descrição, habilidades com o plano, todos os bimestres).

## 5. Quando algo não bate

A **Central de ajuda** fica em *Configurações → Sobre e ajuda*, com as perguntas frequentes, os atalhos de teclado e as novidades de cada versão.

![Central de ajuda dentro do app](imagens/app-6-ajuda.png)

### Problemas comuns

**Aparece "Entrar no SGE" de novo.** A sessão do SGE expirou. Clique em **Entrar no SGE** e faça o login outra vez. Seus dados no app continuam.

**Uma turma aparece como "Não lida".** O motivo está escrito embaixo do nome da turma. Se for "o SGE não respondeu", clique em **Sincronizar** de novo. Se for "componente não identificado", abra o SGE e confira se o nome do componente da turma está igual ao do seu horário.

**Uma turma não aparece.** Turmas da Parte Diversificada, de AEE e de Jornada Ampliada só entram se a opção estiver ligada em *Configurações → Geral*. Depois de ligar, sincronize.

**O número é diferente do SGE.** Os números valem para a última sincronização. As aulas do dia contam desde a meia-noite. Nos PEIs só entram estudantes cursando. Feriados e dias sem aula entram em *Configurações → Calendário escolar*.

**O plano ou o PEI aparece como "Não verificado".** O relatório diz o motivo. Os mais comuns: o professor ainda não definiu a periodicidade do plano no SGE, ou a turma não tem aquele tipo de plano.

**O app não atualiza (Mac).** No Mac a atualização é manual: baixe o `.dmg` novo na [página de versões](https://github.com/nabikendo/sge-diario-widget/releases/latest) e substitua o app em **Aplicativos**.

**O Windows ou o Mac avisa que não pode verificar o app.** É esperado: o instalador ainda não tem assinatura paga. O passo a passo está em [Como instalar](instalar.md).

### Pedir ajuda

Em *Configurações → Sobre e ajuda → Precisa de ajuda?*, clique em **Copiar diagnóstico**. O texto traz a versão do app, o sistema, o perfil, o que foi lido e os erros, **sem nomes de professores, estudantes ou turmas e sem a sua sessão**. Cole no e-mail ou em [Avisar de um problema](https://github.com/nabikendo/sge-diario-widget/issues/new).

## Privacidade

- O app guarda a sessão do SGE e os dados lidos **neste computador**. A senha nunca passa por ele.
- O backup no Google Drive só acontece se você ligar, em *Configurações → Conta e dados*.
- Você pode proteger o backup com uma senha. O app não consegue recuperá-la: sem ela, a cópia não abre. No computador, use *Configurações → Conta e dados → Criar senha*. Se você usa mais de um computador, atualize o app em todos antes.
- Relatórios podem ter dados de estudantes: guarde em local restrito. No Android, a cópia usada para compartilhar é apagada do aparelho depois de cerca de 30 minutos. O backup (arquivo ou Google Drive) não contém dados de estudantes; contém preferências, resultados de consultas e nomes de docentes.
- Ler as pendências nunca altera o SGE. Só o **Enviar ao SGE** (Lançar aula) salva, depois da sua confirmação.
