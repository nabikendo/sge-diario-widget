'use strict';
/** Conteúdo Aplicado, atividades, habilidades e pendências da coordenação. */
const cheerio = require('cheerio');
const { normalizar, normalizarSge, dataIso, hojeIso } = require('./base');
const { MESES, mesIso } = require('./periodos');

/**
 * Mapa de Conteúdo Aplicado: dia vermelho com aula da disciplina sem ícone de editar = conteúdo pendente.
 * Porta direta de `SgeParsing.conteudos`.
 * @returns {{quantidade:number, pendentes:string[], registradas:string[], ate:string}}
 */
/** Linha do mapa com o botão "Adicionar" do SGE: aula sem conteúdo registrado. */
const semConteudo = ($, tr) => $(tr).find('i.fa-plus-circle, i.fa-plus, [onclick*="AdicionarViaMapa"], button[title="Adicionar"]').length > 0;
/** Linha do mapa de aula com conteúdo (botão Visualizar/Editar, mesmo sem permissão de editar). */
const comConteudo = ($, tr) => !semConteudo($, tr)
  && $(tr).find('i.fa-edit, i.fa-eye, i.fa-search, [onclick*="carregarPaginaEditarConteudo"], [onclick*="Visualizar"]').length > 0;

/** Aba "Listagem de Registros": quantos conteúdos registrados por "AAAA-MM-DD|componente normalizado". */
function registrosPorDia($) {
  const r = new Map();
  $('table tbody tr').each((_, tr) => {
    if (!$(tr).find('b.td-situacao').length) return;
    const m = /(\d{2})\/(\d{2})\/(\d{4})/.exec($(tr).find('td').first().text());
    const c = /componente curricular:\s*(.+?)\s*(objeto|unidade|habilidade|situacao|$)/.exec(normalizarSge($(tr).text()));
    if (!m || !c) return;
    const k = `${m[3]}-${m[2]}-${m[1]}|${c[1].trim()}`;
    r.set(k, (r.get(k) ?? 0) + 1);
  });
  return r;
}

/**
 * Aula pendente? 1) botão Adicionar (+) = sim; 2) botão Visualizar/Editar = não; 3) linha sem botão (o login não pode
 * lançar nem editar): a i-ésima aula do componente no dia está pendente se a Listagem tem menos de i+1 registros dele.
 */
function pendente(p$, tr, i, data, disciplina, regs) {
  if (semConteudo(p$, tr)) return true;
  if (comConteudo(p$, tr)) return false;
  return (regs.get(`${data}|${normalizarSge(disciplina)}`) ?? 0) <= i;
}

/**
 * Rótulo do campo no registro da Listagem: "ATIVIDADES/OBSERVAÇÕES:" nos componentes comuns e "DESCRIÇÃO:" nos
 * Projetos Integradores (que têm "TIPO:" e "DESCRIÇÃO:" no lugar), com ou sem acento.
 */
const ROTULO_ATIVIDADES = /(?:atividades\s*\/\s*observa\S*es|descri\S{1,2}o)\s*:/i;
/** Mínimo de letras para o campo Atividades/Observações contar como preenchido ("." ou "ok" contam como vazio). */
const MIN_LETRAS_ATIVIDADES = 4;

/**
 * Registros da Listagem do Conteúdo Aplicado com o campo Atividades/Observações vazio (menos de 4 letras).
 * Devolve [{ data: 'aaaa-mm-dd', disciplina }] um por registro, de todos os componentes da página.
 */
function atividadesVazias(html) {
  const $ = typeof html === 'string' ? cheerio.load(html) : html;
  const lista = [];
  $('table tbody tr').each((_, tr) => {
    if (!$(tr).find('b.td-situacao').length) return;
    const m = /(\d{2})\/(\d{2})\/(\d{4})/.exec($(tr).attr('data-dataaula') || $(tr).find('td').first().text());
    const c = /componente curricular:\s*(.+?)\s*(objeto|unidade|habilidade|atividade|situacao|$)/.exec(normalizarSge($(tr).text()));
    if (!m || !c) return;
    const bloco = $(tr).find('.aumentatd').text() || $(tr).find('td').eq(1).text();
    const r = ROTULO_ATIVIDADES.exec(bloco);
    // Sem o rótulo: se o registro tem o formato comum (Habilidades / Objeto de conhecimento), o SGE pode ter omitido o
    // campo por estar vazio, e conta como vazio. Em outro formato (ex.: Projeto Integrador, com "TIPO:"), não dá para
    // saber, e não conta.
    if (!r && (/\btipo\s*:/i.test(bloco) || !/(habilidades?|objetos? de conhecimento)\s*:/i.test(bloco))) return;
    const texto = r ? bloco.slice(r.index + r[0].length) : '';
    if ((texto.match(/\p{L}/gu) ?? []).length >= MIN_LETRAS_ATIVIDADES) return;
    lista.push({ data: `${m[3]}-${m[2]}-${m[1]}`, disciplina: c[1].trim() });
  });
  return lista;
}

/** Datas (sem repetir) das aulas do componente com Atividades/Observações vazio, dentro da janela. */
function atividadesDoComponente(html, disciplina, desde = '0000-01-01', ate = hojeIso()) {
  const alvo = normalizarSge(disciplina);
  return [...new Set(atividadesVazias(html).filter((a) => a.disciplina === alvo && a.data >= desde && a.data <= ate).map((a) => a.data))].sort();
}

/** Código de habilidade da BNCC (ou do DCT-TO): EM13MAT313, EF06MA01, EM13LGG101... */
const RE_HABILIDADE = /\b([A-Z]{2}\d{2}[A-Z]{2,4}\d{2,3}[A-Z]?)\b/g;
const codigosDeHabilidade = (texto = '') => [...new Set([...String(texto).matchAll(RE_HABILIDADE)].map((m) => m[1]))];

/**
 * Habilidades marcadas num plano (tela /PlanejamentoTurma/Editar). O SGE não marca as opções como "selected":
 * a página traz `selecioneItens("ItemDoAgrupador_N", ["2282", ...])`, e os números são os valores das opções.
 * Vale o agrupador "Habilidades"; sem ele, qualquer agrupador cujas opções tenham código de habilidade.
 * Devolve { codigos: [...], periodo: 'descrição do período' } ou codigos vazio quando nada foi marcado/lido.
 */
function habilidadesDoPlano(html) {
  const $ = cheerio.load(html);
  const marcados = new Map();
  for (const m of html.matchAll(/selecioneItens\(\s*["']([^"']+)["']\s*,\s*\[([^\]]*)\]/g)) {
    marcados.set(m[1], [...m[2].matchAll(/["']?(\d+)["']?/g)].map((x) => x[1]));
  }
  const selects = $('select[id^="ItemDoAgrupador_"]').toArray();
  const deHabilidade = selects.filter((el) => /habilidade/i.test($(el).attr('data-agrupador-descricao') || ''));
  const alvo = deHabilidade.length ? deHabilidade : selects.filter((el) => $(el).find('option').toArray().some((o) => codigosDeHabilidade($(o).text()).length));
  const codigos = new Set();
  for (const el of alvo) {
    const ids = new Set(marcados.get($(el).attr('id')) ?? []);
    $(el).find('option').each((_, o) => {
      if (ids.has($(o).attr('value')) || $(o).is('[selected]')) codigosDeHabilidade($(o).text()).forEach((c) => codigos.add(c));
    });
  }
  return { codigos: [...codigos].sort(), periodo: ($('#PeriodoDescricao').attr('value') || '').trim() };
}

/** Registros do Conteúdo Aplicado do componente com as habilidades usadas: [{ data, codigos }], dentro da janela. */
function habilidadesDosRegistros(html, disciplina, desde = '0000-01-01', ate = hojeIso()) {
  const $ = cheerio.load(html);
  const alvo = normalizarSge(disciplina);
  const lista = [];
  $('table tbody tr').each((_, tr) => {
    if (!$(tr).find('b.td-situacao').length) return;
    const m = /(\d{2})\/(\d{2})\/(\d{4})/.exec($(tr).attr('data-dataaula') || $(tr).find('td').first().text());
    const c = /componente curricular:\s*(.+?)\s*(objeto|unidade|habilidade|atividade|situacao|$)/.exec(normalizarSge($(tr).text()));
    if (!m || !c || c[1].trim() !== alvo) return;
    const data = `${m[3]}-${m[2]}-${m[1]}`;
    if (data < desde || data > ate) return;
    const bloco = $(tr).find('.aumentatd').text() || $(tr).find('td').eq(1).text();
    const ate2 = bloco.search(/objeto de conhecimento\s*:/i); // só o trecho das habilidades (os objetos não têm código)
    const codigos = codigosDeHabilidade(ate2 > 0 ? bloco.slice(0, ate2) : bloco);
    if (codigos.length) lista.push({ data, codigos });
  });
  return lista.sort((a, b) => a.data.localeCompare(b.data));
}

/**
 * Conteúdos cuja habilidade não está no plano de aula do mesmo período. `planos` = [{ inicio, fim, codigos }].
 * Aula sem plano no período não entra (a falta do plano já é outra pendência); plano sem habilidade lida também não.
 * Devolve { fora: [{ data, codigos }], conferidos }.
 */
function confrontarHabilidades(registros, planos) {
  const fora = []; let conferidos = 0;
  for (const r of registros) {
    const doPeriodo = planos.filter((p) => r.data >= p.inicio && r.data <= p.fim && p.codigos.length);
    if (!doPeriodo.length) continue;
    conferidos++;
    const doPlano = new Set(doPeriodo.flatMap((p) => p.codigos));
    const faltam = r.codigos.filter((c) => !doPlano.has(c));
    if (faltam.length) fora.push({ data: r.data, codigos: faltam });
  }
  return { fora, conferidos };
}

function conteudos(html, disciplina, hoje = hojeIso(), janela = null) {
  const ate = janela && janela.fim < hoje ? janela.fim : hoje;
  const desde = janela?.inicio ?? '0000-01-01';
  const $ = cheerio.load(html);
  if (!$('.calendario .semana').length) throw new Error('Calendário ausente');
  const regs = registrosPorDia($);
  const mesmaDisciplina = (linha$, linha) => linha$(linha).find('td').first().text().trim().toLowerCase() === disciplina.toLowerCase();
  const tituloDia = (el) => $(el).attr('data-original-title') || $(el).attr('title') || '';

  const pendentes = new Set();
  $('.calendario .semana .vermelho').each((_, dia) => {
    const d = dataIso(tituloDia(dia));
    const popup = cheerio.load($(dia).attr('data-content') || '');
    if (!popup('tr td:first-child').length) throw new Error('Componente ausente no detalhe');
    const linhas = popup('tr').toArray().filter((tr) => mesmaDisciplina(popup, tr));
    if (d > ate || d < desde || !linhas.length) return;
    // Só o botão "Adicionar" (+) do SGE marca aula sem conteúdo (antes: qualquer linha sem o ícone de editar,
    // o que contava como pendente a aula já registrada quando o login só pode visualizar).
    if (linhas.some((tr, i) => pendente(popup, tr, i, d, disciplina, regs))) pendentes.add(d);
  });

  const registradas = new Set();
  $('.calendario .semana [data-content]').each((_, dia) => {
    let d; try { d = dataIso(tituloDia(dia)); } catch { return; }
    if (d < desde || d > ate) return;
    const popup = cheerio.load($(dia).attr('data-content') || '');
    if (popup('tr').toArray().some((tr) => mesmaDisciplina(popup, tr) && comConteudo(popup, tr))) registradas.add(d);
  });

  return { quantidade: pendentes.size, pendentes: [...pendentes].sort(), registradas: [...registradas].sort(), ate, atividades: atividadesDoComponente(html, disciplina, desde, ate), atividadesAno: atividadesDoComponente(html, disciplina, '0000-01-01', hoje) };
}

/** Meses do calendário de Conteúdo Aplicado que têm aulas a registrar ("AAAA-MM"). */
function mesesComAula(html) {
  const $ = cheerio.load(html);
  const celulas = $('.calendario .semana [data-original-title], .calendario .semana [title]');
  if (!celulas.length) throw new Error('Datas do calendário ausentes');
  const ano = dataIso(celulas.first().attr('data-original-title') || celulas.first().attr('title')).slice(0, 4);
  const blocos = $('.calendario .mes');
  if (!blocos.length) throw new Error('Meses do calendário ausentes');
  const meses = new Set();
  blocos.each((_, m) => {
    const numero = MESES.indexOf(normalizar($(m).find('.mes-titulo').text())) + 1;
    if (numero < 1) throw new Error('Mês do calendário não reconhecido');
    const resumo = $(m).find('.mes-subtitulo').first().text().trim();
    const total = /(\d+)\s+de\s+(\d+)\s+registrados/i.exec(resumo)?.[2];
    if (total != null) { if (Number(total) > 0) meses.add(mesIso(ano, numero)); }
    else if (!/nenhum registro a ser feito|sem dias letivos/i.test(resumo)) throw new Error('Resumo mensal do calendário não reconhecido');
  });
  return meses;
}

/**
 * Coordenação: dias vermelhos, em todos os componentes da turma. No perfil Unidade escolar o detalhe do dia lista cada aula
 * com um lápis (fa-edit) quando há conteúdo registrado e um + (Adicionar) quando falta; só o + é pendência.
 */
function pendenciasCoordenacao(html, hoje = hojeIso()) {
  const $ = cheerio.load(html);
  if (!$('.calendario .semana').length) throw new Error('Calendário ausente');
  const regs = registrosPorDia($);
  const vistos = new Set();
  const lista = [];
  $('.calendario .semana .vermelho').each((_, dia) => {
    const d = dataIso($(dia).attr('data-original-title') || $(dia).attr('title') || '');
    if (d > hoje) return;
    const popup = cheerio.load($(dia).attr('data-content') || '');
    const posicao = new Map();
    popup('tr').each((__, tr) => {
      const tds = popup(tr).find('td');
      const disciplina = tds.first().text().trim();
      const i = posicao.get(disciplina.toLowerCase()) ?? 0;
      posicao.set(disciplina.toLowerCase(), i + 1);
      if (!disciplina || !pendente(popup, tr, i, d, disciplina, regs)) return;
      const item = { data: d, disciplina, hora: tds.eq(1).text().trim() };
      const k = `${item.data}|${item.disciplina}|${item.hora}`;
      if (!vistos.has(k)) { vistos.add(k); lista.push(item); }
    });
  });
  return lista.sort((a, b) => a.data.localeCompare(b.data) || a.hora.localeCompare(b.hora));
}

module.exports = {
  habilidadesDoPlano, habilidadesDosRegistros, confrontarHabilidades, codigosDeHabilidade,
  atividadesVazias, atividadesDoComponente, MIN_LETRAS_ATIVIDADES, conteudos, mesesComAula, pendenciasCoordenacao,
};
