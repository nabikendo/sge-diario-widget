# Arquivo de turmas cifrado com senha (`.sge-turmas`)

Formato para levar a lista de estudantes do SGE Diário ao Atlas Provas e ao EducLib sem mandar
nome de aluno em claro por mensagem. O SGE gera; Atlas/EducLib abrem com a senha que o
professor combina fora da mensagem. A senha nunca é guardada em nenhum dos apps.

## Estrutura

```
<cabeçalho JSON em uma linha, UTF-8>\n<texto cifrado binário>
```

Cabeçalho (versão 1):

```json
{
  "formato": "sge-turmas-cifrado",
  "versao": 1,
  "kdf": "PBKDF2-HMAC-SHA256",
  "iteracoes": 600000,
  "cifra": "AES-256-GCM",
  "salt": "<Base64, 16 bytes aleatórios>",
  "iv": "<Base64, 12 bytes aleatórios>",
  "conteudo": "csv-numero-nome-turma"
}
```

- Chave: PBKDF2-HMAC-SHA256(senha em UTF-8, salt, `iteracoes`, 32 bytes).
- Cifra: AES-256-GCM, tag de 128 bits, IV do cabeçalho.
- AAD: os bytes exatos da linha do cabeçalho (sem o `\n`). Alterar qualquer campo do
  cabeçalho faz a decifração falhar.
- Conteúdo em claro: exatamente o CSV que Atlas/EducLib já importam hoje —
  BOM UTF-8, cabeçalho `Número;Nome;Turma`, linhas `número;"Nome";"Turma"` com `\r\n`.

## Regras para quem abre (Atlas/EducLib)

1. Recusar arquivo acima de 16 MiB, sem `\n`, com cabeçalho ilegível, `formato` diferente,
   `versao` desconhecida ou algoritmos diferentes dos acima.
2. Aceitar `iteracoes` só entre 100 mil e 2 milhões (arquivo forjado não pode travar o app
   pedindo bilhões de iterações); usar o valor do cabeçalho, não um fixo.
3. Senha errada e arquivo adulterado são indistinguíveis no GCM: mostrar uma mensagem só
   ("senha incorreta ou arquivo adulterado") e não importar nada.
4. Depois de decifrar, importar o CSV pelo caminho que já existe e apagar o texto em claro
   da memória/arquivo temporário. Não guardar a senha.

## Compatibilidade

- O CSV em claro continua existindo no SGE como caminho simples, com o aviso de que leva
  nome completo de estudante. O cifrado é o recomendado.
- Versões futuras do formato sobem `versao`; quem abre recusa o que não conhece em vez de
  tentar adivinhar.
- Implementação de referência (gerar e abrir): `SgeArquivoTurmas.kt`, com testes de
  ida-e-volta, senha errada e adulteração em `SgeSegurancaEcossistemaTest.kt`.
