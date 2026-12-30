# Backup: formatos do Android e do desktop

Inventário dos dois formatos e o desenho para unificá-los sem quebrar as
cópias já gravadas. Estado em 2026-12-30 (versão 2.26.0).

## O que existe hoje

Os dois backups **não são intercambiáveis**: cada um só restaura na própria
plataforma, e os dois recusam o arquivo do outro de propósito.

| | Android | Desktop |
|---|---|---|
| Onde grava | Arquivo escolhido pela pessoa e/ou `sge-diario-backup.json` na pasta privada do app no Drive (`drive.appdata`) | `sge-diario-backup-desktop.json` na pasta privada do app no Drive (`drive.appdata`) |
| Código | `app/src/main/java/SgeBackup.kt`, `SgeDriveBackup.kt` | `desktop-next/electron/nuvem.js`, `nuvemNucleo.js` |
| Envelope | `{formato: "sge-diario-backup", schema: 1, origem: "android", criado, versao, dados}` | `{formato: 1, origem: "desktop", schema: 1, criado, enviadoEm, versao, painel, coordenacao, historico, historicoCoordenacao}` |
| Conteúdo | `dados`: mapa de preferências do app (textos JSON, booleanos e inteiros de uma lista fechada de chaves) | Objetos já montados: painel do professor, painel da coordenação e os dois históricos |
| Restauração | Valida tudo e substitui as chaves numa única transação | Funde com o local: históricos somados sem repetir, painel mais recente vence |

O que **nenhum dos dois** contém: senha, cookies/sessão do SGE, diagnóstico,
autorização biométrica e **dados de estudantes** (lista da turma, chamada
offline e frequência ficam só no aparelho; no desktop, em `lancamentos.json`,
que não entra na cópia). Os dois podem conter nomes e identificadores de
docentes, resultados de consultas e organização de turmas.

## Passo seguro já feito: envelope comum

Os campos `schema`, `origem`, `criado` e `versao` passaram a existir nos dois
envelopes, com o mesmo significado. `formato` continua sendo o discriminador
de cada plataforma (texto no Android, `1` no desktop) e `enviadoEm` continua
no desktop, porque as cópias antigas já gravadas dependem deles.

Compatibilidade mantida, com testes dos dois lados:

- Backup antigo do Android, sem `origem`, continua restaurável; envelope com
  `origem` diferente de `"android"` é recusado com mensagem clara.
- Backup antigo do desktop, sem `schema`/`criado`/`versao`, continua aceito
  (`ehFormatoDesktop` só exige `origem: "desktop"` ou `formato: 1`), inclusive
  no nome legado `sge-diario-backup.json`, sem tocar em backup do Android.

## Backup com senha

Opcional: no Android, para o arquivo e para o Drive; no desktop, para o Drive.
O conteúdo é o mesmo JSON da tabela,
fechado com a cifra de `docs/arquivo-turmas-cifrado.md`: primeira linha com o
cabeçalho JSON (PBKDF2-HMAC-SHA256, 600.000 iterações, salt e IV), `\n` e o
texto cifrado AES-256-GCM, com o cabeçalho como dado autenticado. Mudam só
`formato` (`"sge-diario-backup-cifrado"`) e `conteudo` (`"backup-json"` no
Android, `"backup-desktop-json"` no desktop). Cada plataforma continua abrindo
só a própria cópia.

### Android

- A senha não é guardada nem recuperável. Uma chave no Android Keystore não
  serviria: a cópia tem de abrir em outro aparelho.
- O arquivo local usa a extensão `.sge-backup`. No Drive o nome não muda, para
  haver um backup só.
- No Drive, a cópia com senha é um arquivo novo, e os anteriores do Android são
  excluídos depois. Substituir o conteúdo deixaria a versão sem senha guardada
  no histórico do Drive por cerca de 30 dias. Uma cópia do desktop com o nome
  legado não é tocada.
- Versões do app anteriores a esta não abrem a cópia com senha: respondem que o
  backup é inválido e não alteram nada. As cópias sem senha continuam iguais.

### Desktop

Código: `desktop-next/electron/backupSenha.js` (cifra) e `nuvem.js` (Drive).

- O envio é automático, sem ninguém para digitar a senha. Por isso o computador
  guarda a chave derivada dela, protegida pelo sistema como o login do Google
  (`nuvem.json`). A senha não é guardada. Sair do Google apaga a chave.
- Uma cópia com senha nunca é trocada sozinha por uma sem senha, nem por uma com
  outra senha: antes de enviar, o app lê o cabeçalho da cópia que está no Drive.
  Se a chave não for a mesma, o envio para e a tela pede a senha. Digitá-la une
  os dados e faz os dois computadores usarem a mesma chave.
- Quem esqueceu a senha pode criar outra. A cópia no Drive é trocada pela daquele
  computador.
- Ao criar ou trocar a senha, a cópia nova é outro arquivo, e as anteriores do
  desktop são excluídas, inclusive a do nome legado. A do Android não é tocada.
- **Versões do desktop anteriores a esta não conhecem a regra**: conectadas à
  mesma conta, trocam a cópia com senha por uma sem. Atualize todos os
  computadores antes de criar a senha.

## Por que não unificar o conteúdo agora

O conteúdo difere em estrutura, não só em nome de campo:

- O Android guarda **preferências cruas** (`painel_v2` é uma string JSON
  dentro de `dados`, ao lado de filtros, tema, economia etc.) e restaura
  substituindo tudo.
- O desktop guarda **objetos montados** (`painel` versão 2, `coordenacao`
  versão 4) e restaura fundindo com o local.
- As chaves de preferência não têm correspondente 1:1 no desktop (tema,
  filtros e economia são modelos diferentes), e os painéis têm versões e
  campos próprios de cada plataforma.

Unificar de verdade exige decidir o modelo canônico (provavelmente o objeto
montado, com adaptadores de leitura dos dois formatos atuais), mapear as
preferências que fazem sentido atravessar de plataforma e manter a leitura
dos formatos antigos por pelo menos uma versão. É trabalho grande e mexe na
sincronia com o Drive; deve ser feito depois que o PR #88 (sincronia Drive)
for resolvido, para não empilhar duas mudanças no mesmo caminho.

## Desenho proposto para a unificação

1. Envelope único: `{formato: "sge-diario-backup", schema: 2, origem:
   "android"|"desktop", criado, versao, conteudo}` num único arquivo do Drive.
2. `conteudo` com seções nomeadas e opcionais (`painel`, `coordenacao`,
   `historico`, `historicoCoordenacao`, `preferencias`), cada uma com a sua
   própria versão interna; seção desconhecida é ignorada na leitura.
3. Leitura aceita, nesta ordem: schema 2, envelope atual do Android
   (schema 1) e envelope atual do desktop (`formato: 1`), convertendo os dois
   antigos para o modelo novo só em memória.
4. Escrita só no schema 2 depois que as duas plataformas souberem lê-lo;
   até lá, cada plataforma continua escrevendo o seu formato atual.
5. Restauração entre plataformas só das seções com correspondente real
   (painéis e históricos); preferências sem correspondente ficam de fora,
   sem inventar equivalência.
