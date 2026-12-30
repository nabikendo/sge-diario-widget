'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
require.cache[require.resolve('electron')] = { id: 'electron', loaded: true, exports: {} }; // só as partes sem janela
const { SCRIPT, pedidoValido, paraGravar } = require('../electron/sge/encerrarSessao');

test('saída do SGE: o desktop lê a página com o mesmo script do Android', () => {
  const kt = fs.readFileSync(path.join(__dirname, '../../app/src/main/java/SgeEncerrarSessao.kt'), 'utf8').replace(/\r\n/g, '\n');
  assert.equal(SCRIPT.replace(/\r\n/g, '\n'), kt.match(/const val SCRIPT = """([\s\S]*?)"""/)[1]);
});

test('saída do SGE: a sessão só vai para o próprio SGE', () => {
  const base = 'https://sge.seduc.to.pontoid.com.br';
  const p = (url) => ({ url, post: false, campos: {} });
  assert.equal(pedidoValido(p(`${base}/Acesso/Sair`)), true);
  for (const url of [`${base}.outro.example/Acesso/Sair`, `${base}@outro.example/Sair`, base.replace('https', 'http') + '/Acesso/Sair', `${base}:8443/Sair`, `${base}/Acesso/Entrar`, 'javascript:1', '']) assert.equal(pedidoValido(p(url)), false, url);
  for (const x of [null, undefined, {}, { url: `${base}/Sair` }]) assert.equal(pedidoValido(x), false);
});

test('saída do SGE: o cookie vai para a partição temporária com as mesmas proteções', () => {
  const comum = { name: 'a', value: '1', path: '/', secure: true, httpOnly: true, sameSite: 'lax' };
  assert.deepEqual(paraGravar({ ...comum, domain: 'sge.example', hostOnly: true }, 'https://sge.example'), { url: 'https://sge.example/', ...comum });
  assert.deepEqual(paraGravar({ ...comum, domain: '.sge.example', hostOnly: false, expirationDate: 9 }, 'https://sge.example'), { url: 'https://sge.example/', ...comum, domain: '.sge.example', expirationDate: 9 });
});
