'use strict';
/**
 * Motor de sincronização: junta janela oculta + cliente HTTP + leitor e entrega à interface
 * painéis já limpos (professor e coordenação). A interface nunca vê HTML do SGE.
 */
const { session } = require('electron');
const { PARTICAO } = require('./sge/constantes');
const { criarCliente, SessaoExpirada } = require('./sge/cliente');
const { criarLeitor } = require('./sge/leitor');
const P = require('./sge/parsing');
const janelaOculta = require('./sge/janelaOculta');
const armazenamento = require('./armazenamento');
const calendario = require('./calendario');
const C = require('./sge/complementos');
const areas = require('./sge/areas');

class PerfilEscola extends Error {
  constructor() { super('Perfil Unidade escolar ativo no SGE.'); this.name = 'PerfilEscola'; }
}

const lerCache = () => armazenamento.lerPainel();
const PLANOS = [
  { chave: 'planoAula', tipo: 'PLANO DE AULA' },
  { chave: 'planoCurso', tipo: 'PLANO DE CURSO' },
  { chave: 'pei', tipo: 'PEI - Plano de Ensino Individualizado' },
];
const VALIDADE_PLANOS_MS = 24 * 60 * 60 * 1000; // planos mudam pouco: na sincronização automática, relê 1x por dia
const CONCORRENCIA = 4; // paralelismo controlado: bem mais rápido sem sobrecarregar o SGE

/** Executa tarefas com no máximo `limite` ao mesmo tempo (para não sobrecarregar o SGE). */
async function emParalelo(itens, limite, fn) {
  const resultados = new Array(itens.length);
  let proximo = 0;
  await Promise.all(Array.from({ length: Math.min(limite, itens.length) }, async () => {
    while (proximo < itens.length) { const i = proximo++; resultados[i] = await fn(itens[i], i); }
  }));
  return resultados;
}

/**
 * Plano/PEI sem leitura confiável = null ("não verificado"), nunca 0. Quando a cobertura falha (ex.: o professor ainda
 * não definiu a periodicidade) e não há registro pendente, o 0 viria só de "não existe plano cadastrado" e apareceria
 * como "Em dia". Se já há registros pendentes, o número segue valendo como mínimo.
 */
/** Coordenação: grava a contagem de um tipo de plano no item, com aviso de cobertura e a marca "estimado". */
function aplicarPlano(it, chave, r) {
  it.planos[chave] = r.erro || r.indisponivel ? null : pendentesDoPlano(r) ?? (r.coberturaErro ? null : 0);
  // Motivo de não ter lido (aparece no relatório no lugar de só "Não verificado").
  const motivo = r.indisponivel ? 'Esta turma não tem esse tipo de plano no SGE.' : r.erro ? `O SGE não respondeu à consulta (${r.erro}).` : r.coberturaErro;
  if (motivo && it.planos[chave] === null) (it.planosAviso ??= {})[chave] = motivo;
  else if (it.planosAviso?.[chave]) delete it.planosAviso[chave];
  if (r.estimado) (it.planosEstimado ??= {})[chave] = areas.rotuloEstimado(r.estimado);
  if (r.avisoCursando) (it.planosObs ??= {})[chave] = r.avisoCursando; // contado, mas sem o filtro de cursando
}

function pendentesDoPlano(r) {
  if (!r || r.erro || r.indisponivel) return null;
  if (r.coberturaErro && !(r.pendentes > 0)) return null;
  return r.pendentes ?? null;
}

/** Quantidade pendente de cada módulo (null = não lido). */
function contagens(m) {
  return {
    conteudo: m.conteudo?.erro ? null : m.conteudo?.pendentes?.length ?? null,
    frequencia: m.frequencia?.erro ? null : m.frequencia?.datas?.length ?? null,
    planoAula: pendentesDoPlano(m.planoAula),
    planoCurso: pendentesDoPlano(m.planoCurso),
    pei: pendentesDoPlano(m.pei),
    atividades: m.atividades?.erro ? null : m.atividades?.datas?.length ?? null,
  };
}

async function prepararSessao(aoProgresso) {
  const sessao = session.fromPartition(PARTICAO);
  const cliente = criarCliente(sessao);
  const config = await armazenamento.lerConfig();
  const incluir = new Set([config.incluirDiversificada && 'DIVERSIFICADA', config.incluirAee && 'AEE', config.incluirAlternativa && 'ALTERNATIVA'].filter(Boolean));
  const tiposSalvos = (await armazenamento.lerEstado()).tiposDeTurma ?? null; // último mapa lido da tela Turmas do SGE
  const leitor = criarLeitor(cliente, { incluir, tiposSalvos });
  aoProgresso({ etapa: 'Conectando ao SGE', feitas: 0, total: null });
  return { leitor, config };
}

/** Fallback: só abre a janela oculta quando o HTML de "/" não trouxe #TurmaContextoId. */
async function lerOpcoesDaJanelaOculta() {
  const inicial = await janelaOculta.lerPaginaInicial();
  if (!inicial.logado) throw new SessaoExpirada();
  return inicial.opcoesTurma;
}

/**
 * Projeto Integrador fica oculto por padrão: na maioria das turmas ninguém lança chamada nem conteúdo nele,
 * e ele inflava as pendências de quem aparece vinculado. Liga em Configurações.
 */
const ehProjetoIntegrador = (componente) => P.normalizarSge(componente || '').startsWith('projeto integrador');
const componentePermitido = (config) => (componente) => Boolean(config.incluirProjetoIntegrador) || !ehProjetoIntegrador(componente);

/** Coordenação: além disso, só os componentes da área escolhida nas Configurações (sem escolha, a escola inteira). */
const componenteDaCoordenacao = (config) => (componente) => componentePermitido(config)(componente) && areas.daArea(config.coordArea, componente);
const doHistoricoDaArea = (lista, area) => (lista ?? []).filter((h) => (h.area ?? '') === (area ?? ''));

// Duas chamadas do mesmo tipo viram uma só; tipos diferentes esperam a vez (a janela oculta é uma só).
const emAndamento = new Map();
let fila = Promise.resolve();
const exclusivo = (tipo, fn) => {
  if (emAndamento.has(tipo)) return emAndamento.get(tipo);
  const p = fila.catch(() => {}).then(fn).finally(() => emAndamento.delete(tipo));
  fila = p;
  emAndamento.set(tipo, p);
  return p;
};

/**
 * Painel do professor: Conteúdo, Chamada, Plano de aula, Plano de curso e PEI de cada turma.
 * @param {(p: {etapa: string, feitas: number, total: number|null}) => void} aoProgresso
 * @param {{manual?: boolean, periodo?: number|null, rapido?: boolean, aoParcial?: (painel: object) => void}} opcoes
 *   manual = relê também os planos; rapido = verifica só Conteúdo e Chamada (muito mais rápido) preservando planos do cache.
 */
function sincronizar(aoProgresso = () => {}, { manual = false, periodo = null, rapido = false, aoParcial = null } = {}) {
  const chaveFila = periodo ? `professor-${periodo}` : rapido ? 'professor-rapido' : 'professor';
  return exclusivo(chaveFila, async () => {
    const { leitor, config } = await prepararSessao(aoProgresso);
    if ((await leitor.perfil()) === 'escola') throw new PerfilEscola();

    aoProgresso({ etapa: 'Lendo suas turmas', feitas: 0, total: null });
    const lidas = await leitor.turmas(lerOpcoesDaJanelaOculta);
    if (lidas.tipos) await armazenamento.gravarEstado({ tiposDeTurma: lidas.tipos });
    const turmas = lidas.turmas.filter((t) => componentePermitido(config)(t.disciplina));
    if (!turmas.length) throw new Error('Nenhuma turma sua foi encontrada no horário do SGE. Confira se o perfil ativo é Servidor (professor).');
    const atual = await leitor.bimestreAtual(turmas[0].id);
    // Outro bimestre (1º a 4º): leitura só de consulta; não substitui o painel salvo, o histórico nem os avisos.
    let bimestre = atual;
    const consulta = Number.isInteger(periodo) && periodo >= 1 && periodo <= 4 && periodo !== atual?.numero;
    if (consulta) {
      bimestre = (await leitor.bimestres(turmas[0].id)).find((b) => b.numero === periodo);
      if (!bimestre) throw new Error(`O SGE não informou as datas do ${periodo}º bimestre.`);
    }
    const anterior = await armazenamento.lerPainel();
    const anteriores = new Map((anterior?.turmas ?? []).map((t) => [P.chaveVinculo(t.id, t.disciplina), t]));
    const incluiu = [...(config.incluirDiversificada ? ['DIVERSIFICADA'] : []), ...(config.incluirAee ? ['AEE'] : []), ...(config.incluirAlternativa ? ['ALTERNATIVA'] : [])];

    let feitas = 0;
    const total = turmas.length;
    const etapaAtual = rapido ? 'Verificação rápida (Conteúdo e Chamada)' : 'Lendo Conteúdo, Chamada e Planos';
    const parciais = new Map();
    let ultimoEnvioParcial = 0;
    const emitirParcial = () => {
      if (!aoParcial || consulta) return;
      const agora = Date.now();
      if (agora - ultimoEnvioParcial < 220 && feitas < total) return;
      ultimoEnvioParcial = agora;
      const turmasParciais = turmas.map((t) => {
        const k = P.chaveVinculo(t.id, t.disciplina);
        return parciais.get(k) ?? anteriores.get(k) ?? {
          ...t, modulos: {}, contagens: { conteudo: null, frequencia: null, planoAula: null, planoCurso: null, pei: null, atividades: null },
          totalPendencias: 0, pendentes: [], registradas: 0, progresso: 1, status: 'em-dia', carregando: true,
        };
      });
      aoParcial({ versao: 2, atualizadoEm: anterior?.atualizadoEm ?? new Date().toISOString(), perfil: 'professor', bimestre, horario: anterior?.horario ?? [], incluiu, turmas: turmasParciais, parcial: true });
    };

    aoProgresso({ etapa: etapaAtual, feitas, total });
    const resultado = await emParalelo(turmas, CONCORRENCIA, async (t) => {
      const m = {};
      const ler = async (chave, fn) => {
        try { m[chave] = { ...(await fn()), lidoEm: new Date().toISOString() }; } catch (e) {
          if (e instanceof SessaoExpirada) throw e;
          m[chave] = { erro: e.message };
        }
      };
      // Conteúdo e Chamada rodam em paralelo na mesma turma (2x mais rápido por turma).
      await Promise.all([
        ler('conteudo', async () => {
          const c = await leitor.conteudos(t, bimestre);
          // Atividades/Observações vazias: mesma página do Conteúdo Aplicado, só no bimestre atual (não na consulta de outro bimestre).
          // Com "verificar o ano todo", vale desde o 1º bimestre (mesma página, sem consulta nova).
          if (!consulta && config.verificarDescricao !== false) m.atividades = { datas: (config.verificarAnoTodo ? c.atividadesAno : c.atividades) ?? [], anoTodo: Boolean(config.verificarAnoTodo), lidoEm: new Date().toISOString() };
          return { pendentes: c.pendentes, registradas: c.registradas.length };
        }),
        ler('frequencia', () => leitor.frequencia(t, bimestre)),
      ]);
      const prev = anteriores.get(P.chaveVinculo(t.id, t.disciplina))?.modulos;
      if (rapido) {
        // Modo rápido: preserva planos e complementos já lidos anteriormente, sem novas chamadas pesadas.
        for (const { chave } of PLANOS) if (prev?.[chave]) m[chave] = prev[chave];
        if (prev?.complementos) m.complementos = prev.complementos;
      } else if (!consulta) {
        // Planos (3 tipos) e complementos (notas/calendário) rodam em paralelo após o Conteúdo.
        const tarefasPlanos = PLANOS.map(({ chave, tipo }) => {
          const antigo = prev?.[chave];
          const recente = antigo && !antigo.erro && antigo.lidoEm && Date.now() - Date.parse(antigo.lidoEm) < VALIDADE_PLANOS_MS;
          if (!manual && recente && !m.conteudo?.erro) { m[chave] = antigo; return Promise.resolve(); }
          // Plano de aula: confere também as habilidades dos conteúdos do bimestre com as do plano (só aviso, fora do total).
          const conferir = chave === 'planoAula' && config.conferirHabilidades !== false ? { conferirHabilidades: { janela: config.verificarAnoTodo ? null : bimestre } } : {};
          return ler(chave, () => leitor.planos(t, tipo, conferir));
        });
        await Promise.all(tarefasPlanos);
      }
      // Feriados e dias sem aula (e o que a pessoa marcou nas Configurações) não são cobrados.
      if (m.conteudo?.pendentes) m.conteudo.pendentes = calendario.soLetivas(m.conteudo.pendentes, config);
      if (m.frequencia?.datas) m.frequencia.datas = calendario.soLetivas(m.frequencia.datas, config);
      if (m.conteudo?.erro && m.atividades) delete m.atividades;
      // Notas, resumo do SGE, situação dos conteúdos, periodicidade e calendário da escola (só no bimestre atual e modo completo).
      if (!consulta && !rapido) {
        try { m.complementos = await leitor.complementos(t, m, bimestre?.numero); } catch (e) { if (e instanceof SessaoExpirada) throw e; }
      }
      const n = contagens(m);
      const totalPendencias = Object.values(n).reduce((s, v) => s + (v ?? 0), 0);
      const reg = m.conteudo?.registradas ?? 0;
      const pend = m.conteudo?.pendentes?.length ?? 0;
      const item = {
        ...t,
        modulos: m, contagens: n, totalPendencias,
        // Campos de resumo usados nos cartões (Conteúdo Aplicado).
        pendentes: m.conteudo?.pendentes ?? [], registradas: reg,
        progresso: reg + pend ? reg / (reg + pend) : 1,
        status: m.conteudo?.erro ? 'erro' : totalPendencias > 0 ? 'pendente' : 'em-dia',
        erro: m.conteudo?.erro,
      };
      parciais.set(P.chaveVinculo(t.id, t.disciplina), item);
      aoProgresso({ etapa: etapaAtual, feitas: ++feitas, total });
      emitirParcial();
      return item;
    });

    let horario = anterior?.horario ?? [];
    if (!consulta) { try { horario = await leitor.horarioSemana(); } catch (e) { if (e instanceof SessaoExpirada) throw e; } }
    if (!consulta && !rapido) await guardarAlunos(leitor, turmas);
    const painel = { versao: 2, atualizadoEm: new Date().toISOString(), perfil: 'professor', bimestre, horario, ...(consulta ? { periodo } : {}), ...(rapido ? { rapida: true } : {}), incluiu, turmas: resultado };
    if (consulta) return painel;
    await armazenamento.gravarPainel(painel);
    // Verificação rápida não entra no histórico (os planos são os da leitura anterior), como no Android.
    if (!rapido) await armazenamento.registrarHistorico(painel);
    return painel;
  });
}

/** Estudantes que o Diário lista mas não estão mais cursando a turma. */
const foraDaTurma = (html) => new Set(P.alunos(html).filter((a) => !a.cursando).map((a) => a.id));

/**
 * Lista de estudantes de cada turma para a chamada offline, guardada neste computador a cada sincronização
 * do perfil Servidor. Reaproveita o Diário já lido; consulta extra só quando a lista falta ou tem mais de 3 dias.
 * Uma vez por dia, lê também a chamada já lançada dos últimos 30 dias nesta turma e componente, para avisar em
 * Lançar aula quem está faltando muito.
 */
async function guardarAlunos(leitor, turmas) {
  try {
    const d = await armazenamento.lerLancamentos();
    const listas = { ...(d.alunos ?? {}) };
    let mudou = false;
    const unicas = [...new Map(turmas.map((x) => [x.id, x])).values()];
    await emParalelo(unicas, CONCORRENCIA, async (t) => {
      const velha = !listas[t.id]?.em || Date.now() - Date.parse(listas[t.id].em) > 3 * 86400000;
      let lidos = [];
      try { lidos = await leitor.alunosDaTurma(t, velha); } catch (e) { if (e instanceof SessaoExpirada) throw e; }
      const alunos = lidos.filter((a) => a.cursando).map(({ id, numero, nome }) => ({ id, numero, nome }));
      const antes = listas[t.id];
      if (alunos.length) { listas[t.id] = { em: new Date().toISOString(), alunos, faltosos: antes?.faltosos, faltososEm: antes?.faltososEm }; mudou = true; }
      if (listas[t.id] && !(Date.now() - Date.parse(listas[t.id].faltososEm) < 20 * 3600000)) {
        try {
          const html = await leitor.diarioDosUltimosDias(t, 30);
          listas[t.id].faltosos = C.analisarFaltosos(t.id, t.nome, C.marcasFrequencia(html, t.disciplina), foraDaTurma(html)).filter((f) => f.emAndamento || f.motivos.includes('PERCENTUAL'))
            .map(({ alunoId, motivos, seguidos, emAndamento, desdeOInicio, percentual }) => ({ alunoId, motivos, seguidos, emAndamento, desdeOInicio, percentual }));
          listas[t.id].faltososEm = new Date().toISOString(); mudou = true;
        } catch (e) { if (e instanceof SessaoExpirada) throw e; }
      }
    });
    if (mudou) await armazenamento.gravarLancamentos({ ...(await armazenamento.lerLancamentos()), alunos: listas });
  } catch (e) { if (e instanceof SessaoExpirada) throw e; }
}

/**
 * Painel da coordenação (perfil Unidade escolar): pendências da escola inteira por professor,
 * atribuídas pelo horário de cada um. Conteúdo Aplicado sempre; Chamada e planos só se ligados nas
 * Configurações (são muitas consultas: uma ou mais por professor e componente).
 */
function sincronizarEscola(aoProgresso = () => {}) {
  return exclusivo('escola', async () => {
    const { leitor, config } = await prepararSessao(aoProgresso);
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
    const permitido = componenteDaCoordenacao(config);
    const foraDaArea = new Set(); // com uma área escolhida, quem só dá aula em outras não entra na lista nem em "sem horário"
    const diagnosticos = [];
    const comHorario = new Set(); // quem tem aulas no horário de hoje; o SGE também lista professores que já saíram da escola
    // Horários dos professores e Conteúdo Aplicado das turmas rodam ao mesmo tempo (metade do tempo de espera).
    const [, turmas] = await Promise.all([
      emParalelo(professores, 3, async (p) => {
        try {
          const r = await leitor.vinculosDocente(p, turmasEscola);
          if (config.coordArea && r.vinculos.length && !r.vinculos.some((v) => permitido(v.componente))) { foraDaArea.add(p.id); passo('Lendo horários e Conteúdo Aplicado'); return; }
          if (r.vinculos.length || r.diagnosticos.length) comHorario.add(p.id);
          r.vinculos.filter((v) => permitido(v.componente)).forEach((v) => vinculos.set(P.chaveVinculo(v.turmaId, v.componente), v));
          diagnosticos.push(...r.diagnosticos);
        } catch (e) { if (e instanceof SessaoExpirada) throw e; comHorario.add(p.id); diagnosticos.push({ professor: p.nome, tipo: 'erro', erro: e.message }); }
        passo('Lendo horários e Conteúdo Aplicado');
      }),
      emParalelo(turmasEscola, 3, async (t) => {
        let item;
        try { const c = await leitor.conteudoTurma(t.v, t.tp); item = { id: t.v, nome: t.t, pendencias: c.pendencias.filter((p) => permitido(p.disciplina)), atividades: config.verificarDescricao === false ? [] : (c.atividades ?? []).filter((a) => permitido(a.disciplina)), habilidades: config.conferirHabilidades === false ? [] : (c.habilidades ?? []).filter((h) => permitido(h.componente)), resumo: c.resumo }; }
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

    // Habilidades alinhadas por área, com o que já veio na página de cada turma (nenhuma consulta a mais). Só o bimestre atual.
    const nomeDoComponente = new Map([...vinculos.values()].map((v) => [P.normalizarSge(v.componente), v.componente]));
    const alinhamento = bimestre ? turmas.flatMap((t) => areas.alinhamentoPorArea((t.habilidades ?? []).filter((h) => h.data >= bimestre.inicio && h.data <= hoje))
      .map((a) => ({
        turmaId: t.id, turma: t.nome, area: a.area, comuns: a.comuns,
        componentes: a.componentes.map((c) => ({ ...c, componente: nomeDoComponente.get(c.componente) ?? c.componente.toUpperCase(), professor: vinculos.get(P.chaveVinculo(t.id, c.componente))?.professor?.nome ?? null })),
      }))) : [];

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
    const semHorario = professores.filter((p) => !comHorario.has(p.id) && !foraDaArea.has(p.id)).map((p) => p.nome);
    const semPendencia = ativos.filter((p) => !porProfessor.has(p.id)).map((p) => p.nome);

    const painel = {
      versao: 4, atualizadoEm: new Date().toISOString(), bimestre, bimestres, detalhes: { chamada: Boolean(config.coordChamada), planos: Boolean(config.coordPlanos), anoTodo: Boolean(config.verificarAnoTodo) },
      ...(config.coordArea ? { area: config.coordArea } : {}), alinhamento,
      turmas: turmas.map(({ atividades, habilidades, ...t }) => ({ id: t.id, nome: t.nome, dias: new Set(t.pendencias.map((p) => `${p.data}|${p.disciplina}`)).size, erro: t.erro })),
      professores: listaProfessores, semPendencia, semHorario, totalProfessores: ativos.length,
      diagnosticos: diagnosticos.slice(0, 200),
    };
    await armazenamento.gravarCoordenacao(painel);
    const { visaoPeriodo } = await import('./escolaVisao.mjs');
    await armazenamento.registrarHistoricoCoordenacao(visaoPeriodo(painel, 'bimestre')); // o histórico acompanha o bimestre atual
    // Ordem dos professores em dia: quem zerou primeiro (pelo histórico, já com a leitura de agora).
    const { emDiaDesde } = await import('./escolaVisao.mjs');
    painel.emDiaDesde = emDiaDesde(doHistoricoDaArea(await armazenamento.lerHistoricoCoordenacao(), painel.area), painel.semPendencia);
    await armazenamento.gravarCoordenacao(painel);
    return painel;
  });
}

/**
 * Coordenação: frequência entre componentes. Para cada turma, lê o Diário de Classe de todos os
 * componentes no período (semana, mês ou bimestre) e aponta estudante com presença numa aula e falta
 * em outra no mesmo dia. Só leitura.
 */
function verificarFrequencia(aoProgresso = () => {}) {
  return exclusivo('frequencia', async () => {
    const { leitor, config } = await prepararSessao(aoProgresso);
    if ((await leitor.perfil()) !== 'escola') throw new Error('O perfil ativo no SGE é Servidor (professor). Troque para Unidade escolar e verifique de novo.');
    const turmasEscola = await armazenamento.lerTurmasEscola();
    if (!turmasEscola.length) throw new Error('Ainda não conheço as turmas da escola. Sincronize a Coordenação primeiro.');
    const periodo = ['semana', 'mes', 'bimestre'].includes(config.periodoConsistencia) ? config.periodoConsistencia : 'semana';
    const hoje = P.hojeIso();
    // Datas dos bimestres: servem para o recorte "bimestre" e para a tela agrupar por bimestre e mês.
    let bimestres = [];
    try { bimestres = (await leitor.bimestres(turmasEscola[0].v)).map(({ numero, inicio, fim }) => ({ numero, inicio, fim })); } catch (e) { if (e instanceof SessaoExpirada) throw e; }
    const bimestre = periodo === 'bimestre' ? bimestres.find((b) => hoje >= b.inicio && hoje <= b.fim) ?? null : null;
    const janela = C.janelaConsistencia(periodo, hoje, bimestre);
    // Professor de cada (turma, componente), do último painel da coordenação.
    const coord = await armazenamento.lerCoordenacao();
    const professorDe = new Map();
    for (const p of coord?.professores ?? []) for (const it of p.itens ?? []) if (p.id) professorDe.set(P.chaveVinculo(it.turmaId, it.componente), p.nome);
    let feitas = 0;
    const total = turmasEscola.length;
    aoProgresso({ etapa: 'Comparando a frequência entre componentes', feitas, total });
    const turmas = await emParalelo(turmasEscola, CONCORRENCIA, async (t) => {
      let r;
      try {
        const comps = await leitor.componentesDoDiario(t.v);
        const falhas = []; const marcas = []; const fora = new Set();
        await emParalelo(comps, 3, async (c) => {
          try {
            const html = await leitor.diarioDoPeriodo(t.v, c.id, janela.inicio, janela.fim);
            marcas.push(...C.marcasFrequencia(html, c.nome));
            foraDaTurma(html).forEach((id) => fora.add(id));
          }
          catch (e) { if (e instanceof SessaoExpirada) throw e; falhas.push(c.nome); }
        });
        const itens = C.analisarConsistencia(t.v, t.t, marcas).map((i) => ({
          ...i, destoantes: i.destoantes.map((a) => ({ ...a, professor: professorDe.get(P.chaveVinculo(t.v, a.componente)) ?? null })),
        }));
        const justificativas = C.analisarJustificativas(t.v, t.t, marcas);
        r = { id: t.v, nome: t.t, componentes: comps.length, falhas, itens, justificativas, faltosos: C.analisarFaltosos(t.v, t.t, marcas, fora), erro: comps.length ? null : 'O SGE não listou componentes no Diário de Classe.' };
      } catch (e) { if (e instanceof SessaoExpirada) throw e; r = { id: t.v, nome: t.t, componentes: 0, falhas: [], itens: [], justificativas: [], faltosos: [], erro: e.message }; }
      aoProgresso({ etapa: 'Comparando a frequência entre componentes', feitas: ++feitas, total });
      return r;
    });
    const resultado = { geradoEm: new Date().toISOString(), periodo, inicio: janela.inicio, fim: janela.fim, bimestres, turmas };
    await armazenamento.gravarConsistencia(resultado);
    return resultado;
  });
}

/** Aulas de hoje e de amanhã do professor (quadro de horário do SGE). A interface cruza com o painel. */
function agenda() {
  return exclusivo('agenda', async () => {
    const sessao = session.fromPartition(PARTICAO);
    const leitor = criarLeitor(criarCliente(sessao));
    const dia = (n) => { const d = new Date(); d.setDate(d.getDate() + n); return P.hojeIso(d); };
    const dias = [];
    const config = await armazenamento.lerConfig();
    for (const n of [0, 1]) dias.push({ data: dia(n), aulas: await leitor.aulasDoDia(dia(n)), semAula: calendario.motivoSemAula(dia(n), config) });
    const resultado = { geradoEm: new Date().toISOString(), dias };
    await armazenamento.gravarAgenda(resultado);
    return resultado;
  });
}

module.exports = { doHistoricoDaArea, verificarFrequencia, agenda, sincronizar, sincronizarEscola, lerCache, SessaoExpirada, PerfilEscola };
