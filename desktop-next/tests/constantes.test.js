'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { SGE, ehSge } = require('../electron/sge/constantes');

test('ehSge aceita só endereços do próprio SGE', () => {
  assert.equal(ehSge(SGE + '/'), true);
  assert.equal(ehSge(SGE + '/Acesso/Entrar?volta=1'), true);
  assert.equal(ehSge(SGE), true);
});

test('ehSge recusa endereços que só começam com o texto do SGE', () => {
  assert.equal(ehSge(SGE + '.outro-site.com/'), false);
  assert.equal(ehSge(SGE + '@outro-site.com/'), false);
  assert.equal(ehSge(SGE.replace('https://', 'http://') + '/'), false);
  assert.equal(ehSge(''), false);
  assert.equal(ehSge('about:blank'), false);
  assert.equal(ehSge(undefined), false);
});
