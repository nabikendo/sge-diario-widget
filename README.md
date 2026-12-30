<p align="center"><img src="docs/imagens/icone.png" alt="Ícone do SGE Diário" width="96" height="96"></p>

# SGE Diário

Mostra o que falta lançar no diário do SGE 3.0 (Seduc-TO): para o professor, o próprio diário; para a coordenação, a escola inteira.

O app **lê** o SGE e, para o professor, também lança chamada e conteúdo feitos sem internet, sempre depois da sua confirmação. O que já está lançado no SGE nunca é alterado.

[![Última versão](https://img.shields.io/github/v/release/nabikendo/sge-diario-widget?label=versão&color=168B75)](https://github.com/nabikendo/sge-diario-widget/releases/latest) [![Licença MIT](https://img.shields.io/badge/licença-MIT-2D7A46)](LICENSE)

## Baixar

Todos os arquivos ficam na [última versão](https://github.com/nabikendo/sge-diario-widget/releases/latest), em **Assets**.

| Sistema | Arquivo | Atualiza sozinho |
|---|---|---|
| Android 8 ou superior | `SGE-Diario-<versão>.apk` (também na Google Play, teste fechado) | Sim |
| Windows (x64) | `SGE-Diario-Desktop-Setup-<versão>.exe` | Sim |
| Mac com chip Apple | `SGE-Diario-Desktop-<versão>-mac-arm64.dmg` | Não |
| Mac Intel | `SGE-Diario-Desktop-<versão>-mac-x64.dmg` | Não |
| Linux: Ubuntu, Mint, Zorin, Debian | `SGE-Diario-Desktop-<versão>-amd64.deb` | Sim |
| Linux: qualquer distribuição | `SGE-Diario-Desktop-<versão>-amd64.AppImage` | Sim |

Pré-versões para teste ficam nos [pré-lançamentos](https://github.com/nabikendo/sge-diario-widget/releases).

## Começar

**Android:** abra o app, entre no SGE pela aba **SGE Web** e toque em atualizar em **Meu diário** ou **Coordenação**. Se preferir, puxe a tela para baixo.

**Computador:** instale, abra e clique em **Entrar no SGE**. O app reconhece sozinho o perfil (Servidor ou Unidade escolar).

Windows e Mac mostram um aviso na primeira abertura, porque o app não tem certificado pago. O passo a passo, com imagens, está em [Como instalar](docs/instalar.md).

No primeiro uso, veja os [Primeiros passos](docs/ajuda.md), com as telas do app e as respostas para os problemas mais comuns. Dentro do app, a **Central de ajuda** fica em Configurações › Sobre e ajuda.

## O que o app mostra

**Professor (perfil Servidor)**
- Pendências por turma: conteúdos, chamada, plano de aula, plano de curso e PEI.
- Aulas sem descrição: conteúdo registrado com o campo Atividades/Observações vazio (no computador; desliga nas Configurações; pode valer para todos os bimestres).
- Habilidade fora do plano: conteúdo do bimestre cuja habilidade não está no plano de aula do mesmo período. É só um aviso, fora do total (no computador; desliga nas Configurações).
- Notas não lançadas, com destaque para bimestre já encerrado.
- Resumo do próprio SGE: conteúdos previstos, registrados e faltando do seu componente.
- Situação dos conteúdos: não enviados, reprovados e aguardando avaliação.
- Seu quadro de horário da semana.
- **Lançar aula**, mesmo sem internet: marque as faltas (a lista de estudantes fica no aparelho sozinha) e registre o conteúdo com a Matriz de Recomposição 2026 (todas as áreas, Fundamental e Médio). Depois, **Enviar ao SGE** lança tudo de uma vez.
- Em **Lançar aula**: aviso ao lado de quem está faltando muito, conteúdo guardado copiado para outra turma do mesmo componente e série, e ditado por voz da descrição (o ditado é o do próprio celular ou computador).
- Aviso quando uma pendência cai em dia não letivo no calendário da escola.

**Coordenação (perfil Unidade escolar), só consulta**
- Pendências da escola por turma, componente ou professor, com o nome do professor em cada item.
- Frequência entre componentes: estudante com presença numa aula e falta em outra no mesmo dia, organizada por bimestre, mês e turma. Por padrão compara a semana; mês e bimestre ficam nas configurações.
- **Muitas faltas** (na mesma tela): quem está há três dias ou mais sem vir e quem perdeu 25% das aulas, com a lista pronta para a busca ativa.
- **Área da coordenação**: escolha uma área (por exemplo, Ciências da Natureza) para ver e ler só os componentes dela. Limita apenas o que o app mostra; no site do SGE nada muda.
- **Habilidades por área** (no computador): se os componentes da área usaram as mesmas habilidades no bimestre.
- Conferência semanal e relatórios em texto ou PDF.

Nas duas visões: escolha do bimestre, histórico, avisos e botão para trocar de perfil no SGE. O Projeto Integrador fica fora da contagem; ative nas configurações para verificá-lo.

**No computador**
- Menu lateral com as seções (Home, Semana, Turmas, Frequência, Configurações...), no professor e na coordenação.
- Efeito de vidro (Liquid Glass) nos botões do topo, na busca e na barra de bimestres, com uma lente que acompanha o mouse pelas opções. Fica sólido se o sistema pedir menos transparência, mais contraste ou menos movimento.
- Cinco temas de cor (Lavanda, Oceano, Floresta, Pôr do sol e Grafite) e os modos claro, escuro e **Escuro OLED** (fundo preto puro), em Configurações › Aparência.
- Atalhos: **Ctrl+,** (Cmd+, no Mac) abre as Configurações, **Ctrl+R** sincroniza e **Ctrl+Shift+R** faz a verificação rápida.

**No Android** (as configurações aqui se chamam **Ajustes**)
- Widgets na tela inicial: turmas, resumo, componentes, professores e cartão em foco (perfil Servidor) e coordenação (perfil Unidade escolar).
- Botão em **Ajustes rápidos** do Android que abre o **Meu diário**.
- Lembrete diário no horário escolhido (padrão 17:00), em Ajustes › Notificações.
- Tema claro, escuro ou AMOLED, cores do sistema, taxa de tela até 90/120 Hz quando o aparelho oferece (60 Hz na economia), busca global e atalhos no ícone.
- Ajustes › Sobre: versão e canal, agradecimentos, licenças, compartilhar o app (QR/link), privacidade e feedback com diagnóstico sem dados de estudantes.

## Como ler os números

| Símbolo | Significado |
|---|---|
| `—` | Não verificado nesta consulta. |
| `*` | Leitura parcial: pode faltar dado. |
| `n/c` | O professor ainda não definiu a periodicidade do plano no SGE. |

Uma turma só aparece **em dia** quando tudo foi conferido e não há pendência.

Turmas da Parte Diversificada (3 dígitos, ex.: `115.09`) e de AEE (4 dígitos) só entram se você ativar nas configurações.

## Privacidade

- O app guarda a sessão do SGE no aparelho, nunca a senha.
- Para a chamada sem internet, a lista de estudantes das suas turmas também fica no aparelho. **Apagar dados locais** (Android) e **Apagar histórico e painel salvo** (computador) apagam essa lista.
- Os dados ficam no aparelho. O backup no Google Drive só acontece se você ligar.
- Relatórios podem ter dados de estudantes: guarde em local restrito. O backup (arquivo ou Google Drive) não contém dados de estudantes; contém preferências, resultados de consultas e nomes de docentes.

## Limites

- Os números valem para a última sincronização.
- A frequência entre componentes aponta casos **a conferir**: atraso, saída antecipada e atividade externa explicam parte deles.
- Não é um app oficial e não tem vínculo com a Seduc-TO nem com a Ponto iD.

## Para quem mantém o projeto

[Versões e publicação (GitHub e Google Play)](docs/publicacao.md) · [Guia do app de computador](desktop-next/README.md)

Ferramentas de apoio ficam em [ferramentas/](ferramentas/): a extração da [Matriz de Recomposição](ferramentas/matriz/README.md) e um levantamento dos motivos de justificativa de falta ([motivos_falta.json](ferramentas/justificativas/motivos_falta.json)), que ainda é uma proposta e não é usado pelo app.

## Licença

MIT. Veja [LICENSE](LICENSE).

## Status do Projeto

Este projeto está em **manutenção**. As funcionalidades principais estão completas e o app está seguro para uso em produção.

Melhorias futuras estão listadas nas [issues](https://github.com/nabikendo/sge-diario-widget/issues) do repositório.
