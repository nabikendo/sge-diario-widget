'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const C = require('../electron/sge/complementos');
const P = require('../electron/sge/parsing');

const resumoHtml = `
  <div class="card color-previstos"><div class="card-section"><h4>Total:</h4><p><strong>80 conteúdos aplicados</strong></p></div>
    <div class="card-section"><h4>Por período:</h4><ul><li>4º Bimestre: 19</li></ul></div></div>
  <div class="card color-registrados"><div class="card-section"><h4>Total:</h4><p><strong>71 conteúdos aplicados</strong></p></div>
    <div class="card-section"><h4>Por período:</h4><ul><li>4º Bimestre: 10 / 19 (52,63%)</li></ul></div></div>
  <div class="card color-faltantes"><div class="card-section"><h4>Total:</h4><p><strong>4 conteúdos aplicados</strong></p></div>
    <div class="card-section"><h4>Por período:</h4><ul><li>4º Bimestre: 4</li></ul></div>
    <div class="card-section"><h4>Por componente:</h4><ul><li><span>QUÍMICA:</span> <span>4</span></li></ul></div></div>
  <table><tbody>
    <tr><td>Componente Curricular: QUÍMICA OBJETO x</td><td><b class="td-situacao">Reprovado</b></td></tr>
    <tr><td>Componente Curricular: ARTES OBJETO y</td><td><b class="td-situacao">Não Enviado</b></td></tr>
  </tbody></table>`;

test('resumo de registros e situação dos conteúdos', () => {
  const r = C.resumoRegistros(resumoHtml);
  assert.equal(r.previstos, 80); assert.equal(r.registradosPorBimestre[4], 10); assert.equal(r.faltantesPorComponente['QUÍMICA'], 4);
  assert.deepEqual(C.situacaoConteudos(resumoHtml, 'QUÍMICA'), { naoEnviados: 0, aguardando: 0, aprovados: 0, reprovados: 1 });
});

test('notas só de ativos e bimestres encerrados', () => {
  const n = C.notasSemLancamento(`<table><tbody>
    <tr data-ativo="True"><td class="nota nota-nao-lancada" data-bimestre="Terceiro"></td><td class="nota nota-nao-lancada" data-bimestre="Quarto"></td></tr>
    <tr data-ativo="False"><td class="nota nota-nao-lancada" data-bimestre="Terceiro"></td></tr></tbody></table>`);
  assert.deepEqual(n, { Terceiro: 1, Quarto: 1 });
  assert.deepEqual(C.notasAtrasadas(n, 4), { Terceiro: 1 });
});

test('calendário da escola, periodicidade e quadro semanal', () => {
  assert.deepEqual([...C.diasLetivos('<table><tr><td data-data="02/02/2026"><u>2</u></td><td data-data="03/02/2026">3</td></tr></table>')], ['2026-02-02']);
  assert.equal(C.calendarioDaEscola('<select id="CalendarioId"><option value="1">1 CALENDÁRIO PADRÃO</option><option value="2">CALENDÁRIO DA ESCOLA</option></select>'), '2');
  assert.equal(C.periodicidade(['1ª Quinzena [02/02 a 16/02/2026]']), 'quinzenal');
  assert.deepEqual(C.quadroSemana('<table><thead><tr><th>Segunda</th></tr></thead><tbody><tr><td>07:00 às 07:50</td><td>QUÍMICA</td><td>13.01</td></tr></tbody></table>'),
    [{ dia: 'Segunda', horario: '07:00 às 07:50', componente: 'QUÍMICA', turma: '13.01' }]);
});

test('frequência entre componentes', () => {
  const m = (id, comp, marca, data = '2026-11-23') => ({ alunoId: id, aluno: `Aluno ${id}`, data, componente: comp, aula: 1, marca });
  const r = C.analisarConsistencia('t', '13.01', [
    m('1', 'ARTES', '*'), m('1', 'QUÍMICA', '*'), m('1', 'FÍSICA', 'F'),
    m('2', 'ARTES', 'F'), m('2', 'QUÍMICA', 'F'), m('2', 'FÍSICA', '*'),
    m('3', 'ARTES', '*'), m('3', 'QUÍMICA', 'J'),
  ]);
  assert.equal(r.length, 2);
  assert.equal(r.find((i) => i.alunoId === '1').tipo, 'FALTA_ISOLADA');
  assert.equal(r.find((i) => i.alunoId === '2').destoantes[0].componente, 'FÍSICA');
  const cel = '<table id="gridFrequencia"><tbody><tr><td class="cellFrequencia" data-alunoturmaid="9" data-aluno="Aluno" data-dia="23/11/2026 - segunda"><b><font>F</font></b><sub>2</sub></td></tr></tbody></table>';
  assert.deepEqual(C.marcasFrequencia(cel, 'QUÍMICA'), [{ alunoId: '9', aluno: 'Aluno', data: '2026-11-23', componente: 'QUÍMICA', aula: 2, marca: 'F' }]);
  assert.deepEqual(C.janelaConsistencia('semana', '2026-12-03', null), { inicio: '2026-11-27', fim: '2026-12-03' });
});

test('frequência ignora dia em que só transferido está sem marcação', () => {
  const c = (d, m) => `<td class="cellFrequencia" data-dia="${d} - segunda">${m ? `<b><font>${m}</font></b>` : ''}</td>`;
  const html = `<table id="gridFrequencia"><thead><tr><th class="cabecalhoMes" title="23/11/2026"></th><th class="cabecalhoMes" title="24/11/2026"></th></tr></thead><tbody>
    <tr><td class="statusaluno">Cursando</td>${c('23/11/2026', '*')}${c('24/11/2026', '')}</tr>
    <tr><td class="statusaluno">Transferido De Turma</td>${c('23/11/2026', '')}${c('24/11/2026', '')}</tr></tbody></table>`;
  assert.deepEqual(P.frequencia(html, '2026-11-30'), ['2026-11-24']);
});

test('resumo de um componente usa só a seção Por componente', () => {
  const C = require('../electron/sge/complementos');
  const html = `<div class="card color-previstos"><div class="card-section"><h4>Total:</h4><p><strong>1127 conteúdos</strong></p></div>
    <div class="card-section"><h4>Por componente:</h4><ul><li><span>MATEMÁTICA:</span><span> 159</span></li><li><span>PROJETO INTEGRADOR I:</span><span> 178</span></li></ul></div></div>
    <div class="card color-registrados"><div class="card-section"><h4>Total:</h4><p><strong>900</strong></p></div>
    <div class="card-section"><h4>Por componente:</h4><ul><li><span>MATEMÁTICA:</span><span> 150</span></li></ul></div></div>
    <div class="card color-faltantes"><div class="card-section"><h4>Total:</h4><p><strong>200 conteúdos</strong></p></div>
    <div class="card-section"><h4>Por componente:</h4><ul><li><span>MATEMÁTICA:</span><span> 3</span></li><li><span>PROJETO INTEGRADOR I:</span><span> 162</span></li></ul></div></div>`;
  const r = C.resumoRegistros(html);
  assert.equal(r.faltantes, 200);
  assert.deepEqual(C.resumoDoComponente(r, 'Matemática'), { previstos: 159, registrados: 150, faltantes: 3 });
  assert.equal(C.resumoDoComponente(r, 'QUÍMICA'), null);
});

test('frequência entre componentes: bimestre > mês > turma > estudante', async () => {
  const { agruparConsistencia } = await import('../src/lib/consistencia.mjs');
  const it = (turmaId, turma, alunoId, aluno, data) => ({ turmaId, turma, alunoId, aluno, data, tipo: 'FALTA_ISOLADA', destoantes: [], faltas: [], presencas: [] });
  const g = agruparConsistencia([
    it('2', '23.01/EM', 'a', 'Aluno A', '2026-11-05'), it('2', '23.01/EM', 'a', 'Aluno A', '2026-11-12'),
    it('1', '13.01/EM', 'b', 'Aluno B', '2026-11-06'), it('1', '13.01/EM', 'c', 'Aluno C', '2026-10-20'),
    it('1', '13.01/EM', 'd', 'Aluno D', '2026-09-01'),
  ], [{ numero: 3, inicio: '2026-08-03', fim: '2026-10-08' }, { numero: 4, inicio: '2026-10-19', fim: '2026-12-18' }]);
  assert.deepEqual(g.map((b) => b.numero), [4, 3]);
  assert.deepEqual(g[0].meses.map((m) => m.mes), ['2026-11', '2026-10']);
  assert.deepEqual(g[0].meses[0].turmas.map((t) => t.nome), ['13.01/EM', '23.01/EM']);
  assert.equal(g[0].meses[0].turmas[1].alunos[0].dias.length, 2);
  assert.equal(g[0].ocorrencias, 4);
});

test('justificativas: faltas pendentes, justificadas e parciais por estudante e dia', () => {
  const m = (id, comp, marca, aula = 0, data = '2026-12-02') => ({ alunoId: id, aluno: 'Aluno ' + id, data, componente: comp, aula, marca });
  const r = C.analisarJustificativas('t', '13.01', [
    m('1', 'QUÍMICA', 'F', 1), m('1', 'ARTES', '*', 2),                       // falta sem justificativa
    m('2', 'QUÍMICA', 'J', 1), m('2', 'ARTES', 'A', 2),                       // justificada e abonada
    m('3', 'QUÍMICA', 'F', 1), m('3', 'ARTES', 'J', 2), m('3', 'FÍSICA', 'F', 3), // parcial
    m('4', 'QUÍMICA', '*', 1), m('4', 'ARTES', '*', 2),                       // só presenças: fora
    m('5', 'QUÍMICA', 'F', 1, '2026-12-01'),                                  // pendente, data anterior
  ]);
  assert.deepEqual(r.map((j) => [j.alunoId, j.situacao]), [['5', 'PENDENTE'], ['1', 'PENDENTE'], ['3', 'PARCIAL'], ['2', 'JUSTIFICADA']]);
  const parcial = r.find((j) => j.alunoId === '3');
  assert.deepEqual(parcial.pendentes.map((a) => a.componente), ['FÍSICA', 'QUÍMICA']);
  assert.deepEqual(parcial.justificadas, [{ componente: 'ARTES', aula: 2 }]);
  assert.equal(r.find((j) => j.alunoId === '2').justificadas.length, 2);
});
