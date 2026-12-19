'use strict';
/** Turmas, horário do professor e vínculos lidos do SGE. */
const cheerio = require('cheerio');
const { normalizar, normalizarSge, chaveVinculo, htmlDaResposta } = require('./base');

/** Categoria pelo nome da turma: 1–2 dígitos = Escolarização; 3 = Diversificada; 4 = AEE. */
/** Código da turma no início do nome: "116.01/MAT..." → "116.01". */
const codigoTurma = (nome = '') => (/^\s*(\d+\.\d+)/.exec(nome)?.[1] ?? '');

/** "Tipo de Turma" do cadastro do SGE → categoria do app. */
function categoriaDoTipo(tipo = '') {
  const t = normalizarSge(tipo);
  if (/escolariza|regular/.test(t)) return 'ESCOLARIZACAO';
  if (/diversific/.test(t)) return 'DIVERSIFICADA';
  if (/\baee\b|atendimento educacional/.test(t)) return 'AEE';
  if (/alternativ|jornada ampliada/.test(t)) return 'ALTERNATIVA';
  return t ? 'OUTRA' : '';
}

/**
 * Tela Turmas do SGE (/turma/indexgrid): código da turma → categoria, pela coluna "Tipo de Turma".
 * Ex.: 116.01 → AEE, 115.01 → DIVERSIFICADA, 1111.01 → ALTERNATIVA (Jornada Ampliada), 13.01 → ESCOLARIZACAO.
 */
function tiposDeTurma(html) {
  const $ = cheerio.load(html);
  const mapa = {};
  $('table').each((_, tabela) => {
    const cab = $(tabela).find('thead th').toArray().map((th) => normalizarSge($(th).text()));
    const iDesc = cab.findIndex((c) => c.startsWith('descricao'));
    const iTipo = cab.findIndex((c) => c.startsWith('tipo de turma'));
    if (iDesc < 0 || iTipo < 0) return;
    $(tabela).find('tbody tr').each((__, tr) => {
      const tds = $(tr).find('td');
      const codigo = codigoTurma(tds.eq(iDesc).text());
      const categoria = categoriaDoTipo(tds.eq(iTipo).text());
      if (codigo && categoria) mapa[codigo] = categoria;
    });
  });
  return mapa;
}

/** Categoria da turma: pelo tipo do cadastro do SGE quando conhecido; senão, pela regra antiga dos dígitos. */
function categoriaTurma(nome, tipos = null) {
  const doSge = tipos?.[codigoTurma(nome)];
  if (doSge) return doSge;
  const digitos = /^(\d+)\./.exec(nome.trim())?.[1]?.length ?? 0;
  return digitos === 3 ? 'DIVERSIFICADA' : digitos === 4 ? 'AEE' : 'ESCOLARIZACAO';
}

/** Opções do seletor #TurmaContextoId (HTML da página inicial). */
function opcoesTurma(homeHtml) {
  const $ = cheerio.load(homeHtml);
  return $('#TurmaContextoId option').toArray()
    .map((el) => $(el))
    .filter((o) => (o.attr('value') || '').trim())
    .map((o) => ({
      valor: o.attr('value'),
      desc: normalizar(o.attr('data-turmadescricao') || o.text()),
      escola: o.attr('data-escoladescricao') || '',
      tipo: o.attr('data-tipodaturmaenum') || '',
    }));
}

function valorCampo($, el) {
  if (!el.length) return '';
  return (el.attr('value') || el.find('option[selected]').attr('value') || el.find("option[value]:not([value=''])").attr('value') || '').trim();
}

/** Identidade do professor e tipo de horário, lidos do fragmento /horariodeauladoprofessor. */
function identidadeHorario(horarioResposta) {
  const $ = cheerio.load(htmlDaResposta(horarioResposta));
  if (!$('#idProfessor').length && !$('#ProfessorId').length)
    throw new Error('A página de horário não retornou o formulário esperado (resposta AJAX do SGE).');
  const prof = $('#idProfessor');
  const professor = (prof.attr('value') || prof.attr('data-id') || '').trim()
    || valorCampo($, $('#ProfessorId'))
    || ($("[name='colaboradorId'], [name='ColaboradorId']").first().attr('value') || '').trim();
  if (!professor) throw new Error('O SGE não informou o identificador do professor no horário.');
  const tipo = valorCampo($, $('#Tipo')) || ($("[name='Tipo'] option[selected]").first().attr('value') || '').trim();
  if (!tipo) throw new Error('O SGE não informou o tipo de horário selecionado.');
  return { professor, tipo, perfilEscola: $('#ehPerfilEscola').attr('value')?.toLowerCase() === 'true' };
}

/**
 * Cruza o quadro de horário (linhas "07:00 às 07:50 | disciplina | turma") com as opções de turma.
 * Padrão: só Escolarização. Diversificada e AEE entram se estiverem em `incluir`.
 */
function turmasDoQuadro(quadroHtml, opcoes, incluir = new Set(), tipos = null) {
  const $ = cheerio.load(quadroHtml);
  const achadas = new Map();
  $('tr').each((_, tr) => {
    const c = $(tr).find('td');
    if (c.length !== 3 || !$(c[0]).text().includes('às')) return;
    const nome = $(c[2]).text().trim();
    const alvo = normalizar(nome);
    const exatas = opcoes.filter((o) => o.desc === alvo);
    const parecidas = exatas.length ? exatas : opcoes.filter((o) => o.desc && (o.desc.startsWith(alvo) || alvo.startsWith(o.desc)));
    if (!parecidas.length) throw new Error(`Turma "${nome}" do quadro não encontrada na lista de turmas do SGE`);
    const categoria = categoriaTurma(nome, tipos);
    const escolarizacao = parecidas.filter((o) => o.tipo === '0' || !o.tipo);
    // Tipo que o app não conhece (OUTRA) entra como as turmas comuns, para não sumir sem aviso.
    const escolhidas = categoria === 'ESCOLARIZACAO' ? escolarizacao : (categoria === 'OUTRA' || incluir.has(categoria)) ? parecidas : [];
    if (!escolhidas.length) return;
    const ids = [...new Set(escolhidas.map((o) => o.valor.split('_')[0]))];
    if (ids.length !== 1) throw new Error(`Identificação ambígua da turma ${nome}`);
    const turma = { id: ids[0], nome, escola: escolhidas[0].escola, disciplina: $(c[1]).text().trim(), tipo: escolhidas[0].tipo };
    achadas.set(`${turma.id}/${turma.disciplina}`, turma);
  });
  const lista = [...achadas.values()];
  if (!lista.length) throw new Error('Horário sem turmas para a data de referência');
  return lista.sort((a, b) => a.escola.localeCompare(b.escola) || a.nome.localeCompare(b.nome) || a.disciplina.localeCompare(b.disciplina));
}

/** Perfil ativo no SGE: 'escola' (Unidade escolar), 'professor' (Servidor) ou null se não confirmado. */
function perfilAtivo(horarioResposta) {
  const $ = cheerio.load(htmlDaResposta(horarioResposta));
  const v = (id) => ($(`#${id}`).attr('value') || '').trim().toLowerCase() === 'true';
  const escola = v('ehPerfilEscola'); const professor = v('ehPerfilProfessor');
  return escola && !professor ? 'escola' : professor && !escola ? 'professor' : null;
}

/** Professores do seletor #ProfessorId (perfil Unidade escolar). */
function professores(horarioResposta) {
  const $ = cheerio.load(htmlDaResposta(horarioResposta));
  const vistos = new Set();
  return $('#ProfessorId option[value]').toArray().map((o) => $(o))
    .filter((o) => o.attr('value').trim() && o.attr('value') !== '0' && o.attr('disabled') == null)
    .filter((o) => !normalizarSge(o.text()).startsWith('selecione'))
    .map((o) => ({ id: o.attr('value'), nome: o.text().trim() }))
    .filter((p) => p.nome && !vistos.has(p.id) && vistos.add(p.id))
    .sort((a, b) => normalizarSge(a.nome).localeCompare(normalizarSge(b.nome)));
}

function tipoHorario(horarioResposta) {
  const $ = cheerio.load(htmlDaResposta(horarioResposta));
  const campo = $('#Tipo').length ? $('#Tipo') : $('[name=Tipo]');
  const v = (campo.attr('value') || campo.find('option[selected]').attr('value') || campo.find("option[value]:not([value=''])").attr('value') || '').trim();
  if (!v) throw new Error('Tipo de horário não identificado no SGE.');
  return v;
}

/** Vínculos professor → (turma, componente) a partir do quadro de horário dele. Linhas ambíguas ficam de fora. */
function analisarVinculos(quadroHtml, professor, turmas) {
  const $ = cheerio.load(quadroHtml);
  const linhas = $('tr').toArray().map((tr) => $(tr).find('td'))
    .filter((c) => c.length === 3 && normalizarSge(c.eq(0).text()).includes(' as ') && /\d{1,2}:\d{2}/.test(c.eq(0).text()));
  if (!linhas.length) return { vinculos: [], diagnosticos: [] };
  const vinculos = new Map();
  const diagnosticos = [];
  for (const c of linhas) {
    const nome = normalizarSge(c.eq(2).text());
    const componente = c.eq(1).text().trim();
    let candidatas = turmas.filter((t) => normalizarSge(t.t) === nome);
    if (!candidatas.length) candidatas = turmas.filter((t) => normalizarSge(t.t).split('/')[0] === nome.split('/')[0]);
    const ids = [...new Set(candidatas.map((t) => t.v))];
    if (ids.length === 1 && componente) vinculos.set(chaveVinculo(ids[0], componente), { turmaId: ids[0], componente, professor });
    else diagnosticos.push({ professor: professor.nome, turma: c.eq(2).text().trim(), componente, tipo: ids.length > 1 ? 'ambiguo' : !ids.length ? 'sem_correspondencia' : 'componente_ausente' });
  }
  return { vinculos: [...vinculos.values()], diagnosticos };
}

const DIAS_DA_SEMANA = ['domingo', 'segunda', 'terca', 'quarta', 'quinta', 'sexta', 'sabado'];

/**
 * Aulas de um dia no quadro de horário: linhas "07:00 às 07:50 | componente | turma".
 * O SGE devolve a SEMANA inteira, uma tabela por dia ("Segunda", "Terça"…). Com `iso`, fica só a tabela
 * do dia da semana dessa data (sem tabela para o dia = sem aula). Sem tabelas por dia, lê tudo (formato antigo).
 */
function aulasDoQuadro(quadroHtml, iso = null) {
  const $ = cheerio.load(quadroHtml);
  const aulas = [];
  let linhas = $('tr');
  if (iso) {
    const porDia = $('table').filter((_, t) => DIAS_DA_SEMANA.some((d) => normalizarSge($(t).find('thead th').first().text()).startsWith(d)));
    if (porDia.length) {
      const alvo = DIAS_DA_SEMANA[new Date(`${iso}T12:00:00`).getDay()];
      linhas = porDia.filter((_, t) => normalizarSge($(t).find('thead th').first().text()).startsWith(alvo)).find('tr');
    }
  }
  linhas.each((_, tr) => {
    const c = $(tr).find('td');
    if (c.length !== 3) return;
    const m = /(\d{1,2}:\d{2})\s*(?:às|as|a)\s*(\d{1,2}:\d{2})/i.exec($(c[0]).text());
    if (!m) return;
    aulas.push({ inicio: m[1].padStart(5, '0'), fim: m[2].padStart(5, '0'), disciplina: $(c[1]).text().trim(), turma: $(c[2]).text().trim() });
  });
  return aulas;
}

module.exports = {
  codigoTurma, categoriaDoTipo, tiposDeTurma, categoriaTurma, opcoesTurma,
  identidadeHorario, turmasDoQuadro, perfilAtivo, professores, tipoHorario, analisarVinculos, aulasDoQuadro,
};
