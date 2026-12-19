'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { novasPendencias, textoNovas, deveAvisarFimDia, textoFimDia, totalPainel } = require('../electron/avisos');
const { gerarBitmap } = require('../electron/iconeContador');

const turma = (id, pend, freq = [], plano = 0) => ({ id, nome: `33.0${id}`, disciplina: 'Química', status: 'pendente', pendentes: pend,
  modulos: { conteudo: { pendentes: pend }, frequencia: { datas: freq } }, contagens: { conteudo: pend.length, frequencia: freq.length, planoAula: plano, planoCurso: 0, pei: null }, totalPendencias: pend.length + freq.length + plano });

test('primeira leitura não gera aviso', () => assert.deepEqual(novasPendencias(null, { turmas: [turma(1, ['2026-11-18'])] }), []));
test('detecta conteúdo, chamada e plano novos', () => {
  const antes = { turmas: [turma(1, ['2026-11-17']), turma(2, [])] };
  const depois = { turmas: [turma(1, ['2026-11-17', '2026-11-19'], ['2026-11-19']), turma(2, [], [], 1)] };
  const n = novasPendencias(antes, depois);
  assert.equal(n.length, 3);
  assert.deepEqual(n.find((x) => x.modulo === 'conteudo').datas, ['2026-11-19']);
  assert.match(textoNovas(n).titulo, /3 novas/);
});
test('pendência que já existia não avisa de novo', () => {
  const p = { turmas: [turma(1, ['2026-11-17'])] };
  assert.deepEqual(novasPendencias(p, p), []);
});
test('aviso do fim do dia: só dia útil, depois da hora, uma vez', () => {
  const qui17 = new Date(2026, 10, 19, 17, 31); const qui16 = new Date(2026, 10, 19, 16, 0); const sab = new Date(2026, 10, 21, 18, 0);
  assert.equal(deveAvisarFimDia(qui17, '17:30', ''), true);
  assert.equal(deveAvisarFimDia(qui16, '17:30', ''), false);
  assert.equal(deveAvisarFimDia(qui17, '17:30', '2026-11-19'), false);
  assert.equal(deveAvisarFimDia(sab, '17:30', ''), false);
});
test('texto do fim do dia e total', () => {
  const p = { turmas: [turma(1, ['2026-11-17', '2026-11-18']), turma(2, [])] };
  assert.equal(totalPainel(p), 2);
  assert.match(textoFimDia(p).titulo, /2 pendências/);
  assert.match(textoFimDia({ turmas: [] }).titulo, /em dia/i);
});
test('ícone do contador tem o tamanho certo e pinta pixels', () => {
  for (const n of [0, 3, 12, 150]) { const b = gerarBitmap(n, 32); assert.equal(b.length, 32 * 32 * 4); assert.ok(b.some((v) => v === 255)); }
});

test('comparação semanal e mensagens', async () => {
  const { referenciaSemanal, diferencas } = await import('../src/lib/comparacao.mjs');
  const { mensagemProfessor, mensagensEmLote } = await import('../src/lib/mensagens.mjs');
  const agora = Date.parse('2026-11-20T12:00:00Z'); const DIA = 86_400_000;
  const lista = [{ em: new Date(agora - 9 * DIA).toISOString(), x: 1 }, { em: new Date(agora - 7 * DIA).toISOString(), x: 2 }, { em: new Date(agora - 1 * DIA).toISOString(), x: 3 }];
  assert.equal(referenciaSemanal(lista, agora).x, 2);
  assert.equal(referenciaSemanal([lista[2]], agora), null);
  const d = diferencas({ Ana: 2, Beto: 5 }, { Ana: 6, Beto: 1, Caio: 3 });
  assert.deepEqual(d.melhoraram.map((i) => i.chave), ['Ana', 'Caio']);
  assert.deepEqual(d.pioraram.map((i) => i.chave), ['Beto']);
  const prof = { id: '1', nome: 'ANA MARIA SOUZA', itens: [{ turma: '33.01', componente: 'Química', datas: ['2026-11-03', '2026-11-05'], chamada: ['2026-11-05'], planos: { planoAula: 1, planoCurso: 0, pei: 0 } }] };
  const msg = mensagemProfessor(prof, { prazo: 'até sexta', agora: new Date(2026, 10, 20, 9, 0) });
  assert.match(msg, /^Bom dia, Ana\. Olhei o SGE hoje e ainda falta lançar:/);
  assert.match(msg, /\*33\.01\* Química\n- 2 aulas sem conteúdo \(03\/11 e 05\/11\)\n- chamada de 05\/11\n- 1 plano de aula/);
  assert.match(msg, /Dá para lançar até sexta\?$/);
  assert.doesNotMatch(msg, /!|Tudo bem|qualquer dúvida/i); // sem frases prontas
  assert.match(mensagemProfessor(prof, { agora: new Date(2026, 10, 20, 19, 0) }), /^Boa noite, Ana\..*\nDá para lançar esta semana\?$/s);
  assert.equal(mensagensEmLote([{ id: '', nome: 'X', itens: [] }, prof]).length, 1);
});

test('mensagem de cobrança: turma curta, nomes legíveis e datas resumidas', async () => {
  const { mensagemProfessor, nomeLegivel, codigoDaTurma, resumirDatas } = await import('../src/lib/mensagens.mjs');
  assert.equal(nomeLegivel('LÍNGUA PORTUGUESA E SUAS LITERATURAS – REDAÇÃO'), 'Língua Portuguesa e suas Literaturas – Redação');
  assert.equal(nomeLegivel('PROJETO INTEGRADOR II .'), 'Projeto Integrador II');
  assert.equal(nomeLegivel('Matemática'), 'Matemática');
  assert.equal(codigoDaTurma('115.09/VESP.IFA.PAR.ANL- LGG/CHSA - A LINGUAGEM ARGUMENTATIVA'), '115.09/VESP.IFA.PAR.ANL');
  assert.equal(codigoDaTurma('13.03/EM.VESP-ANL'), '13.03/EM.VESP-ANL');
  assert.equal(resumirDatas(['2026-12-10', '2026-10-31']), '31/10 e 10/12');
  assert.equal(resumirDatas(['2026-08-14', '2026-08-21', '2026-08-28', '2026-09-03', '2026-12-10']), 'de 14/08 a 10/12');
  const prof = { id: '1', nome: 'RAFAELA', itens: [{ turma: '13.03/EM.VESP-ANL', componente: 'LÍNGUA PORTUGUESA', datas: ['2026-11-04'], atividades: ['2026-11-05', '2026-11-06'], chamada: [], planos: { planoAula: 2, planoCurso: 1, pei: 2 } }] };
  const msg = mensagemProfessor(prof, { prazo: 'até sexta-feira?', coordenador: 'Coordenação' });
  assert.match(msg, /\*13\.03\/EM\.VESP-ANL\* Língua Portuguesa\n- 1 aula sem conteúdo \(04\/11\)\n- 2 aulas sem descrição \(05\/11 e 06\/11\)\n- 2 planos de aula, 1 plano de curso e 2 PEI/);
  assert.doesNotMatch(msg, /chamada/i); // sem pendência de chamada, a linha não aparece
  assert.match(msg, /Dá para lançar até sexta-feira\?\nCoordenação$/);
});

test('visão da coordenação: período, agrupamentos e resumo', async () => {
  const E = await import('../electron/escolaVisao.mjs');
  const painel = { bimestre: { numero: 4, inicio: '2026-10-19', fim: '2026-12-18' }, semPendencia: ['Zé'], professores: [
    { id: '1', nome: 'Ana', itens: [
      { turmaId: 'a', turma: '13.01', componente: 'Química', datas: ['2026-09-10', '2026-10-20', '2026-11-03'], chamada: null, planos: null },
      { turmaId: 'b', turma: '13.02', componente: 'Química', datas: ['2026-09-11'], chamada: null, planos: null }] },
    { id: '2', nome: 'Beto', itens: [{ turmaId: 'a', turma: '13.01', componente: 'Física', datas: ['2026-11-04'], chamada: ['2026-11-04'], planos: { planoAula: 1 } }] },
  ] };
  const bim = E.visaoPeriodo(painel, 'bimestre'); const b3 = E.visaoPeriodo({ ...painel, bimestres: [{ numero: 3, inicio: '2026-08-01', fim: '2026-10-18' }, painel.bimestre] }, '3'); const ano = E.visaoPeriodo(painel, 'ano');
  assert.equal(ano.professores.reduce((s, p) => s + p.total, 0), 7);
  assert.equal(bim.professores.reduce((s, p) => s + p.total, 0), 5);
  assert.equal(b3.professores.reduce((s, p) => s + p.total, 0), 2); // só as datas de setembro; sem chamada nem planos em bimestre passado
  assert.equal(b3.periodo, '3');
  assert.deepEqual(bim.professores.map((p) => p.nome), ['Beto', 'Ana']);
  assert.equal(E.visaoPeriodo({ ...painel, bimestre: null }, 'bimestre').periodo, 'ano');
  assert.deepEqual(E.porTurma(bim).map((t) => [t.rotulo, t.total]), [['13.01', 5]]);
  assert.deepEqual(E.porComponente(ano).map((c) => [c.rotulo, c.total]), [['Química', 4], ['Física', 3]]);
  assert.equal(E.resumoDatas(['2026-11-03', '2026-10-20']), '2 aulas · 20/10 a 03/11');
  assert.ok(E.visaoPeriodo({ ...painel, professores: [{ id: '3', nome: 'Caio', itens: [{ turmaId: 'a', turma: 'x', componente: 'y', datas: ['2026-09-01'] }] }] }, 'bimestre').semPendencia.includes('Caio'));
});

test('professores em dia: quem zerou primeiro vem antes', async () => {
  const E = await import('../electron/escolaVisao.mjs');
  const hist = [
    { em: '2026-12-01T10:00:00Z', porProfessor: { Ana: 3, Beto: 2 } },
    { em: '2026-12-03T10:00:00Z', porProfessor: { Ana: 1 } },
    { em: '2026-12-08T10:00:00Z', porProfessor: {} },
  ];
  assert.deepEqual(E.emDiaDesde(hist, ['Ana', 'Beto', 'Caio']), { Ana: '2026-12-08', Beto: '2026-12-03', Caio: '2026-12-01' });
  const v = E.visaoPeriodo({ semPendencia: ['Ana', 'Beto', 'Caio', 'Davi'], emDiaDesde: { Ana: '2026-12-08', Beto: '2026-12-03', Caio: '2026-12-01' }, professores: [] }, 'ano');
  assert.deepEqual(v.semPendencia, ['Caio', 'Beto', 'Ana', 'Davi']); // sem data vai para o fim
});

test('visão da coordenação: com "todos os bimestres", aulas sem descrição aparecem também em bimestres passados', async () => {
  const E = await import('../electron/escolaVisao.mjs');
  const painel = (anoTodo) => ({ bimestre: { numero: 4, inicio: '2026-10-19', fim: '2026-12-18' }, bimestres: [{ numero: 3, inicio: '2026-07-28', fim: '2026-10-16' }, { numero: 4, inicio: '2026-10-19', fim: '2026-12-18' }],
    detalhes: { anoTodo }, semPendencia: [], professores: [{ id: '1', nome: 'Ana', itens: [{ turmaId: 'a', turma: '13.01', componente: 'Química', datas: [], atividades: ['2026-09-10', '2026-11-05'] }] }] });
  assert.equal(E.visaoPeriodo(painel(true), '3').professores[0].total, 1);
  assert.equal(E.visaoPeriodo(painel(true), 'bimestre').professores[0].total, 1);
  assert.equal(E.visaoPeriodo(painel(true), 'ano').professores[0].total, 2);
  assert.equal(E.visaoPeriodo(painel(false), '3').professores.length, 0); // desligado: bimestre passado não mostra
});

test('paletas: cada tema tem as cores no CSS, e a configuração só aceita as paletas conhecidas', () => {
  const fs = require('node:fs'); const path = require('node:path');
  const css = fs.readFileSync(path.join(__dirname, '../src/styles.css'), 'utf8');
  const tema = fs.readFileSync(path.join(__dirname, '../src/lib/tema.js'), 'utf8');
  const ids = [...tema.matchAll(/\{ id: '(\w+)', rotulo/g)].map((m) => m[1]);
  assert.deepEqual(ids, ['lavanda', 'oceano', 'floresta', 'porsol', 'grafite']);
  for (const id of ids.filter((x) => x !== 'lavanda')) {
    // claro e escuro: um seletor para cada (o escuro é controlado pela classe .dark no <html>)
    assert.ok(css.includes(`html[data-paleta="${id}"]`), `${id}: faltam as cores do tema claro`);
    assert.ok(css.includes(`html.dark[data-paleta="${id}"]`), `${id}: faltam as cores do tema escuro`);
  }
  assert.match(tema, /classList\.toggle\('dark'/, 'o tema claro/escuro precisa alternar a classe dark no <html>');
  const arm = require('../electron/armazenamento.js');
  assert.equal(arm.CONFIG_PADRAO.paleta, 'lavanda');
});

test('diagnóstico: traz versão, perfil, erros e configurações, sem nomes nem números longos', () => {
  const { montarDiagnostico, limpar } = require('../electron/diagnostico');
  const agora = Date.parse('2026-12-17T12:00:00Z');
  assert.equal(limpar('Erro para ana.silva@escola.to.gov.br, matrícula 12345678901'), 'Erro para [e-mail], matrícula [número]');
  const t = montarDiagnostico({
    versao: '2.22.0', sistema: 'Linux 6.8 x64', electron: '35.0.0', chrome: '134.0', perfil: 'professor', agora,
    config: { intervaloMin: 30, tema: 'oled', paleta: 'oceano', incluirAee: true },
    painel: { atualizadoEm: '2026-12-17T11:30:00Z', turmas: [
      { nome: '13.01/EM', disciplina: 'Química', status: 'pendente', modulos: { frequencia: { erro: 'O SGE não respondeu' } } },
      { nome: '13.02/EM', disciplina: 'Química', status: 'pendente', modulos: { frequencia: { erro: 'O SGE não respondeu' } } },
      { nome: '13.03/EM', disciplina: 'Química', status: 'erro', erro: 'Componente não identificado: Química de Ana' }, { status: 'em-dia', modulos: {} }] },
  });
  assert.match(t, /^SGE Diário 2\.22\.0 · Linux 6\.8 x64/);
  assert.match(t, /Perfil: Servidor \(professor\)/);
  assert.match(t, /4 turmas\/componentes: 2 com pendência, 1 em dia, 1 não lidas/);
  assert.match(t, /chamada: O SGE não respondeu \(×2\)/);
  assert.match(t, /turma: Componente não identificado\n/);       // sem o nome depois dos dois pontos
  assert.match(t, /aparência oled · tema oceano/); assert.match(t, /AEE sim/);
  assert.doesNotMatch(t, /Ana|13\.0|Química/);                    // nada de turma, componente ou pessoa
  assert.match(montarDiagnostico({ versao: '1', sistema: 's', electron: 'e', chrome: 'c', perfil: null }), /ainda não reconhecido[\s\S]*Professor: nada lido ainda/);
});
