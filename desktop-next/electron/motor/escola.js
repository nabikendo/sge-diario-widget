'use strict';
/** Painel da coordenação (perfil Unidade escolar): pendências da escola inteira por professor. */
const armazenamento = require('../armazenamento');
const P = require('../sge/parsing');
const areas = require('../sge/areas');
const { SessaoExpirada } = require('../sge/cliente');
const { PLANOS, CONCORRENCIA, emParalelo, aplicarPlano, componentePermitido } = require('./apoio');

async function lerPainelEscola({ leitor, config, aoProgresso }) {
  const perfil = await leitor.perfil();
  if (perfil !== 'escola') throw new Error('O perfil ativo no SGE é Servidor (professor). Troque para Unidade escolar no SGE e sincronize de novo.');
  const turmasEscola = await armazenamento.lerTurmasEscola();
  if (!turmasEscola.length) throw new Error('Ainda não conheço as turmas da escola. Abra o SGE pelo app, vá em Escola → Conteúdo Aplicado e volte aqui.');

  aoProgresso({ etapa: 'Lendo os professores', feitas: 0, total: null });
  const professores = await leitor.professoresDaEscola();
  const nomeDaTurma = new Map(turmasEscola.map((t) => [t.v, t.t]));
  const detalhes = Boolean(config.coordChamada || config.coordPlanos);
  // Cada professor leva 1 consulta de horário; cada turma, 1 de Conteúdo. Os detalhes somam as consultas por vínculo (abaixo).
  let total = professores.length + turmasEscola.length;
  let feitas = 0;
  const passo = (etapa) => aoProgresso({ etapa, feitas: ++feitas, total });

  const vinculos = new Map();
  const permitido = componentePermitido(config);
  const diagnosticos = [];
  const comHorario = new Set(); // quem tem aulas no horário de hoje; o SGE também lista professores que já saíram da escola
  // Horários dos professores e Conteúdo Aplicado das turmas rodam ao mesmo tempo (metade do tempo de espera).
  const [, turmas] = await Promise.all([
    emParalelo(professores, 3, async (p) => {
      try {
        const r = await leitor.vinculosDocente(p, turmasEscola);
        if (r.vinculos.length || r.diagnosticos.length) comHorario.add(p.id);
        r.vinculos.filter((v) => permitido(v.componente)).forEach((v) => vinculos.set(P.chaveVinculo(v.turmaId, v.componente), v));
        diagnosticos.push(...r.diagnosticos);
      } catch (e) { if (e instanceof SessaoExpirada) throw e; comHorario.add(p.id); diagnosticos.push({ professor: p.nome, tipo: 'erro', erro: e.message }); }
      passo('Lendo horários e Conteúdo Aplicado');
    }),
    emParalelo(turmasEscola, 3, async (t) => {
      let item;
      try { const c = await leitor.conteudoTurma(t.v, t.tp); item = { id: t.v, nome: t.t, pendencias: c.pendencias.filter((p) => permitido(p.disciplina)), atividades: config.verificarDescricao === false ? [] : (c.atividades ?? []).filter((a) => permitido(a.disciplina)), resumo: c.resumo }; }
      catch (e) { if (e instanceof SessaoExpirada) throw e; item = { id: t.v, nome: t.t, pendencias: [], atividades: [], erro: e.message }; }
      passo('Lendo horários e Conteúdo Aplicado');
      return item;
    }),
  ]);

  // Um item por (turma, componente): vem do horário dos professores e das aulas sem conteúdo.
  const naoIdentificado = { id: '', nome: 'Professor não identificado' };
  const itens = new Map();
  const garantir = (turmaId, componente, professor) => {
    const k = P.chaveVinculo(turmaId, componente);
    if (!itens.has(k)) itens.set(k, { turmaId, turma: nomeDaTurma.get(turmaId) ?? turmaId, componente, professor: professor ?? naoIdentificado, datas: [], chamada: null, planos: null, atividades: [] });
    return itens.get(k);
  };
  for (const v of vinculos.values()) garantir(v.turmaId, v.componente, v.professor);
  for (const t of turmas) {
    for (const p of t.pendencias) {
      const it = garantir(t.id, p.disciplina, vinculos.get(P.chaveVinculo(t.id, p.disciplina))?.professor);
      if (!it.datas.includes(p.data)) it.datas.push(p.data);
    }
  }

  // Bimestres: a interface mostra por padrão o atual e deixa escolher o 1º, 2º, 3º, 4º ou o ano inteiro.
  let bimestres = [];
  try { bimestres = await leitor.bimestres(turmasEscola[0].v); } catch (e) { if (e instanceof SessaoExpirada) throw e; }
  const hoje = P.hojeIso();
  const bimestre = bimestres.find((b) => hoje >= b.inicio && hoje <= b.fim) ?? null;

  // Aulas sem descrição: no bimestre atual (sem bimestre reconhecido, não cobra) ou no ano todo, se a pessoa ligou.
  if (bimestre || config.verificarAnoTodo) for (const t of turmas) {
    for (const a of t.atividades ?? []) {
      if (a.data > hoje || (!config.verificarAnoTodo && a.data < bimestre.inicio)) continue;
      const it = garantir(t.id, a.disciplina, vinculos.get(P.chaveVinculo(t.id, a.disciplina))?.professor);
      if (!it.atividades.includes(a.data)) it.atividades.push(a.data);
    }
  }

  const lidos = new Map(); // item -> resultado bruto de cada tipo de plano (para a estimativa por área)
  if (detalhes) {
    const lista = [...itens.values()].filter((it) => it.professor.id);
    total += lista.length; // os detalhes entram na barra de progresso
    aoProgresso({ etapa: 'Lendo Chamada e Planos', feitas, total });
    await emParalelo(lista, CONCORRENCIA, async (it) => {
      const t = { id: it.turmaId, disciplina: it.componente };
      const tentar = async (fn) => { try { return await fn(); } catch (e) { if (e instanceof SessaoExpirada) throw e; return { erro: e.message }; } };
      await Promise.all([
        config.coordChamada ? (async () => {
          const r = await tentar(() => leitor.frequencia(t, bimestre));
          it.chamada = r.erro ? null : r.datas;
          if (r.erro) it.erroChamada = r.erro;
        })() : Promise.resolve(),
        config.coordPlanos ? (async () => {
          await tentar(() => leitor.conteudos(t, bimestre)); // o calendário de aulas é a base da cobertura dos planos
          it.planos = {};
          await Promise.all(PLANOS.map(async ({ chave, tipo }) => {
            const conferir = chave === 'planoAula' && config.conferirHabilidades !== false ? { conferirHabilidades: { janela: config.verificarAnoTodo ? null : bimestre } } : {};
            const r = await tentar(() => leitor.planos(t, tipo, conferir));
            aplicarPlano(it, chave, r);
            if (chave === 'planoAula' && r.habilidades?.fora?.length) it.habilidadesFora = r.habilidades.fora;
            (lidos.get(it) ?? lidos.set(it, {}).get(it))[chave] = r;
          }));
        })() : Promise.resolve(),
      ]);
      passo('Lendo Chamada e Planos');
    });

    // Quem nunca cadastrou um tipo de plano (o SGE não tem a periodicidade dele): a periodicidade vem de um
    // colega da mesma área da BNCC na mesma turma, ou a padrão (bimestral; semestral no PEI). A pendência entra no total como "estimado".
    if (config.coordPlanos) {
      const tipoDe = new Map(PLANOS.map((p) => [p.chave, p.tipo]));
      const semPeriodicidade = areas.pedidosDeEstimativa([...lidos].map(([item, resultados]) => ({ item, resultados })), [...tipoDe.keys()])
        .map(({ item, chave, referencia }) => ({ it: item, chave, tipo: tipoDe.get(chave), referencia }));
      if (semPeriodicidade.length) {
        total += semPeriodicidade.length;
        await emParalelo(semPeriodicidade, CONCORRENCIA, async ({ it, chave, tipo, referencia }) => {
          const t = { id: it.turmaId, disciplina: it.componente };
          let r;
          try { r = await leitor.planos(t, tipo, { referencia }); } catch (e) { if (e instanceof SessaoExpirada) throw e; r = { erro: e.message }; }
          if (!r.erro && r.estimado) aplicarPlano(it, chave, r);
          else if (r.erro || r.coberturaErro) (it.planosAviso ??= {})[chave] = `Estimativa por área (${referencia.base}) não calculada: ${r.erro || r.coberturaErro}`;
          passo('Estimando planos por área');
        });
      }
    }
  }

  const soma = (o) => Object.values(o ?? {}).reduce((s, v) => s + (v ?? 0), 0);
  const pendenciasDe = (it) => it.datas.length + (it.chamada?.length ?? 0) + soma(it.planos) + (it.atividades?.length ?? 0);
  const porProfessor = new Map();
  const emDiaPor = new Map(); // turmas/componentes do professor sem pendência: o relatório lista como "em dia"
  for (const it of itens.values()) {
    if (!pendenciasDe(it)) {
      if (it.professor.id) (emDiaPor.get(it.professor.id) ?? emDiaPor.set(it.professor.id, []).get(it.professor.id)).push({ turma: it.turma, componente: it.componente });
      continue;
    }
    const { professor, ...resto } = it;
    if (!porProfessor.has(professor.id)) porProfessor.set(professor.id, { ...professor, itens: [] });
    porProfessor.get(professor.id).itens.push({ ...resto, datas: resto.datas.sort(), atividades: resto.atividades.sort() });
  }
  const listaProfessores = [...porProfessor.values()].map((p) => {
    const lista = p.itens.sort((a, b) => pendenciasDe(b) - pendenciasDe(a) || a.turma.localeCompare(b.turma));
    return {
      id: p.id, nome: p.nome, itens: lista,
      emDia: (emDiaPor.get(p.id) ?? []).sort((a, b) => a.turma.localeCompare(b.turma) || a.componente.localeCompare(b.componente)),
      dias: lista.reduce((s, i) => s + i.datas.length, 0),
      chamadas: lista.reduce((s, i) => s + (i.chamada?.length ?? 0), 0),
      planos: lista.reduce((s, i) => s + soma(i.planos), 0),
      atividades: lista.reduce((s, i) => s + (i.atividades?.length ?? 0), 0),
      total: lista.reduce((s, i) => s + pendenciasDe(i), 0),
    };
  }).sort((a, b) => (a.id === '') - (b.id === '') || b.total - a.total || a.nome.localeCompare(b.nome));
  const ativos = professores.filter((p) => comHorario.has(p.id));
  const semHorario = professores.filter((p) => !comHorario.has(p.id)).map((p) => p.nome);
  const semPendencia = ativos.filter((p) => !porProfessor.has(p.id)).map((p) => p.nome);

  const painel = {
    versao: 4, atualizadoEm: new Date().toISOString(), bimestre, bimestres, detalhes: { chamada: Boolean(config.coordChamada), planos: Boolean(config.coordPlanos), anoTodo: Boolean(config.verificarAnoTodo) },
    turmas: turmas.map(({ atividades, ...t }) => ({ id: t.id, nome: t.nome, dias: new Set(t.pendencias.map((p) => `${p.data}|${p.disciplina}`)).size, erro: t.erro })),
    professores: listaProfessores, semPendencia, semHorario, totalProfessores: ativos.length,
    diagnosticos: diagnosticos.slice(0, 200),
  };
  await armazenamento.gravarCoordenacao(painel);
  const { visaoPeriodo } = await import('../escolaVisao.mjs');
  await armazenamento.registrarHistoricoCoordenacao(visaoPeriodo(painel, 'bimestre')); // o histórico acompanha o bimestre atual
  // Ordem dos professores em dia: quem zerou primeiro (pelo histórico, já com a leitura de agora).
  const { emDiaDesde } = await import('../escolaVisao.mjs');
  painel.emDiaDesde = emDiaDesde(await armazenamento.lerHistoricoCoordenacao(), painel.semPendencia);
  await armazenamento.gravarCoordenacao(painel);
  return painel;
}

module.exports = { lerPainelEscola };
