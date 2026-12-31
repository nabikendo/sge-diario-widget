# Guia de Contribuição - SGE Diário

Obrigado pelo interesse em contribuir com o SGE Diário! Este projeto visa auxiliar professores e coordenações da Seduc-TO a gerenciar suas pendências no SGE 3.0 de forma eficiente, segura e *offline-first*.

## 🛠️ Configuração do Ambiente

### Android (Kotlin / Jetpack Compose)
1. Clone o repositório: `git clone https://github.com/nabikendo/sge-diario-widget.git`
2. Abra a pasta raiz no **Android Studio**.
3. Sincronize o projeto com os arquivos Gradle.
4. Para testes locais sem depender do SGE real, use os testes JVM em `app/src/test/java/`. Ainda não existe uma pasta de mocks separada para o Android.

### Desktop (Electron / React / Node.js)
1. Navegue até a pasta `desktop-next` (a versão ativa e recomendada).
2. Execute `npm install`.
3. Para desenvolvimento: `npm run dev`.
4. Para build: `npm run build:win` (instalador `.exe`) ou `npm run build:linux` (`.deb` e `.AppImage`). Para só a interface, use `npm run build:ui`. Consulte `README.md` da pasta para detalhes por sistema operacional.

## 📐 Padrões de Código e Lições Aprendidas

Antes de abrir um Pull Request, consulte obrigatoriamente o arquivo [`tasks/lessons.md`](tasks/lessons.md). Alguns pontos críticos de atenção:
- **Kotlin/Jsoup**: Sempre converta `org.jsoup.select.Elements` para `.toList()` antes de usar `.filter { }`, para evitar chamar o método Java `filter(NodeFilter)` por engano.
- **Android Intents**: Ao usar `Intent.setClipData`, faça isso dentro de um bloco `apply { }` antes de definir flags ou iniciar a atividade, pois o método não retorna o `Intent`.
- **Sessão**: Ao sair do app, cancele as consultas pendentes e invalide a sessão *antes* de limpar os cookies. Blocos `finally` não canceláveis não devem restaurar cookies de sessões anteriores.

## 🧪 Testes

Não aceitamos PRs que quebrem os testes existentes. O projeto possui:
- **Testes JVM (Android)**: Em `app/src/test/java/`, para lógica de negócio e parsers. Rodam rapidamente, sem emulador.
- **Testes do Desktop**: Em `desktop-next/tests/*.test.js`, com o runner nativo do Node.
- **Testes de Interface (UI)**: No Android, testes Compose em `app/src/androidTest/`. No Desktop, testes end-to-end com Playwright em `desktop-next/tests/e2e/`.
- **Parsers e HTML do SGE**: O parser deve ser testado contra arquivos HTML estáticos que simulam o SGE, garantindo que mudanças no site oficial não quebrem o app silenciosamente. Hoje esses arquivos ainda não estão versionados no repositório; ao mexer em parser, inclua um HTML de exemplo junto com o teste.

Execute os testes localmente:
- Android: os arquivos de texto do Gradle Wrapper estão versionados (`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.properties`, Gradle 9.5.0, o mesmo do CI), mas o `gradle/wrapper/gradle-wrapper.jar` (binário) ainda não está no repositório. Depois de clonar, rode uma vez `bash ferramentas/gerar-gradle-wrapper.sh` (no Windows, `ferramentas\gerar-gradle-wrapper.ps1` no PowerShell), que baixa o jar oficial e confere o SHA-256. Aí `./gradlew testDebugUnitTest` funciona. Quem enviar o jar e o bit executável do `gradlew` por git pode apagar esses scripts e esta nota.
- Desktop: `npm run test` (na pasta `desktop-next`). Para os testes de interface, `npm run e2e`, com `--trace off` se quiser evitar traces.

## 📝 Processo de Pull Request

1. Crie uma branch descritiva: `fix/parser-agenda` ou `feat/widget-hoje`.
2. Faça commits atômicos e com mensagens claras (preferencialmente em português).
3. Confira o estilo do código existente. O projeto ainda não tem ktlint nem ESLint configurados.
4. Abra o PR descrevendo o que foi resolvido e como testar a mudança.

## 🔒 Segurança e Privacidade

- **Nunca** armazene senhas dos usuários. Apenas tokens de sessão temporários.
- Dados de estudantes devem ser tratados com sigilo. Evite logs (`Log.d`, `console.log`) que exponham nomes, turmas ou notas em builds de produção.
- Qualquer nova funcionalidade de armazenamento local deve considerar a criptografia (ex: AndroidX Security).

### Proteção dos dados guardados no aparelho

Os dados sincronizados do SGE (nomes de estudantes, faltas e conteúdos) são sensíveis. Hoje o comportamento é este:

1. **Isolamento**: os dados ficam no armazenamento privado do app (no Android, o sandbox do sistema; no Desktop, a pasta de dados do usuário). Outros apps comuns não os acessam.
2. **Sem criptografia em repouso**: o app ainda não criptografa o banco de dados local (não há SQLCipher nem AndroidX Security no projeto). Quem tiver acesso físico ao aparelho desbloqueado ou à pasta do computador pode ler esses dados. Qualquer proposta de criptografia deve ser discutida em uma Issue antes.
3. **Backup no Google Drive é opcional**: só é usado depois que o usuário clica em *Entrar com o Google*. O arquivo **não contém dados de estudantes** (lista da turma, chamada offline e frequência ficam só no aparelho, nos dois apps); ele contém preferências, resultados de consultas, organização de turmas e nomes/identificadores de docentes — mesmo assim, a conta de destino deve ter autenticação de dois fatores. Os dados vão para a pasta privada do próprio app no Drive (escopo `drive.appdata`). Os formatos do Android e do desktop são diferentes e não intercambiáveis; ver [`docs/backup.md`](docs/backup.md).
4. **Compartilhamento pelo sistema**: relatórios em PDF ou texto são enviados pelo seletor nativo do sistema operacional (no Android, o menu de compartilhar; no Desktop, a janela de salvar). O app não envia esses arquivos para nenhum servidor próprio.
5. **Sessão do SGE**: o app guarda apenas os cookies de sessão do SGE, nunca a senha. Ao sair, os cookies são removidos (no Android, `removeAllCookies`; no Desktop, `clearStorageData` da partição do SGE).

## 🧰 Documentos e ferramentas

[Versões e publicação (GitHub e Google Play)](docs/publicacao.md) · [Guia do app de computador](desktop-next/README.md)

Ferramentas de apoio ficam em [ferramentas/](ferramentas/): a extração da [Matriz de Recomposição](ferramentas/matriz/README.md) e um levantamento dos motivos de justificativa de falta ([motivos_falta.json](ferramentas/justificativas/motivos_falta.json)), que ainda é uma proposta e não é usado pelo app.

## 📌 Status do projeto

Este projeto está em **manutenção**. As funcionalidades principais estão completas e o app está seguro para uso em produção.

Melhorias futuras estão listadas nas [issues](https://github.com/nabikendo/sge-diario-widget/issues) do repositório.

Dúvidas? Abra uma *Issue* com a label `question` antes de começar a codificar.
