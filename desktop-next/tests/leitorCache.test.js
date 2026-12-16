'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { criarLeitor } = require('../electron/sge/leitor');

function clienteFalso(respostas) {
  const chamadas = [];
  const atender = async (caminho, params = {}) => {
    chamadas.push({ caminho, params });
    const fn = respostas[caminho];
    if (!fn) throw new Error(`Rota não esperada: ${caminho}`);
    return typeof fn === 'function' ? fn(params) : fn;
  };
  return {
    chamadas,
    requisicao: atender,
    json: atender,
  };
}

test('leitor deduplica /horariodeauladoprofessor entre perfil, professores e múltiplos docentes em paralelo', async () => {
  const formHtml = `<input id="ehPerfilEscola" value="True"><input id="ehPerfilProfessor" value="false">
    <input id="EscolaId" value="99"><select id="Tipo"><option value="1" selected>Normal</option></select>
    <select id="ProfessorId"><option value="1">Ana</option><option value="2">Bruno</option><option value="3">Carla</option></select>`;
  const cliente = clienteFalso({
    '/horariodeauladoprofessor': formHtml,
    '/HorarioDeAulaDoProfessor/QuadroHorarioProfessor': {
      html: '<table><tr><td>07:00 às 07:50</td><td>Química</td><td>13.01/EM</td></tr></table>',
    },
  });
  const leitor = criarLeitor(cliente);
  assert.equal(await leitor.perfil(), 'escola');
  const profs = await leitor.professoresDaEscola();
  assert.equal(profs.length, 3);
  await Promise.all(profs.map((p) => leitor.vinculosDocente(p, [{ v: '10', t: '13.01/EM' }])));

  const qtdForm = cliente.chamadas.filter((c) => c.caminho === '/horariodeauladoprofessor').length;
  assert.equal(qtdForm, 1);
});

test('leitor busca CarregueGradesEscolares uma única vez por turma mesmo em paralelo', async () => {
  const cliente = clienteFalso({
    '/PlanejamentoTurma/CarregueGradesEscolares': async () => {
      await new Promise((r) => setTimeout(r, 15));
      return { grades: [{ Codigo: 101, Descricao: 'Química' }, { Codigo: 102, Descricao: 'Física' }, { Codigo: 103, Descricao: 'Biologia' }] };
    },
  });
  const leitor = criarLeitor(cliente);
  const [g1, g2, g3] = await Promise.all([
    leitor.grade({ id: '55', disciplina: 'Química' }),
    leitor.grade({ id: '55', disciplina: 'Física' }),
    leitor.grade({ id: '55', disciplina: 'Biologia' }),
  ]);
  assert.deepEqual([g1, g2, g3], ['101', '102', '103']);
  assert.equal(cliente.chamadas.length, 1);
});

test('turmas() reutiliza quadro da semana em horarioSemana() e evita fallback de janela oculta quando HTML tem opções', async () => {
  const cliente = clienteFalso({
    '/': `<select id="TurmaContextoId"><option value="10_0" data-turmadescricao="13.01/EM" data-escoladescricao="Escola A" data-tipodaturmaenum="0">13.01/EM</option></select>`,
    '/horariodeauladoprofessor': `<input id="ehPerfilEscola" value="false"><input id="ehPerfilProfessor" value="true">
      <input id="idProfessor" value="7"><select id="Tipo"><option value="1" selected>Normal</option></select>`,
    '/HorarioDeAulaDoProfessor/QuadroHorarioProfessor': {
      html: '<table><tr><td>07:00 às 07:50</td><td>Química</td><td>13.01/EM</td></tr></table>',
    },
  });
  let fallbackChamado = false;
  const leitor = criarLeitor(cliente);
  const r = await leitor.turmas(async () => { fallbackChamado = true; return []; });
  assert.equal(fallbackChamado, false);
  assert.equal(r.turmas.length, 1);
  await leitor.horarioSemana();
  const qtdQuadro = cliente.chamadas.filter((c) => c.caminho === '/HorarioDeAulaDoProfessor/QuadroHorarioProfessor').length;
  assert.equal(qtdQuadro, 1);
});

test('bimestres() consulta janelas em paralelo e reutiliza o 1º bimestre da detecção zero-based', async () => {
  const janelas = {
    '0': { dataInicio: '01/02/2026', dataFim: '15/04/2026' },
    '1': { dataInicio: '16/04/2026', dataFim: '30/06/2026' },
    '2': { dataInicio: '01/08/2026', dataFim: '10/10/2026' },
    '3': { dataInicio: '11/10/2026', dataFim: '18/12/2026' },
  };
  const cliente = clienteFalso({
    '/NotasFaltas/ObtenhaInicioFimParametros': (p) => janelas[p.bimestre] ?? { dataInicio: '', dataFim: '' },
  });
  const leitor = criarLeitor(cliente);
  const bims = await leitor.bimestres('10');
  assert.equal(bims.length, 4);
  assert.equal(bims[0].inicio, '2026-02-01');
  assert.equal(bims[3].fim, '2026-12-18');
  // 0 (reaproveitado como 1º bimestre) + 1, 2, 3 = apenas 4 requisições no total!
  assert.equal(cliente.chamadas.length, 4);
});
