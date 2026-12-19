'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');

const DIA = 86_400_000;
const AGORA = Date.parse('2026-12-19T12:00:00Z');
const dias = (n) => new Date(AGORA - n * DIA).toISOString();

test('referência da semana: o registro mais recente com pelo menos 5 dias', async () => {
  const { referenciaSemanal } = await import('../src/lib/comparacao.mjs');
  const lista = [{ em: dias(20), id: 'a' }, { em: dias(12), id: 'b' }, { em: dias(5), id: 'c' }, { em: dias(2), id: 'd' }];
  assert.equal(referenciaSemanal(lista, AGORA).id, 'c', 'o de 2 dias é recente demais para ser referência');
  assert.equal(referenciaSemanal([{ em: dias(4), id: 'x' }], AGORA), null, 'sem registro de 5 dias não há comparação');
  assert.equal(referenciaSemanal([], AGORA), null);
  assert.equal(referenciaSemanal(undefined, AGORA), null);
});

test('diferenças: quem melhorou vem do maior ganho, quem piorou do maior aumento, e chave que sumiu conta como zero', async () => {
  const { diferencas } = await import('../src/lib/comparacao.mjs');
  const d = diferencas({ a: 3, b: 0, c: 2 }, { a: 1, b: 4, d: 2 });
  assert.deepEqual(d.melhoraram.map((i) => i.chave), ['b', 'd'], 'b caiu 4 e d caiu 2');
  assert.deepEqual(d.pioraram.map((i) => i.chave).sort(), ['a', 'c'], 'a e c subiram 2');
  assert.deepEqual(d.iguais, []);
  assert.equal(d.totalAntes, 7);
  assert.equal(d.totalAgora, 5);
  const b = d.melhoraram.find((i) => i.chave === 'b');
  assert.deepEqual([b.antes, b.agora, b.delta], [4, 0, -4]);
});

test('diferenças: nada muda quando as duas leituras são iguais e não zeradas', async () => {
  const { diferencas } = await import('../src/lib/comparacao.mjs');
  const d = diferencas({ x: 2, y: 0 }, { x: 2, y: 0 });
  assert.deepEqual(d.melhoraram, []);
  assert.deepEqual(d.pioraram, []);
  assert.deepEqual(d.iguais.map((i) => i.chave), ['x'], 'y está em zero, então não aparece como igual');
});
