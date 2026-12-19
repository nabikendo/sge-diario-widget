'use strict';
/** Períodos de planejamento, bimestres e código de periodicidade no formulário do SGE. */
const cheerio = require('cheerio');
const { normalizarSge, isoDe } = require('./base');

const MESES = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro', 'novembro', 'dezembro'];
const ABREV = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];
const mesIso = (ano, mes) => `${ano}-${String(mes).padStart(2, '0')}`;

const ORDINAIS = { primeiro: 1, segundo: 2, terceiro: 3, quarto: 4, i: 1, ii: 2, iii: 3, iv: 4 };
/** "1º Bimestre", "Bimestre 1", "II Bim." → 1..4 (ou null). */
function numeroBimestre(descricao) {
  const antes = /(?<![\p{L}\d])(\d|primeiro|segundo|terceiro|quarto|iv|iii|ii|i)\s*[º°ªo]?\s*[-.]?\s*(?:bimestre|bim)(?![\p{L}])/iu;
  const depois = /(?<![\p{L}])(?:bimestre|bim)\.?\s*[-:nº°.]*\s*(\d|primeiro|segundo|terceiro|quarto|iv|iii|ii|i)(?![\p{L}\d])/iu;
  const bruto = (antes.exec(descricao) ?? depois.exec(descricao))?.[1]?.toLowerCase();
  if (!bruto) return null;
  const n = Number(bruto) || ORDINAIS[bruto];
  return n >= 1 && n <= 4 ? n : null;
}


function mesInteiro(ano, mes) {
  if (!(mes >= 1 && mes <= 12)) return null;
  return { inicio: isoDe(new Date(Date.UTC(ano, mes - 1, 1))), fim: isoDe(new Date(Date.UTC(ano, mes, 0))) };
}

/** Janela de datas de um período de planejamento; null quando o formato não é reconhecido (nunca estima). */
function janelaOuNull(descricao, codigo, ano) {
  const texto = descricao.trim().toLowerCase();
  const anoTexto = Number(/\b(20\d{2})\b/.exec(texto)?.[1]) || null;
  let mes = MESES.findIndex((m) => texto.startsWith(m)) + 1;
  if (!mes) mes = ABREV.findIndex((m) => texto.startsWith(m)) + 1;
  if (mes) return mesInteiro(anoTexto ?? ano, mes);
  const semana = /(\d{1,2})\s*[ªº°a]?\s*semana(?:\s+de)?\s*(20\d{2})?/.exec(texto);
  if (semana) {
    // Semana ISO 8601 (segunda a domingo). 28/12 está sempre na última semana ISO do ano.
    const numero = Number(semana[1]);
    const a = Number(semana[2]) || anoTexto || ano;
    const jan4 = new Date(Date.UTC(a, 0, 4));
    const segunda1 = new Date(jan4.getTime() - ((jan4.getUTCDay() + 6) % 7) * 86_400_000);
    const ultimaSemana = Math.floor((Date.UTC(a, 11, 28) - segunda1.getTime()) / (7 * 86_400_000)) + 1;
    if (numero < 1 || numero > ultimaSemana) return null;
    const ini = new Date(segunda1.getTime() + (numero - 1) * 7 * 86_400_000);
    return { inicio: isoDe(ini), fim: isoDe(new Date(ini.getTime() + 6 * 86_400_000)) };
  }
  const sem = /(1|2|primeiro|segundo)\s*[º°o]?\s*semestre/.exec(texto);
  if (sem) return ['1', 'primeiro'].includes(sem[1]) ? { inicio: `${ano}-01-01`, fim: `${ano}-06-30` } : { inicio: `${ano}-07-01`, fim: `${ano}-12-31` };
  const completas = [...descricao.matchAll(/(\d{2})\/(\d{2})\/(\d{4})/g)].map((m) => `${m[3]}-${m[2]}-${m[1]}`);
  if (completas.length >= 2) return completas[0] <= completas[1] ? { inicio: completas[0], fim: completas[1] } : { inicio: completas[1], fim: completas[0] };
  if (!completas.length) {
    let m;
    if ((m = /\b(\d{1,2})\/(20\d{2})\b/.exec(descricao))) return mesInteiro(Number(m[2]), Number(m[1]));
    if ((m = /\b(20\d{2})-(\d{2})\b/.exec(descricao))) return mesInteiro(Number(m[1]), Number(m[2]));
    if ((m = /^(20\d{2})(0[1-9]|1[0-2])$/.exec(String(codigo).trim()))) return mesInteiro(Number(m[1]), Number(m[2]));
    const curtas = [...descricao.matchAll(/\b(\d{1,2})\/(\d{1,2})\b/g)];
    if (curtas.length === 2) {
      const a = isoDe(new Date(Date.UTC(ano, Number(curtas[0][2]) - 1, Number(curtas[0][1]))));
      let b = new Date(Date.UTC(ano, Number(curtas[1][2]) - 1, Number(curtas[1][1])));
      if (isoDe(b) < a) b = new Date(Date.UTC(ano + 1, b.getUTCMonth(), b.getUTCDate()));
      return { inicio: a, fim: isoDe(b) };
    }
  }
  return null;
}

/**
 * Código de uma periodicidade ("bimestral", "semestral"…) no seletor do formulário de planejamento (quando o professor
 * ainda não a definiu, o SGE mostra o seletor). Null se o seletor ou a opção não estiverem na página.
 */
function codigoPeriodicidade(html, nome = 'bimestral') {
  const $ = cheerio.load(String(html || ''));
  const raiz = normalizarSge(nome).toLowerCase().slice(0, 7); // "bimestr", "semestr", "trimest"…
  const op = $('select[id*="Periodicidade" i] option, select[name*="Periodicidade" i] option').toArray()
    .map((o) => $(o)).find((o) => normalizarSge(o.text()).toLowerCase().includes(raiz) && (o.attr('value') || '').trim());
  return op ? op.attr('value').trim() : null;
}
const codigoBimestral = (html) => codigoPeriodicidade(html, 'bimestral');

module.exports = { MESES, mesIso, numeroBimestre, janelaOuNull, codigoPeriodicidade, codigoBimestral };
