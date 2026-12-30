/**
 * Teste de interface: abre o app no modo de exemplo (dados fictícios, sem Electron e sem SGE) num navegador de verdade
 * e clica em tudo o que uma pessoa clicaria. Foi feito para pegar defeitos como o da 2.18.0, em que as abas e as
 * Configurações paravam de responder ao clique.
 *
 * Roda com `npm run e2e` (gera a interface, sobe um servidor local e fecha tudo no fim).
 * `PW_CHROMIUM=/caminho/do/chromium` usa um navegador já instalado.
 */
import { before, after, test } from 'node:test';
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { chromium } from 'playwright';

const PORTA = 4179;
const URL = `http://127.0.0.1:${PORTA}/`;
let servidor; let navegador;

async function esperarServidor() {
  for (let i = 0; i < 60; i++) {
    try { if ((await fetch(URL)).ok) return; } catch { /* ainda subindo */ }
    await new Promise((r) => setTimeout(r, 500));
  }
  throw new Error('O servidor da interface não subiu');
}

before(async () => {
  servidor = spawn(process.platform === 'win32' ? 'npx.cmd' : 'npx', ['vite', 'preview', '--port', String(PORTA), '--strictPort', '--host', '127.0.0.1'], { stdio: 'ignore', shell: process.platform === 'win32' });
  await esperarServidor();
  navegador = await chromium.launch({ executablePath: process.env.PW_CHROMIUM || undefined, args: ['--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--no-sandbox'] });
});
after(async () => { await navegador?.close(); servidor?.kill(); });

/** Abre uma página já com os coletores de erro ligados. */
async function abrir(caminho, { largura = 1366, altura = 820, esquema = 'light' } = {}) {
  const pagina = await navegador.newPage({ viewport: { width: largura, height: altura }, colorScheme: esquema });
  pagina.setDefaultTimeout(15000); // o computador do GitHub é mais lento que o seu
  pagina.erros = [];
  pagina.on('pageerror', (e) => pagina.erros.push(`pageerror: ${e.message}`));
  pagina.on('console', (m) => { if (m.type() === 'error') pagina.erros.push(`console: ${m.text().slice(0, 160)}`); });
  await pagina.goto(`${URL}${caminho}`);
  await pagina.locator('nav[aria-label="Seções"]').waitFor({ timeout: 15000 });
  return pagina;
}
const semErros = (pagina, onde) => assert.deepEqual(pagina.erros, [], `${onde}: erros no navegador`);
const semRolagemLateral = async (pagina, onde) => assert.ok(await pagina.evaluate(() => document.documentElement.scrollWidth <= innerWidth), `${onde}: a tela ganhou rolagem lateral`);
const titulo = (pagina) => pagina.locator('h1').first();

test('professor: cada seção do menu lateral abre, marca a seção e não quebra a tela', async () => {
  const pagina = await abrir('#home');
  const nomes = await pagina.locator('nav[aria-label="Seções"] button').evaluateAll((bs) => bs.map((b) => b.textContent.trim()));
  assert.deepEqual(nomes, ['Home', 'Semana', 'Turmas', 'Horário', 'Lançar aula', 'Histórico', 'Relatórios', 'Configurações']);
  for (const nome of [...nomes].reverse().concat(nomes)) { // ida e volta: pega o defeito de remontar no clique
    const botao = pagina.locator('nav[aria-label="Seções"] button', { hasText: nome });
    await botao.click({ timeout: 12000 });
    await pagina.waitForTimeout(250);
    assert.equal(await botao.getAttribute('aria-current'), 'page', `${nome}: não ficou marcada`);
    if (nome !== 'Home') assert.equal((await titulo(pagina).textContent()).trim(), nome, `${nome}: título errado`);
    await semRolagemLateral(pagina, nome);
  }
  semErros(pagina, 'professor');
  await pagina.close();
});

test('coordenação: cada seção abre e a prévia do relatório aparece', async () => {
  const pagina = await abrir('?escola#visao');
  const nomes = await pagina.locator('nav[aria-label="Seções"] button').evaluateAll((bs) => bs.map((b) => b.textContent.trim()));
  assert.deepEqual(nomes, ['Visão geral', 'Professores', 'Turmas', 'Componentes', 'Frequência', 'Histórico', 'Direção', 'Relatórios', 'Configurações']);
  for (const nome of nomes) {
    await pagina.locator('nav[aria-label="Seções"] button', { hasText: nome }).click({ timeout: 12000 });
    await pagina.waitForTimeout(250);
    assert.equal((await titulo(pagina).textContent()).trim(), nome === 'Turmas' ? 'Turmas' : nome);
  }
  await pagina.locator('nav[aria-label="Seções"] button', { hasText: 'Relatórios' }).click();
  await pagina.getByRole('region', { name: 'Prévia do relatório' }).waitFor({ timeout: 12000 });
  await pagina.getByRole('button', { name: /Mensagens de cobrança/ }).click().catch(() => {}); // só existe na visão geral
  semErros(pagina, 'coordenação');
  await pagina.close();
});

test('botões do topo: busca, menu do Sincronizar, confirmação de Trocar de conta', async () => {
  const pagina = await abrir('#home');
  await pagina.keyboard.press('/');
  assert.equal(await pagina.evaluate(() => document.activeElement?.tagName), 'INPUT', 'a tecla / não focou a busca');
  await pagina.keyboard.press('Escape');
  await pagina.locator('button[aria-label="Mais opções de sincronização"]').click();
  assert.deepEqual(await pagina.getByRole('menuitem').allTextContents().then((l) => l.map((t) => t.replace(/Ctrl.*$/, '').trim())), ['Sincronizar tudo', 'Verificação rápida']);
  await pagina.keyboard.press('Escape');
  await pagina.locator('header [aria-label="Trocar de conta"]').click();
  const janela = pagina.getByRole('dialog');
  await janela.waitFor({ timeout: 12000 });
  assert.match(await janela.textContent(), /Sair do SGE/);
  await janela.getByRole('button', { name: 'Cancelar' }).click();
  await pagina.waitForTimeout(300);
  assert.equal(await pagina.getByRole('dialog').count(), 0, 'a janela de confirmação não fechou');
  semErros(pagina, 'topo');
  await pagina.close();
});

test('cartão de turma: painel de detalhes, menu do botão direito e "Lançar aula" com a turma', async () => {
  const pagina = await abrir('#turmas');
  const cartao = pagina.locator('main button[aria-label^="Turma 13.02"]').first();
  await cartao.click();
  await pagina.getByRole('dialog').waitFor({ timeout: 12000 });
  await pagina.keyboard.press('Escape');
  await cartao.click({ button: 'right' });
  assert.deepEqual(await pagina.getByRole('menuitem').allTextContents(), ['Ver detalhes', 'Abrir no SGE', 'Lançar aula', 'Copiar resumo']);
  await pagina.getByRole('menuitem', { name: 'Lançar aula' }).click();
  await pagina.waitForTimeout(500);
  assert.equal((await titulo(pagina).textContent()).trim(), 'Lançar aula');
  semErros(pagina, 'cartão');
  await pagina.close();
});

test('backup: criar, trocar e retirar a senha', async () => {
  const pagina = await abrir('?nuvem#configuracoes');
  await pagina.getByRole('button', { name: 'Conta e dados', exact: true }).click();
  await pagina.getByRole('button', { name: 'Criar senha' }).click();
  const janela = pagina.getByRole('dialog');
  const enviar = janela.getByRole('button', { name: 'Enviar com senha' });
  await janela.getByLabel('Senha (mín. 8 caracteres)').fill('segredo123');
  await janela.getByLabel('Repita a senha').fill('segredo124');
  await janela.getByText('As senhas não são iguais.').waitFor();
  assert.equal(await enviar.isDisabled(), true, 'aceitou senhas diferentes');
  await janela.getByLabel('Repita a senha').fill('segredo123');
  await enviar.click();
  await pagina.getByText('Backup enviado com senha.', { exact: false }).waitFor();
  assert.equal(await pagina.getByRole('dialog').count(), 0);
  await pagina.getByRole('button', { name: 'Trocar a senha' }).waitFor();
  await pagina.getByRole('button', { name: 'Retirar', exact: true }).click();
  await pagina.getByRole('dialog').getByRole('button', { name: 'Retirar a senha' }).click();
  await pagina.getByText('Backup enviado sem senha.').waitFor();
  await pagina.getByRole('button', { name: 'Criar senha' }).waitFor();
  semErros(pagina, 'senha do backup');
  await pagina.close();
});

test('backup: cópia com senha de outro computador pede a senha antes de voltar a enviar', async () => {
  const pagina = await abrir('?nuvem=parada#configuracoes');
  await pagina.getByRole('button', { name: 'Conta e dados', exact: true }).click();
  await pagina.getByText('O envio está parado').waitFor();
  await pagina.getByRole('button', { name: 'Restaurar', exact: true }).click();
  const janela = pagina.getByRole('dialog');
  await janela.getByLabel('Senha do backup').fill('errada');
  await pagina.keyboard.press('Enter');
  await janela.getByText('Senha incorreta', { exact: false }).waitFor();
  await janela.getByLabel('Senha do backup').fill('exemplo123');
  await pagina.keyboard.press('Enter');
  await pagina.getByText('Dados restaurados', { exact: false }).waitFor();
  assert.equal(await pagina.getByText('O envio está parado').count(), 0);
  semErros(pagina, 'cópia com senha');
  await pagina.close();
});

test('configurações: todas as categorias abrem; tema de cor e OLED aplicam na hora', async () => {
  const pagina = await abrir('#configuracoes');
  for (const categoria of ['Geral', 'Notificações', 'Aparência', 'Calendário escolar', 'Coordenação', 'Conta e dados', 'Sobre e ajuda']) {
    await pagina.getByRole('button', { name: categoria, exact: true }).click({ timeout: 12000 });
    await pagina.waitForTimeout(200);
  }
  await pagina.getByRole('button', { name: 'Aparência', exact: true }).click();
  for (const [id, rotulo] of [['oceano', 'Oceano'], ['floresta', 'Floresta'], ['porsol', 'Pôr do sol'], ['grafite', 'Grafite'], [null, 'Lavanda']]) {
    await pagina.getByRole('radio', { name: rotulo }).click();
    assert.equal(await pagina.evaluate(() => document.documentElement.getAttribute('data-paleta')), id, `${rotulo}: a paleta não mudou`);
  }
  await pagina.selectOption('select[aria-label="Tema"]', 'oled');
  assert.ok(await pagina.evaluate(() => document.documentElement.classList.contains('oled')), 'o OLED não aplicou');
  semErros(pagina, 'configurações');
  await pagina.close();
});

test('primeira abertura: boas-vindas com Entrar no SGE e o tutorial até o fim', async () => {
  const pagina = await navegador.newPage({ viewport: { width: 1366, height: 820 } });
  pagina.erros = []; pagina.on('pageerror', (e) => pagina.erros.push(e.message));
  await pagina.goto(`${URL}?novo`);
  await pagina.getByRole('button', { name: /Entrar no SGE/ }).waitFor({ timeout: 15000 });
  assert.match(await pagina.locator('main').textContent(), /nunca altera o SGE/);
  await pagina.getByRole('button', { name: 'Ver o tutorial' }).click();
  for (let i = 0; i < 5; i++) await pagina.getByRole('button', { name: /Próximo/ }).click();
  await pagina.getByRole('button', { name: /Começar|Concluir|Entendi|Pronto/ }).first().click();
  assert.deepEqual(pagina.erros, []);
  await pagina.close();
});

test('janela mínima (960 x 640): nada corta o título nem ganha rolagem lateral, nem com uma fonte mais larga', async () => {
  const pagina = await abrir('#home', { largura: 960, altura: 640 });
  // A fonte muda de sistema para sistema (no Linux de CI o título era maior e foi cortado): força uma bem larga.
  await pagina.addStyleTag({ content: 'html, body, button, input, select { font-family: "DejaVu Sans", "Verdana", sans-serif !important; }' });
  for (const nome of ['Semana', 'Turmas', 'Horário', 'Lançar aula', 'Histórico', 'Relatórios', 'Configurações']) {
    await pagina.locator('nav[aria-label="Seções"] button', { hasText: nome }).click();
    await pagina.waitForTimeout(250);
    const cortado = await pagina.evaluate(() => { const h = document.querySelector('h1'); return h.scrollWidth > h.clientWidth; });
    assert.equal(cortado, false, `${nome}: o título está cortado`);
    const barra = await pagina.evaluate(() => { const b = document.querySelector('header'); return [...b.children].some((c) => c.getBoundingClientRect().right > b.getBoundingClientRect().right + 1); });
    assert.equal(barra, false, `${nome}: algo da barra do topo passa da borda`);
    await semRolagemLateral(pagina, nome);
  }
  semErros(pagina, 'janela mínima');
  await pagina.close();
});

test('temas e aparências: o app abre sem erro e com texto legível em todas as combinações', async () => {
  for (const paleta of ['lavanda', 'oceano', 'floresta', 'porsol', 'grafite']) {
    for (const esquema of ['light', 'dark']) {
      const pagina = await abrir(`?paleta=${paleta}#home`, { esquema });
      const cor = await pagina.evaluate(() => getComputedStyle(document.querySelector('h1')).color);
      assert.notEqual(cor, await pagina.evaluate(() => getComputedStyle(document.body).backgroundColor), `${paleta}/${esquema}: título invisível`);
      semErros(pagina, `${paleta}/${esquema}`);
      await pagina.close();
    }
  }
});

test('reduzir transparência: o vidro e o fundo colorido viram cores lisas', async () => {
  const pagina = await navegador.newPage({ viewport: { width: 1366, height: 820 } });
  const cdp = await pagina.context().newCDPSession(pagina);
  await pagina.goto('about:blank'); // o ajuste de mídia vale a partir da próxima navegação
  await cdp.send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-reduced-transparency', value: 'reduce' }] });
  await pagina.goto(`${URL}#home`);
  await pagina.locator('.vidro-lateral').waitFor({ timeout: 15000 });
  const desfoque = await pagina.evaluate(() => getComputedStyle(document.querySelector('.vidro-lateral')).backdropFilter);
  assert.equal(desfoque, 'none', `o desfoque continuou ligado: ${desfoque}`);
  await pagina.close();
});

test('ajuda: aviso depois de atualizar, perguntas, atalhos, novidades e copiar o diagnóstico', async () => {
  const contexto = await navegador.newContext({ viewport: { width: 1366, height: 820 }, permissions: ['clipboard-read', 'clipboard-write'] });
  await contexto.addInitScript(() => { if (!sessionStorage.getItem('jaSemeou')) { localStorage.setItem('sgeVersaoVista', '2.0.0'); sessionStorage.setItem('jaSemeou', '1'); } });
  const pagina = await contexto.newPage();
  pagina.erros = []; pagina.on('pageerror', (e) => pagina.erros.push(e.message));
  await pagina.goto(`${URL}?versao=2.22.0#home`);
  await pagina.getByRole('button', { name: 'Ver novidades' }).click({ timeout: 15000 });
  const central = pagina.getByTestId('central-de-ajuda');
  await central.waitFor({ timeout: 12000 });
  assert.ok((await central.locator('details').count()) >= 8, 'faltam perguntas frequentes');
  await central.locator('details', { hasText: 'O app altera alguma coisa no SGE?' }).locator('summary').click();
  assert.match(await central.textContent(), /Só o "Enviar ao SGE"/);
  assert.match(await central.textContent(), /Ctrl\+Shift\+R/);
  assert.match(await central.textContent(), /Novidades desta versão/);
  await pagina.getByRole('button', { name: 'Copiar diagnóstico' }).click();
  await pagina.getByRole('button', { name: /Copiado/ }).waitFor({ timeout: 12000 });
  assert.match(await pagina.evaluate(() => navigator.clipboard.readText()), /SGE Diário/);
  await pagina.reload(); // já viu esta versão: o aviso não volta
  await pagina.locator('nav[aria-label="Seções"]').waitFor();
  assert.equal(await pagina.getByRole('button', { name: 'Ver novidades' }).count(), 0, 'o aviso de novidades voltou');
  assert.deepEqual(pagina.erros, []);
  await contexto.close();
});

test('lançar aula: copia o conteúdo guardado só para turma do mesmo componente e série', async () => {
  const pagina = await abrir('#lancar');
  await pagina.locator('nav[aria-label="Seções"] button', { hasText: 'Lançar aula' }).click();
  await pagina.getByText('4 dias seguidos sem vir').waitFor(); // aviso de faltas ao lado do estudante, na chamada
  await pagina.getByRole('button', { name: 'Copiar o conteúdo para outra turma' }).click();
  const grupo = pagina.getByRole('group', { name: 'Copiar o conteúdo para outra turma' });
  assert.deepEqual(await grupo.getByRole('checkbox').count(), 1); // a 23.01 é de outra série e outro componente
  assert.equal(await grupo.getByRole('button', { name: 'Copiar' }).isDisabled(), true);
  await grupo.getByRole('checkbox').check();
  assert.equal(await grupo.getByLabel('Dia da aula na 13.02').inputValue(), '2026-12-03');
  await grupo.getByRole('button', { name: 'Fechar' }).click();
  await semRolagemLateral(pagina, 'copiar conteúdo');
  semErros(pagina, 'copiar conteúdo');
  await pagina.close();
});

test('coordenação: muitas faltas, habilidades por área e escolha da área', async () => {
  const pagina = await abrir('?escola');
  const secao = (nome) => pagina.locator('nav[aria-label="Seções"] button', { hasText: nome }).click();
  await secao('Frequência');
  await pagina.getByRole('heading', { name: 'Muitas faltas' }).waitFor();
  assert.match(await pagina.getByRole('region', { name: 'Muitas faltas' }).textContent(), /Sem vir agora \(1\).*Para acompanhar \(2\)/s);
  await secao('Componentes');
  await pagina.getByRole('button', { name: /Habilidades por área/ }).click();
  await pagina.getByText('EM13CNT202').waitFor();
  await semRolagemLateral(pagina, 'habilidades por área');
  await secao('Configurações');
  await pagina.getByRole('button', { name: 'Coordenação' }).first().click();
  await pagina.getByLabel('Área que você coordena').selectOption('Ciências da Natureza');
  semErros(pagina, 'coordenação por área');
  await pagina.close();
});
