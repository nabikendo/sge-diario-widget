SGE Diário 2.20.0

### Desktop
- **Habilidade fora do plano:** o app confere se a habilidade de cada conteúdo do bimestre está no plano de aula do mesmo período (por exemplo, a quinzena). Quando não está, mostra um aviso com a data e o código da habilidade.
  - É só um aviso para conferir: não entra no total de pendências nem nas mensagens de cobrança.
  - Professor: aparece no detalhe da turma, em "Plano de aula".
  - Coordenação: aparece por professor, com a leitura dos planos ligada.
  - Liga e desliga em Configurações › Geral › "Conferir habilidades com o plano de aula".

- **Corrige "Aula sem descrição" nos Projetos Integradores:** no Projeto Integrador o SGE usa os campos "Tipo" e "Descrição" no lugar de "Atividades/Observações", e o app contava essas aulas como sem descrição. Agora lê o campo "Descrição"; registro em formato desconhecido não é mais contado como vazio.

- **Verificar todos os bimestres:** nova opção em Configurações › Geral. Ligada, "Aula sem descrição" e "Habilidade fora do plano" passam a valer desde o 1º bimestre, e as aulas sem descrição entram no total e nas mensagens. Na coordenação, aparecem também ao escolher um bimestre passado ou o ano letivo. Vem desligada (conferir habilidades do ano todo deixa a sincronização mais lenta).

### Desktop e Android
- **PEI: corrige "Vínculos do PEI não identificados".** Quando a tela de edição de um PEI não mostra o estudante e o período, o app agora lê esses dados da própria lista de PEIs do SGE ("Estudante (s)" e "Período"). PEIs já cadastrados deixam de aparecer como pendentes ou "não verificados".

### Correções
- **Enviar ao SGE (computador):** só salva no SGE depois da sua confirmação, numa janela do próprio app (antes era a caixa do navegador). Sem a confirmação, o app nunca salva.
- **Tamanhos (computador):** nenhum texto abaixo de 12 px; o resumo do cartão da turma quebra em até duas linhas em vez de cortar; no Linux, usa Noto Sans, Ubuntu ou Cantarell.
- **Lançar aula (Android):** a chamada e os objetos de conhecimento são lidos como caixas de seleção pelo leitor de tela ("Faltou"/"Presente"). Com 2 objetos escolhidos, os outros ficam desativados até você desmarcar um (antes, o 3º desmarcava o mais antigo sem avisar).
- **Testes de tela do Android 37:** ferramentas de teste atualizadas (Espresso 3.7.0).
