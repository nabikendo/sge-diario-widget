'use strict';
/**
 * Sincronização com o app do celular (sem Electron nem rede). Cada app continua gravando só o próprio arquivo no Drive;
 * o computador lê o arquivo do celular, traduz para o formato daqui e fica com a leitura mais recente do SGE, módulo a
 * módulo. Comparar pelo horário da leitura (e não do envio) deixa a fusão repetível: sincronizar duas vezes não muda nada.
 * O caminho inverso (celular lendo o arquivo do computador) está em `SgeSincronia.kt`.
 */
const P = require('./sge/parsing');
const areas = require('./sge/areas');
const calendario = require('./calendario');
const { resumirTurma, montarProfessores } = require('./contagens');

/** Ordem dos módulos no backup do Android (`SgePainelStore.NOMES_MODULOS`). */
const PLANOS = ['planoAula', 'planoCurso', 'pei'];
const FOLGA_RELOGIO_MS = 10 * 60_000; // leitura "do futuro" além disto é relógio errado: ignora

/** O JSON baixado é o backup do app Android? */
const ehFormatoCelular = (j) => Boolean(j && typeof j === 'object' && j.formato === 'sge-diario-backup' && j.schema === 1 && j.dados && typeof j.dados === 'object');

const lerJson = (texto) => { try { return typeof texto === 'string' ? JSON.parse(texto) : null; } catch { return null; } };
const listaDeDatas = (l) => [...new Set((Array.isArray(l) ? l : []).filter((d) => /^\d{4}-\d{2}-\d{2}$/.test(d)))].sort();
const lidoMs = (m, agora) => (Number.isFinite(m?.consultadoMs) && m.consultadoMs > 0 && m.consultadoMs <= agora + FOLGA_RELOGIO_MS ? m.consultadoMs : 0);
const moduloValido = (m, agora) => Boolean(m && Number.isInteger(m.quantidade) && m.quantidade >= 0 && lidoMs(m, agora));

/**
 * Dias pendentes de Conteúdo ou Chamada lidos no celular, ou null se não servem para o bimestre deste painel.
 * O celular pode estar com outro bimestre escolhido nos Ajustes: aproveitar aqueles dias zeraria os do bimestre atual.
 */
function diasPendentes(m, bimestre) {
  const datas = m.datas;
  if (!datas) return m.quantidade === 0 && m.completa ? [] : null; // sem a lista de dias não dá para mostrar nem abrir no SGE
  const pendentes = listaDeDatas(datas.pendentes);
  if (!bimestre) return pendentes;
  if (!datas.inicio) return pendentes.filter((d) => d >= bimestre.inicio && d <= bimestre.fim);
  return datas.inicio >= bimestre.inicio && datas.inicio <= bimestre.fim ? pendentes : null;
}

/** Plano ou PEI do celular no formato daqui. O texto do Android guarda o que o número sozinho não diz. */
function planoDoCelular(m, antigo, lidoEm) {
  const detalhe = String(m.detalhe ?? '').replace(/ \(reaproveitado da consulta de [^)]*\)$/, '');
  const cobertura = /Cobertura não verificada: (.+)$/.exec(detalhe)?.[1];
  const ausentes = /(\d+) documentos ausentes/.exec(detalhe)?.[1];
  const aguardando = m.aguardando ?? 0, aprovados = m.aprovados ?? 0;
  return {
    pendentes: m.quantidade, aguardando, aprovados, ausentes: ausentes ? Number(ausentes) : null,
    ...(cobertura ? { coberturaErro: cobertura } : { parcial: !m.completa }),
    ...(antigo?.habilidades ? { habilidades: antigo.habilidades } : {}), // só o computador confere as habilidades
    lidoEm,
  };
}

/** Painel do professor guardado no backup do celular: [{ id, nome, escola, disciplina, modulos: [5] }]. */
function turmasDoCelular(backup) {
  const turmas = lerJson(backup?.dados?.painel_v2)?.turmas;
  return (Array.isArray(turmas) ? turmas : []).filter((t) => t && t.id && t.disciplina && Array.isArray(t.modulos) && t.modulos.length === 5);
}

/** A turma entra neste computador? Respeita as categorias ligadas nas Configurações daqui. */
function permitida(t, config = {}, tipos = null) {
  if (!config.incluirProjetoIntegrador && P.normalizarSge(t.disciplina).startsWith('projeto integrador')) return false;
  const c = P.categoriaTurma(String(t.nome ?? ''), tipos);
  return c === 'DIVERSIFICADA' ? Boolean(config.incluirDiversificada) : c === 'AEE' ? Boolean(config.incluirAee) : c === 'ALTERNATIVA' ? Boolean(config.incluirAlternativa) : true;
}

/** Traz para `modulos` o que o celular leu depois. Devolve o horário da leitura mais nova aproveitada (0 = nada). */
function atualizarModulos(modulos, doCelular, { bimestre, config, agora }) {
  let maisNova = 0;
  const trazer = (chave, m, montar) => {
    if (!moduloValido(m, agora)) return;
    const ms = lidoMs(m, agora);
    const atual = modulos[chave];
    // Módulo que falhou aqui aceita qualquer leitura boa; o que foi lido só cede para uma leitura mais nova.
    if (atual && !atual.erro && ms <= (Date.parse(atual.lidoEm) || 0)) return;
    const novo = montar(m, new Date(ms).toISOString(), atual);
    if (!novo) return;
    modulos[chave] = novo;
    maisNova = Math.max(maisNova, ms);
  };
  const [conteudo, chamada, ...planos] = doCelular;
  trazer('conteudo', conteudo, (m, lidoEm) => {
    const dias = diasPendentes(m, bimestre);
    if (!dias) return null;
    const registradas = listaDeDatas(m.datas?.registradas).filter((d) => !bimestre || (d >= bimestre.inicio && d <= bimestre.fim));
    return { pendentes: calendario.soLetivas(dias, config), registradas: registradas.length, lidoEm };
  });
  trazer('frequencia', chamada, (m, lidoEm) => {
    const dias = diasPendentes(m, bimestre);
    return dias && { datas: calendario.soLetivas(dias, config), lidoEm };
  });
  PLANOS.forEach((chave, i) => trazer(chave, planos[i], (m, lidoEm, antigo) => planoDoCelular(m, antigo, lidoEm)));
  return maisNova;
}

/**
 * Painel do professor + backup do celular. Devolve { painel, mudou, outroProfessor }.
 * `outroProfessor`: nenhuma turma em comum, sinal de que a conta do Google é dividida com outra pessoa; nada é misturado.
 */
function fundirPainel(local, backup, { config = {}, tipos = null, agora = Date.now() } = {}) {
  const doCelular = turmasDoCelular(backup);
  const turmasLocais = local?.turmas ?? [];
  const igual = { painel: local ?? null, mudou: false, outroProfessor: false };
  if (!doCelular.length) return igual;
  const chave = (t) => P.chaveVinculo(String(t.id), t.disciplina);
  const porChave = new Map(doCelular.map((t) => [chave(t), t]));
  if (turmasLocais.length && !turmasLocais.some((t) => porChave.has(chave(t)))) return { ...igual, outroProfessor: true };

  const opcoes = { bimestre: local?.bimestre ?? null, config, agora };
  const lidoAqui = Date.parse(local?.atualizadoEm) || 0;
  let maisNova = 0;
  const turmas = turmasLocais.map((t) => {
    const c = porChave.get(chave(t));
    if (!c) return t;
    const modulos = { ...(t.modulos ?? {}) };
    const ms = atualizarModulos(modulos, c.modulos, opcoes);
    if (!ms) return t;
    maisNova = Math.max(maisNova, ms);
    return resumirTurma(t, modulos);
  });
  const conhecidas = new Set(turmasLocais.map(chave));
  for (const [k, c] of porChave) {
    if (conhecidas.has(k) || !permitida(c, config, tipos)) continue;
    // Turma que só o celular tem: entra se a leitura dele é a mais nova (senão, pode ser uma turma que a pessoa deixou).
    if (Math.max(...c.modulos.map((m) => lidoMs(m, agora))) <= lidoAqui) continue;
    const modulos = {};
    const ms = atualizarModulos(modulos, c.modulos, opcoes);
    if (!ms) continue;
    maisNova = Math.max(maisNova, ms);
    turmas.push(resumirTurma({ id: String(c.id), nome: c.nome ?? '', escola: c.escola ?? '', disciplina: c.disciplina }, modulos));
  }
  if (!maisNova) return igual;
  const base = local ?? { versao: 2, perfil: 'professor', bimestre: null, horario: [], incluiu: [] };
  return { painel: { ...base, atualizadoEm: new Date(Math.max(maisNova, lidoAqui)).toISOString(), turmas }, mudou: true, outroProfessor: false };
}

/** Professor de cada turma/componente no backup do celular (o vínculo corrigido à mão vale mais que o do horário). */
function professoresDoCelular(backup) {
  const v = lerJson(backup?.dados?.vinculos_docentes_v1);
  const r = new Map();
  for (const x of Array.isArray(v?.vinculos) ? v.vinculos : []) if (x?.turma && x.professor?.id) r.set(P.chaveVinculo(x.turma, x.componente ?? ''), { id: x.professor.id, nome: x.professor.nome ?? '' });
  for (const [k, ps] of Object.entries(v?.locais ?? {})) if (ps?.[0]?.id) r.set(k, { id: ps[0].id, nome: ps[0].nome ?? '' });
  return r;
}

/**
 * Coordenação: aplica sobre a última leitura da escola feita aqui o que o celular verificou depois dela.
 * `atualizadoEm` continua sendo o da leitura da escola: só parte das turmas veio do celular. Sem leitura feita aqui não há
 * o que completar (faltam as datas dos bimestres e a lista de professores), e a coordenação espera a primeira leitura.
 */
function fundirCoordenacao(local, backup, { config = {}, agora = Date.now() } = {}) {
  const turmas = lerJson(backup?.dados?.painel_coord_v2)?.turmas;
  const lidoAqui = Date.parse(local?.atualizadoEm) || 0;
  if (!local || !lidoAqui || !Array.isArray(turmas)) return { coordenacao: local ?? null, mudou: false };
  const nomes = new Map((local.turmas ?? []).map((t) => [String(t.id), t.nome]));
  const idPorNome = new Map((local.turmas ?? []).map((t) => [t.nome, String(t.id)]));
  const itens = new Map();
  for (const p of local.professores ?? []) {
    const professor = { id: p.id, nome: p.nome };
    for (const it of p.itens ?? []) itens.set(P.chaveVinculo(String(it.turmaId), it.componente), { ...it, datas: [...(it.datas ?? [])], atividades: [...(it.atividades ?? [])], professor });
    for (const e of p.emDia ?? []) {
      const turmaId = idPorNome.get(e.turma);
      if (turmaId) itens.set(P.chaveVinculo(turmaId, e.componente), { turmaId, turma: e.turma, componente: e.componente, datas: [], chamada: null, planos: null, atividades: [], professor });
    }
  }
  const professores = professoresDoCelular(backup);
  for (const t of turmas) {
    const turmaId = String(t?.id ?? '');
    if (!nomes.has(turmaId)) continue;
    for (const r of Array.isArray(t.disc) ? t.disc : []) {
      if (!r?.disciplina || !Array.isArray(r.modulos) || r.modulos.length !== 5) continue;
      if (!config.incluirProjetoIntegrador && P.normalizarSge(r.disciplina).startsWith('projeto integrador')) continue;
      const k = P.chaveVinculo(turmaId, r.disciplina);
      const it = itens.get(k) ?? { turmaId, turma: nomes.get(turmaId), componente: r.disciplina, datas: [], chamada: null, planos: null, atividades: [], professor: professores.get(k) ?? { id: '', nome: 'Professor não identificado' } };
      const novo = (m) => moduloValido(m, agora) && lidoMs(m, agora) > lidoAqui;
      if (!r.modulos.some(novo)) continue;
      const [conteudo, chamada, ...planos] = r.modulos;
      if (novo(conteudo) && conteudo.datas) {
        // Aqui o Conteúdo é do ano inteiro; o celular lê um período. Troca só os dias desse período.
        const inicio = conteudo.datas.inicio || '0000-01-01', fim = conteudo.datas.fim || '9999-12-31';
        it.datas = listaDeDatas([...it.datas.filter((d) => d < inicio || d > fim), ...listaDeDatas(conteudo.datas.pendentes)]);
      }
      if (local.detalhes?.chamada && novo(chamada)) {
        const dias = diasPendentes(chamada, local.bimestre);
        if (dias) { it.chamada = dias; delete it.erroChamada; }
      }
      if (local.detalhes?.planos) PLANOS.forEach((c, i) => {
        const m = planos[i];
        if (!novo(m)) return;
        const p = planoDoCelular(m, null, '');
        const semNumero = p.coberturaErro && !p.pendentes;
        const tirar = (campo) => { if (it[campo]?.[c]) { it[campo] = { ...it[campo] }; delete it[campo][c]; } };
        it.planos = { ...(it.planos ?? {}), [c]: semNumero ? null : p.pendentes };
        tirar('planosAviso'); tirar('planosEstimado');
        if (semNumero) it.planosAviso = { ...(it.planosAviso ?? {}), [c]: p.coberturaErro };
        const base = /^Estimado · base: (.+?) \(/.exec(m.detalhe ?? '')?.[1];
        if (base) it.planosEstimado = { ...(it.planosEstimado ?? {}), [c]: areas.rotuloEstimado(base) };
      });
      itens.set(k, it);
    }
  }
  const lista = montarProfessores(itens.values());
  const comPendencia = new Set(lista.map((p) => p.nome));
  const todos = new Set([...(local.semPendencia ?? []), ...[...itens.values()].filter((i) => i.professor.id).map((i) => i.professor.nome)]);
  const dias = new Map();
  for (const it of itens.values()) dias.set(it.turmaId, (dias.get(it.turmaId) ?? 0) + it.datas.length);
  const coordenacao = { ...local, professores: lista, semPendencia: [...todos].filter((n) => !comPendencia.has(n)), turmas: local.turmas.map((t) => ({ ...t, dias: dias.get(String(t.id)) ?? 0 })) };
  return JSON.stringify(coordenacao) === JSON.stringify(local) ? { coordenacao: local, mudou: false } : { coordenacao, mudou: true };
}

module.exports = { ehFormatoCelular, fundirPainel, fundirCoordenacao };
