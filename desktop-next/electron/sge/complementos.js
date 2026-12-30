'use strict';
/**
 * Leituras complementares (porta de SgeComplementos.kt e SgeConsistencia.kt do Android).
 * Parsing puro, sem rede: resumo de registros, situação dos conteúdos, notas não lançadas,
 * calendário da escola, periodicidade, quadro semanal e frequência entre componentes.
 */
const cheerio = require('cheerio');
const { normalizarSge, dataIso } = require('./parsing');

const ORDINAIS = ['primeiro', 'segundo', 'terceiro', 'quarto'];
function numeroBimestreTexto(texto = '') {
  const t = normalizarSge(texto);
  const i = ORDINAIS.findIndex((o) => t.startsWith(o));
  if (i >= 0) return i + 1;
  const m = /(\d)\s*[ºo°]?\s*bim/.exec(t);
  return m ? Number(m[1]) : null;
}
const inteiro = (t) => { const m = /\d+/.exec(String(t ?? '').replace(/\./g, '')); return m ? Number(m[0]) : null; };

/** Aba "Resumo de Registros" do Conteúdo Aplicado. */
/**
 * Números de um componente no Resumo de Registros. Totais e números por bimestre são da TURMA inteira
 * (todos os componentes); só a seção "Por componente" vale para um componente. Null se ele não aparece.
 */
function resumoDoComponente(r, componente) {
  if (!r) return null;
  const alvo = normalizarSge(componente);
  const de = (m) => Object.entries(m ?? {}).find(([k]) => normalizarSge(k) === alvo)?.[1] ?? null;
  const f = de(r.faltantesPorComponente); const p = de(r.previstosPorComponente); const g = de(r.registradosPorComponente);
  return f === null && p === null && g === null ? null : { previstos: p, registrados: g, faltantes: f };
}

function resumoRegistros(html) {
  const $ = cheerio.load(html);
  const cartao = (c) => $(`.card.${c}`).first();
  const prev = cartao('color-previstos'); const reg = cartao('color-registrados'); const falt = cartao('color-faltantes');
  if (!prev.length && !reg.length && !falt.length) return null;
  const total = (c) => inteiro(c.find('.card-section strong').first().text());
  const secao = (c, rotulo) => c.find('.card-section').toArray().map((s) => $(s)).find((s) => normalizarSge(s.find('h4').text()).includes(rotulo));
  const porBimestre = (c) => {
    const s = secao(c, 'periodo'); const r = {};
    s?.find('li').each((_, li) => { const t = $(li).text(); const n = numeroBimestreTexto(t.split(':')[0]); const v = inteiro(t.split(':').slice(1).join(':')); if (n && v !== null) r[n] = v; });
    return r;
  };
  const porComponente = (c) => {
    const r = {};
    secao(c, 'componente')?.find('li').each((_, li) => {
      const spans = $(li).find('span');
      const nome = (spans.eq(0).text() || $(li).text().split(':')[0]).replace(/:\s*$/, '').trim();
      const v = inteiro(spans.eq(1).text() || $(li).text().split(':').pop());
      if (nome && v !== null) r[nome] = v;
    });
    return r;
  };
  return {
    previstos: total(prev), registrados: total(reg), faltantes: total(falt),
    previstosPorBimestre: porBimestre(prev), registradosPorBimestre: porBimestre(reg), faltantesPorBimestre: porBimestre(falt),
    faltantesPorComponente: porComponente(falt), previstosPorComponente: porComponente(prev), registradosPorComponente: porComponente(reg),
  };
}

/** Aba "Listagem de Registros": situação de cada conteúdo (b.td-situacao). */
function situacaoConteudos(html, componente = null) {
  const $ = cheerio.load(html);
  const linhas = $('table tbody tr').toArray().map((tr) => $(tr)).filter((tr) => tr.find('b.td-situacao').length);
  if (!linhas.length) return $('.calendario').length ? { naoEnviados: 0, aguardando: 0, aprovados: 0, reprovados: 0 } : null;
  const alvo = componente ? normalizarSge(componente) : null;
  const r = { naoEnviados: 0, aguardando: 0, aprovados: 0, reprovados: 0 };
  for (const tr of linhas) {
    if (alvo) {
      const m = /componente curricular:\s*(.+?)(objeto|unidade|habilidade|$)/.exec(normalizarSge(tr.text()));
      if (m && !m[1].trim().startsWith(alvo)) continue;
    }
    const s = normalizarSge(tr.find('b.td-situacao').first().text());
    if (s === 'nao enviado') r.naoEnviados++; else if (s === 'aguardando avaliacao') r.aguardando++;
    else if (s === 'aprovado') r.aprovados++; else if (s === 'reprovado') r.reprovados++;
  }
  return r;
}

/** Tela Notas do componente: estudantes ativos com nota não lançada, por bimestre ("Primeiro"…). */
function notasSemLancamento(html) {
  const $ = cheerio.load(html);
  const linhas = $('tbody tr').toArray().map((tr) => $(tr)).filter((tr) => tr.find('td.nota').length);
  if (!linhas.length) return null;
  const r = {};
  for (const tr of linhas) {
    if (String(tr.attr('data-ativo') || '').toLowerCase() === 'false') continue;
    tr.find('td.nota[data-bimestre]').each((_, td) => {
      const b = ($(td).attr('data-bimestre') || '').trim();
      if (!b) return;
      r[b] = (r[b] ?? 0) + ($(td).hasClass('nota-nao-lancada') ? 1 : 0);
    });
  }
  return r;
}

/** Bimestres anteriores ao atual com estudantes sem nota (pendência real). */
function notasAtrasadas(notas, bimestreAtual) {
  if (!notas || !bimestreAtual) return {};
  return Object.fromEntries(Object.entries(notas).filter(([b, n]) => n > 0 && (numeroBimestreTexto(b) ?? 99) < bimestreAtual));
}

/** Calendário escolar: dia letivo = célula com data-data e número sublinhado. */
function diasLetivos(html) {
  const $ = cheerio.load(html);
  const r = new Set();
  $('td[data-data]').each((_, td) => { if ($(td).find('u').length) { try { r.add(dataIso($(td).attr('data-data'))); } catch { /* sem data */ } } });
  return r;
}

/** Calendário da escola (o "padrão" só quando não há outro). */
function calendarioDaEscola(paginaHtml) {
  const $ = cheerio.load(paginaHtml);
  const ops = $('#CalendarioId option').toArray().map((o) => $(o)).filter((o) => (o.attr('value') || '').trim());
  return (ops.find((o) => !normalizarSge(o.text()).includes('padrao')) ?? ops[0])?.attr('value') ?? null;
}

function periodicidade(descricoes = []) {
  const t = descricoes.map((d) => normalizarSge(String(d)));
  if (!t.length) return null;
  if (t.some((x) => x.includes('quinzena'))) return 'quinzenal';
  if (t.some((x) => x.includes('semana'))) return 'semanal';
  if (t.some((x) => x.includes('bimestre'))) return 'bimestral';
  if (t.some((x) => x.includes('trimestre'))) return 'trimestral';
  if (t.some((x) => x.includes('semestre'))) return 'semestral';
  if (t.some((x) => /janeiro|fevereiro|marco|abril|maio|junho|julho|agosto|setembro|outubro|novembro|dezembro/.test(x))) return 'mensal';
  return null;
}

/** Quadro de horário completo: uma tabela por dia, linhas Horário · Componente · Turma. */
function quadroSemana(html) {
  const $ = cheerio.load(html);
  const r = [];
  $('table').each((_, t) => {
    const dia = $(t).find('thead th, tr th').first().text().trim();
    $(t).find('tbody tr').each((__, tr) => {
      const c = $(tr).find('td');
      if (c.length === 3 && /às/.test($(c[0]).text())) r.push({ dia, horario: $(c[0]).text().trim(), componente: $(c[1]).text().trim(), turma: $(c[2]).text().trim() });
    });
  });
  return r;
}

/* ---------- Frequência entre componentes ---------- */

/** Marcações do Diário de Classe: '*' presença, 'F', 'J' ou 'A'. Células vazias ficam de fora. */
function marcasFrequencia(html, componente) {
  const $ = cheerio.load(html);
  const r = [];
  $('#gridFrequencia td.cellFrequencia').each((_, el) => {
    const c = $(el);
    const marca = (c.find('font').first().text() || c.text()).trim().toUpperCase().charAt(0);
    if (!'*FJA'.includes(marca) || !marca) return;
    let data; try { data = dataIso(c.attr('data-dia') || c.attr('title') || ''); } catch { return; }
    const id = c.attr('data-alunoturmaid') || c.attr('data-aluno');
    if (!id) return;
    r.push({ alunoId: id, aluno: (c.attr('data-aluno') || '').trim(), data, componente, aula: Number(c.find('sub').text().trim()) || 0, marca });
  });
  return r;
}

const TIPOS = {
  FALTA_ISOLADA: { titulo: 'Falta isolada', explicacao: 'Presente nas outras aulas do dia e com falta em uma só.' },
  PRESENCA_ISOLADA: { titulo: 'Presença isolada', explicacao: 'Com falta nas outras aulas do dia e presença em uma só.' },
  MISTO: { titulo: 'Presença e falta no mesmo dia', explicacao: 'Pode ser atraso ou saída antecipada. Confira com a turma.' },
};
const ORDEM_TIPOS = Object.keys(TIPOS);

/** Por estudante e dia: presença numa aula e falta em outra. Justificadas e abonos ficam fora. */
function analisarConsistencia(turmaId, turma, marcas) {
  const grupos = new Map();
  for (const m of marcas) {
    const k = `${m.alunoId}|${m.data}`;
    if (!grupos.has(k)) grupos.set(k, []);
    grupos.get(k).push(m);
  }
  const unico = (lista) => [...new Map(lista.map((a) => [`${a.componente}|${a.aula}`, a])).values()].sort((a, b) => a.componente.localeCompare(b.componente) || a.aula - b.aula);
  const r = [];
  for (const dia of grupos.values()) {
    const presencas = unico(dia.filter((m) => m.marca === '*').map(({ componente, aula }) => ({ componente, aula })));
    const faltas = unico(dia.filter((m) => m.marca === 'F').map(({ componente, aula }) => ({ componente, aula })));
    if (!presencas.length || !faltas.length) continue;
    const tipo = faltas.length === 1 && presencas.length >= 2 ? 'FALTA_ISOLADA' : presencas.length === 1 && faltas.length >= 2 ? 'PRESENCA_ISOLADA' : 'MISTO';
    r.push({ turmaId, turma, alunoId: dia[0].alunoId, aluno: dia[0].aluno, data: dia[0].data, tipo, faltas, presencas,
      destoantes: tipo === 'PRESENCA_ISOLADA' ? presencas : faltas });
  }
  return r.sort((a, b) => ORDEM_TIPOS.indexOf(a.tipo) - ORDEM_TIPOS.indexOf(b.tipo) || a.data.localeCompare(b.data) || a.aluno.localeCompare(b.aluno));
}

const SITUACOES_JUSTIFICATIVA = { PENDENTE: 0, PARCIAL: 1, JUSTIFICADA: 2 };

/**
 * Faltas por estudante e dia, conforme o lançamento de justificativa no Diário de Classe:
 * F = falta sem justificativa; J = justificada; A = abonada (tratada como justificada).
 * PENDENTE: só faltas. JUSTIFICADA: só J/A. PARCIAL: parte das aulas do dia ainda sem justificativa.
 */
function analisarJustificativas(turmaId, turma, marcas) {
  const grupos = new Map();
  for (const m of marcas) {
    if (m.marca === '*') continue;
    const k = `${m.alunoId}|${m.data}`;
    if (!grupos.has(k)) grupos.set(k, []);
    grupos.get(k).push(m);
  }
  const aulas = (lista) => [...new Map(lista.map((a) => [`${a.componente}|${a.aula}`, { componente: a.componente, aula: a.aula }])).values()]
    .sort((a, b) => a.componente.localeCompare(b.componente) || a.aula - b.aula);
  const r = [];
  for (const dia of grupos.values()) {
    const pendentes = aulas(dia.filter((m) => m.marca === 'F'));
    const justificadas = aulas(dia.filter((m) => m.marca === 'J' || m.marca === 'A'));
    if (!pendentes.length && !justificadas.length) continue;
    const situacao = !justificadas.length ? 'PENDENTE' : !pendentes.length ? 'JUSTIFICADA' : 'PARCIAL';
    r.push({ turmaId, turma, alunoId: dia[0].alunoId, aluno: dia[0].aluno, data: dia[0].data, situacao, pendentes, justificadas });
  }
  return r.sort((a, b) => SITUACOES_JUSTIFICATIVA[a.situacao] - SITUACOES_JUSTIFICATIVA[b.situacao] || a.data.localeCompare(b.data) || a.aluno.localeCompare(b.aluno));
}

/** Limites do aviso de muitas faltas. A LDB (art. 24, VI) exige 75% de presença: 25% de faltas é o máximo do ano. */
const LIMITE_SEGUIDOS = 3;
const LIMITE_PERCENTUAL = 25;
const MINIMO_DE_DIAS = 10; // com poucos dias lidos, a porcentagem engana: só vale a sequência

/**
 * Busca ativa: estudantes que estão sumindo das aulas, pelas mesmas marcas da comparação de frequência.
 * Um dia conta como falta quando nenhuma aula tem presença e pelo menos uma tem F. Dia só com J ou A é neutro:
 * não soma nem interrompe a sequência. `ate` é o último dia da sequência; `emAndamento` diz se ela chega ao último
 * dia com chamada da turma; `desdeOInicio`, se já vinha de antes do período lido (então são "pelo menos" tantos dias).
 * `fora` = ids de quem não está mais cursando a turma (transferido, remanejado): não entra no aviso.
 */
function analisarFaltosos(turmaId, turma, todas, fora = new Set()) {
  const marcas = todas.filter((m) => !fora.has(m.alunoId));
  const diasDaTurma = [...new Set(marcas.map((m) => m.data))].sort();
  const ultimoDia = diasDaTurma[diasDaTurma.length - 1];
  const porAluno = new Map();
  for (const m of marcas) {
    if (!porAluno.has(m.alunoId)) porAluno.set(m.alunoId, { aluno: m.aluno, dias: new Map() });
    const { dias } = porAluno.get(m.alunoId);
    if (!dias.has(m.data)) dias.set(m.data, []);
    dias.get(m.data).push(m.marca);
  }
  const r = [];
  for (const [alunoId, { aluno, dias }] of porAluno) {
    let aulas = 0; let faltas = 0; let atual = []; let maior = []; let soFaltou = true; let maiorDesdeOInicio = false;
    for (const data of [...dias.keys()].sort()) {
      const ms = dias.get(data);
      aulas += ms.length; faltas += ms.filter((x) => x === 'F').length;
      if (ms.includes('*')) { atual = []; soFaltou = false; }
      else if (ms.includes('F')) {
        atual.push(data);
        if (atual.length >= maior.length) { maior = [...atual]; maiorDesdeOInicio = soFaltou; } // empate: vale a mais recente
      }
    }
    // "Em andamento": não houve presença depois da sequência, e o estudante ainda aparece no último dia da turma.
    const emAndamento = atual.length > 0 && atual[atual.length - 1] === maior[maior.length - 1] && dias.has(ultimoDia);
    const percentual = aulas ? Math.round((faltas / aulas) * 100) : 0;
    const motivos = [];
    if (maior.length >= LIMITE_SEGUIDOS) motivos.push('SEGUIDAS');
    if (dias.size >= MINIMO_DE_DIAS && faltas * 100 >= aulas * LIMITE_PERCENTUAL) motivos.push('PERCENTUAL');
    if (!motivos.length) continue;
    r.push({ turmaId, turma, alunoId, aluno, motivos, seguidos: maior.length, de: maior[0] ?? null, ate: maior[maior.length - 1] ?? null,
      emAndamento, desdeOInicio: maiorDesdeOInicio, aulas, faltas, percentual });
  }
  const sumido = (x) => (x.emAndamento && x.motivos.includes('SEGUIDAS') ? 1 : 0);
  return r.sort((a, b) => sumido(b) - sumido(a) || b.seguidos - a.seguidos || b.percentual - a.percentual || a.aluno.localeCompare(b.aluno));
}

/** Janela do período: semana (últimos 7 dias), mês atual ou bimestre (cai para o mês sem as datas). */
function janelaConsistencia(periodo, hoje, bimestre) {
  const d = new Date(`${hoje}T12:00:00`);
  const iso = (x) => `${x.getFullYear()}-${String(x.getMonth() + 1).padStart(2, '0')}-${String(x.getDate()).padStart(2, '0')}`;
  if (periodo === 'bimestre' && bimestre) return { inicio: bimestre.inicio, fim: bimestre.fim < hoje ? bimestre.fim : hoje };
  if (periodo === 'mes' || periodo === 'bimestre') return { inicio: `${hoje.slice(0, 8)}01`, fim: hoje };
  d.setDate(d.getDate() - 6);
  return { inicio: iso(d), fim: hoje };
}

module.exports = {
  resumoRegistros, resumoDoComponente, situacaoConteudos, notasSemLancamento, notasAtrasadas, numeroBimestreTexto, diasLetivos, calendarioDaEscola,
  periodicidade, quadroSemana, marcasFrequencia, analisarConsistencia, analisarJustificativas, analisarFaltosos, janelaConsistencia, TIPOS,
};
