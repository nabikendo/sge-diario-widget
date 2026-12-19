SGE Diário 2.22.0

### Desktop e Android
- **Novo ícone de vidro:** azul que clareia até o branco, com camadas de vidro fosco (a lista de conferência e uma lente com o visto), luz suave e sem sombra dura. No computador (Windows, Linux e Mac), no Android (inclusive o ícone temático do Android 13+) e na primeira tela do app.

### Desktop
- **Temas de cor:** cinco opções em Configurações › Aparência › "Cor do tema": Lavanda (a atual), Oceano, Floresta, Pôr do sol e Grafite. Cada tema troca a cor de destaque e o fundo colorido. Valem para claro, escuro e OLED (no OLED o fundo continua preto).
- **Mais Liquid Glass, só onde faz sentido:** o menu lateral, os painéis laterais, as janelas de confirmação e os menus agora são de vidro sobre um fundo com manchas de cor suaves. Os cartões continuam opacos, para o texto ficar legível. Com "reduzir transparência" ou "aumentar contraste" no sistema, o vidro e o fundo colorido viram cores lisas.
- **Menos áreas vazias:**
  - Home: nas telas largas, uma coluna "Hoje" com as aulas de hoje e de amanhã e o que falta em cada uma.
  - Semana: "Esperando há mais tempo", com as pendências mais antigas e o botão para abrir no SGE.
  - Relatórios da escola: prévia por professor do que sai nos relatórios.
  - Horário e Semana sem dados: explicam o que falta e têm o botão "Sincronizar agora".
- **Central de ajuda:** em Configurações › Sobre e ajuda, perguntas frequentes, atalhos de teclado, as novidades da versão e como pedir ajuda: **Copiar diagnóstico** (sem nomes de professores, estudantes ou turmas, nem a sessão) e **Avisar de um problema**.
- **Aviso de novidades:** depois de atualizar, o app avisa uma vez e leva direto às novidades.
- **Primeiros passos com telas** em `docs/ajuda.md`, com os problemas mais comuns.
- **Teste de interface automático** (`npm run e2e`, também no GitHub): abre o app e clica em tudo. Já achou um defeito: com "reduzir transparência", o desfoque do vidro ficava ligado na versão de produção.
- **Tutorial atualizado** para o menu lateral e os temas.
- **Textos corrigidos:** o tutorial e a tela Sobre e ajuda ainda diziam que o app "nunca grava nada no SGE"; agora dizem que só o "Enviar ao SGE" salva, depois da sua confirmação.
- **Título cortado:** em janelas de 1366 px ou menos, o título "Configurações" aparecia cortado; a barra do topo deixa mais espaço para ele.
- Texto secundário do tema escuro mais claro (contraste de 5,1:1 sobre o vidro).

### Android
- **Dias úteis pelo calendário da escola:** quando o app já leu o Calendário Escolar do SGE, a contagem de dias úteis (mapa de dias e relatório em tabela) segue esse calendário, com recessos e sábados letivos. Sem ele, continua a conta aproximada.

---

### Itens 1, 2 e 3 — em andamento (status atual)

**1) Atalhos e Android 17** — já estão no app:
- Atalhos na tela inicial do Android: Meu diário, Sincronizar, Coordenação e Relatório.
- Diagnóstico de espera do JobScheduler no Android 17 (motivos como rede, carregamento e bateria).
- Seleção de contato para compartilhar o relatório em PDF.
- Continuidade de navegação (handoff): abre direto na tela da turma e módulo escolhidos.
- Ainda falta: testar em um aparelho ou emulador real e com capturas reais da tela do SGE.

**2) Executável para Windows (instalador .exe)** — a configuração já está pronta:
- electron-builder com NSIS, ícone do app, atalho na área de trabalho e no menu Iniciar.
- Capacidades previstas: painel local, importação de backup e acesso ao SGE.
- Limite neste ambiente: não foi possível gerar o .exe porque falta o `makensis` (NSIS), que precisa ser instalado no computador onde o instalador será produzido. Não testado em Windows real.

**3) Ferramentas do dia a dia do professor** — parte já pronta:
- Coluna "Hoje" na Home, com as aulas de hoje e de amanhã e o que falta em cada uma.
- Ainda falta (aguardando amostra real da tela do SGE): seletor de ano e atalho direto por turma/data, porque a URL e o ano letivo não são preservados pelo leitor atual do app.
