'use strict';
/**
 * Regras que existem nos dois apps (Android em Kotlin e computador em JavaScript) rodam contra
 * os mesmos casos em `fixtures/`. Assim, se uma das versões mudar sem a outra, o teste acusa.
 */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const A = require('../electron/sge/areas');
const P = require('../electron/sge/parsing');
const cal = require('../electron/calendario');

const fixture = (nome) => JSON.parse(fs.readFileSync(path.join(__dirname, '..', '..', 'fixtures', nome), 'utf8'));

test('compartilhado · áreas da BNCC', () => {
  for (const c of fixture('areas.json').areas) {
    assert.equal(A.areaBncc(c.componente), c.esperado, c.componente);
  }
});

test('compartilhado · projeto integrador pelo nome', () => {
  for (const c of fixture('areas.json').projetoIntegrador) {
    assert.equal(A.ehProjetoIntegrador(c.componente), c.esperado, c.componente);
  }
});

test('compartilhado · referência de periodicidade entre colegas da área', () => {
  for (const c of fixture('areas.json').referencia) {
    const padrao = c.padrao ?? 'bimestral';
    assert.deepEqual(A.escolherReferencia(c.componente, c.colegas, padrao), c.esperado, c.nome);
  }
});

test('compartilhado · PEI: só estudantes cursando contam', () => {
  for (const c of fixture('areas.json').pei) {
    const elegiveis = c.elegiveis.map((e) => ({
      Codigo: e.codigo,
      ...(e.situacao !== undefined ? { Situacao: e.situacao } : {}),
      ...(e.nome !== undefined ? { Nome: e.nome } : {}),
    }));
    const alunos = c.alunos.map((a) => ({ id: a.id, nome: a.nome, cursando: a.cursando }));
    const r = A.filtrarCursando(elegiveis, alunos, {
      idsConhecidos: c.idsConhecidos ?? [],
      formatoConfirmado: c.formatoConfirmado ?? false,
    });
    assert.deepEqual({
      codigos: [...r.codigos].sort(),
      conferido: r.conferido,
      formatoConfirmado: r.formatoConfirmado,
    }, c.esperado, c.nome);
  }
});

test('compartilhado · nomes dos elegíveis ao PEI', () => {
  for (const c of fixture('areas.json').nomesElegiveis) {
    const elegiveis = c.elegiveis.map((e) => ({ Codigo: e.codigo, ...(e.nome !== undefined ? { Nome: e.nome } : {}) }));
    const alunos = c.alunos.map((a) => ({ id: a.id, nome: a.nome }));
    assert.deepEqual(Object.fromEntries(A.nomesDosElegiveis(elegiveis, alunos)), c.esperado, c.nome);
  }
});

test('compartilhado · código da periodicidade no seletor do SGE', () => {
  for (const c of fixture('areas.json').periodicidade) {
    assert.equal(P.codigoPeriodicidade(c.html, c.periodicidade), c.esperado, c.nome);
  }
});

test('compartilhado · janelas de datas dos períodos', () => {
  for (const c of fixture('periodos.json').janelas) {
    assert.deepEqual(P.janelaOuNull(c.descricao, c.codigo, c.ano), c.esperado, `${c.descricao} (${c.codigo})`);
  }
});

test('compartilhado · número do bimestre na descrição', () => {
  for (const c of fixture('periodos.json').bimestres) {
    assert.equal(P.numeroBimestre(c.descricao), c.esperado, c.descricao);
  }
});

test('compartilhado · Páscoa e feriados nacionais e do Tocantins', () => {
  const f = fixture('calendario.json');
  for (const c of f.pascoa) {
    assert.equal(cal.pascoa(c.ano).toISOString().slice(0, 10), c.data, `Páscoa ${c.ano}`);
  }
  for (const c of f.feriados) {
    assert.deepEqual([...cal.feriadosDoAno(c.ano).keys()].sort(), c.datas, `Feriados ${c.ano}`);
  }
});
