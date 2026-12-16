'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { criarCliente, criarLimite, MAX_SIMULTANEOS } = require('../electron/sge/cliente');

test('limite: nunca passa do máximo de tarefas ao mesmo tempo e todas terminam', async () => {
  const naVez = criarLimite(3);
  let ativos = 0; let pico = 0;
  const r = await Promise.all(Array.from({ length: 20 }, (_, i) => naVez(async () => {
    ativos++; pico = Math.max(pico, ativos);
    await new Promise((ok) => setTimeout(ok, 5));
    ativos--; return i;
  })));
  assert.equal(pico, 3);
  assert.deepEqual(r, Array.from({ length: 20 }, (_, i) => i));
});

test('limite: erro numa tarefa libera a vaga para as próximas', async () => {
  const naVez = criarLimite(1);
  await assert.rejects(naVez(async () => { throw new Error('x'); }));
  assert.equal(await naVez(async () => 'ok'), 'ok');
});

test('cliente: no máximo MAX_SIMULTANEOS pedidos ao SGE ao mesmo tempo', async () => {
  let ativos = 0; let pico = 0;
  const sessao = { fetch: async (url) => {
    ativos++; pico = Math.max(pico, ativos);
    await new Promise((ok) => setTimeout(ok, 5));
    ativos--;
    return { ok: true, status: 200, url, text: async () => '{"ok":true}' };
  } };
  const cliente = criarCliente(sessao);
  await Promise.all(Array.from({ length: 30 }, () => cliente.json('/Teste', {})));
  assert.equal(pico, MAX_SIMULTANEOS);
});
