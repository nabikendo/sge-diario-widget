'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const P = require('../electron/sge/parsing');

const popup = (linhas) => linhas.map(([disc, editado]) =>
  `<tr><td>${disc}</td><td>07:00</td><td>${editado ? '<i class="fa fa-edit"></i>' : '<i class="fa fa-plus-circle"></i>'}</td></tr>`).join('');
const dia = (data, cls, linhas) =>
  `<td class="${cls}" data-original-title="${data}" data-content='<table>${popup(linhas)}</table>'></td>`;

test('conteudos: dia vermelho sem editar na disciplina conta como pendente', () => {
  const html = `<div class="calendario"><table><tr class="semana">
    ${dia('03/11/2026', 'vermelho', [['Química', false], ['Física', true]])}
    ${dia('04/11/2026', 'verde', [['Química', true]])}
    ${dia('05/11/2026', 'vermelho', [['Física', false]])}
    ${dia('30/11/2026', 'vermelho', [['Química', false]])}
  </tr></table></div>`;
  const r = P.conteudos(html, 'Química', '2026-11-19');
  assert.deepEqual(r.pendentes, ['2026-11-03']);      // 05/11 é de Física; 30/11 é futuro
  assert.deepEqual(r.registradas, ['2026-11-04']);
  assert.equal(r.quantidade, 1);
});

test('conteudos: respeita a janela do bimestre', () => {
  const html = `<div class="calendario"><table><tr class="semana">
    ${dia('10/09/2026', 'vermelho', [['Química', false]])}
    ${dia('03/11/2026', 'vermelho', [['Química', false]])}
  </tr></table></div>`;
  const r = P.conteudos(html, 'Química', '2026-11-19', { inicio: '2026-10-01', fim: '2026-12-20' });
  assert.deepEqual(r.pendentes, ['2026-11-03']);
});

test('conteudos: sem calendário é erro, não "tudo em dia"', () => {
  assert.throws(() => P.conteudos('<p>nada</p>', 'Química', '2026-11-19'), /Calendário ausente/);
});

test('turmasDoQuadro cruza o horário com as opções e ignora Diversificada por padrão', () => {
  const opcoes = P.opcoesTurma(`<select id="TurmaContextoId">
    <option value="">Selecione</option>
    <option value="15502_1" data-turmadescricao="33.02" data-escoladescricao="CE JLS" data-tipodaturmaenum="0">33.02</option>
    <option value="17000_1" data-turmadescricao="331.01" data-escoladescricao="CE JLS" data-tipodaturmaenum="1">331.01</option>
  </select>`);
  const quadro = `<table>
    <tr><td>07:00 às 07:50</td><td>Química</td><td>33.02</td></tr>
    <tr><td>07:50 às 08:40</td><td>Química</td><td>33.02</td></tr>
    <tr><td>08:40 às 09:30</td><td>Eletiva</td><td>331.01</td></tr>
  </table>`;
  const turmas = P.turmasDoQuadro(quadro, opcoes);
  assert.equal(turmas.length, 1);
  assert.deepEqual(turmas[0], { id: '15502', nome: '33.02', escola: 'CE JLS', disciplina: 'Química', tipo: '0' });
  assert.equal(P.turmasDoQuadro(quadro, opcoes, new Set(['DIVERSIFICADA'])).length, 2);
});

test('identidadeHorario aceita fragmento embrulhado em JSON', () => {
  const r = P.identidadeHorario(JSON.stringify({ html: '<input id="idProfessor" value="987"><select id="Tipo"><option value="1" selected>Semanal</option></select>' }));
  assert.equal(r.professor, '987');
  assert.equal(r.tipo, '1');
});

test('categoriaTurma', () => {
  assert.equal(P.categoriaTurma('33.02'), 'ESCOLARIZACAO');
  assert.equal(P.categoriaTurma('331.01'), 'DIVERSIFICADA');
  assert.equal(P.categoriaTurma('3301.01'), 'AEE');
});

test('aulasDoQuadro: o quadro é semanal; só entram as aulas do dia da semana pedido', () => {
  const tabela = (dia, linhas) => `<table><thead><tr><th colspan="3"><i class="fa fa-calendar"></i> ${dia} </th></tr>
    <tr><th>Horário</th><th>Componente Curricular</th><th>Turma</th></tr></thead><tbody>
    ${linhas.map(([h, c, t]) => `<tr><td>${h}</td><td>${c}</td><td>${t}</td></tr>`).join('')}</tbody></table>`;
  const html = tabela('Segunda', [['07:00 às 07:50', 'QUÍMICA', '13.01/EM']])
    + tabela('Terça', [['07:50 às 08:40', 'FÍSICA', '33.03/EM']])
    + tabela('Quinta', [['10:35 às 11:25', 'QUÍMICA', '23.02/EM'], ['13:00 às 13:50', 'QUÍMICA', '13.02/EM']]);
  assert.deepEqual(P.aulasDoQuadro(html, '2026-11-26').map((a) => a.turma), ['23.02/EM', '13.02/EM']); // quinta
  assert.deepEqual(P.aulasDoQuadro(html, '2026-11-24').map((a) => a.turma), ['33.03/EM']);             // terça (com acento)
  assert.deepEqual(P.aulasDoQuadro(html, '2026-11-25'), []);                                             // quarta: sem tabela
  assert.deepEqual(P.aulasDoQuadro(html, '2026-11-29'), []);                                             // domingo
  assert.equal(P.aulasDoQuadro(html).length, 4);                                                         // sem data: tudo
});

test('aulasDoQuadro: formato sem tabelas por dia continua lendo todas as linhas', () => {
  const html = '<table><tr><td>07:00 às 07:50</td><td>QUÍMICA</td><td>13.01/EM</td></tr></table>';
  assert.equal(P.aulasDoQuadro(html, '2026-11-26').length, 1);
});

// Listagem de Registros do Conteúdo Aplicado (mesmo formato do SGE: rótulos em negrito dentro de .aumentatd).
const registro = (data, comp, atividades, situacao = 'Aprovado') => `<tr class="linha-conteudo" data-dataaula="${data}">
  <td><span>${data}</span></td>
  <td class="td-truncada"><p><i>Componente Curricular:</i> <b>${comp}</b></p><hr>
    <span class="aumentatd"><i><b>OBJETO DE CONHECIMENTO</b></i> <b>HABILIDADES:</b> - (EM13CNT201) Analisar modelos.
    <b>OBJETO DE CONHECIMENTO:</b> - Conceitos${atividades === null ? '' : ` <b>ATIVIDADES/OBSERVAÇÕES:</b> ${atividades}`}</span></td>
  <td><p><i>Situação: </i><b class="td-situacao">${situacao}</b></p></td><td></td></tr>`;
const listagem = (...linhas) => `<table id="tabelaConteudoAplicado"><thead><tr><th>Data</th></tr></thead><tbody>${linhas.join('')}</tbody></table>`;

test('atividades: campo com menos de 4 letras conta como vazio; texto de verdade não', () => {
  const html = listagem(
    registro('03/11/2026', 'QUÍMICA', 'Aula expositiva sobre matéria.'),
    registro('04/11/2026', 'QUÍMICA', '.'),
    registro('05/11/2026', 'QUÍMICA', 'ok -'),
    registro('06/11/2026', 'QUÍMICA', 'Lista'),
    registro('07/11/2026', 'QUÍMICA', ''),
    registro('10/11/2026', 'QUÍMICA', null),
    registro('04/11/2026', 'FÍSICA', '-'),
  );
  assert.deepEqual(P.atividadesVazias(html).map((a) => `${a.data} ${a.disciplina}`),
    ['2026-11-04 quimica', '2026-11-05 quimica', '2026-11-07 quimica', '2026-11-10 quimica', '2026-11-04 fisica']); // 10/11: formato comum sem o rótulo (campo omitido) conta como vazio
  assert.deepEqual(P.atividadesDoComponente(html, 'Química', '2026-11-04', '2026-11-07'), ['2026-11-04', '2026-11-05', '2026-11-07']);
});

test('aula sem descrição: Projeto Integrador usa TIPO e DESCRIÇÃO no lugar de Atividades/Observações', () => {
  const pi = (data, descricao) => `<tr class="linha-conteudo" data-dataaula="${data}"><td>${data}</td><td class="td-truncada">
    <p><i>Componente Curricular:</i> <b>PROJETO INTEGRADOR I</b></p><hr><span class="aumentatd"><i><b>Objeto de conhecimento</b></i>
    <b>TIPO :</b> CONTEÚDO | ATIVIDADE <b>DESCRIÇÃO:</b> ${descricao}</span></td><td><b class="td-situacao">Aprovado</b></td><td></td></tr>`;
  const semDescricao = (data) => pi(data, '').replace(/<b>DESCRIÇÃO:<\/b>/, '');
  const html = listagem(pi('02/12/2026', 'Conteúdo: Função de cada reagente na extração. Atividades: Leitura do protocolo.'), pi('03/12/2026', '-'), semDescricao('04/12/2026'));
  assert.deepEqual(P.atividadesVazias(html).map((a) => a.data), ['2026-12-03']); // 04/12 sem rótulo em formato de PI: não dá para saber
});

test('atividades: entram no resultado do Conteúdo Aplicado do componente, só na janela', () => {
  const html = `<div class="calendario"><table><tr class="semana">${dia('03/11/2026', 'verde', [['Química', true]])}</tr></table></div>`
    + listagem(registro('15/09/2026', 'QUÍMICA', ''), registro('03/11/2026', 'QUÍMICA', 'x'), registro('03/11/2026', 'QUÍMICA', ''), registro('25/11/2026', 'QUÍMICA', ''));
  const r = P.conteudos(html, 'Química', '2026-11-19', { inicio: '2026-10-01', fim: '2026-12-20' });
  assert.deepEqual(r.atividades, ['2026-11-03']); // setembro é de outro bimestre; 25/11 é futuro; duas aulas no mesmo dia viram uma data
  assert.deepEqual(r.atividadesAno, ['2026-09-15', '2026-11-03']); // "verificar todos os bimestres": desde o início do ano, até hoje
});

// Tela de edição do plano: as habilidades marcadas vêm de selecioneItens("ItemDoAgrupador_N", [valores]).
const telaPlano = (periodo, marcados) => `<input id="PeriodoDescricao" value="${periodo}">
  <select id="ItemDoAgrupador_10" data-agrupador-descricao="Competências Específicas"><option value="1">Competência 1. Utilizar estratégias</option></select>
  <select id="ItemDoAgrupador_11" data-agrupador-descricao="Habilidades">
    <option value="747"> (EM13MAT101) Interpretar situações</option><option value="2262"> (EM13MAT304) Funções exponenciais</option>
    <option value="2274"> (EM13MAT313) Notação científica</option></select>
  <script> selecioneItens("ItemDoAgrupador_10", ["1"]); </script>
  <script> selecioneItens("ItemDoAgrupador_11", [${marcados.map((m) => `"${m}"`).join(',')}]); </script>`;

test('habilidades do plano: lidas do selecioneItens do agrupador Habilidades, com o período', () => {
  assert.deepEqual(P.habilidadesDoPlano(telaPlano('21ª Quinzena [29/11 a 13/12 de 2026 - 12 dias letivos]', ['2262', '747'])),
    { codigos: ['EM13MAT101', 'EM13MAT304'], periodo: '21ª Quinzena [29/11 a 13/12 de 2026 - 12 dias letivos]' });
  assert.deepEqual(P.habilidadesDoPlano(telaPlano('1ª Quinzena', [])).codigos, []);
  assert.deepEqual(P.janelaOuNull('1ª Quinzena [02/02 a 16/02 de 2026 - 11 dias letivos]', '1', 2026), { inicio: '2026-02-02', fim: '2026-02-16' });
});

test('habilidades dos conteúdos x plano do período: aponta só o que falta no plano', () => {
  const comHab = (data, cod) => registro(data, 'MATEMÁTICA', 'Aula').replace('(EM13CNT201)', `(${cod})`);
  const html = listagem(comHab('01/12/2026', 'EM13MAT304'), comHab('03/12/2026', 'EM13MAT313'), comHab('20/12/2026', 'EM13MAT313'), comHab('05/11/2026', 'EM13MAT101'));
  const regs = P.habilidadesDosRegistros(html, 'Matemática', '2026-11-01', '2026-12-18');
  assert.deepEqual(regs.map((r) => `${r.data} ${r.codigos}`), ['2026-11-05 EM13MAT101', '2026-12-01 EM13MAT304', '2026-12-03 EM13MAT313']);
  const r = P.confrontarHabilidades(regs, [{ inicio: '2026-11-29', fim: '2026-12-13', codigos: ['EM13MAT101', 'EM13MAT304'] }]);
  assert.deepEqual(r, { fora: [{ data: '2026-12-03', codigos: ['EM13MAT313'] }], conferidos: 2 }); // 05/11 não tem plano no período: não conta
});

test('tipos de turma: pela coluna "Tipo de Turma" da tela Turmas do SGE, com a regra dos dígitos só de reserva', () => {
  const linha = (desc, tipo) => `<tr><td><input type="hidden" value="/turma/editar/1"></td><td>${desc}</td><td>${tipo}</td></tr>`;
  const html = `<table><thead><tr><th></th><th>Descrição</th><th>Tipo de Turma</th></tr></thead><tbody>
    ${linha('116.01/MAT-ANL - AEE', 'AEE')}${linha('115.01/MAT.IFA.PAR.ANL- MAT/CNT - BIOTECNOLOGIA', 'Diversificada')}
    ${linha('1111.01/JA.VESP-ANL - MODELO 11', 'Alternativa')}${linha('13.01/EM.MAT-ANL', 'Escolarização')}</tbody></table>`;
  const tipos = P.tiposDeTurma(html);
  assert.deepEqual(tipos, { '116.01': 'AEE', '115.01': 'DIVERSIFICADA', '1111.01': 'ALTERNATIVA', '13.01': 'ESCOLARIZACAO' });
  assert.equal(P.categoriaTurma('116.01/MAT-ANL', tipos), 'AEE');           // 3 dígitos, mas é AEE no SGE
  assert.equal(P.categoriaTurma('1111.01/JA.VESP-ANL', tipos), 'ALTERNATIVA'); // 4 dígitos, mas é Jornada Ampliada
  assert.equal(P.categoriaTurma('116.01/MAT-ANL'), 'DIVERSIFICADA');        // sem o mapa: regra antiga
});
