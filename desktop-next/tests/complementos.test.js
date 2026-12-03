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

test('pendências do calendário são conciliadas com o faltantes do Resumo', () => {
  const dias = (disc, ...ds) => ds.map((data) => ({ data, disciplina: disc, hora: '1ª' }));
  const pend = [...dias('MATEMÁTICA', '2026-02-03', '2026-10-01', '2026-11-30', '2026-12-01', '2026-12-02'), ...dias('QUÍMICA', '2026-12-01'), ...dias('ARTES', '2026-11-01', '2026-11-02')];
  const resumo = { faltantesPorComponente: { 'Matemática': 3, 'QUÍMICA': 0, 'LÍNGUA INGLESA': 5 } };
  const r = C.conciliarComResumo(pend, resumo);
  assert.deepEqual(r.filter((p) => p.disciplina === 'MATEMÁTICA').map((p) => p.data), ['2026-11-30', '2026-12-01', '2026-12-02']);
  assert.equal(r.some((p) => p.disciplina === 'QUÍMICA'), false);
  assert.equal(r.filter((p) => p.disciplina === 'ARTES').length, 2); // fora do Resumo: mantém
  assert.equal(C.conciliarComResumo(pend, null), pend);
  assert.equal(C.conciliarComResumo(pend, { faltantesPorComponente: {} }), pend);
});
