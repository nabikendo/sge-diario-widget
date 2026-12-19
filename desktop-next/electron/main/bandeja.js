'use strict';
/** Bandeja (ícone ao lado do relógio), contador de pendências e notificações do sistema. */
const { app, Menu, Tray, Notification, nativeImage } = require('electron');
const avisos = require('../avisos');
const { gerarBitmap, gerarModeloMac } = require('../iconeContador');
const { icone } = require('../plataforma');
const { estado } = require('./estado');
const { mostrarVitrine } = require('./janelas');

const noMac = process.platform === 'darwin';

/** Mac: ícone modelo (monocromático) na barra de menus, com o número em texto ao lado. */
function iconeModeloMac() {
  const img = nativeImage.createFromBitmap(gerarModeloMac(32), { width: 32, height: 32, scaleFactor: 2 });
  img.setTemplateImage(true);
  return img;
}

function criarBandeja(aoSincronizar) {
  estado.bandeja = new Tray(noMac ? iconeModeloMac() : nativeImage.createFromBitmap(gerarBitmap(0, 32), { width: 32, height: 32, scaleFactor: 2 }));
  estado.bandeja.setToolTip('SGE Diário');
  estado.bandeja.on('click', mostrarVitrine);
  estado.bandeja.setContextMenu(Menu.buildFromTemplate([
    { label: 'Abrir SGE Diário', click: mostrarVitrine },
    { label: 'Sincronizar agora', click: () => { mostrarVitrine(); aoSincronizar({ manual: true }); } },
    { label: 'Verificação rápida', click: () => { mostrarVitrine(); aoSincronizar({ manual: true, rapido: true }); } },
    { type: 'separator' },
    { label: 'Sair', click: () => { estado.saindo = true; app.quit(); } },
  ]));
}

/** Número de pendências no ícone da bandeja e na barra de tarefas. */
function atualizarContador(n, rotulo) {
  const img = (t, f) => nativeImage.createFromBitmap(gerarBitmap(n, t), { width: t, height: t, scaleFactor: f });
  if (noMac) estado.bandeja?.setTitle(n > 0 ? ` ${n > 99 ? '99+' : n}` : '', { fontType: 'monospacedDigit' });
  else estado.bandeja?.setImage(img(32, 2));
  if (noMac) app.dock?.setBadge(n > 0 ? String(n > 99 ? '99+' : n) : '');
  estado.bandeja?.setToolTip(`SGE Diário · ${rotulo}`);
  if (process.platform === 'win32' && estado.vitrine && !estado.vitrine.isDestroyed()) estado.vitrine.setOverlayIcon(n > 0 ? img(16, 1) : null, rotulo);
}

function contadorDoProfessor(painel) {
  const n = avisos.totalPainel(painel);
  atualizarContador(n, n ? `${n} ${n === 1 ? 'pendência' : 'pendências'}` : 'tudo em dia');
}

async function contadorDaEscola(coord) {
  const { visaoPeriodo } = await import('../escolaVisao.mjs');
  const n = (visaoPeriodo(coord, 'bimestre')?.professores ?? []).reduce((s, p) => s + p.total, 0);
  atualizarContador(n, n ? `${n} pendências na escola` : 'escola em dia');
}

function notificar({ titulo, corpo }) {
  if (!Notification.isSupported()) return;
  const n = new Notification({ title: titulo, body: corpo, icon: icone });
  n.on('click', mostrarVitrine);
  n.show();
}

module.exports = { criarBandeja, atualizarContador, contadorDoProfessor, contadorDaEscola, notificar };
