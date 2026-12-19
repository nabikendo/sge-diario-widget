'use strict';
/** Estado compartilhado do processo principal: janelas abertas, bandeja, último painel lido e tema. */

const estado = {
  vitrine: null,
  janelaLogin: null,
  ultimoPainel: null,
  bandeja: null,
  configAtual: null,
  saindo: false, // true só quando a pessoa escolheu Sair (senão fechar a janela esconde o app na bandeja)
  ultimaCoord: null,
  logadoNaJanela: false,
};

/** Envia um evento para a janela visível (vitrine), se ela ainda existir. */
const enviar = (canal, dados) => {
  if (estado.vitrine && !estado.vitrine.isDestroyed()) estado.vitrine.webContents.send(canal, dados);
};

const TEMAS = { sistema: 'system', claro: 'light', escuro: 'dark', oled: 'dark' };

module.exports = { estado, enviar, TEMAS };
