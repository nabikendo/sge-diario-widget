'use strict';
/**
 * Motor de sincronização: junta janela oculta + cliente HTTP + leitor e entrega à interface
 * painéis já limpos (professor e coordenação). A interface nunca vê HTML do SGE.
 * As peças comuns ficam em `./motor/` (apoio.js e escola.js).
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
const { PLANOS, VALIDADE_PLANOS_MS, CONCORRENCIA, emParalelo, contagens, componentePermitido } = require('./motor/apoio');
const { lerPainelEscola } = require('./motor/escola');

class PerfilEscola extends Error {
  constructor() { super('Perfil Unidade escolar ativo no SGE.'); this.name = 'PerfilEscola'; }
}

const lerCache = () => armazenamento.lerPainel();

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

/**
 * Lista de estudantes de cada turma para a chamada offline, guardada neste computador a cada sincronização
 * do perfil Servidor. Reaproveita o Diário já lido; consulta extra só quando a lista falta ou tem mais de 3 dias.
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
      if (alunos.length) { listas[t.id] = { em: new Date().toISOString(), alunos }; mudou = true; }
    });
    if (mudou) await armazenamento.gravarLancamentos({ ...(await armazenamento.lerLancamentos()), alunos: listas });
  } catch (e) { if (e instanceof SessaoExpirada) throw e; }
}

function sincronizarEscola(aoProgresso = () => {}) {
  return exclusivo('escola', async () => {
    const { leitor, config } = await prepararSessao(aoProgresso);
    return lerPainelEscola({ leitor, config, aoProgresso });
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
        const falhas = []; const marcas = [];
        await emParalelo(comps, 3, async (c) => {
          try { marcas.push(...C.marcasFrequencia(await leitor.diarioDoPeriodo(t.v, c.id, janela.inicio, janela.fim), c.nome)); }
          catch (e) { if (e instanceof SessaoExpirada) throw e; falhas.push(c.nome); }
        });
        const itens = C.analisarConsistencia(t.v, t.t, marcas).map((i) => ({
          ...i, destoantes: i.destoantes.map((a) => ({ ...a, professor: professorDe.get(P.chaveVinculo(t.v, a.componente)) ?? null })),
        }));
        r = { id: t.v, nome: t.t, componentes: comps.length, falhas, itens, erro: comps.length ? null : 'O SGE não listou componentes no Diário de Classe.' };
      } catch (e) { if (e instanceof SessaoExpirada) throw e; r = { id: t.v, nome: t.t, componentes: 0, falhas: [], itens: [], erro: e.message }; }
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

module.exports = { verificarFrequencia, agenda, sincronizar, sincronizarEscola, lerCache, SessaoExpirada, PerfilEscola };
