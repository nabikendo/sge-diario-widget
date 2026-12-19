'use strict';
/** Funções básicas de texto, datas e respostas do SGE usadas pelos demais módulos de parsing. */

const normalizar = (x = '') => x.replace(/\u00a0/g, ' ').trim().replace(/\s+/g, ' ').toLowerCase();
/** Como `normalizarSge` do Android: também tira acentos. */
const normalizarSge = (x = '') => normalizar(x.normalize('NFD').replace(/\p{M}+/gu, ''));
const chaveVinculo = (turmaId, componente) => `${turmaId}|${normalizarSge(componente)}`;

/** "dd/mm/aaaa" em qualquer lugar do texto → "aaaa-mm-dd". */
function dataIso(texto = '') {
  const m = /(\d{2})\/(\d{2})\/(\d{4})/.exec(texto);
  if (!m) throw new Error('Data ausente');
  return `${m[3]}-${m[2]}-${m[1]}`;
}
const paraBr = (iso) => iso.split('-').reverse().join('/');
const hojeIso = (agora = new Date()) =>
  `${agora.getFullYear()}-${String(agora.getMonth() + 1).padStart(2, '0')}-${String(agora.getDate()).padStart(2, '0')}`;

/** Algumas instalações embrulham o fragmento em JSON ({html} ou {data}). */
function htmlDaResposta(resposta) {
  try {
    const j = JSON.parse(resposta);
    return (j.html && String(j.html)) || (j.data && String(j.data)) || resposta;
  } catch { return resposta; }
}

const isoDe = (d) => `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}-${String(d.getUTCDate()).padStart(2, '0')}`;

module.exports = { normalizar, normalizarSge, chaveVinculo, dataIso, paraBr, hojeIso, htmlDaResposta, isoDe };
