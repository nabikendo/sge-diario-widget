'use strict';
/**
 * Leitura do SGE: porta de `SgeReadClient.turmas()`, `grade()`, `conteudos()` e `janelaDoFiltro()`.
 * Rotas e parâmetros são exatamente os do Android, para os dois apps verem os mesmos dados.
 * Turmas/horário ficam em `./leitura/turmas.js` e planos/PEI em `./leitura/planos.js`.
 */
const cheerio = require('cheerio');
const P = require('./parsing');
const C = require('./complementos');
const { criarLeituraTurmas } = require('./leitura/turmas');
const { criarPlanos } = require('./leitura/planos');

function criarLeitor(cliente, { incluir = new Set(), tiposSalvos = null } = {}) {
  const grades = new Map();
  const gradesTurma = new Map(); // turmaId -> Promise<Array> (evita 1 GET por componente)
  const paginasPlanejamento = new Map(); // turmaId -> Promise<string> (evita 3 GETs por turma)
  const janelas = new Map();
  let bimestreZeroPromessa = null;
  const periodicidades = new Map();
  const turmasSge = criarLeituraTurmas(cliente, { incluir, tiposSalvos });

  /** Lista de componentes curriculares da turma (uma única consulta por turmaId, deduplicada em paralelo). */
  function gradesDaTurma(turmaId) {
    if (!gradesTurma.has(turmaId)) {
      const p = cliente.json('/PlanejamentoTurma/CarregueGradesEscolares', { turmaId })
        .then((r) => r.grades ?? [])
        .catch((e) => { gradesTurma.delete(turmaId); throw e; });
      gradesTurma.set(turmaId, p);
    }
    return gradesTurma.get(turmaId);
  }

  /** Código do componente curricular (GradeEscolarId) da turma. */
  async function grade(t) {
    const chave = `${t.id}/${t.disciplina}`;
    if (!grades.has(chave)) {
      const lista = await gradesDaTurma(t.id);
      const achada = lista.filter((g) => String(g.Descricao || '').trim().toLowerCase() === t.disciplina.toLowerCase());
      if (achada.length !== 1) throw new Error(`Componente não identificado: ${t.disciplina}`);
      grades.set(chave, String(achada[0].Codigo));
    }
    return grades.get(chave);
  }

  /** Página de planejamentos da turma (uma consulta por turmaId, reutilizada para Plano de aula, Curso e PEI). */
  function paginaDePlanejamento(turmaId) {
    if (!paginasPlanejamento.has(turmaId)) {
      const p = cliente.requisicao('/planejamentoturma', { turmaId })
        .catch((e) => { paginasPlanejamento.delete(turmaId); throw e; });
      paginasPlanejamento.set(turmaId, p);
    }
    return paginasPlanejamento.get(turmaId);
  }

  /** Datas de um bimestre pedidas ao SGE (null se não fizer sentido como bimestre: 30 a 140 dias). */
  async function janelaDoBimestre(param, turmaId) {
    try {
      const j = await cliente.json('/NotasFaltas/ObtenhaInicioFimParametros', { turmaId, bimestre: param, mes: '' });
      const inicio = P.dataIso(j.dataInicio); const fim = P.dataIso(j.dataFim);
      const dias = (Date.parse(fim) - Date.parse(inicio)) / 86_400_000;
      return fim >= inicio && dias >= 30 && dias <= 140 ? { inicio, fim } : null;
    } catch { return null; }
  }

  async function ehBimestreZero(turmaId) {
    if (!bimestreZeroPromessa) {
      bimestreZeroPromessa = janelaDoBimestre('0', turmaId).then((r) => {
        if (r) janelas.set(`${turmaId}|1`, Promise.resolve(r)); // reaproveita o 1º bimestre já lido!
        return r !== null;
      }).catch((e) => { bimestreZeroPromessa = null; throw e; });
    }
    return bimestreZeroPromessa;
  }

  async function obterJanelaBimestre(turmaId, n) {
    const zero = await ehBimestreZero(turmaId);
    const chave = `${turmaId}|${n}`;
    if (!janelas.has(chave)) {
      const p = janelaDoBimestre(String(zero ? n - 1 : n), turmaId);
      janelas.set(chave, p);
    }
    return janelas.get(chave);
  }

  /** Janelas dos 4 bimestres em paralelo (as que o SGE informa). */
  async function bimestres(turmaId) {
    await ehBimestreZero(turmaId);
    const resultados = await Promise.all([1, 2, 3, 4].map(async (n) => {
      const j = await obterJanelaBimestre(turmaId, n);
      return j ? { numero: n, ...j } : null;
    }));
    return resultados.filter(Boolean);
  }

  /** Bimestre que contém hoje (os 4 bimestres são consultados em paralelo e cacheados). */
  async function bimestreAtual(turmaId) {
    const hoje = P.hojeIso();
    const lista = await bimestres(turmaId);
    return lista.find((j) => hoje >= j.inicio && hoje <= j.fim) ?? null;
  }

  const calendarios = new Map(); // HTML do Conteúdo Aplicado, reaproveitado na cobertura dos planos

  /** Conteúdo Aplicado da turma no bimestre atual. */
  async function conteudos(t, janela) {
    const j = await cliente.json('/Conteudo/CarregarDadosConteudoAplicado', {
      TurmaId: t.id, TipoDeTurma: '0', GradeEscolarId: await grade(t),
      StatusConteudoAplicado: '', DataInicio: '', DataFinal: '',
    });
    calendarios.set(`${t.id}/${t.disciplina}`, j.html);
    return P.conteudos(j.html, t.disciplina, P.hojeIso(), janela);
  }

  const limitesLetivos = new Map();
  function limites(turmaId) {
    if (!limitesLetivos.has(turmaId)) {
      const p = cliente.json('/NotasFaltas/ObtenhaInicioFimParametros', { turmaId, bimestre: '', mes: '' })
        .then((j) => ({ inicio: P.dataIso(j.dataInicio), fim: P.dataIso(j.dataFim) }))
        .catch((e) => { limitesLetivos.delete(turmaId); throw e; });
      limitesLetivos.set(turmaId, p);
    }
    return limitesLetivos.get(turmaId);
  }

  /** Frequência não concluída (filtro oficial do SGE) no bimestre atual. Porta de `frequencia()`. */
  const htmlFrequencia = new Map();

  async function frequencia(t, janela) {
    const letivo = await limites(t.id);
    const hoje = P.hojeIso();
    const fim = letivo.fim < hoje ? letivo.fim : hoje;
    if (fim < letivo.inicio) return { datas: [], detalhe: 'Período letivo ainda não iniciado.' };
    const ini = janela && janela.inicio > letivo.inicio ? janela.inicio : letivo.inicio;
    const ate = janela && janela.fim < fim ? janela.fim : fim;
    if (ate < ini) return { datas: [], detalhe: 'Ainda não há aulas neste bimestre até hoje.' };
    const r = await cliente.json('/NotasFaltas/ListarFrequencia', {
      turmaId: t.id, gradeEscolarId: await grade(t), bimestre: '', mes: '',
      dataInicial: P.paraBr(ini), dataFinal: P.paraBr(ate), frequenciaNaoConcluida: 'true',
    }, { post: true });
    if (!String(r.html || '').trim()) {
      const msg = ['mensagem', 'Mensagem', 'message', 'erro'].map((k) => r[k]).find((v) => v && String(v).trim());
      if (msg && /nenhum|não há|nao ha|sem registro|não encontr|não (foram|foi) encontr/i.test(msg)) return { datas: [], detalhe: `O SGE informou: ${String(msg).slice(0, 120)}` };
      throw new Error(`O SGE respondeu sem a tabela de frequência${msg ? `: ${String(msg).slice(0, 120)}` : ''}`);
    }
    htmlFrequencia.set(t.id, r.html);
    return { datas: P.frequencia(r.html, ate, ini) };
  }

  /**
   * Estudantes da turma para a chamada offline. Usa o Diário já lido na sincronização; com `consultar`,
   * lê os últimos 30 dias sem o filtro quando o diário não trouxe células. Só leitura.
   */
  async function alunosDaTurma(t, consultar = false) {
    const doCache = P.alunos(htmlFrequencia.get(t.id));
    if (doCache.length || !consultar) return doCache;
    const fim = P.hojeIso();
    const d = new Date(`${fim}T12:00:00`); d.setDate(d.getDate() - 30);
    const inicio = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
    const r = await cliente.json('/NotasFaltas/ListarFrequencia', {
      turmaId: t.id, gradeEscolarId: await grade(t), bimestre: '', mes: '', dataInicial: P.paraBr(inicio), dataFinal: P.paraBr(fim), frequenciaNaoConcluida: 'false',
    }, { post: true });
    return P.alunos(r.html);
  }

  /** Estudantes do Diário de Classe por turma (para o PEI contar só quem está cursando). */
  const alunosPorTurma = new Map();
  function alunosParaPei(t) {
    if (!alunosPorTurma.has(t.id)) {
      const p = alunosDaTurma(t, true).catch((e) => {
        if (e.name === 'SessaoExpirada') { alunosPorTurma.delete(t.id); throw e; }
        return [];
      });
      alunosPorTurma.set(t.id, p);
    }
    return alunosPorTurma.get(t.id);
  }

  const estadoPei = { formatoConfirmado: false };
  const planosSge = criarPlanos({
    cliente, grade, paginaDePlanejamento, calendarios, limites, alunosParaPei,
    obterJanelaBimestre, periodicidades, estadoPei,
  });

  /* ---------- Coordenação (perfil Unidade escolar) ---------- */
  /** Aulas sem conteúdo de uma turma, em todos os componentes (uma consulta por turma). */
  async function pendenciasConteudoTurma(turmaId, tipo) {
    return (await conteudoTurma(turmaId, tipo)).pendencias;
  }

  /** Mesma consulta, com o Resumo de Registros da turma inteira (faltantes por componente). */
  async function conteudoTurma(turmaId, tipo) {
    const j = await cliente.json('/Conteudo/CarregarDadosConteudoAplicado', {
      TurmaId: turmaId, TipoDeTurma: tipo || '0', GradeEscolarId: '', StatusConteudoAplicado: '', DataInicio: '', DataFinal: '',
    });
    let resumo = null; try { resumo = C.resumoRegistros(j.html); } catch { /* sem resumo */ }
    return { pendencias: P.pendenciasCoordenacao(j.html, P.hojeIso()), atividades: P.atividadesVazias(j.html), resumo };
  }

  /* ---------- Leituras complementares ---------- */
  let letivosPromessa = null;
  function diasLetivosEscola() {
    if (!letivosPromessa) {
      letivosPromessa = (async () => {
        try {
          const id = C.calendarioDaEscola(P.htmlDaResposta(await cliente.requisicao('/calendarioescolar/calendarioescolar')));
          const j = id ? await cliente.json('/CalendarioEscolar/GetCalculaMesCalendarioEscolar', { calendarioId: id }) : null;
          const dias = j ? C.diasLetivos(j.html || '') : new Set();
          return dias.size ? dias : null;
        } catch (e) {
          if (e.name === 'SessaoExpirada') { letivosPromessa = null; throw e; }
          return null;
        }
      })();
    }
    return letivosPromessa;
  }

  /** Resumo, situação dos conteúdos, notas não lançadas, periodicidade e pendências fora do calendário. */
  async function complementos(t, m, bimestreNumero) {
    const html = calendarios.get(`${t.id}/${t.disciplina}`);
    let resumo = null; let situacao = null; let notas = null;
    if (html) { try { resumo = C.resumoRegistros(html); } catch { /* */ } try { situacao = C.situacaoConteudos(html, t.disciplina); } catch { /* */ } }
    try {
      notas = C.notasSemLancamento(P.htmlDaResposta(await cliente.requisicao('/notasfaltas/porgradeescolar', { turmaId: t.id, gradeEscolarId: await grade(t), disciplinaNome: t.disciplina })));
    } catch (e) { if (e.name === 'SessaoExpirada') throw e; }
    const dias = await diasLetivosEscola();
    const pendentes = [...new Set([...(m.conteudo?.pendentes ?? []), ...(m.frequencia?.datas ?? [])])];
    return {
      resumo, resumoComponente: C.resumoDoComponente(resumo, t.disciplina), situacao, notas, bimestre: bimestreNumero ?? null, notasAtrasadas: C.notasAtrasadas(notas, bimestreNumero),
      periodicidade: periodicidades.get(`${t.id}/${t.disciplina}`) ?? {},
      foraDoCalendario: dias ? pendentes.filter((d) => !dias.has(d)).sort() : [], calendarioLido: Boolean(dias),
    };
  }


  /** Componentes do Diário de Classe da turma (no perfil Unidade escolar vêm todos). */
  async function componentesDoDiario(turmaId) {
    const $ = cheerio.load(P.htmlDaResposta(await cliente.requisicao(`/notasfaltas/frequencia/${turmaId}`)));
    return $('#DisciplinaId option').toArray().map((o) => ({ id: ($(o).attr('value') || '').trim(), nome: $(o).text().trim() })).filter((o) => o.id);
  }

  /** Diário de Classe completo de um componente no intervalo (busca de leitura, como no Android). */
  async function diarioDoPeriodo(turmaId, gradeId, inicio, fim) {
    const r = await cliente.json('/NotasFaltas/ListarFrequencia', {
      turmaId, gradeEscolarId: gradeId, bimestre: '', mes: '', dataInicial: P.paraBr(inicio), dataFinal: P.paraBr(fim), frequenciaNaoConcluida: 'false',
    }, { post: true });
    return String(r.html || '');
  }

  return {
    alunosDaTurma, bimestres, aulasDoDia: turmasSge.aulasDoDia, perfil: turmasSge.perfil, turmas: turmasSge.turmas, grade,
    bimestreAtual, conteudos, frequencia, planos: planosSge.planos, professoresDaEscola: turmasSge.professoresDaEscola,
    vinculosDocente: turmasSge.vinculosDocente, pendenciasConteudoTurma, conteudoTurma, complementos,
    horarioSemana: turmasSge.horarioSemana, componentesDoDiario, diarioDoPeriodo, diasLetivosEscola,
  };
}

module.exports = { criarLeitor };
