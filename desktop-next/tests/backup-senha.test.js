'use strict';
const { test, beforeEach, after } = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

/* ---------- Electron e Google de mentira: o resto é o código real ---------- */
const pasta = fs.mkdtempSync(path.join(os.tmpdir(), 'sge-backup-'));
let cofreAberto = true;
const inverter = (t) => [...t].reverse().join('');
require.cache[require.resolve('electron')] = { id: 'electron', loaded: true, exports: {
  app: { getPath: () => pasta, getVersion: () => '2.27.0' },
  shell: {},
  safeStorage: {
    isAsyncEncryptionAvailable: async () => true, getSelectedStorageBackend: () => 'gnome_libsecret',
    encryptStringAsync: async (t) => Buffer.from(inverter(t)),
    decryptStringAsync: async (b) => { if (!cofreAberto) throw new Error('cofre fechado'); return { result: inverter(b.toString()) }; },
  },
} };
process.env.GOOGLE_CLIENT_SECRET = 'teste';

let drive; let relogio; let pedidos; let recusarExclusao; let aoReceber;
const resposta = (corpo, status = 200) => new Response(corpo, { status });
const arquivoDrive = (name, bytes) => { const id = `id${++relogio}`; drive.set(id, { id, name, bytes: Buffer.from(bytes), modifiedTime: relogio }); return id; };
global.fetch = async (url, { method = 'GET', headers = {}, body } = {}) => {
  const u = new URL(url);
  if (u.hostname === 'oauth2.googleapis.com') return resposta(JSON.stringify({ access_token: 'token' }));
  assert.equal(u.hostname, 'www.googleapis.com');
  assert.equal(headers.authorization, 'Bearer token');
  await aoReceber?.(method, u);
  pedidos.push(method);
  const id = u.pathname.split('/files/')[1];
  if (method === 'POST') {
    const texto = Buffer.from(body); const limite = headers['content-type'].split('boundary=')[1];
    const partes = []; let i = texto.indexOf(`--${limite}`);
    for (;;) { const j = texto.indexOf(`--${limite}`, i + 1); if (j < 0) break; const p = texto.subarray(i, j); partes.push(p.subarray(p.indexOf('\r\n\r\n') + 4, -2)); i = j; }
    const meta = JSON.parse(partes[0]);
    assert.deepEqual(meta.parents, ['appDataFolder']);
    return resposta(JSON.stringify({ id: arquivoDrive(meta.name, partes[1]) }));
  }
  if (!id) {
    const nome = u.searchParams.get('q').match(/^name='(.+)'$/)[1];
    return resposta(JSON.stringify({ files: [...drive.values()].filter((a) => a.name === nome).sort((a, b) => b.modifiedTime - a.modifiedTime).map(({ id: i, modifiedTime }) => ({ id: i, modifiedTime })) }));
  }
  const a = drive.get(id);
  if (!a) return resposta('{}', 404);
  if (method === 'DELETE') { if (recusarExclusao) return resposta('{}', 500); drive.delete(id); return new Response(null, { status: 204 }); }
  if (method === 'PATCH') { a.bytes = Buffer.from(body); a.modifiedTime = ++relogio; return resposta('{}'); }
  const faixa = headers.range?.match(/^bytes=0-(\d+)$/);
  return faixa ? resposta(a.bytes.subarray(0, Number(faixa[1]) + 1), 206) : resposta(a.bytes);
};

const S = require('../electron/backupSenha');
const N = require('../electron/nuvemNucleo');
let nuvem; let armazenamento;
/** Cada chamada é como abrir o app num computador já conectado ao Google. */
function computador({ limpar = true } = {}) {
  if (limpar) { fs.rmSync(pasta, { recursive: true, force: true }); fs.mkdirSync(pasta, { recursive: true });
    fs.writeFileSync(path.join(pasta, 'nuvem.json'), JSON.stringify({ email: 'x', refresh: Buffer.from(inverter('refresh')).toString('base64') })); }
  for (const m of ['../electron/nuvem', '../electron/armazenamento']) delete require.cache[require.resolve(m)];
  nuvem = require('../electron/nuvem'); armazenamento = require('../electron/armazenamento');
}
const historico = (...dias) => fs.writeFileSync(path.join(pasta, 'historico.json'), JSON.stringify(dias.map((d) => ({ em: `2026-11-${d}T10:00:00Z`, dias: 1 }))));
const doDesktop = () => [...drive.values()].filter((a) => a.name === N.ARQUIVO);
const falha = (codigo) => (e) => { assert.equal(e.codigo, codigo, e.message); return true; };
beforeEach(() => { drive = new Map(); relogio = 0; pedidos = []; recusarExclusao = false; aoReceber = null; cofreAberto = true; computador(); });
after(() => fs.rmSync(pasta, { recursive: true, force: true }));

/* ---------- Cifra ---------- */
test('cifra: abre com a senha, recusa outra senha e qualquer mudança no arquivo', async () => {
  const chave = await S.derivar('segredo ção 123');
  const arquivo = S.cifrar('{"a":"é"}', chave);
  assert.equal((await S.abrir(arquivo, 'segredo ção 123')).texto, '{"a":"é"}');
  assert.equal((await S.abrir(arquivo, chave)).texto, '{"a":"é"}');
  await assert.rejects(S.abrir(arquivo, 'segredo ção 124'), falha('senha-errada'));
  for (const i of [arquivo.indexOf(10) + 1, arquivo.length - 1]) { const b = Buffer.from(arquivo); b[i] ^= 1; await assert.rejects(S.abrir(b, chave), falha('senha-errada')); }
  const cabecalho = Buffer.from(arquivo.toString('latin1').replace('backup-desktop-json', 'backup-desktop-jsom'), 'latin1');
  await assert.rejects(S.abrir(cabecalho, chave), falha('senha-errada'));
  await assert.rejects(S.abrir(arquivo.subarray(0, arquivo.indexOf(10) + 5), chave), falha('senha-errada'));
  assert.notDeepEqual(S.cifrar('x', chave), S.cifrar('x', chave), 'o IV tem de mudar a cada envio');
});

test('cifra: segue o formato publicado em docs/arquivo-turmas-cifrado.md', async () => {
  const arquivo = S.cifrar('oi', await S.derivar('segredo123'));
  const fim = arquivo.indexOf(10); const c = JSON.parse(arquivo.subarray(0, fim));
  assert.deepEqual({ ...c, salt: 0, iv: 0 }, { formato: 'sge-diario-backup-cifrado', versao: 1, kdf: 'PBKDF2-HMAC-SHA256', iteracoes: 600000, cifra: 'AES-256-GCM', salt: 0, iv: 0, conteudo: 'backup-desktop-json' });
  assert.equal(Buffer.from(c.salt, 'base64').length, 16); assert.equal(Buffer.from(c.iv, 'base64').length, 12);
  assert.ok(fim < S.INICIO_BYTES);
  const d = crypto.createDecipheriv('aes-256-gcm', crypto.pbkdf2Sync('segredo123', Buffer.from(c.salt, 'base64'), 600000, 32, 'sha256'), Buffer.from(c.iv, 'base64'));
  d.setAAD(arquivo.subarray(0, fim)); d.setAuthTag(arquivo.subarray(-16));
  assert.equal(d.update(arquivo.subarray(fim + 1, -16), undefined, 'utf8') + d.final('utf8'), 'oi');
});

test('cifra: arquivo forjado não trava o computador, e o JSON comum não é confundido', async () => {
  const forjado = (mudanca) => Buffer.from(`${JSON.stringify({ formato: S.FORMATO, versao: 1, kdf: 'PBKDF2-HMAC-SHA256', iteracoes: 600000, cifra: 'AES-256-GCM', salt: 'AAAA', iv: Buffer.alloc(12).toString('base64'), ...mudanca })}\n${'x'.repeat(40)}`);
  for (const m of [{ iteracoes: 9e9 }, { iteracoes: 1 }, { iteracoes: '600000' }, { versao: 2 }, { iv: '' }, { salt: null }, { cifra: 'outra' }]) await assert.rejects(S.abrir(forjado(m), 'segredo123'), /não é compatível/);
  for (const t of ['', '{}', '{"formato":1}\n', 'texto\nsolto', '\n', 'null\n']) assert.equal(S.lerCabecalho(Buffer.from(t)), null);
});

/* ---------- Drive ---------- */
test('sem senha continua como antes: um arquivo só, atualizado no lugar', async () => {
  historico(18);
  await nuvem.enviar();
  const [id] = drive.keys();
  await nuvem.enviar();
  assert.deepEqual([...drive.keys()], [id]);
  assert.equal(JSON.parse(drive.get(id).bytes).origem, 'desktop');
  assert.ok(!pedidos.includes('DELETE'));
  assert.equal((await nuvem.status()).comSenha, false);
});

test('criar senha: a cópia aberta sai do Drive, inclusive a do nome antigo; a do Android fica', async () => {
  historico(18);
  await nuvem.enviar();
  const [aberta] = drive.keys();
  const antiga = arquivoDrive(N.ARQUIVO_LEGADO, JSON.stringify({ formato: 1, origem: 'desktop' }));
  const android = arquivoDrive(N.ARQUIVO_LEGADO, JSON.stringify({ formato: 'sge-diario-backup', schema: 1, dados: {} }));
  const androidComSenha = arquivoDrive(N.ARQUIVO_LEGADO, S.cifrar('{}', await S.derivar('outra-senha')));
  const r = await nuvem.definirSenha('segredo123');
  assert.equal(r.comSenha, true); assert.equal(r.antigaApagada, true);
  assert.ok(!drive.has(aberta) && !drive.has(antiga) && drive.has(android) && drive.has(androidComSenha));
  assert.equal(doDesktop().length, 1);
  assert.ok(!doDesktop()[0].bytes.toString('latin1').includes('historico'));
  assert.ok(!fs.readFileSync(path.join(pasta, 'nuvem.json'), 'utf8').includes('segredo123'));
  // O envio automático segue com a senha, sem perguntar, também depois de fechar e abrir o app.
  computador({ limpar: false });
  await nuvem.enviar();
  assert.equal(doDesktop().length, 1);
  assert.equal(JSON.parse((await S.abrir(doDesktop()[0].bytes, 'segredo123')).texto).historico.length, 1);
});

test('senha curta não muda nada; se o envio falhar, a cópia e a configuração continuam as de antes', async () => {
  await nuvem.enviar();
  const antes = doDesktop()[0].bytes;
  await assert.rejects(nuvem.definirSenha('1234567'), /8 caracteres/);
  await assert.rejects(nuvem.definirSenha(null), /8 caracteres/);
  aoReceber = (metodo) => { if (metodo === 'POST') throw new Error('sem internet'); };
  await assert.rejects(nuvem.definirSenha('segredo123'), /sem internet/);
  assert.deepEqual(doDesktop().map((a) => a.bytes), [antes]);
  assert.equal((await nuvem.status()).comSenha, false);
});

test('a cópia aberta que não pôde ser apagada é avisada e sai no envio seguinte', async () => {
  await nuvem.enviar();
  recusarExclusao = true;
  assert.equal((await nuvem.definirSenha('segredo123')).antigaApagada, false);
  assert.equal(doDesktop().length, 2);
  recusarExclusao = false;
  assert.equal((await nuvem.enviar()).antigaApagada, true);
  assert.equal(doDesktop().length, 1);
  assert.ok(S.lerCabecalho(doDesktop()[0].bytes));
});

test('outro computador nunca troca a cópia com senha por uma aberta; depois de digitar a senha, segue protegido', async () => {
  historico(18);
  await nuvem.definirSenha('segredo123');
  const protegida = doDesktop()[0].bytes;
  computador(); historico(20);
  await assert.rejects(nuvem.enviar(), falha('outra-senha'));
  assert.deepEqual(doDesktop().map((a) => a.bytes), [protegida]);
  assert.equal((await nuvem.status()).senhaPendente, true);
  await assert.rejects(nuvem.restaurar(), falha('pede-senha'));
  await assert.rejects(nuvem.restaurar('errada-123'), falha('senha-errada'));
  assert.equal((await armazenamento.lerHistorico()).length, 1, 'senha errada não pode mudar os dados');
  const r = await nuvem.restaurar('segredo123');
  assert.deepEqual([r.comSenha, r.senhaPendente], [true, false]);
  assert.deepEqual((await armazenamento.lerHistorico()).map((h) => h.em.slice(8, 10)), ['18', '20']);
  await nuvem.enviar();
  assert.equal(JSON.parse((await S.abrir(doDesktop()[0].bytes, 'segredo123')).texto).historico.length, 2);
  await nuvem.restaurar(); // agora sem perguntar
});

test('senha trocada em outro computador: este para, em vez de voltar à senha antiga', async () => {
  await nuvem.definirSenha('primeira-1');
  const guardado = fs.readFileSync(path.join(pasta, 'nuvem.json'));
  await nuvem.definirSenha('segunda-22');
  assert.equal(doDesktop().length, 1);
  fs.writeFileSync(path.join(pasta, 'nuvem.json'), guardado);
  computador({ limpar: false });
  await assert.rejects(nuvem.enviar(), falha('outra-senha'));
  await assert.rejects(nuvem.restaurar(), falha('pede-senha'));
  await S.abrir(doDesktop()[0].bytes, 'segunda-22');
});

test('retirar a senha volta à cópia comum; criar outra destrava quem esqueceu a antiga', async () => {
  await nuvem.definirSenha('segredo123');
  assert.equal((await nuvem.retirarSenha()).comSenha, false);
  assert.equal(JSON.parse(doDesktop()[0].bytes).origem, 'desktop');
  await nuvem.enviar();
  await nuvem.definirSenha('esquecida1');
  computador();
  await assert.rejects(nuvem.enviar(), falha('outra-senha'));
  assert.equal((await nuvem.definirSenha('lembrada-2')).senhaPendente, false);
  assert.equal(doDesktop().length, 1);
  await S.abrir(doDesktop()[0].bytes, 'lembrada-2');
});

test('um envio automático no meio da criação da senha não deixa cópia aberta para trás', async () => {
  await nuvem.enviar();
  aoReceber = () => new Promise((r) => setTimeout(r, 2));
  await Promise.all([nuvem.enviar(), nuvem.definirSenha('segredo123'), nuvem.enviar(), nuvem.enviar()]);
  assert.equal(doDesktop().length, 1);
  assert.ok(S.lerCabecalho(doDesktop()[0].bytes));
});

test('se o sistema não abrir a chave guardada, nada é enviado sem senha', async () => {
  await nuvem.definirSenha('segredo123');
  const antes = doDesktop()[0].bytes;
  cofreAberto = false;
  await assert.rejects(nuvem.enviar());
  assert.deepEqual(doDesktop().map((a) => a.bytes), [antes]);
});

test('sair do Google esquece a chave', async () => {
  await nuvem.definirSenha('segredo123');
  assert.equal((await nuvem.sair()).conectado, false);
  assert.ok(!fs.existsSync(path.join(pasta, 'nuvem.json')));
});
