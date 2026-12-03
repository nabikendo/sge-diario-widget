'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

// O computador usa o mesmo script e a mesma Matriz do Android: as cópias precisam ser iguais.
test('script de automação e Matriz iguais aos do Android', () => {
  for (const nome of ['sge_automacao.js', 'matriz_cn.json']) {
    const desk = fs.readFileSync(path.join(__dirname, '..', 'electron', 'dados', nome), 'utf8');
    const android = fs.readFileSync(path.join(__dirname, '..', '..', 'app', 'src', 'main', 'assets', nome), 'utf8');
    assert.equal(desk, android, `${nome} desatualizado: copie de app/src/main/assets`);
  }
});
