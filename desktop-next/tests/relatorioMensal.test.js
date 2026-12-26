'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const R = require('../electron/relatorioMensal');
const visao = () => import('../electron/visaoMes.mjs');

const bimestres = [
  { numero: 3, inicio: '2026-08-03', fim: '2026-10-08' }, { numero: 4, inicio: '2026-10-19', fim: '2026-12-18' },
];
const painel = (mais = {}) => ({
  atualizadoEm: '2026-12-02T15:00:00Z', totalProfessores: 4, bimestre: bimestres[1], bimestres,
  detalhes: { chamada: true, planos: true, notas: true, anoTodo: false, descricao: true },
  semPendencia: ['Beatriz Lima'], turmas: [{ id: 'a', nome: '13.01/EM' }],
  professores: [
    { id: '1', nome: 'Ana <Ribeiro>', itens: [
      { turmaId: 'a', turma: '13.01/EM', componente: 'QUÍMICA', datas: ['2026-09-10', '2026-11-03', '2026-11-10', '2026-12-01'], atividades: ['2026-11-04'], chamada: ['2026-11-10'], planos: { planoAula: 2, planoCurso: 0, pei: null } },
    ] },
    { id: '2', nome: 'Carlos Souza', itens: [{ turmaId: 'a', turma: '13.01/EM', componente: 'HISTÓRIA', datas: ['2026-09-15'], atividades: [], chamada: [], planos: { planoAula: 0, planoCurso: 0, pei: 0 } }] },
    { id: '', nome: 'Professor não identificado', itens: [{ turmaId: 'a', turma: '13.01/EM', componente: 'ELETIVA', datas: ['2026-11-05'], atividades: [], chamada: null, planos: null }] },
  ],
  notas: [{ professorId: '3', professor: 'Dora Nunes', turmaId: 'a', turma: '13.01/EM', componente: 'FÍSICA', atrasadas: { 3: 5 } }],
  naoVerificados: [], ...mais,
});

test('o recorte soma só o que tem data no mês; planos e notas ficam fora do total', async () => {
  const { visaoMes } = await visao();
  const v = visaoMes(painel(), '2026-11');
  assert.deepEqual(v.professores.map((p) => p.nome), ['Ana <Ribeiro>', 'Dora Nunes', 'Professor não identificado']);
  assert.deepEqual(v.professores[0].totais, { conteudo: 2, atividades: 1, chamada: 1, planos: 2, notas: 0, mes: 4 });
  assert.deepEqual(v.professores[1].totais, { conteudo: 0, atividades: 0, chamada: 0, planos: 0, notas: 5, mes: 0 });
  assert.deepEqual(v.semPendencia, ['Beatriz Lima', 'Carlos Souza']); // Carlos só devia em setembro
  assert.equal(v.emAndamento, false);
  assert.equal(v.cobertura.chamada.completa, true);
});

test('chamada fora do bimestre lido é "não verificada", nunca zero', async () => {
  const { visaoMes } = await visao();
  const set = visaoMes(painel(), '2026-09');
  assert.equal(set.cobertura.chamada.lida, false);
  assert.equal(set.professores.find((p) => p.id === '1').itens[0].chamada, null);
  assert.match(R.htmlMensal(set), /Chamada: não verificada neste mês/);
  const out = visaoMes(painel(), '2026-10'); // o 3º bimestre terminou em 08/10 e não foi lido
  assert.deepEqual([out.cobertura.chamada.lida, out.cobertura.chamada.completa], [true, false]);
  assert.match(R.htmlMensal(out), /Chamada: lida só de 19\/10 a 31\/10/);
});

test('sem bimestre em andamento, a chamada foi lida no ano todo e a aula sem descrição não', async () => {
  const { visaoMes } = await visao();
  const v = visaoMes(painel({ bimestre: null, atualizadoEm: '2026-12-24T15:00:00Z' }), '2026-09');
  assert.equal(v.cobertura.chamada.completa, true);
  assert.equal(v.cobertura.atividades.lida, false);
  const dez = visaoMes(painel({ bimestre: null, atualizadoEm: '2026-12-24T15:00:00Z' }), '2026-12');
  assert.equal(dez.cobertura.chamada.completa, true); // depois de 18/12 não há aula para verificar
});

test('mês em andamento, opções desligadas e falhas de leitura aparecem no relatório', async () => {
  const { visaoMes } = await visao();
  const v = visaoMes(painel({ detalhes: { chamada: false, planos: false }, notas: [], turmas: [{ id: 'b', nome: '23.02/EM', erro: 'tempo' }],
    naoVerificados: [{ professor: 'Eva', turma: '13.01/EM', componente: 'ARTE', modulos: ['chamada'] }] }), '2026-12');
  const h = R.htmlMensal(v);
  assert.match(h, /os números vão até 02\/12/);
  assert.match(h, /Planos e PEI: não verificados/); assert.match(h, /Notas: não verificadas/);
  assert.match(h, /não devolveu na leitura: 23\.02/); assert.match(h, /Eva, 13\.01 ARTE \(chamada\)/);
  assert.equal(v.professores[0].itens[0].planos, null);
});

test('o PDF traz o quadro, os dias por professor e escapa os nomes', async () => {
  const { visaoMes } = await visao();
  const h = R.htmlMensal(visaoMes(painel(), '2026-11'));
  assert.match(h, /Pendências do diário em novembro de 2026/);
  assert.match(h, /Ana &lt;Ribeiro&gt;/); assert.doesNotMatch(h, /<Ribeiro>/);
  assert.match(h, /<b>Conteúdo:<\/b> 2 dias \(03, 10\)/); assert.match(h, /<b>Chamada:<\/b> 1 dia \(10\)/);
  assert.match(h, /2 planos de aula/); assert.match(h, /Notas do 3º bimestre:<\/b> 5 estudantes sem nota/);
  assert.match(h, /Sem professor identificado no horário/);
  assert.match(h, /Situação em 02\/12/);
});

test('meses: do início do ano letivo até a leitura, sem passar do fim do último bimestre', async () => {
  const { mesesDoPainel, mesValido } = await visao();
  assert.deepEqual(mesesDoPainel(painel()).map((m) => m.valor), ['2026-12', '2026-11', '2026-10', '2026-09', '2026-08']);
  assert.equal(mesesDoPainel(painel({ atualizadoEm: '2027-01-10T15:00:00Z' }))[0].rotulo, 'dezembro de 2026');
  assert.deepEqual(mesesDoPainel(null), []);
  assert.equal(mesValido('2026-13'), false); assert.equal(mesValido('../x'), false); assert.equal(mesValido('2026-02'), true);
});

test('notas em aberto só contam em bimestre encerrado', { skip: !temCheerio() }, () => {
  const C = require('../electron/sge/complementos');
  const notas = { Primeiro: 0, Terceiro: 5, Quarto: 30 };
  assert.deepEqual(C.notasDeBimestresEncerrados(notas, bimestres, '2026-12-02'), { 3: 5 });
  assert.deepEqual(C.notasDeBimestresEncerrados(notas, bimestres, '2026-12-24'), { 3: 5, 4: 30 });
  assert.deepEqual(C.notasDeBimestresEncerrados(null, bimestres, '2026-12-24'), {});
});
function temCheerio() { try { require.resolve('cheerio'); return true; } catch { return false; } }
