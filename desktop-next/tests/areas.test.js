'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { areaBncc, escolherReferencia, rotuloEstimado, filtrarCursando } = require('../electron/sge/areas');
const A = require('../electron/sge/areas');
const { codigoBimestral } = require('../electron/sge/parsing');

test('áreas da BNCC: acentos e maiúsculas não importam; fora da BNCC fica sem área', () => {
  assert.equal(areaBncc('HISTÓRIA'), 'Ciências Humanas');
  assert.equal(areaBncc('Geografia'), 'Ciências Humanas');
  assert.equal(areaBncc('Química'), 'Ciências da Natureza');
  assert.equal(areaBncc('Língua Portuguesa'), 'Linguagens');
  assert.equal(areaBncc('EDUCAÇÃO FÍSICA'), 'Linguagens');
  assert.equal(areaBncc('Matemática'), 'Matemática');
  assert.equal(areaBncc('Projeto de Vida'), null);
  assert.equal(areaBncc('Eletiva - Robótica'), null);
  assert.equal(areaBncc(''), null);
  assert.equal(areaBncc('LÍNGUA PORTUGUESA E SUAS LITERATURAS – REDAÇÃO'), 'Linguagens');
  assert.equal(areaBncc('Matemática e suas Tecnologias'), 'Matemática');
  assert.equal(areaBncc('LETRAMENTO EM LINGUA PORTUGUESA'), null);
  assert.equal(areaBncc('Artesanato'), null);
});

test('referência: colega da mesma área na turma; sem colega, bimestral; fora da BNCC, nenhuma', () => {
  const colegas = [
    { componente: 'Matemática', codigo: '1' },
    { componente: 'Sociologia', codigo: '4' },
    { componente: 'Geografia', codigo: '3' },
    { componente: 'Filosofia', codigo: null }, // também sem periodicidade: não serve
  ];
  assert.deepEqual(escolherReferencia('História', colegas), { codigo: '3', base: 'Geografia' });
  assert.deepEqual(escolherReferencia('Física', colegas), { codigo: null, base: 'bimestral' });
  assert.deepEqual(escolherReferencia('Física', colegas, 'semestral'), { codigo: null, base: 'semestral' });
  assert.equal(escolherReferencia('Projeto de Vida', colegas), null);
  // O próprio componente nunca é referência.
  assert.deepEqual(escolherReferencia('Geografia', [{ componente: 'GEOGRAFIA', codigo: '3' }]), { codigo: null, base: 'bimestral' });
  assert.equal(rotuloEstimado('Geografia'), 'estimado · base: Geografia');
});

test('PEI: só estudantes cursando contam; quem não aparece no diário não conta', () => {
  const elegiveis = [{ Codigo: 10 }, { Codigo: 11 }, { Codigo: 12 }, { Codigo: 13 }];
  const alunos = [
    { id: '10', cursando: true },
    { id: '11', cursando: false }, // transferido
    { id: '12', cursando: true },
  ]; // 13 não aparece em "somente ativos"
  assert.deepEqual(filtrarCursando(elegiveis, alunos), { codigos: ['10', '12'], conferido: true, formatoConfirmado: true });
});

test('PEI: situação enviada pelo SGE também filtra; sem diário não filtra; transferida sozinha não conta', () => {
  assert.deepEqual(filtrarCursando([{ Codigo: 1, Situacao: 'Cursando' }, { Codigo: 2, Situacao: 'Transferido' }], []),
    { codigos: ['1'], conferido: false, formatoConfirmado: false });
  const diario = [{ id: '1', nome: 'Ana', cursando: true }, { id: '2', nome: 'Bia', cursando: true }];
  // Única elegível já transferida (cursou só o 1º semestre), com o formato dos códigos confirmado: não conta.
  assert.deepEqual(filtrarCursando([{ Codigo: 900 }], diario, { formatoConfirmado: true }).codigos, []);
  assert.deepEqual(filtrarCursando([{ Codigo: 900 }], diario, { idsConhecidos: ['2'] }), { codigos: [], conferido: true, formatoConfirmado: true });
  // Sem confirmação, código que não bate pode ser só formato diferente: conta como antes e avisa (não zera).
  assert.deepEqual(filtrarCursando([{ Codigo: 900 }, { Codigo: 901 }], diario), { codigos: ['900', '901'], conferido: false, formatoConfirmado: false });
  // Códigos de outro formato, mas o SGE manda o nome: casa pelo nome e mantém o código do SGE.
  assert.deepEqual(filtrarCursando([{ Codigo: 900, Nome: 'ANA' }, { Codigo: 901, Nome: 'Carla' }], diario).codigos, ['900']);
  assert.deepEqual(filtrarCursando([], [{ id: '1', cursando: true }]).codigos, []);
});

test('código da periodicidade bimestral no seletor do formulário', () => {
  const html = '<select id="TipoPeriodicidade"><option value="">Selecione</option><option value="1">Mensal</option><option value="3">Bimestral</option></select>';
  assert.equal(codigoBimestral(html), '3');
  assert.equal(codigoBimestral('<input id="TipoPeriodicidade" value="2">'), null);
  const { codigoPeriodicidade } = require('../electron/sge/parsing');
  assert.equal(codigoPeriodicidade(`${html.replace('</select>', '')}<option value="6">Semestral</option></select>`, 'semestral'), '6');
  assert.equal(codigoPeriodicidade(html, 'semestral'), null);
});

test('coordenação: só quem nunca cadastrou (sem periodicidade e sem registro) recebe estimativa', () => {
  const { pedidosDeEstimativa } = require('../electron/sge/areas');
  const item = (turmaId, componente) => ({ turmaId, componente });
  const geo = item('1', 'Geografia'); const his = item('1', 'História'); const his2 = item('2', 'História');
  const pv = item('1', 'Projeto de Vida'); const fil = item('1', 'Filosofia');
  const lidos = [
    { item: geo, resultados: { planoCurso: { total: 3, periodicidadeCodigo: '3' } } },
    { item: his, resultados: { planoCurso: { total: 0, naoDefinida: true } } },
    { item: his2, resultados: { planoCurso: { total: 0, naoDefinida: true } } }, // outra turma: sem colega → bimestral
    { item: pv, resultados: { planoCurso: { total: 0, naoDefinida: true } } }, // fora da BNCC: fica como hoje
    { item: fil, resultados: { planoCurso: { total: 2, naoDefinida: true } } }, // já cadastrou algo: não estima
  ];
  lidos[2].resultados.pei = { total: 0, naoDefinida: true };
  const r = pedidosDeEstimativa(lidos, ['planoCurso', 'pei']);
  assert.deepEqual(r.map((p) => [p.item.componente, p.item.turmaId, p.chave, p.referencia]), [
    ['História', '1', 'planoCurso', { codigo: '3', base: 'Geografia' }],
    ['História', '2', 'planoCurso', { codigo: null, base: 'bimestral' }],
    ['História', '2', 'pei', { codigo: null, base: 'semestral' }], // PEI é semestral
  ]);
});

test('projeto integrador: identificado pelo nome do componente', () => {
  const { ehProjetoIntegrador } = require('../electron/sge/areas');
  assert.equal(ehProjetoIntegrador('PROJETO INTEGRADOR'), true);
  assert.equal(ehProjetoIntegrador('Projetos Integradores II'), true);
  assert.equal(ehProjetoIntegrador('Projeto de Vida'), false);
  assert.equal(ehProjetoIntegrador('História'), false);
});

test('PEI: nome do elegível vem do SGE ou do Diário de Classe, normalizado', () => {
  const m = A.nomesDosElegiveis([{ Codigo: 1, Nome: 'Ícaro  Heitor' }, { Codigo: 2 }, { Codigo: 3 }], [{ id: '2', nome: 'VYTOR GABRIEL' }]);
  assert.equal(m.get('1'), A.nomeChave('ICARO HEITOR'));
  assert.equal(m.get('2'), A.nomeChave('Vytor Gabriel'));
  assert.equal(m.has('3'), false);
});
