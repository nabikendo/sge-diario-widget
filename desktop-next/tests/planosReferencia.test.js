'use strict';
/** Leitor de planos com um SGE simulado: periodicidade emprestada (coordenação) e PEI só de estudantes cursando. */
const test = require('node:test');
const assert = require('node:assert/strict');
const { criarLeitor } = require('../electron/sge/leitor');

const MESES = ['Fevereiro', 'Março', 'Abril', 'Maio', 'Junho', 'Julho', 'Agosto', 'Setembro', 'Outubro', 'Novembro', 'Dezembro'];
const calendario = `<div class="calendario"><div class="semana"><span title="02/02/2026"></span></div>${
  MESES.map((m) => `<div class="mes"><div class="mes-titulo">${m}</div><div class="mes-subtitulo">3 de 10 registrados</div></div>`).join('')}</div>`;
const bimestres = { 1: ['02/02/2026', '20/04/2026'], 2: ['22/04/2026', '10/07/2026'], 3: ['28/07/2026', '30/09/2026'], 4: ['01/10/2026', '18/12/2026'] };

function sgeSimulado({ pei = false, definida = false } = {}) {
  const chamadas = [];
  const cliente = {
    async requisicao(url) {
      if (url === '/planejamentoturma') return '<select id="TipoDeRegistroPedagogicoId"><option value="7">PLANO DE CURSO</option><option value="9">PEI - Plano de Ensino Individualizado</option></select>';
      if (url === '/PlanejamentoTurma/Editar/0') {
        return `${pei ? '<select id="AlunosTurmaId"></select>' : ''}${definida ? '<input id="TipoPeriodicidade" value="1">'
          : '<select id="TipoPeriodicidade"><option value="">Selecione</option><option value="1">Mensal</option><option value="3">Bimestral</option><option value="6">Semestral</option></select>'}`;
      }
      throw new Error(`requisição inesperada ${url}`);
    },
    async json(url, params) {
      chamadas.push([url, params]);
      switch (url) {
        case '/PlanejamentoTurma/CarregueGradesEscolares': return { grades: [{ Descricao: 'História', Codigo: 55 }] };
        case '/Conteudo/CarregarDadosConteudoAplicado': return { html: calendario };
        case '/PlanejamentoTurma/PartialPlanejamentos':
          return { html: '<table id="tabela_planejamentos"><thead><tr><th>Período</th><th>Situação</th></tr></thead><tbody></tbody></table>' };
        case '/PlanejamentoTurma/CarregarConfiguracoes': return { exibirPeriodicidade: !definida };
        case '/PlanejamentoTurma/CarreguePeriodos':
          if (params.Periodicidade === '3') return { periodos: [1, 2, 3, 4].map((n) => ({ Codigo: n, Descricao: `${n}º Bimestre` })) };
          if (params.Periodicidade === '6') return { periodos: [{ Codigo: 61, Descricao: 'Primeiro Semestre' }, { Codigo: 62, Descricao: 'Segundo Semestre' }] };
          if (params.Periodicidade === '' && definida) return { periodos: [{ Codigo: 2, Descricao: 'Fevereiro' }] };
          return { periodos: [] };
        case '/NotasFaltas/ObtenhaInicioFimParametros': {
          if (params.bimestre === '') return { dataInicio: '02/02/2026', dataFim: '18/12/2026' };
          const b = bimestres[params.bimestre];
          return b ? { dataInicio: b[0], dataFim: b[1] } : { dataInicio: '10/10/2026', dataFim: '01/01/2026' };
        }
        case '/PlanejamentoTurma/ObtenhaAlunosElegiveis': return { alunos: [{ Codigo: 10 }, { Codigo: 11 }, { Codigo: 13 }] };
        case '/NotasFaltas/ListarFrequencia':
          return { html: `<table id="gridFrequencia"><tbody>
            <tr><td>1</td><td class="statusaluno">Cursando</td><td class="cellFrequencia" data-alunoturmaid="10" data-aluno="Aluno A"></td></tr>
            <tr><td>2</td><td class="statusaluno">Transferido</td><td class="cellFrequencia" data-alunoturmaid="11" data-aluno="Aluno B"></td></tr>
          </tbody></table>` };
        default: throw new Error(`consulta inesperada ${url}`);
      }
    },
  };
  return { cliente, chamadas };
}

const turma = { id: '1', disciplina: 'História' };
async function ler(opcoes, tipo, referencia) {
  const sge = sgeSimulado(opcoes);
  const leitor = criarLeitor(sge.cliente);
  await leitor.conteudos(turma, null).catch(() => {}); // guarda o calendário de aulas (base da cobertura)
  return { r: await leitor.planos(turma, tipo, referencia ? { referencia } : {}), chamadas: sge.chamadas };
}

test('sem periodicidade e sem referência: continua como hoje (não calcula)', async () => {
  const { r } = await ler({}, 'PLANO DE CURSO');
  assert.equal(r.naoDefinida, true);
  assert.equal(r.ausentes, null);
  assert.match(r.coberturaErro, /periodicidade precisa ser definida/);
});

test('periodicidade do colega (bimestral, código 3): um plano por bimestre iniciado, marcado como estimado', async () => {
  const { r, chamadas } = await ler({}, 'PLANO DE CURSO', { codigo: '3', base: 'Geografia' });
  assert.equal(r.ausentes, 4);
  assert.equal(r.pendentes, 4);
  assert.equal(r.estimado, 'Geografia');
  assert.equal(r.periodicidadeCodigo, null); // emprestada não vira referência para outros
  assert.ok(chamadas.some(([u, p]) => u === '/PlanejamentoTurma/CarreguePeriodos' && p.Periodicidade === '3'));
});

test('sem colega: código da bimestral lido do seletor do próprio SGE', async () => {
  const { r } = await ler({}, 'PLANO DE CURSO', { codigo: null, base: 'bimestral' });
  assert.equal(r.ausentes, 4);
  assert.equal(r.estimado, 'bimestral');
});

test('PEI emprestado conta só estudantes cursando (transferido e quem não está no diário ficam de fora)', async () => {
  const { r } = await ler({ pei: true }, 'PEI', { codigo: '3', base: 'Geografia' });
  assert.equal(r.ausentes, 4); // 1 estudante cursando × 4 bimestres
  assert.equal(r.avisoCursando, undefined);
});

test('PEI sem colega: semestral do seletor do SGE (1 por semestre iniciado), só cursando', async () => {
  const { r, chamadas } = await ler({ pei: true }, 'PEI', { codigo: null, base: 'semestral' });
  assert.equal(r.ausentes, 2); // 1 estudante cursando × 2 semestres
  assert.equal(r.estimado, 'semestral');
  assert.ok(chamadas.some(([u, p]) => u === '/PlanejamentoTurma/CarreguePeriodos' && p.Periodicidade === '6'));
});

test('PEI de estudante transferida (cursou só o 1º semestre) não conta', async () => {
  const sge = sgeSimulado({ pei: true });
  const json = sge.cliente.json;
  sge.cliente.json = async (url, params) => (url === '/PlanejamentoTurma/ObtenhaAlunosElegiveis' ? { alunos: [{ Codigo: 11 }] } : json(url, params));
  const leitor = criarLeitor(sge.cliente);
  await leitor.conteudos(turma, null).catch(() => {});
  const r = await leitor.planos(turma, 'PEI', { referencia: { codigo: null, base: 'semestral' } });
  assert.equal(r.ausentes, 0);
});

test('código do colega sem períodos para esta turma: usa a periodicidade padrão do seletor', async () => {
  const { r } = await ler({ pei: true }, 'PEI', { codigo: '99', base: 'Filosofia' });
  assert.equal(r.ausentes, 2); // semestral: 1 estudante cursando × 2 semestres
  assert.equal(r.estimado, 'semestral');
});

test('periodicidade já definida: guarda o código para servir de referência e ignora a referência', async () => {
  const { r } = await ler({ definida: true }, 'PLANO DE CURSO', { codigo: '3', base: 'Geografia' });
  assert.equal(r.periodicidadeCodigo, '1');
  assert.equal(r.estimado, undefined);
  assert.equal(r.ausentes, 1);
});

test('projeto integrador: Plano de aula não é cobrado (nem consulta o SGE); Plano de curso continua', async () => {
  const sge = sgeSimulado();
  const leitor = criarLeitor(sge.cliente);
  const pi = { id: '1', disciplina: 'PROJETO INTEGRADOR' };
  const r = await leitor.planos(pi, 'PLANO DE AULA');
  assert.equal(r.pendentes, 0);
  assert.equal(r.naoSeAplica, true);
  assert.equal(sge.chamadas.length, 0);
});


test('PEI: sem vínculos na tela de edição, usa estudante e período da própria lista do SGE', async () => {
  const sge = sgeSimulado({ pei: true, definida: true });
  const { json, requisicao } = sge.cliente;
  const linhas = [['500', 'ALUNO A', 'Primeiro Semestre']].map(([id, nome, per]) => `<tr><td><input type="checkbox" class="checkbox_item" data-id="${id}"></td><td> ${nome} </td><td>HISTÓRIA</td><td> ${per} </td><td>Aguardando Avaliação</td><td><a onclick="carregarPaginaEditarPlanejamento(${id})"></a></td></tr>`).join('');
  sge.cliente.json = async (url, params) => (url === '/PlanejamentoTurma/CarreguePeriodos'
    ? { periodos: [{ Codigo: 61, Descricao: 'Primeiro Semestre' }, { Codigo: 62, Descricao: 'Segundo Semestre' }] }
    : url === '/PlanejamentoTurma/PartialPlanejamentos'
    ? { html: `<table id="tabela_planejamentos"><thead><tr><th></th><th>Estudante (s)</th><th>Componente</th><th>Período</th><th>Situação</th><th>Ações</th></tr></thead><tbody>${linhas}</tbody></table>` }
    : json(url, params));
  sge.cliente.requisicao = async (url, params) => (url === '/PlanejamentoTurma/Editar' ? '<select id="AlunosTurmaId"><option value="10">Aluno A</option></select>' : requisicao(url, params));
  const leitor = criarLeitor(sge.cliente);
  await leitor.conteudos(turma, null).catch(() => {});
  const r = await leitor.planos(turma, 'PEI');
  assert.equal(r.coberturaErro, undefined);
  assert.equal(r.ausentes, 1); // Aluno A já tem o do 1º semestre; falta só o do 2º
});

test('plano de aula: confere a habilidade dos conteúdos com a do plano do mesmo período (só aviso)', async () => {
  const sge = sgeSimulado({ definida: true });
  const { json, requisicao } = sge.cliente;
  const reg = (data, cod) => `<tr data-dataaula="${data}"><td>${data}</td><td><p>Componente Curricular: <b>HISTÓRIA</b></p><span class="aumentatd"><b>HABILIDADES:</b> (${cod}) texto <b>OBJETO DE CONHECIMENTO:</b> x</span></td><td><b class="td-situacao">Aprovado</b></td></tr>`;
  const listagem = `<table><tbody>${reg('03/11/2026', 'EM13CHS101')}${reg('05/11/2026', 'EM13CHS102')}</tbody></table>`;
  const editadas = [];
  sge.cliente.requisicao = async (url, params) => {
    if (url === '/planejamentoturma') return '<select id="TipoDeRegistroPedagogicoId"><option value="5">PLANO DE AULA</option></select>';
    if (url === '/PlanejamentoTurma/Editar') {
      editadas.push(params.id);
      return `<input id="PeriodoDescricao" value="20ª Quinzena [01/11 a 14/11 de 2026]"><select id="ItemDoAgrupador_1" data-agrupador-descricao="Habilidades"><option value="9">(EM13CHS101) a</option><option value="8">(EM13CHS102) b</option></select><script>selecioneItens("ItemDoAgrupador_1", ["9"]);</script>`;
    }
    return requisicao(url, params);
  };
  sge.cliente.json = async (url, params) => {
    if (url === '/Conteudo/CarregarDadosConteudoAplicado') return { html: calendario + listagem };
    if (url === '/PlanejamentoTurma/PartialPlanejamentos') return { html: '<table id="tabela_planejamentos"><thead><tr><th></th><th>Período</th><th>Situação</th></tr></thead><tbody><tr><td><input class="checkbox_item" data-id="77"></td><td>20ª Quinzena [01/11 a 14/11 de 2026]</td><td>Aprovado</td></tr><tr><td><input class="checkbox_item" data-id="78"></td><td>2ª Quinzena [17/02 a 03/03 de 2026]</td><td>Aprovado</td></tr></tbody></table>' };
    return json(url, params);
  };
  const leitor = criarLeitor(sge.cliente);
  await leitor.conteudos(turma, null).catch(() => {});
  const r = await leitor.planos(turma, 'PLANO DE AULA', { conferirHabilidades: { janela: { inicio: '2026-10-01', fim: '2026-12-18' } } });
  assert.deepEqual(r.habilidades.fora, [{ data: '2026-11-05', codigos: ['EM13CHS102'] }]);
  assert.equal(r.habilidades.conferidos, 2);
  assert.deepEqual(editadas, ['77']); // o plano de fevereiro não tem aula no bimestre: nem é aberto
});
