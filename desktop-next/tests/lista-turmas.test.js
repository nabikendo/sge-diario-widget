import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const { listaDeEstudantes } = createRequire(import.meta.url)('../electron/listaTurmas.js');

// Mesmos casos de app/src/test/java/SgeListaTurmasTest.kt: os dois arquivos têm de sair iguais.
const turma = (id, nome, disciplina = 'QUÍMICA', escola = 'CEM Exemplo') => ({ id, nome, disciplina, escola });
const aluno = (id, numero, nome) => ({ id, numero, nome });

test('todas as turmas num arquivo só, por turma e número, sem repetir a turma de dois componentes', () => {
  const r = listaDeEstudantes(
    [turma('2', '13.02/EM.MAT'), turma('1', '13.01/EM.MAT'), turma('1', '13.01/EM.MAT', 'FÍSICA'), turma('3', '13.03/EM.MAT')],
    { 1: { alunos: [aluno('a', '10', 'Caio  Rocha'), aluno('b', '02', 'Bia Lima')] }, 2: { alunos: [aluno('c', '1', 'Davi "Dado" Reis')] }, 9: { alunos: [aluno('z', '1', 'De outra lista')] } });
  assert.equal(r.csv, '\uFEFFNúmero;Nome;Turma\r\n2;"Bia Lima";"13.01"\r\n10;"Caio Rocha";"13.01"\r\n1;"Davi ""Dado"" Reis";"13.02"\r\n');
  assert.deepEqual([r.turmas, r.estudantes], [2, 3]);
});

test('nome curto repetido usa o nome completo; se até ele repete, entra a escola', () => {
  const lista = { alunos: [aluno('a', '1', 'Ana Souza')] };
  const nomes = (turmas) => listaDeEstudantes(turmas, { 1: lista, 2: lista }).csv.trim().split('\r\n').slice(1).map((l) => l.split(';')[2]);
  assert.deepEqual(nomes([turma('1', '13.01/EM.MAT'), turma('2', '13.01/EM.NOT')]), ['"13.01/EM.MAT"', '"13.01/EM.NOT"']);
  assert.deepEqual(nomes([turma('1', '13.01', 'X', 'Escola A'), turma('2', '13.01', 'X', 'Escola B')]), ['"13.01 · Escola A"', '"13.01 · Escola B"']);
});

test('sem número fica em branco, no fim da turma; texto com cara de fórmula não é executado', () => {
  const r = listaDeEstudantes([turma('1', '13.01')], { 1: { alunos: [aluno('a', '', 'Ana Souza'), aluno('b', '7', '=1+1')] } });
  assert.equal(r.csv, '\uFEFFNúmero;Nome;Turma\r\n7;"\'=1+1";"13.01"\r\n;"Ana Souza";"13.01"\r\n');
});

test('sem nenhuma lista guardada, não há arquivo', () => {
  assert.deepEqual(listaDeEstudantes([turma('1', '13.01')], {}), { csv: '', turmas: 0, estudantes: 0 });
  assert.deepEqual(listaDeEstudantes(undefined, undefined), { csv: '', turmas: 0, estudantes: 0 });
});
