'use strict';
/** Janela principal ("vitrine"), janela de login do SGE e menu do Mac. */
const path = require('node:path');
const { app, BrowserWindow, shell, screen, nativeTheme } = require('electron');
const { SGE, PARTICAO } = require('../sge/constantes');
const { naTelaDeLogin } = require('../sge/janelaOculta');
const plataforma = require('../plataforma');
const { estado, enviar } = require('./estado');

const { icone } = plataforma;
const DEV_URL = process.env.VITE_DEV_SERVER_URL; // definido pelo script "dev"
const iniciouOculto = process.argv.includes('--oculto'); // aberto junto com o sistema

// ---------- Vitrine (janela visível) ----------
function criarVitrine(config) {
  // Linux (Wayland/XWayland): o pedido de maximizar logo ao abrir às vezes é ignorado pelo gerenciador de janelas.
  // Por isso a janela já nasce do tamanho da área útil da tela e o maximize vem depois que ela aparece.
  const area = plataforma.ehLinux && config.abrirMaximizado ? screen.getPrimaryDisplay().workArea : null;
  estado.vitrine = new BrowserWindow({
    icon: icone,
    ...(area ? { x: area.x, y: area.y, width: area.width, height: area.height } : { width: 1280, height: 820 }),
    minWidth: 960, minHeight: 640,
    title: 'SGE Diário',
    // Mac: barra de título integrada; os botões de janela ficam sobre o app (a tela reserva o espaço e a área de arrasto).
    ...(process.platform === 'darwin' ? { titleBarStyle: 'hiddenInset', trafficLightPosition: { x: 18, y: 20 } } : {}),
    backgroundColor: nativeTheme.shouldUseDarkColors ? '#17171b' : '#eef0fb',
    show: false,
    webPreferences: {
      preload: path.join(__dirname, '..', 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
    },
  });
  const vitrine = estado.vitrine;
  vitrine.once('ready-to-show', () => {
    // No Windows, maximizar antes de mostrar evita o "pulo" de tamanho. No Linux (X11/Wayland),
    // maximize() numa janela escondida é ignorado: lá maximiza na primeira vez que a janela aparece.
    if (config.abrirMaximizado && !plataforma.ehLinux) vitrine.maximize();
    if (config.abrirMaximizado && plataforma.ehLinux) vitrine.once('show', () => setTimeout(() => vitrine?.isDestroyed() || vitrine.maximize(), 150));
    if (!(iniciouOculto && estado.bandeja)) vitrine.show();
  });
  // Fechar a janela mantém o app na bandeja (ao lado do relógio), lendo e avisando. Sair pelo menu da bandeja.
  vitrine.on('close', (e) => {
    if (!estado.saindo && estado.configAtual?.fecharNaBandeja && estado.bandeja) { e.preventDefault(); vitrine.hide(); }
  });
  vitrine.webContents.setWindowOpenHandler(({ url }) => {
    if (url.startsWith('https://')) shell.openExternal(url);
    return { action: 'deny' };
  });
  vitrine.webContents.on('will-navigate', (e, url) => {
    if (DEV_URL && url.startsWith(DEV_URL)) return;
    e.preventDefault();
  });
  if (DEV_URL) vitrine.loadURL(DEV_URL);
  else vitrine.loadFile(path.join(__dirname, '..', '..', 'dist', 'index.html'));
  vitrine.on('closed', () => { estado.vitrine = null; app.quit(); }); // as janelas ocultas do motor não podem manter o app vivo
}

/** Mostra a janela principal (criando de novo se ela tinha sido fechada). */
function mostrarVitrine() {
  if (!estado.vitrine) { criarVitrine(estado.configAtual ?? {}); return; }
  if (estado.vitrine.isMinimized()) estado.vitrine.restore();
  estado.vitrine.show(); estado.vitrine.focus();
}

// ---------- Login (janela visível do SGE, só quando necessário) ----------
function abrirLogin(aoSincronizar) {
  if (estado.janelaLogin && !estado.janelaLogin.isDestroyed()) { estado.janelaLogin.focus(); return Promise.resolve(); }
  return new Promise((resolve) => {
    estado.janelaLogin = new BrowserWindow({
      icon: icone, parent: estado.vitrine ?? undefined, modal: false,
      width: 1100, height: 780, title: 'Entrar no SGE',
      webPreferences: { partition: PARTICAO, contextIsolation: true, nodeIntegration: false, sandbox: true },
    });
    const janelaLogin = estado.janelaLogin;
    const wc = janelaLogin.webContents;
    wc.setWindowOpenHandler(() => ({ action: 'deny' }));
    wc.on('will-navigate', (e, url) => { if (!url.startsWith(SGE)) e.preventDefault(); });
    // Assim que o SGE sair da tela de login, a sessão está pronta: fecha e sincroniza.
    const conferir = (_e, url) => {
      if (url.startsWith(SGE) && !naTelaDeLogin(url)) {
        estado.janelaLogin?.close();
        enviar('sge:sessao', { logado: true });
        aoSincronizar();
      }
    };
    wc.on('did-navigate', conferir);
    wc.on('did-navigate-in-page', conferir);
    janelaLogin.on('closed', () => { estado.janelaLogin = null; resolve(); });
    janelaLogin.loadURL(SGE + '/Acesso/Entrar').catch(() => {
      enviar('sge:erro', { mensagem: 'Não foi possível abrir o SGE. Confira a conexão.' });
      estado.janelaLogin?.close();
    });
  });
}

/** Atalho escolhido no menu do Mac: a tela decide o que fazer (abrir Ajustes, sincronizar). */
const atalho = (acao) => () => { mostrarVitrine(); enviar('app:atalho', acao); };
function menuDoMac() {
  return [
    { label: app.name, submenu: [
      { role: 'about', label: 'Sobre o SGE Diário' },
      { type: 'separator' },
      { label: 'Ajustes…', accelerator: 'Command+,', click: atalho('configuracoes') },
      { type: 'separator' },
      { role: 'hide', label: 'Ocultar SGE Diário' }, { role: 'hideOthers', label: 'Ocultar Outros' }, { role: 'unhide', label: 'Mostrar Tudo' },
      { type: 'separator' },
      { role: 'quit', label: 'Encerrar SGE Diário' },
    ] },
    { role: 'editMenu', label: 'Editar' },
    { label: 'Diário', submenu: [
      { label: 'Sincronizar agora', accelerator: 'Command+R', click: atalho('sincronizar') },
      { label: 'Verificação rápida', accelerator: 'Shift+Command+R', click: atalho('rapida') },
      { type: 'separator' },
      { label: 'Buscar…', accelerator: 'Command+K', click: atalho('buscar') },
      { type: 'separator' },
      { label: 'Fazer Diário no SGE', accelerator: 'Shift+Command+O', click: atalho('abrirSge') },
      { label: 'Trocar de Conta…', click: atalho('sair') },
    ] },
    { label: 'Visualizar', submenu: [
      { role: 'resetZoom', label: 'Tamanho Real' }, { role: 'zoomIn', label: 'Aumentar' }, { role: 'zoomOut', label: 'Reduzir' },
      { type: 'separator' },
      { role: 'togglefullscreen', label: 'Tela Cheia' },
    ] },
    { role: 'windowMenu', label: 'Janela' },
  ];
}

module.exports = { criarVitrine, mostrarVitrine, abrirLogin, menuDoMac };
