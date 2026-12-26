'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { ORIGENS, lerMural, atualizarMural } = require('../electron/sge/mural');

// HTML fictício: o Mural real estava vazio quando a tela foi mapeada, então os formatos abaixo são suposições.
const [PUB, AUTO] = ORIGENS;
const json = (html) => JSON.stringify({ success: true, html });
const comIds = `
  <div id="listagem">
    <div class="panel" data-id="12"><h4>Reunião pedagógica</h4><small>Publicado em 18/12/2026 às 14:30</small>
      <span class="autor">Pessoa Fictícia</span><p>Sexta, 20/12/2026, às 8h.<br>Tragam os diários.</p><button>Curtir</button></div>
    <div class="panel" data-id="11"><h4>Prazo das notas</h4><small>10/12/2026</small><p>O sistema fecha dia 18.</p><a href="/Arquivo/Baixar/9">Anexo</a></div>
  </div>`;

test('mural: separa publicações com identificador', () => {
  const l = lerMural(json(comIds), PUB);
  assert.equal(l.reconhecido, true);
  assert.deepEqual(l.recados[0], { id: 'PUBLICACAO:12', origem: 'PUBLICACAO', titulo: 'Reunião pedagógica', texto: 'Sexta, 20/12/2026, às 8h.\nTragam os diários.',
    autor: 'Pessoa Fictícia', data: '18/12/2026 às 14:30', temLink: false });
  assert.equal(l.recados[1].id, 'PUBLICACAO:11');
  assert.equal(l.recados[1].temLink, true);
});

test('mural: separa por classe e por bloco genérico dentro de um painel', () => {
  const classe = "<ul><li class='publicacao'><b>Aviso A</b><p>Texto do aviso A</p></li><li class='publicacao'><b>Aviso B</b><p>Texto do aviso B</p></li></ul>";
  assert.deepEqual(lerMural(classe, PUB).recados.map((r) => r.titulo), ['Aviso A', 'Aviso B']);
  const generico = "<div class='panel'><div class='card'><h5>Um</h5><p>Primeiro texto</p></div><div class='card'><h5>Dois</h5><p>Segundo texto</p></div></div>";
  assert.deepEqual(lerMural(json(generico), PUB).recados.map((r) => r.titulo), ['Um', 'Dois']);
});

test('mural: formato desconhecido mostra o texto inteiro e avisa', () => {
  const l = lerMural(json('<div><p>Recado sem marcação conhecida.</p><p>Segunda linha.</p></div>'), PUB);
  assert.equal(l.reconhecido, false);
  assert.equal(l.recados.length, 1);
  assert.equal(l.recados[0].texto, 'Recado sem marcação conhecida.\nSegunda linha.');
  const parcial = lerMural("<div class='alert'>Dica</div><div>Um recado bem mais comprido, fora de qualquer bloco conhecido pelo app.</div>", PUB);
  assert.equal(parcial.reconhecido, false);
  assert.match(parcial.recados[0].texto, /bem mais comprido/);
});

test('mural: sem recados, resposta recusada e JSON desconhecido', () => {
  for (const r of [json(''), '', json("<div class='alert'>Nenhuma publicação encontrada.</div>"), '<p>Não há recados.</p>']) {
    const l = lerMural(r, PUB);
    assert.equal(l.recados.length, 0, r); assert.equal(l.reconhecido, true, r);
  }
  assert.equal(lerMural("<div class='alert'>Não há aula na sexta.</div>", PUB).recados.length, 1);
  assert.throws(() => lerMural('{"success":false,"html":""}', PUB), /não devolveu/);
  assert.equal(lerMural('{"success":true,"dados":[]}', PUB).reconhecido, false);
});

test('mural: a estrutura copiada não tem textos nem números', () => {
  const { estrutura } = lerMural(json(comIds), PUB);
  assert.match(estrutura, /div\.panel\[data-id\]/);
  for (const t of ['Reunião', 'Fictícia', 'Tragam', 'Anexo', 'Baixar', '12']) assert.ok(!estrutura.includes(t), t);
});

test('mural: falha mantém os recados e os lidos', () => {
  const lida = lerMural(json(comIds), PUB);
  const vazia = lerMural(json(''), AUTO);
  const m1 = atualizarMural(null, { PUBLICACAO: lida, AUTOMATICO: vazia }, 'a');
  assert.equal(m1.recados.length, 2); assert.equal(m1.erro, '');
  const lido = { ...m1, lidos: ['PUBLICACAO:11', 'PUBLICACAO:1'] };
  const m2 = atualizarMural(lido, { PUBLICACAO: null, AUTOMATICO: null }, 'b');
  assert.equal(m2.recados.length, 2); assert.equal(m2.atualizadoEm, 'a'); assert.ok(m2.erro);
  const m3 = atualizarMural(lido, { PUBLICACAO: null, AUTOMATICO: vazia }, 'c');
  assert.deepEqual(m3.lidos, ['PUBLICACAO:11']); assert.equal(m3.recados.length, 2); assert.ok(m3.erro);
});
