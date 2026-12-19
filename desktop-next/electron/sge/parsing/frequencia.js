'use strict';
/** Frequência, estudantes do Diário de Classe e situação dos planos. */
const cheerio = require('cheerio');
const { normalizar, dataIso } = require('./base');

/** Dias com frequência não concluída (filtro oficial do SGE), dentro da janela. */
/** Estudantes do Diário de Classe (#gridFrequencia), na ordem do SGE. `id` é o AlunoTurmaId da Frequência Diária. */
function alunos(html) {
  if (!String(html || '').trim()) return [];
  const $ = cheerio.load(html);
  const vistos = new Set();
  const r = [];
  $('#gridFrequencia tbody tr').each((_, tr) => {
    const c = $(tr).find('td.cellFrequencia[data-alunoturmaid]').first();
    const id = (c.attr('data-alunoturmaid') || '').trim();
    if (!id || vistos.has(id)) return;
    const bruto = (c.attr('data-aluno') || '').trim();
    const nome = /\p{L}/u.test(bruto) ? bruto : (c.attr('title') || '').split(' - ').slice(1).join(' - ').trim();
    if (!nome) return;
    vistos.add(id);
    const situacao = $(tr).find('td.statusaluno').text().trim();
    const numero = $(tr).find('td:not(.cellFrequencia)').toArray().map((td) => $(td).text().trim()).find((t) => /^\d{1,3}$/.test(t));
    r.push({ id, numero: numero ?? '', nome, cursando: !situacao || /cursando/i.test(situacao) });
  });
  return r.map((a, i) => (a.numero ? a : { ...a, numero: String(i + 1) }));
}

function frequencia(html, ate, desde = null) {
  const $ = cheerio.load(html);
  const tabela = $('#gridFrequencia');
  if (!tabela.length) throw new Error('Grade de frequência ausente');
  const datas = new Set();
  tabela.find('thead .cabecalhoMes').each((_, el) => {
    const d = dataIso($(el).attr('title') || '');
    if (d <= ate && (!desde || d >= desde)) datas.add(d);
  });
  // Dia cuja única célula vazia é de estudante que não está "Cursando" (transferido): não é pendência do professor.
  const vazias = new Map(); let comDia = false;
  tabela.find('tbody tr').each((_, tr) => {
    const situacao = $(tr).find('td.statusaluno').text().trim();
    const cursando = !situacao || /cursando/i.test(situacao);
    $(tr).find('td.cellFrequencia').each((__, c) => {
      let d; try { d = dataIso($(c).attr('data-dia') || ''); } catch { return; }
      comDia = true;
      if ($(c).find('font').text().trim()) return;
      const v = vazias.get(d) ?? { cursando: 0, outros: 0 };
      if (cursando) v.cursando++; else v.outros++;
      vazias.set(d, v);
    });
  });
  if (comDia) for (const [d, v] of vazias) if (v.cursando === 0 && v.outros > 0) datas.delete(d);
  return [...datas].sort();
}

const SITUACOES = ['não enviado', 'aguardando avaliação', 'aprovado', 'reprovado'];
/** Planos/PEI existentes: pendentes = Não Enviado + Reprovado. */
function planos(html) {
  const $ = cheerio.load(html);
  const tabela = $('#tabela_planejamentos');
  if (!tabela.length) throw new Error('Grade de planos ausente');
  const i = tabela.find('thead th').toArray().findIndex((th) => normalizar($(th).text()) === 'situação');
  if (i < 0) throw new Error('Coluna Situação ausente');
  const situacoes = tabela.find('tbody tr').toArray()
    .map((tr) => $(tr).find('td').eq(i)).filter((td) => td.length).map((td) => normalizar(td.text()));
  if (!situacoes.every((s) => SITUACOES.includes(s))) throw new Error('Situação desconhecida');
  return {
    total: situacoes.length,
    pendentes: situacoes.filter((s) => s === 'não enviado' || s === 'reprovado').length,
    aguardando: situacoes.filter((s) => s === 'aguardando avaliação').length,
    aprovados: situacoes.filter((s) => s === 'aprovado').length,
  };
}

module.exports = { alunos, frequencia, planos };
