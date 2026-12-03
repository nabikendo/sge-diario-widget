'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

// O computador usa o mesmo script e a mesma Matriz do Android: as cópias precisam ser iguais.
test('script de automação e Matriz iguais aos do Android', () => {
  for (const nome of ['sge_automacao.js', 'matriz.json']) {
    const desk = fs.readFileSync(path.join(__dirname, '..', 'electron', 'dados', nome), 'utf8');
    const android = fs.readFileSync(path.join(__dirname, '..', '..', 'app', 'src', 'main', 'assets', nome), 'utf8');
    assert.equal(desk, android, `${nome} desatualizado: copie de app/src/main/assets`);
  }
});

test('lista de estudantes sai do Diário de Classe', () => {
  const P = require('../electron/sge/parsing');
  const html = `<table id="gridFrequencia"><tbody>
    <tr><td>1</td><td class="statusaluno">Cursando</td><td class="cellFrequencia" data-alunoturmaid="901" data-aluno="Aluno A" data-dia="01/12/2026"></td></tr>
    <tr><td>2</td><td class="statusaluno">Transferido</td><td class="cellFrequencia" data-alunoturmaid="902" data-aluno="Aluno B" data-dia="01/12/2026"></td></tr>
  </tbody></table>`;
  const a = P.alunos(html);
  assert.deepEqual(a.map((x) => [x.id, x.numero, x.nome, x.cursando]), [['901', '1', 'Aluno A', true], ['902', '2', 'Aluno B', false]]);
  assert.deepEqual(P.alunos(''), []);
});

test('Matriz cobre todas as áreas, EF e EM', () => {
  const m = JSON.parse(fs.readFileSync(path.join(__dirname, '..', 'electron', 'dados', 'matriz.json'), 'utf8')).habilidades;
  const series = new Set(m.map((h) => h.serie));
  for (const s of ['1º ano', '5º ano', '6º ano', '9º ano', '1ª', '2ª', '3ª']) assert.ok(series.has(s), s);
  const comps = new Set(m.flatMap((h) => Object.keys(h.objetos)));
  for (const c of ['LINGUA PORTUGUESA', 'MATEMATICA', 'CIENCIAS', 'HISTORIA', 'GEOGRAFIA', 'QUIMICA', 'FISICA', 'BIOLOGIA', 'REDACAO', 'ARTE', 'EDUCACAO FISICA', 'LINGUA INGLESA']) assert.ok(comps.has(c), c);
  assert.equal(new Set(m.map((h) => h.id)).size, m.length, 'ids repetidos');
  assert.ok(m.every((h) => Object.values(h.objetos).some((o) => o.length)), 'habilidade sem objetos');
});
