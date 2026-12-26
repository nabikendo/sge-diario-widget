'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const S = require('../electron/sincroniaNucleo');
const { resumirTurma, montarProfessores } = require('../electron/contagens');

const ms = (iso) => Date.parse(iso);
const AGORA = ms('2026-11-20T18:00:00Z');
const BIM = { numero: 4, inicio: '2026-10-05', fim: '2026-12-18' };
/** Módulo como o Android grava (SgePainelStore.kt). */
const mod = (quantidade, em, extra = {}) => ({ quantidade, detalhe: '', aguardando: 0, aprovados: 0, completa: true, consultadoMs: em ? ms(em) : 0, ...extra });
const dias = (pendentes, inicio = BIM.inicio, extra = {}) => ({ datas: { inicio, fim: '2026-11-20', pendentes, registradas: [], ...extra } });
const vazio = () => mod(null, null, { completa: false });
const turmaCel = (id, disciplina, modulos, nome = '13.01/EM') => ({ id, nome, escola: 'CEJLS', disciplina, atualizado: '20/11 14:00', modulos: [0, 1, 2, 3, 4].map((i) => modulos[i] ?? vazio()) });
const backup = (turmas, extra = {}) => ({ formato: 'sge-diario-backup', schema: 1, criado: '2026-11-20T17:00:00Z', versao: '2.23', dados: { painel_v2: JSON.stringify({ turmas }), ...extra } });
const turmaPc = (id, disciplina, modulos, nome = '13.01/EM') => resumirTurma({ id, nome, escola: 'CEJLS', disciplina, tipo: '0' }, modulos);
const painelPc = (turmas) => ({ versao: 2, atualizadoEm: '2026-11-20T12:00:00.000Z', perfil: 'professor', bimestre: BIM, horario: [{ aula: 1 }], incluiu: [], turmas });

test('reconhece o backup do Android e recusa o do próprio desktop', () => {
  assert.equal(S.ehFormatoCelular(backup([])), true);
  assert.equal(S.ehFormatoCelular({ formato: 1, origem: 'desktop', painel: null }), false);
  assert.equal(S.ehFormatoCelular(null), false);
});

test('leitura mais nova do celular vence, módulo a módulo', () => {
  const local = painelPc([turmaPc('1', 'QUÍMICA', {
    conteudo: { pendentes: ['2026-11-10', '2026-11-12'], registradas: 5, lidoEm: '2026-11-20T12:00:00.000Z' },
    frequencia: { datas: ['2026-11-12'], lidoEm: '2026-11-20T12:00:00.000Z' },
    atividades: { datas: ['2026-11-11'], lidoEm: '2026-11-20T12:00:00.000Z' },
  })]);
  const cel = backup([turmaCel('1', 'Química', { // o SGE varia maiúsculas e acentos entre telas
    0: mod(1, '2026-11-20T15:00:00Z', dias(['2026-11-12'], BIM.inicio, { registradas: ['2026-11-03', '2026-11-10'] })),
    1: mod(3, '2026-11-20T09:00:00Z', dias(['2026-11-09', '2026-11-10', '2026-11-12'])),
  })]);
  const { painel, mudou } = S.fundirPainel(local, cel, { agora: AGORA });
  const t = painel.turmas[0];
  assert.equal(mudou, true);
  assert.deepEqual(t.modulos.conteudo, { pendentes: ['2026-11-12'], registradas: 2, lidoEm: '2026-11-20T15:00:00.000Z' });
  assert.deepEqual(t.modulos.frequencia.datas, ['2026-11-12'], 'a chamada lida aqui é mais nova');
  assert.equal(t.totalPendencias, 3, 'conteúdo + chamada + aula sem descrição (que só o computador lê)');
  assert.equal(t.disciplina, 'QUÍMICA');
  assert.equal(painel.atualizadoEm, '2026-11-20T15:00:00.000Z');
  assert.deepEqual(painel.horario, local.horario);
  assert.equal(S.fundirPainel(painel, cel, { agora: AGORA }).mudou, false, 'repetir não muda nada');
  assert.equal(local.turmas[0].modulos.conteudo.pendentes.length, 2, 'não altera o painel recebido');
});

test('bimestre diferente escolhido no celular não zera o atual', () => {
  const local = painelPc([turmaPc('1', 'QUÍMICA', { conteudo: { pendentes: ['2026-11-10'], registradas: 5, lidoEm: '2026-11-20T12:00:00.000Z' } })]);
  const segundo = backup([turmaCel('1', 'QUÍMICA', { 0: mod(0, '2026-11-20T15:00:00Z', dias([], '2026-04-20', { fim: '2026-07-01' })) })]);
  assert.equal(S.fundirPainel(local, segundo, { agora: AGORA }).mudou, false);
  // "Todos os bimestres" (sem início): vale só o que cai no bimestre atual.
  const todos = backup([turmaCel('1', 'QUÍMICA', { 0: mod(2, '2026-11-20T15:00:00Z', dias(['2026-05-04', '2026-11-11'], undefined)) })]);
  todos.dados.painel_v2 = todos.dados.painel_v2.replace(`"inicio":"${BIM.inicio}",`, '');
  assert.deepEqual(S.fundirPainel(local, todos, { agora: AGORA }).painel.turmas[0].pendentes, ['2026-11-11']);
});

test('consulta que falhou no celular, sem data ou com relógio adiantado não substitui nada; erro daqui aceita leitura boa', () => {
  const local = painelPc([turmaPc('1', 'QUÍMICA', { conteudo: { erro: 'tempo' }, frequencia: { datas: [], lidoEm: '2026-11-20T12:00:00.000Z' }, pei: { pendentes: 1, lidoEm: '2026-11-20T12:00:00.000Z' } })]);
  const cel = backup([turmaCel('1', 'QUÍMICA', { 0: mod(1, '2026-11-20T08:00:00Z', dias(['2026-11-12'])), 1: mod(null, '2026-11-20T15:00:00Z', { completa: false }), 2: mod(4, null), 4: mod(9, '2026-12-20T15:00:00Z') })]);
  const t = S.fundirPainel(local, cel, { agora: AGORA }).painel.turmas[0];
  assert.deepEqual(t.pendentes, ['2026-11-12']);
  assert.equal(t.status, 'pendente');
  assert.deepEqual(t.modulos.frequencia.datas, []);
  assert.equal(t.modulos.planoAula, undefined);
  assert.equal(t.modulos.pei.pendentes, 1);
});

test('planos: ausentes, cobertura e habilidades preservadas', () => {
  const habilidades = { fora: [], conferidos: 3 };
  const local = painelPc([turmaPc('1', 'QUÍMICA', { planoAula: { pendentes: 0, habilidades, lidoEm: '2026-11-19T12:00:00.000Z' } })]);
  const cel = backup([turmaCel('1', 'QUÍMICA', {
    2: mod(2, '2026-11-20T15:00:00Z', { detalhe: 'Periodicidade no SGE: Mensal. 1 documentos ausentes; 1 não enviados/reprovados; 1 aguardando avaliação; 4 aprovados. Cobertura dos períodos iniciados.', aguardando: 1, aprovados: 4 }),
    3: mod(0, '2026-11-20T15:00:00Z', { completa: false, detalhe: 'Registros. Cobertura não verificada: A periodicidade precisa ser definida pelo professor' }),
  })]);
  const t = S.fundirPainel(local, cel, { agora: AGORA }).painel.turmas[0];
  assert.deepEqual(t.modulos.planoAula, { pendentes: 2, aguardando: 1, aprovados: 4, ausentes: 1, parcial: false, habilidades, lidoEm: '2026-11-20T15:00:00.000Z' });
  assert.equal(t.modulos.planoCurso.coberturaErro, 'A periodicidade precisa ser definida pelo professor');
  assert.equal(t.contagens.planoCurso, null, 'não configurado nunca vira "em dia"');
});

test('turma nova do celular entra conforme as categorias daqui; conta de outra pessoa não se mistura', () => {
  const lida = { 0: mod(0, '2026-11-20T15:00:00Z', dias([])) };
  const local = painelPc([turmaPc('1', 'QUÍMICA', { conteudo: { pendentes: [], registradas: 1, lidoEm: '2026-11-20T12:00:00.000Z' } })]);
  const cel = backup([turmaCel('1', 'QUÍMICA', {}), turmaCel('2', 'FÍSICA', lida, '33.03/EM'), turmaCel('3', 'ELETIVA', lida, '115.01/EM'), turmaCel('4', 'PROJETO INTEGRADOR I', lida)]);
  assert.deepEqual(S.fundirPainel(local, cel, { agora: AGORA }).painel.turmas.map((t) => t.id), ['1', '2']);
  assert.deepEqual(S.fundirPainel(local, cel, { agora: AGORA, config: { incluirDiversificada: true } }).painel.turmas.map((t) => t.id), ['1', '2', '3']);
  const outro = S.fundirPainel(local, backup([turmaCel('77', 'ARTE', lida)]), { agora: AGORA });
  assert.deepEqual([outro.mudou, outro.outroProfessor, outro.painel], [false, true, local]);
});

test('computador novo recebe o painel do celular; feriado não é cobrado', () => {
  const cel = backup([turmaCel('1', 'QUÍMICA', { 0: mod(2, '2026-11-20T15:00:00Z', dias(['2026-11-02', '2026-11-12'])) })]);
  const { painel, mudou } = S.fundirPainel(null, cel, { agora: AGORA });
  assert.equal(mudou, true);
  assert.deepEqual(painel.turmas[0].pendentes, ['2026-11-12']);
  assert.equal(S.fundirPainel(null, backup([]), { agora: AGORA }).painel, null);
});

const escolaPc = () => {
  const ana = { id: 'a', nome: 'Ana' }, bia = { id: 'b', nome: 'Bia' };
  const item = (turmaId, turma, componente, professor, datas) => ({ turmaId, turma, componente, professor, datas, chamada: ['2026-11-10'], planos: { planoAula: 1, planoCurso: 0, pei: null }, atividades: [] });
  return {
    versao: 4, atualizadoEm: '2026-11-20T12:00:00.000Z', bimestre: BIM, bimestres: [BIM], detalhes: { chamada: true, planos: true, anoTodo: false },
    turmas: [{ id: '1', nome: '13.01/EM', dias: 3 }, { id: '2', nome: '13.02/EM', dias: 0 }],
    professores: montarProfessores([item('1', '13.01/EM', 'QUÍMICA', ana, ['2026-05-04', '2026-11-10', '2026-11-12'])]),
    semPendencia: ['Bia'], semHorario: [], totalProfessores: 2, diagnosticos: [], bia,
  };
};
const escolaCel = (turmas, vinculos = []) => backup([], { painel_coord_v2: JSON.stringify({ turmas }), vinculos_docentes_v1: JSON.stringify({ professores: [], vinculos, locais: {} }) });

test('coordenação: troca só o período lido no celular e refaz os totais', () => {
  const local = escolaPc();
  const cel = escolaCel([
    { id: '1', nome: '13.01/EM', disc: [turmaCel('1', 'QUÍMICA', { 0: mod(0, '2026-11-20T15:00:00Z', dias([])), 1: mod(0, '2026-11-20T15:00:00Z', dias([])), 2: mod(0, '2026-11-20T15:00:00Z') })] },
    { id: '2', nome: '13.02/EM', disc: [turmaCel('2', 'ARTE', { 0: mod(1, '2026-11-20T15:00:00Z', dias(['2026-11-13'])) })] },
    { id: '9', nome: 'De outra escola', disc: [turmaCel('9', 'ARTE', { 0: mod(1, '2026-11-20T15:00:00Z', dias(['2026-11-13'])) })] },
  ], [{ turma: '2', componente: 'Arte', professor: { id: 'b', nome: 'Bia' } }]);
  const { coordenacao, mudou } = S.fundirCoordenacao(local, cel, { agora: AGORA });
  assert.equal(mudou, true);
  const [ana, bia] = ['Ana', 'Bia'].map((n) => coordenacao.professores.find((p) => p.nome === n));
  assert.deepEqual(ana.itens[0].datas, ['2026-05-04'], 'a pendência de outro bimestre continua');
  assert.deepEqual([ana.chamadas, ana.planos, ana.total], [0, 0, 1]);
  assert.deepEqual(bia.itens[0].datas, ['2026-11-13']);
  assert.deepEqual(coordenacao.semPendencia, []);
  assert.deepEqual(coordenacao.turmas.map((t) => t.dias), [1, 1]);
  assert.equal(coordenacao.atualizadoEm, local.atualizadoEm);
  assert.equal(S.fundirCoordenacao(coordenacao, cel, { agora: AGORA }).mudou, false);
});

test('coordenação: leitura mais antiga do celular não entra e sem leitura daqui nada é inventado', () => {
  const cel = escolaCel([{ id: '1', nome: '13.01/EM', disc: [turmaCel('1', 'QUÍMICA', { 0: mod(0, '2026-11-20T08:00:00Z', dias([])) })] }]);
  const local = escolaPc();
  assert.deepEqual(S.fundirCoordenacao(local, cel, { agora: AGORA }), { coordenacao: local, mudou: false });
  assert.deepEqual(S.fundirCoordenacao(null, cel, { agora: AGORA }), { coordenacao: null, mudou: false });
});

test('coordenação: quem zerou tudo passa para "em dia"', () => {
  const local = escolaPc();
  local.professores[0].itens[0].datas = ['2026-11-10'];
  const cel = escolaCel([{ id: '1', nome: '13.01/EM', disc: [turmaCel('1', 'QUÍMICA', { 0: mod(0, '2026-11-20T15:00:00Z', dias([])), 1: mod(0, '2026-11-20T15:00:00Z', dias([])), 2: mod(0, '2026-11-20T15:00:00Z') })] }]);
  const { coordenacao } = S.fundirCoordenacao(local, cel, { agora: AGORA });
  assert.deepEqual(coordenacao.professores, []);
  assert.deepEqual(coordenacao.semPendencia, ['Bia', 'Ana']);
});
