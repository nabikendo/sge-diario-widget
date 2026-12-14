'use strict';
/**
 * Leitura do SGE: porta de `SgeReadClient.turmas()`, `grade()`, `conteudos()` e `janelaDoFiltro()`.
 * Rotas e parâmetros são exatamente os do Android, para os dois apps verem os mesmos dados.
 */
const cheerio = require('cheerio');
const P = require('./parsing');
const C = require('./complementos');
const A = require('./areas');

function criarLeitor(cliente, { incluir = new Set() } = {}) {
  const grades = new Map();
  const janelas = new Map();
  let bimestreZero = null;

  /** Turmas do professor = quadro de horário × opções de turma (HTML ou lidas pela janela oculta). */
  async function turmas(opcoesDaJanela = []) {
    const home = await cliente.requisicao('/', {}, { ajax: false });
    const { professor, tipo, perfilEscola } = P.identidadeHorario(await cliente.requisicao('/horariodeauladoprofessor'));
    const hoje = P.paraBr(P.hojeIso());
    const quadro = await cliente.json('/HorarioDeAulaDoProfessor/QuadroHorarioProfessor', {
      dataReferencia: hoje, tipo, colaboradorId: professor, escolaId: '', turno: '', somenteConflitos: 'false',
    });
    let opcoes = P.opcoesTurma(home);
    if (!opcoes.length) opcoes = opcoesDaJanela.map((o) => ({ valor: o.v, desc: P.normalizar(o.d), escola: o.e, tipo: o.t }));
    if (!opcoes.length) throw new Error('O SGE não listou as turmas na página inicial. Entre no SGE e tente sincronizar de novo.');
    return { perfilEscola, turmas: P.turmasDoQuadro(quadro.html, opcoes, incluir) };
  }

  /** Aulas do professor num dia (quadro de horário com a data de referência). */
  // O quadro é semanal: hoje e amanhã na mesma semana usam uma consulta só.
  const quadros = new Map();
  function quadroDaSemana(iso) {
    const d = new Date(`${iso}T12:00:00`); d.setDate(d.getDate() - d.getDay());
    const semana = P.hojeIso(d);
    if (!quadros.has(semana)) {
      const p = (async () => {
        const { professor, tipo } = P.identidadeHorario(await cliente.requisicao('/horariodeauladoprofessor'));
        return (await cliente.json('/HorarioDeAulaDoProfessor/QuadroHorarioProfessor', {
          dataReferencia: P.paraBr(iso), tipo, colaboradorId: professor, escolaId: '', turno: '', somenteConflitos: 'false',
        })).html;
      })();
      p.catch(() => quadros.delete(semana)); // falhou: a próxima chamada tenta de novo
      quadros.set(semana, p);
    }
    return quadros.get(semana);
  }

  async function aulasDoDia(iso) {
    return P.aulasDoQuadro(await quadroDaSemana(iso), iso);
  }

  /** Código do componente curricular (GradeEscolarId) da turma. */
  async function grade(t) {
    const chave = `${t.id}/${t.disciplina}`;
    if (!grades.has(chave)) {
      const { grades: lista = [] } = await cliente.json('/PlanejamentoTurma/CarregueGradesEscolares', { turmaId: t.id });
      const achada = lista.filter((g) => String(g.Descricao || '').trim().toLowerCase() === t.disciplina.toLowerCase());
      if (achada.length !== 1) throw new Error(`Componente não identificado: ${t.disciplina}`);
      grades.set(chave, String(achada[0].Codigo));
    }
    return grades.get(chave);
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

  /** Bimestre que contém hoje (a numeração 0- ou 1-based é detectada uma vez, como no Android). */
  async function bimestreAtual(turmaId) {
    if (bimestreZero === null) bimestreZero = (await janelaDoBimestre('0', turmaId)) !== null;
    const hoje = P.hojeIso();
    for (let n = 1; n <= 4; n++) {
      const chave = `${turmaId}|${n}`;
      if (!janelas.has(chave)) janelas.set(chave, await janelaDoBimestre(String(bimestreZero ? n - 1 : n), turmaId));
      const j = janelas.get(chave);
      if (j && hoje >= j.inicio && hoje <= j.fim) return { numero: n, ...j };
    }
    return null;
  }

  /** Janelas dos 4 bimestres (as que o SGE informa). */
  async function bimestres(turmaId) {
    if (bimestreZero === null) bimestreZero = (await janelaDoBimestre('0', turmaId)) !== null;
    const lista = [];
    for (let n = 1; n <= 4; n++) {
      const chave = `${turmaId}|${n}`;
      if (!janelas.has(chave)) janelas.set(chave, await janelaDoBimestre(String(bimestreZero ? n - 1 : n), turmaId));
      const j = janelas.get(chave);
      if (j) lista.push({ numero: n, ...j });
    }
    return lista;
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
  async function limites(turmaId) {
    if (!limitesLetivos.has(turmaId)) {
      const j = await cliente.json('/NotasFaltas/ObtenhaInicioFimParametros', { turmaId, bimestre: '', mes: '' });
      limitesLetivos.set(turmaId, { inicio: P.dataIso(j.dataInicio), fim: P.dataIso(j.dataFim) });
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

  /**
   * Planos de aula, de curso e PEI: registros existentes + documentos ausentes (cobertura). Porta de `planos()`/`ausentes()`.
   * `referencia` ({ codigo, base }) só vem da coordenação, para quem nunca cadastrou: a periodicidade de um colega
   * da mesma área (ou a padrão: bimestral, semestral no PEI) substitui a que o SGE ainda não tem. O resultado leva `estimado` com a base.
   */
  async function planos(t, tipoNome, { referencia = null } = {}) {
    // Projeto integrador: o Plano de aula (no SGE, o de eletiva semestral) não é cobrado; só o Plano de curso.
    if (/^plano de aula/i.test(tipoNome) && A.ehProjetoIntegrador(t.disciplina)) {
      return { total: 0, pendentes: 0, aguardando: 0, aprovados: 0, ausentes: 0, naoSeAplica: true, detalhe: 'Projeto integrador: só o Plano de curso é cobrado.' };
    }
    const pagina = cheerio.load(await cliente.requisicao('/planejamentoturma', { turmaId: t.id }));
    const opcoes = pagina('#TipoDeRegistroPedagogicoId option').toArray().map((o) => pagina(o));
    const igual = opcoes.filter((o) => o.text().trim().toLowerCase() === tipoNome.toLowerCase());
    const prefixo = opcoes.filter((o) => o.text().trim().toLowerCase().startsWith(tipoNome.toLowerCase()));
    const escolhido = igual.length === 1 ? igual[0] : prefixo.length === 1 ? prefixo[0] : null;
    if (!escolhido) return { indisponivel: true, detalhe: `Tipo "${tipoNome}" não existe para esta turma no SGE.` };
    const tipo = escolhido.attr('value');
    const r = await cliente.json('/PlanejamentoTurma/PartialPlanejamentos', {
      TurmaId: t.id, TipoDeRegistroPedagogicoId: tipo, GradeEscolarId: await grade(t),
      AtividadeDeAEEId: '', ModuloUnidadeCurricularId: '', Situacao: '', Periodos: '[]',
    });
    const existentes = P.planos(r.html);
    // Referência só para quem não tem nenhum registro deste tipo (nunca cadastrou).
    const emprestada = referencia && existentes.total === 0 ? referencia : null;
    try {
      ultimaPeriodicidade = null;
      const { ausentes, semDatas, codigo, avisoCursando, usouReferencia, base } = await ausentesPlanos(t, tipo, r.html, emprestada);
      const periodicidade = ultimaPeriodicidade;
      if (periodicidade && !usouReferencia) { const k = `${t.id}/${t.disciplina}`; periodicidades.set(k, { ...(periodicidades.get(k) ?? {}), [tipoNome]: periodicidade }); }
      return {
        ...existentes, ausentes, pendentes: existentes.pendentes + ausentes, parcial: semDatas.length > 0, semDatas, periodicidade,
        periodicidadeCodigo: codigo, ...(usouReferencia ? { estimado: base } : {}), ...(avisoCursando ? { avisoCursando } : {}),
      };
    } catch (e) {
      if (e.name === 'SessaoExpirada') throw e;
      return { ...existentes, ausentes: null, coberturaErro: e.message, ...(e.naoDefinida ? { naoDefinida: true } : {}) };
    }
  }

  /** Estudantes do Diário de Classe por turma (para o PEI contar só quem está cursando). */
  const alunosPorTurma = new Map();
  let formatoPeiConfirmado = false; // algum código de elegível ao PEI já bateu com o AlunoTurmaId do diário nesta leitura
  async function alunosParaPei(t) {
    if (!alunosPorTurma.has(t.id)) {
      let lista = [];
      try { lista = await alunosDaTurma(t, true); } catch (e) { if (e.name === 'SessaoExpirada') throw e; }
      alunosPorTurma.set(t.id, lista);
    }
    return alunosPorTurma.get(t.id);
  }

  async function ausentesPlanos(t, tipo, listaHtml, referencia = null) {
    const gradeId = await grade(t);
    const form = cheerio.load(await cliente.requisicao('/PlanejamentoTurma/Editar/0', { tipoDeTurma: '0', tipoDeRegistroPedagogicoId: tipo, gradeEscolarId: gradeId, turmaId: t.id }));
    const config = await cliente.json('/PlanejamentoTurma/CarregarConfiguracoes', { gradeEscolarId: gradeId, turmaId: t.id, tipoDeRegistroPedagogicoId: tipo, componentesAssociados: '[]' });
    const definida = 'exibirPeriodicidade' in config && !config.exibirPeriodicidade;
    if (!definida && !referencia) throw Object.assign(new Error('A periodicidade precisa ser definida pelo professor'), { naoDefinida: true });
    let periodicidade;
    let periodos;
    if (definida) {
      periodicidade = (form('#TipoPeriodicidade').attr('value') || '').trim();
      if (!periodicidade) throw new Error('Periodicidade não identificada');
      ({ periodos = [] } = await cliente.json('/PlanejamentoTurma/CarreguePeriodos', { GradeEscolarId: gradeId, Periodicidade: '', TurmaId: t.id, TipoDeRegistroPedagogicoId: tipo }));
    } else {
      // Periodicidade emprestada: a do colega da mesma área, ou a padrão (bimestral; semestral no PEI), do próprio seletor do SGE.
      const padrao = form('#AlunosTurmaId').length ? 'semestral' : 'bimestral';
      const carregar = async (codigo) => (codigo ? (await cliente.json('/PlanejamentoTurma/CarreguePeriodos', { GradeEscolarId: gradeId, Periodicidade: codigo, TurmaId: t.id, TipoDeRegistroPedagogicoId: tipo })).periodos ?? [] : []);
      periodicidade = referencia.codigo ?? P.codigoPeriodicidade(form.html(), referencia.base);
      periodos = await carregar(periodicidade);
      if (!periodos.length && referencia.codigo) {
        // O código do colega não serviu para esta turma/componente: vale a periodicidade padrão do seletor do SGE.
        periodicidade = P.codigoPeriodicidade(form.html(), padrao);
        periodos = await carregar(periodicidade);
        if (periodos.length) referencia = { codigo: null, base: padrao };
      }
      if (!periodos.length && referencia.base === 'bimestral' && !form('#AlunosTurmaId').length) {
        periodos = [1, 2, 3, 4].map((n) => ({ Codigo: `bimestre-${n}`, Descricao: `${n}º Bimestre` })); // sem código no SGE: os 4 bimestres
      }
      if (!periodos.length) throw new Error('O SGE não devolveu os períodos da periodicidade de referência');
    }
    ultimaPeriodicidade = C.periodicidade(periodos.map((p) => p.Descricao));
    const calendario = calendarios.get(`${t.id}/${t.disciplina}`);
    if (!calendario) throw new Error('Calendário de aulas não verificado');
    const meses = P.mesesComAula(calendario);
    const letivo = await limites(t.id);
    const hoje = P.hojeIso();
    const lista = cheerio.load(listaHtml);
    const tabela = lista('#tabela_planejamentos');
    const cab = tabela.find('thead th').toArray().map((th) => lista(th).text().trim().toLowerCase());
    const iPeriodo = cab.indexOf('período');
    if (iPeriodo < 0) throw new Error('Coluna Período ausente');
    const existentes = new Set(tabela.find('tbody tr').toArray().map((tr) => lista(tr).find('td').eq(iPeriodo).text().trim().toLowerCase()).filter(Boolean));
    const pei = form('#AlunosTurmaId').length > 0;

    // PEI: alunos já cobertos em cada período (lidos dos registros existentes).
    const atribuicoes = new Map();
    if (pei) {
      const ids = new Set(tabela.find('.checkbox_item[data-id]').toArray().map((el) => lista(el).attr('data-id')));
      tabela.find('[onclick]').each((_, el) => { const m = /carregarPaginaEditarPlanejamento\((\d+)\)/.exec(lista(el).attr('onclick')); if (m) ids.add(m[1]); });
      for (const id of ids) {
        const reg = cheerio.load(await cliente.requisicao('/PlanejamentoTurma/Editar', { id, acessoPelaTurma: 'true', tipoDeTurma: '0' }));
        const alunos = reg('#AlunosTurmaId option[selected]').toArray().map((o) => reg(o).attr('value')).filter(Boolean);
        let pers = reg('#Periodo option[selected]').toArray().map((o) => reg(o).attr('value'));
        if (!pers.length) pers = reg('input#Periodo[value]').toArray().map((o) => reg(o).attr('value')).filter(Boolean);
        if (!alunos.length || !pers.length) throw new Error('Vínculos do PEI não identificados');
        for (const p of pers) { if (!atribuicoes.has(p)) atribuicoes.set(p, new Set()); alunos.forEach((a) => atribuicoes.get(p).add(a)); }
      }
    }

    let ausentes = 0;
    let avisoCursando = null;
    const semDatas = [];
    for (const periodo of periodos) {
      const codigo = String(periodo.Codigo);
      const descricao = String(periodo.Descricao ?? '');
      let janela = P.janelaOuNull(descricao, codigo, Number(letivo.inicio.slice(0, 4)));
      if (!janela) { const n = P.numeroBimestre(descricao); if (n) janela = await janelaNumero(n, t.id); }
      if (!janela) { semDatas.push(`${descricao.trim().slice(0, 30)} (cód. ${codigo})`); continue; }
      if (janela.inicio > hoje || janela.inicio > letivo.fim || janela.fim < letivo.inicio) continue;
      const mesHoje = hoje.slice(0, 7);
      const temAula = [...meses].some((m) => m >= janela.inicio.slice(0, 7) && m <= janela.fim.slice(0, 7) && m <= mesHoje);
      if (!temAula) continue;
      if (!pei) { if (!existentes.has(descricao.trim().toLowerCase())) ausentes++; continue; }
      const { alunos = [] } = await cliente.json('/PlanejamentoTurma/ObtenhaAlunosElegiveis', {
        planejamentoId: '0', turmaId: t.id, tipoDeRegistroPedagogicoId: tipo, gradeEscolarId: gradeId, periodicidade, periodos: codigo,
      });
      const cobertos = atribuicoes.get(codigo) ?? new Set();
      // Só estudantes cursando (Diário de Classe, "somente ativos"): transferidos e quem não aparece não contam.
      const idsConhecidos = [...atribuicoes.values()].flatMap((x) => [...x]);
      const { codigos, conferido, formatoConfirmado } = A.filtrarCursando(alunos, await alunosParaPei(t), { idsConhecidos, formatoConfirmado: formatoPeiConfirmado });
      if (formatoConfirmado) formatoPeiConfirmado = true;
      if (!conferido && alunos.length) avisoCursando = 'Situação dos estudantes não conferida no Diário de Classe: PEIs contados sem o filtro de cursando.';
      ausentes += new Set(codigos.filter((a) => !cobertos.has(a))).size;
    }
    return { ausentes, semDatas, codigo: definida ? periodicidade : null, avisoCursando, usouReferencia: !definida, base: definida ? null : referencia.base };
  }

  async function janelaNumero(n, turmaId) {
    if (bimestreZero === null) bimestreZero = (await janelaDoBimestre('0', turmaId)) !== null;
    return janelaDoBimestre(String(bimestreZero ? n - 1 : n), turmaId);
  }

  /* ---------- Coordenação (perfil Unidade escolar) ---------- */
  async function perfil() { return P.perfilAtivo(await cliente.requisicao('/horariodeauladoprofessor')); }

  async function professoresDaEscola() {
    const lista = P.professores(await cliente.requisicao('/horariodeauladoprofessor'));
    if (!lista.length) throw new Error('O SGE não retornou a lista de professores do perfil Unidade escolar.');
    return lista;
  }

  async function vinculosDocente(professor, turmasEscola) {
    const formResp = await cliente.requisicao('/horariodeauladoprofessor');
    const form = cheerio.load(P.htmlDaResposta(formResp));
    const escola = (form('#EscolaId').attr('value') || form('#EscolaId option[selected]').attr('value') || '').trim();
    const q = await cliente.json('/HorarioDeAulaDoProfessor/QuadroHorarioProfessor', {
      dataReferencia: P.paraBr(P.hojeIso()), tipo: P.tipoHorario(formResp), colaboradorId: professor.id,
      escolaId: escola, turno: '', somenteConflitos: 'false',
    });
    return P.analisarVinculos(q.html, professor, turmasEscola);
  }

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
    return { pendencias: P.pendenciasCoordenacao(j.html, P.hojeIso()), resumo };
  }

  /* ---------- Leituras complementares ---------- */
  let ultimaPeriodicidade = null;
  const periodicidades = new Map();
  let letivos; // undefined = não lido; null = SGE não devolveu
  async function diasLetivosEscola() {
    if (letivos !== undefined) return letivos;
    try {
      const id = C.calendarioDaEscola(P.htmlDaResposta(await cliente.requisicao('/calendarioescolar/calendarioescolar')));
      const j = id ? await cliente.json('/CalendarioEscolar/GetCalculaMesCalendarioEscolar', { calendarioId: id }) : null;
      const dias = j ? C.diasLetivos(j.html || '') : new Set();
      letivos = dias.size ? dias : null;
    } catch (e) { if (e.name === 'SessaoExpirada') throw e; letivos = null; }
    return letivos;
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

  /** Quadro de horário completo da semana (todas as aulas do professor). */
  async function horarioSemana() { return C.quadroSemana(await quadroDaSemana(P.hojeIso())); }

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

  return { alunosDaTurma, bimestres, aulasDoDia, perfil, turmas, grade, bimestreAtual, conteudos, frequencia, planos, professoresDaEscola, vinculosDocente, pendenciasConteudoTurma, conteudoTurma, complementos, horarioSemana, componentesDoDiario, diarioDoPeriodo, diasLetivosEscola };
}

module.exports = { criarLeitor };
