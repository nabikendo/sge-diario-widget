'use strict';
/** Planos de aula, de curso e PEI: leitura, cobertura e conferência de habilidades. */
const cheerio = require('cheerio');
const P = require('../parsing');
const C = require('../complementos');
const A = require('../areas');

function criarPlanos({
  cliente, grade, paginaDePlanejamento, calendarios, limites, alunosParaPei,
  obterJanelaBimestre, periodicidades, estadoPei,
}) {
  /**
   * Planos de aula, de curso e PEI: registros existentes + documentos ausentes (cobertura). Porta de `planos()`/`ausentes()`.
   * `referencia` ({ codigo, base }) só vem da coordenação, para quem nunca cadastrou: a periodicidade de um colega
   * da mesma área (ou a padrão: bimestral, semestral no PEI) substitui a que o SGE ainda não tem. O resultado leva `estimado` com a base.
   */
  async function planos(t, tipoNome, { referencia = null, conferirHabilidades = null } = {}) {
    // Projeto integrador: o Plano de aula (no SGE, o de eletiva semestral) não é cobrado; só o Plano de curso.
    if (/^plano de aula/i.test(tipoNome) && A.ehProjetoIntegrador(t.disciplina)) {
      return { total: 0, pendentes: 0, aguardando: 0, aprovados: 0, ausentes: 0, naoSeAplica: true, detalhe: 'Projeto integrador: só o Plano de curso é cobrado.' };
    }
    const pagina = cheerio.load(await paginaDePlanejamento(t.id));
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
    // Plano de aula: confere se a habilidade de cada conteúdo do bimestre está no plano do mesmo período (só aviso).
    let habilidades;
    if (conferirHabilidades && /^plano de aula/i.test(tipoNome) && existentes.total > 0) {
      try { habilidades = await habilidadesForaDoPlano(t, r.html, conferirHabilidades.janela ?? null); }
      catch (e) { if (e.name === 'SessaoExpirada') throw e; habilidades = { erro: e.message }; }
    }
    const comHabilidades = (o) => (habilidades ? { ...o, habilidades } : o);
    // Referência só para quem não tem nenhum registro deste tipo (nunca cadastrou).
    const emprestada = referencia && existentes.total === 0 ? referencia : null;
    try {
      const { ausentes, semDatas, codigo, avisoCursando, usouReferencia, base, periodicidade } = await ausentesPlanos(t, tipo, r.html, emprestada);
      if (periodicidade && !usouReferencia) { const k = `${t.id}/${t.disciplina}`; periodicidades.set(k, { ...(periodicidades.get(k) ?? {}), [tipoNome]: periodicidade }); }
      return comHabilidades({
        ...existentes, ausentes, pendentes: existentes.pendentes + ausentes, parcial: semDatas.length > 0, semDatas, periodicidade,
        periodicidadeCodigo: codigo, ...(usouReferencia ? { estimado: base } : {}), ...(avisoCursando ? { avisoCursando } : {}),
      });
    } catch (e) {
      if (e.name === 'SessaoExpirada') throw e;
      return comHabilidades({ ...existentes, ausentes: null, coberturaErro: e.message, ...(e.naoDefinida ? { naoDefinida: true } : {}) });
    }
  }

  /**
   * Conteúdos do bimestre (até hoje) com habilidade fora do plano de aula do mesmo período. Lê só os planos cujo período
   * tem aula com conteúdo registrado (uma consulta por plano). Devolve { fora: [{ data, codigos }], conferidos, semHabilidade }.
   */
  async function habilidadesForaDoPlano(t, listaHtml, janela) {
    const calendario = calendarios.get(`${t.id}/${t.disciplina}`);
    if (!calendario) throw new Error('Conteúdo Aplicado não lido');
    const hoje = P.hojeIso();
    const ate = janela && janela.fim < hoje ? janela.fim : hoje;
    const registros = P.habilidadesDosRegistros(calendario, t.disciplina, janela?.inicio ?? '0000-01-01', ate);
    if (!registros.length) return { fora: [], conferidos: 0, semHabilidade: 0 };
    const ano = Number((await limites(t.id)).inicio.slice(0, 4));
    const lista = cheerio.load(listaHtml);
    const tabela = lista('#tabela_planejamentos');
    const cab = tabela.find('thead th').toArray().map((th) => lista(th).text().trim().toLowerCase());
    const iPeriodo = cab.indexOf('período');
    const candidatos = [];
    tabela.find('tbody tr').each((_, tr) => {
      const id = lista(tr).find('.checkbox_item[data-id]').attr('data-id') || /carregarPaginaEditarPlanejamento\((\d+)\)/.exec(lista(tr).html() ?? '')?.[1];
      const texto = iPeriodo < 0 ? '' : lista(tr).find('td').eq(iPeriodo).text().trim();
      const j = texto ? P.janelaOuNull(texto, '', ano) : null;
      // Sem data reconhecível na lista, lê o plano assim mesmo (a tela de edição traz o período completo).
      if (id && (!j || registros.some((r) => r.data >= j.inicio && r.data <= j.fim))) candidatos.push(id);
    });
    const planosLidos = [];
    let semHabilidade = 0;
    for (const id of candidatos) {
      const h = P.habilidadesDoPlano(await cliente.requisicao('/PlanejamentoTurma/Editar', { id, acessoPelaTurma: 'true', tipoDeTurma: '0' }));
      const j = h.periodo ? P.janelaOuNull(h.periodo, '', ano) : null;
      if (!j) continue;
      if (!h.codigos.length) { semHabilidade++; continue; }
      planosLidos.push({ ...j, codigos: h.codigos });
    }
    return { ...P.confrontarHabilidades(registros, planosLidos), semHabilidade };
  }

  async function ausentesPlanos(t, tipo, listaHtml, referencia = null) {
    const gradeId = await grade(t);
    const [formHtml, config] = await Promise.all([
      cliente.requisicao('/PlanejamentoTurma/Editar/0', { tipoDeTurma: '0', tipoDeRegistroPedagogicoId: tipo, gradeEscolarId: gradeId, turmaId: t.id }),
      cliente.json('/PlanejamentoTurma/CarregarConfiguracoes', { gradeEscolarId: gradeId, turmaId: t.id, tipoDeRegistroPedagogicoId: tipo, componentesAssociados: '[]' }),
    ]);
    const form = cheerio.load(formHtml);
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
    const periodicidadeDesc = C.periodicidade(periodos.map((p) => p.Descricao));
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
    const nomesPorPeriodo = new Map(); // período -> nomes (normalizados) dos estudantes com PEI, lidos da própria lista
    if (pei) {
      // A lista já traz "Estudante (s)" e "Período" de cada PEI: serve quando a tela de edição não mostra os vínculos
      // (ex.: PEI aguardando avaliação aberto sem permissão de editar).
      const iEstudante = cab.findIndex((c) => c.startsWith('estudante'));
      const daLista = new Map();
      tabela.find('tbody tr').each((_, tr) => {
        const id = lista(tr).find('.checkbox_item[data-id]').attr('data-id') || /carregarPaginaEditarPlanejamento\((\d+)\)/.exec(lista(tr).html() ?? '')?.[1];
        if (!id) return;
        const tds = lista(tr).find('td');
        const nomes = iEstudante < 0 ? [] : tds.eq(iEstudante).find('br').length
          ? tds.eq(iEstudante).html().split(/<br\s*\/?>/i).map((x) => cheerio.load(x).text())
          : tds.eq(iEstudante).text().split(/\s*[,;]\s*/);
        daLista.set(id, { nomes: nomes.map((n) => A.nomeChave(n)).filter(Boolean), periodo: tds.eq(iPeriodo).text().trim() });
      });
      const ids = new Set(daLista.keys());
      tabela.find('[onclick]').each((_, el) => { const m = /carregarPaginaEditarPlanejamento\((\d+)\)/.exec(lista(el).attr('onclick')); if (m) ids.add(m[1]); });
      for (const id of ids) {
        const reg = cheerio.load(await cliente.requisicao('/PlanejamentoTurma/Editar', { id, acessoPelaTurma: 'true', tipoDeTurma: '0' }));
        const alunos = reg('#AlunosTurmaId option[selected]').toArray().map((o) => reg(o).attr('value')).filter(Boolean);
        let pers = reg('#Periodo option[selected]').toArray().map((o) => reg(o).attr('value'));
        if (!pers.length) pers = reg('input#Periodo[value]').toArray().map((o) => reg(o).attr('value')).filter(Boolean);
        if (alunos.length && pers.length) {
          for (const p of pers) { if (!atribuicoes.has(p)) atribuicoes.set(p, new Set()); alunos.forEach((a) => atribuicoes.get(p).add(a)); }
          continue;
        }
        const linha = daLista.get(id);
        const codigosPeriodo = periodos.filter((p) => A.nomeChave(p.Descricao) === A.nomeChave(linha?.periodo)).map((p) => String(p.Codigo));
        if (!linha?.nomes.length || !codigosPeriodo.length) throw new Error('Vínculos do PEI não identificados');
        for (const p of codigosPeriodo) { if (!nomesPorPeriodo.has(p)) nomesPorPeriodo.set(p, new Set()); linha.nomes.forEach((n) => nomesPorPeriodo.get(p).add(n)); }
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
      const nomesCobertos = nomesPorPeriodo.get(codigo) ?? new Set();
      // Só estudantes cursando (Diário de Classe, "somente ativos"): transferidos e quem não aparece não contam.
      const idsConhecidos = [...atribuicoes.values()].flatMap((x) => [...x]);
      const diario = await alunosParaPei(t);
      const { codigos, conferido, formatoConfirmado } = A.filtrarCursando(alunos, diario, { idsConhecidos, formatoConfirmado: estadoPei.formatoConfirmado });
      if (formatoConfirmado) estadoPei.formatoConfirmado = true;
      if (!conferido && alunos.length) avisoCursando = 'Situação dos estudantes não conferida no Diário de Classe: PEIs contados sem o filtro de cursando.';
      const nomeDe = A.nomesDosElegiveis(alunos, diario);
      ausentes += new Set(codigos.filter((a) => !cobertos.has(a) && !nomesCobertos.has(nomeDe.get(a)))).size;
    }
    return { ausentes, semDatas, codigo: definida ? periodicidade : null, avisoCursando, usouReferencia: !definida, base: definida ? null : referencia.base, periodicidade: periodicidadeDesc };
  }

  function janelaNumero(n, turmaId) {
    return obterJanelaBimestre(turmaId, n);
  }

  return { planos };
}

module.exports = { criarPlanos };
