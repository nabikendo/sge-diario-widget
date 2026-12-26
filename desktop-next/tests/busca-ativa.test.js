'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const C = require('../electron/sge/complementos');
const A = require('../electron/sge/areas');
const P = require('../electron/sge/parsing');

/** "**FFF" → uma aula por dia útil fictício, a partir de 02/11. */
const dias = (id, marcas, { aulas = 1, inicio = 2 } = {}) => [...marcas].flatMap((m, i) => (m === '.' ? [] : Array.from({ length: aulas }, (_, a) => (
  { alunoId: id, aluno: `Aluno ${id}`, data: `2026-11-${String(inicio + i).padStart(2, '0')}`, componente: 'QUÍMICA', aula: a + 1, marca: m }))));
const achar = (r, id) => r.find((x) => x.alunoId === id);

test('muitas faltas: três dias seguidos sem vir entram; dois não', () => {
  const r = C.analisarFaltosos('t', '13.01', [...dias('1', '**FFF'), ...dias('2', '***FF'), ...dias('3', '*****')]);
  assert.deepEqual(r.map((x) => x.alunoId), ['1']);
  assert.deepEqual([r[0].seguidos, r[0].de, r[0].ate, r[0].emAndamento, r[0].desdeOInicio], [3, '2026-11-04', '2026-11-06', true, false]);
});

test('muitas faltas: presença em qualquer aula do dia quebra a sequência; justificada e abono são neutros', () => {
  const parcial = [...dias('1', 'FFFF'), { alunoId: '1', aluno: 'Aluno 1', data: '2026-11-03', componente: 'FÍSICA', aula: 2, marca: '*' }];
  assert.equal(C.analisarFaltosos('t', '13.01', parcial).length, 0);
  const r = C.analisarFaltosos('t', '13.01', [...dias('2', '*FJFAF'), ...dias('3', '*JJJJJ'), ...dias('4', '******')]);
  assert.deepEqual(r.map((x) => [x.alunoId, x.seguidos]), [['2', 3]]); // J e A não somam nem interrompem
});

test('muitas faltas: quem voltou às aulas não está "em andamento" e sequência do começo do período é "ou mais"', () => {
  const r = C.analisarFaltosos('t', '13.01', [...dias('1', 'FFF**'), ...dias('2', '*****')]);
  assert.deepEqual([r[0].emAndamento, r[0].desdeOInicio], [false, true]);
});

test('muitas faltas: 25% das aulas só vale com dez dias ou mais', () => {
  const r = C.analisarFaltosos('t', '13.01', [...dias('1', 'F*F*F*F*****'), ...dias('2', '*F**F***F***'), ...dias('3', '***********F')]);
  assert.deepEqual(r.map((x) => [x.alunoId, x.percentual, x.motivos.join()]), [['1', 33, 'PERCENTUAL'], ['2', 25, 'PERCENTUAL']]);
  assert.equal(C.analisarFaltosos('t', '13.01', dias('1', 'F*F*F*')).length, 0);
});

test('muitas faltas: transferido não entra', () => {
  assert.equal(C.analisarFaltosos('t', '13.01', [...dias('9', 'FFFFF'), ...dias('1', '*****')], new Set(['9'])).length, 0);
  assert.deepEqual(C.analisarFaltosos('t', '13.01', []), []);
});

test('busca ativa: quem está sumido agora vem antes, e o texto diz o período e o motivo', async () => {
  const { separarFaltosos, textoBuscaAtiva, descreverFaltas } = await import('../src/lib/buscaAtiva.mjs');
  const turmas = [{ faltosos: C.analisarFaltosos('t', '13.01/EM', [...dias('1', 'FFF**'), ...dias('2', '**FFF')]) }, { erro: 'x' }];
  const { semVir, acompanhar } = separarFaltosos(turmas);
  assert.deepEqual([semVir.map((x) => x.alunoId), acompanhar.map((x) => x.alunoId)], [['2'], ['1']]);
  assert.equal(descreverFaltas(semVir[0]), '3 dias seguidos sem vir, desde 04/11');
  assert.equal(descreverFaltas(acompanhar[0]), '3 ou mais dias seguidos sem vir, de 02/11 a 04/11');
  const texto = textoBuscaAtiva({ turmas, inicio: '2026-11-02', fim: '2026-11-06' });
  assert.match(texto, /^Muitas faltas · 02\/11 a 06\/11\n\nSem vir agora\n• Aluno 2 \(13\.01\)/);
  assert.equal(textoBuscaAtiva({ turmas: [], inicio: '2026-11-02', fim: '2026-11-06' }), '');
});

test('área da coordenação: Redação conta como Linguagens; eletiva só aparece sem área escolhida', () => {
  assert.equal(A.daArea('Linguagens', 'REDAÇÃO'), true);
  assert.equal(A.daArea('Linguagens', 'LÍNGUA PORTUGUESA'), true);
  assert.equal(A.daArea('Ciências da Natureza', 'QUÍMICA'), true);
  assert.equal(A.daArea('Ciências da Natureza', 'HISTÓRIA'), false);
  assert.equal(A.daArea('Ciências da Natureza', 'PROJETO DE VIDA'), false);
  assert.equal(A.daArea('', 'PROJETO DE VIDA'), true);
  assert.equal(A.areaBncc('REDAÇÃO'), null); // a estimativa de periodicidade dos planos continua como era
});

const linha = (componente, data, habs) => `<tr data-dataaula="${data}"><td>${data}</td><td class="aumentatd">Componente Curricular: ${componente} HABILIDADES: ${habs} OBJETO DE CONHECIMENTO: x</td><td><b class="td-situacao">Aprovado</b></td></tr>`;
const pagina = `<table><tbody>${linha('QUÍMICA', '03/11/2026', '(EM13CNT101) a')}${linha('FÍSICA', '04/11/2026', '(EM13CNT101) a (EM13CNT104) b')}${linha('BIOLOGIA', '05/11/2026', '(EM13CNT202) c')}
  ${linha('LÍNGUA PORTUGUESA', '05/11/2026', '(EM13LP01) d')}${linha('ARTE', '05/11/2026', '(EM13LGG101) e')}${linha('MATEMÁTICA', '05/11/2026', '(EM13MAT101) f')}</tbody></table>`;

test('habilidades por área: aponta só quem não tem nenhuma em comum com os colegas', () => {
  const r = A.alinhamentoPorArea(P.habilidadesDaTurma(pagina));
  assert.equal(r.length, 1); // Linguagens tem um componente só com habilidade da área; Matemática é um componente só
  assert.deepEqual([r[0].area, r[0].comuns, r[0].sozinhos], ['Ciências da Natureza', ['EM13CNT101'], ['biologia']]);
});

test('habilidades por área: no Fundamental não há o que comparar', () => {
  const r = [{ componente: 'historia', data: '2026-11-03', codigos: ['EF07HI01'] }, { componente: 'geografia', data: '2026-11-03', codigos: ['EF07GE01'] }];
  assert.deepEqual(A.alinhamentoPorArea(r), []);
});

test('habilidades de um componente continuam iguais com a leitura da turma inteira', () => {
  assert.deepEqual(P.habilidadesDosRegistros(pagina, 'Física', '2026-11-01', '2026-11-30'), [{ data: '2026-11-04', codigos: ['EM13CNT101', 'EM13CNT104'] }]);
  assert.deepEqual(P.habilidadesDosRegistros(pagina, 'Física', '2026-11-05', '2026-11-30'), []);
});

test('copiar conteúdo: só turmas do mesmo componente e série, sem sobrescrever o que já está guardado', async () => {
  const { destinosDaCopia, copiasDoConteudo, avisoDeFaltas, paraBusca } = await import('../src/lib/aulas.mjs');
  const c = { turmaId: 'a', turma: '13.01/EM', componente: 'QUÍMICA', dataIso: '2026-12-01', habilidadeId: 'h', objetoUm: 'o', objetoDois: null, atividadesObs: 'Aula prática' };
  const turmas = [{ id: 'a', nome: '13.01/EM', disciplina: 'QUÍMICA' }, { id: 'b', nome: '13.02/EM', disciplina: 'Química' }, { id: 'b', nome: '13.02/EM', disciplina: 'FÍSICA' },
    { id: 'c', nome: '23.01/EM', disciplina: 'QUÍMICA' }, { id: 'd', nome: 'Turma Alfa', disciplina: 'QUÍMICA' }];
  const destinos = destinosDaCopia(turmas, c);
  assert.deepEqual(destinos.map((t) => [t.id, t.serie]), [['b', '1ª'], ['d', null]]);
  const r = copiasDoConteudo(c, [{ turma: destinos[0], dataIso: '2026-12-02' }, { turma: destinos[1], dataIso: '2026-12-01' }], [c, { turmaId: 'd', dataIso: '2026-12-01', componente: 'Química' }]);
  assert.deepEqual(r.novas, [{ turmaId: 'b', turma: '13.02/EM', componente: 'Química', dataIso: '2026-12-02', habilidadeId: 'h', objetoUm: 'o', objetoDois: null, outros: null, atividadesObs: 'Aula prática' }]);
  assert.deepEqual(r.repetidas.map((t) => t.id), ['d']);
  assert.equal(avisoDeFaltas({ motivos: ['SEGUIDAS'], seguidos: 4, emAndamento: true }), '4 dias seguidos sem vir');
  assert.equal(avisoDeFaltas({ motivos: ['SEGUIDAS'], seguidos: 4, emAndamento: false }), null);
  assert.equal(paraBusca('(EM13CNT101) Análise'), 'EM13CNT101 ANALISE');
});
