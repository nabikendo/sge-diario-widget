# Ponte do ecossistema: SGE Diário → Synand

Duas vias, ambas sem dado de estudante, sem sessão do SGE e sem senha:

1. **Resumo título + contagens** por ContentProvider somente leitura (o Synand lê e pode
   observar mudanças);
2. **Deep links de navegação** para o Synand abrir telas do SGE (automações de contexto).

## 1. Resumo (notificação cruzada)

- URI: `content://br.to.seduc.sgediariowidget.ponte/resumo`
  (build de teste: `content://br.to.seduc.sgediariowidget.teste.ponte/resumo`)
- Permissão de leitura: `br.to.seduc.sgediariowidget.permission.PONTE_ECOSSISTEMA`
  (build de teste: `br.to.seduc.sgediariowidget.teste.permission.PONTE_ECOSSISTEMA`),
  `protectionLevel="signature"`. Na prática, só lê quem é assinado com a mesma chave do
  SGE Diário. Se o Synand for assinado com outra chave, ele precisa declarar a permissão e
  ainda assim o Android recusa: nesse caso a evolução é pareamento explícito (o professor
  autoriza o app pelo nome/assinatura numa tela do SGE), nunca abrir a ponte para qualquer app.
- Escrita (`insert`/`update`/`delete`) é recusada.
- Uma linha, colunas:

  | coluna | tipo | sentido |
  | --- | --- | --- |
  | `titulo` | texto | ex. `SGE Diário: 2 turma(s) com pendências` |
  | `turmas_pendentes` | inteiro | turmas do diário pessoal com pendência |
  | `turmas_a_conferir` | inteiro | turmas sem cobertura completa/sem consulta |
  | `total_turmas` | inteiro | turmas conhecidas no diário pessoal |
  | `chamadas_pendentes` | inteiro | chamadas offline ainda não salvas no SGE |
  | `sessao_ativa` | 0/1 | sessão do SGE ativa na última consulta |
  | `sincronizando` | 0/1 | consulta em andamento |

- Nenhum nome de estudante, professor ou turma atravessa a ponte — só título e contagens.
- Mudanças: o SGE chama `notifyChange` na URI ao salvar o painel pessoal; o Synand pode
  registrar um `ContentObserver` em vez de consultar em loop. A leitura em si não abre o SGE,
  não sincroniza e não usa a sessão: são os dados já consultados.

### O que falta no Synand (não feito aqui)

Declarar `<uses-permission android:name="br.to.seduc.sgediariowidget.permission.PONTE_ECOSSISTEMA" />`,
consultar a URI, observar mudanças e mostrar título/contagem na notificação ou no cartão do
aparelho. Se a assinatura for outra, tratar a recusa (`SecurityException`) como "ponte não
autorizada" e não tentar contornar.

## 2. Deep links de navegação (automações de contexto)

O Synand pode disparar `ACTION_VIEW` com:

| URI | Abre |
| --- | --- |
| `sge-diario://abrir/diario` | Meu diário |
| `sge-diario://abrir/lancar-aula` | Lançar aula |
| `sge-diario://abrir/chamada` | Lançar aula (chamada offline) |
| `sge-diario://abrir/coordenacao` | Coordenação (atrás da biometria, se ligada) |

Regras:

- Lista fechada: qualquer outro caminho é ignorado. Não há destino de sincronizar, enviar
  chamada, compartilhar ou apagar — automação abre a tela, quem lança é o professor.
- A sessão do SGE não sai do aparelho e não é espelhada: o deep link não carrega cookie,
  token nem dado de aluno, e abrir a tela não faz login por ninguém.
- Exemplo de uso no Synand: ao conectar no tablet da sala, abrir `lancar-aula`; ao chegar em
  casa, mostrar o resumo da ponte e abrir `diario` ao tocar.

## Segurança em repouso (resumo)

Nome/falta de estudante em `SharedPreferences` fica cifrado com AES-256-GCM e chave do
Android Keystore (`alunos_turma_v1`, `chamadas_offline_v1`, `consistencia_frequencia_v1`),
com migração idempotente dos dados antigos e degradação sem apagar nada se a decifração
falhar. Detalhes no comentário de `SgeCifraLocal.kt`. Arquivos exportados pelo professor
(CSV/PDF em `cacheDir/relatorios`) continuam sendo escolha dele; para a lista de turmas há
o arquivo cifrado com senha (`docs/arquivo-turmas-cifrado.md`).
