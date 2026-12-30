'use strict';
/**
 * Backup no Google Drive. Guarda uma cópia (painéis e históricos, nunca a sessão do SGE nem senhas) na pasta
 * privada do app no Drive ("appDataFolder"), que só este app enxerga. Login pelo navegador do sistema (OAuth + PKCE).
 *
 * A cópia pode ter senha (backupSenha.js). Regra que vale para todos os envios: uma cópia com senha nunca é trocada
 * sozinha por uma sem senha, nem por uma fechada com outra senha. Só a pessoa faz isso, em Criar, Trocar ou Retirar.
 */
const { app, shell, safeStorage } = require('electron');
const http = require('node:http');
const crypto = require('node:crypto');
const fs = require('node:fs/promises');
const path = require('node:path');
const N = require('./nuvemNucleo');
const S = require('./backupSenha');
const armazenamento = require('./armazenamento');

const arquivoToken = () => path.join(app.getPath('userData'), 'nuvem.json');

async function segredoDoCliente() {
  if (process.env.GOOGLE_CLIENT_SECRET) return process.env.GOOGLE_CLIENT_SECRET;
  try { return JSON.parse(await fs.readFile(path.join(__dirname, 'google.segredo.json'), 'utf8')).segredo || null; } catch { return null; }
}
const configurado = async () => Boolean(await segredoDoCliente());

/** Um pedido por vez: o envio automático não pode cruzar com a criação da senha e deixar uma cópia aberta para trás. */
let fila = Promise.resolve();
const naFila = (fn) => (...args) => { const vez = fila.then(() => fn(...args)); fila = vez.catch(() => {}); return vez; };

/* ---------- Token guardado, criptografado pelo sistema (DPAPI no Windows, chaveiro no Linux) ---------- */
// No Linux sem chaveiro (GNOME Keyring, KWallet), o Electron cai para "basic_text", que não protege de verdade: aí recusa.
// Usa as funções assíncronas do safeStorage: as síncronas estão obsoletas no Electron 45 e saem no 46.
// O texto gravado pelas síncronas continua sendo lido pelas assíncronas (mesmo chaveiro do sistema).
const armazenamentoSeguro = async () => (await safeStorage.isAsyncEncryptionAvailable())
  && !(process.platform === 'linux' && safeStorage.getSelectedStorageBackend?.() === 'basic_text');
async function lerSessao() {
  try {
    const bruto = JSON.parse(await fs.readFile(arquivoToken(), 'utf8'));
    if (!(await armazenamentoSeguro())) return null;
    const { result: refresh } = await safeStorage.decryptStringAsync(Buffer.from(bruto.refresh, 'base64'));
    let chave = null;
    if (bruto.chave) {
      const { result } = await safeStorage.decryptStringAsync(Buffer.from(bruto.chave.cifrada, 'base64'));
      chave = { chave: Buffer.from(result, 'base64'), sal: bruto.chave.sal, iteracoes: bruto.chave.iteracoes };
    }
    return { email: bruto.email, ultimoBackup: bruto.ultimoBackup ?? null, refresh, chave };
  } catch { return null; } // inclusive se a chave não abrir: sem ela, nada é enviado
}
async function gravarSessao({ refresh, email, ultimoBackup, chave }) {
  if (!(await armazenamentoSeguro())) throw new Error(process.platform === 'linux'
    ? 'O Linux não ofereceu um chaveiro para guardar o login. Instale e desbloqueie o GNOME Keyring ou o KWallet.'
    : 'O Windows não ofereceu armazenamento seguro para guardar o login.');
  const proteger = async (texto) => Buffer.from(await safeStorage.encryptStringAsync(texto)).toString('base64');
  await fs.writeFile(arquivoToken(), JSON.stringify({
    email, ultimoBackup: ultimoBackup ?? null, refresh: await proteger(refresh),
    ...(chave ? { chave: { sal: chave.sal, iteracoes: chave.iteracoes, cifrada: await proteger(chave.chave.toString('base64')) } } : {}),
  }));
}

async function trocar(parametros) {
  const segredo = await segredoDoCliente();
  const r = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST', headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ client_id: N.CLIENT_ID, client_secret: segredo, ...parametros }),
  });
  const j = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(j.error_description || j.error || `Google respondeu ${r.status}`);
  return j;
}

async function tokenDeAcesso() {
  const s = await lerSessao();
  if (!s) throw new Error('Entre com o Google primeiro.');
  return (await trocar({ grant_type: 'refresh_token', refresh_token: s.refresh })).access_token;
}

/* ---------- Login ---------- */
let emLogin = null;
function entrar() {
  if (emLogin) return emLogin;
  emLogin = (async () => {
    if (!(await configurado())) throw new Error('O backup no Google Drive não está configurado nesta versão do app.');
    const { verificador, desafio } = N.gerarPkce();
    const estado = crypto.randomBytes(16).toString('hex');
    const servidor = http.createServer();
    await new Promise((ok) => servidor.listen(0, '127.0.0.1', ok));
    const porta = servidor.address().port;
    const codigo = await new Promise((ok, falha) => {
      const tempo = setTimeout(() => falha(new Error('O login demorou demais. Tente de novo.')), 180_000);
      servidor.on('request', (req, res) => {
        const u = new URL(req.url, `http://127.0.0.1:${porta}`);
        if (u.pathname !== '/') { res.writeHead(404).end(); return; }
        const certo = u.searchParams.get('state') === estado && u.searchParams.get('code');
        res.writeHead(200, { 'content-type': 'text/html; charset=utf-8' });
        res.end(`<meta charset="utf-8"><body style="font-family:Segoe UI,sans-serif;text-align:center;padding:4rem"><h2>${certo ? 'Pronto! Pode fechar esta aba e voltar ao SGE Diário.' : 'Não foi possível entrar. Volte ao SGE Diário e tente de novo.'}</h2>`);
        clearTimeout(tempo);
        certo ? ok(u.searchParams.get('code')) : falha(new Error(u.searchParams.get('error') || 'Login cancelado.'));
      });
      shell.openExternal(N.urlDeLogin({ porta, estado, desafio }));
    }).finally(() => servidor.close());
    const t = await trocar({ grant_type: 'authorization_code', code: codigo, code_verifier: verificador, redirect_uri: `http://127.0.0.1:${porta}` });
    if (!t.refresh_token) throw new Error('O Google não devolveu a permissão de uso contínuo. Tente entrar de novo.');
    const info = await fetch('https://openidconnect.googleapis.com/v1/userinfo', { headers: { authorization: `Bearer ${t.access_token}` } }).then((r) => r.json()).catch(() => ({}));
    await gravarSessao({ refresh: t.refresh_token, email: info.email ?? '' });
    return status();
  })().finally(() => { emLogin = null; });
  return emLogin;
}

async function sair() {
  const s = await lerSessao();
  if (s) await fetch(`https://oauth2.googleapis.com/revoke?token=${encodeURIComponent(s.refresh)}`, { method: 'POST' }).catch(() => {});
  await fs.rm(arquivoToken(), { force: true });
  senhaPendente = false;
  return status();
}

/** O último envio parou porque a cópia no Drive tem uma senha que este computador não conhece. */
let senhaPendente = false;
async function status() {
  const s = await lerSessao();
  return {
    configurado: await configurado(), conectado: Boolean(s), email: s?.email ?? '', ultimoBackup: s?.ultimoBackup ?? null,
    comSenha: Boolean(s?.chave), senhaPendente: Boolean(s) && senhaPendente,
  };
}

/* ---------- Drive (pasta privada do app) ---------- */
const api = async (token, url, opcoes = {}) => {
  const r = await fetch(url, { ...opcoes, headers: { authorization: `Bearer ${token}`, ...(opcoes.headers ?? {}) } });
  if (!r.ok) {
    const j = await r.json().catch(() => ({}));
    const msg = j.error?.message || `Drive respondeu ${r.status}`;
    throw new Error(/has not been used|disabled|accessNotConfigured/i.test(msg) ? 'A Google Drive API ainda não foi ativada no projeto do app.' : msg);
  }
  return r;
};

const DRIVE = 'https://www.googleapis.com/drive/v3/files';
const ENVIO = 'https://www.googleapis.com/upload/drive/v3/files';

/** Cópias com este nome, da mais nova para a mais antiga. Quase sempre há uma só. */
async function acharArquivos(token, nome = N.ARQUIVO) {
  const q = encodeURIComponent(`name='${nome}'`);
  const j = await (await api(token, `${DRIVE}?spaces=appDataFolder&q=${q}&orderBy=modifiedTime%20desc&fields=files(id,modifiedTime)`)).json();
  return j.files ?? [];
}

/** Com `ate`, só o começo do arquivo. */
async function baixar(token, id, ate = 0) {
  const r = await api(token, `${DRIVE}/${id}?alt=media`, ate ? { headers: { range: `bytes=0-${ate - 1}` } } : {});
  return Buffer.from(await r.arrayBuffer());
}

/** Apaga de vez, sem passar pela lixeira. Devolve false se alguma cópia continuou lá. */
async function apagar(token, arquivos) {
  let todas = true;
  for (const { id } of arquivos) {
    const r = await fetch(`${DRIVE}/${id}`, { method: 'DELETE', headers: { authorization: `Bearer ${token}` } }).catch(() => null);
    if (!r?.ok && r?.status !== 404) todas = false;
  }
  return todas;
}

const lerJson = (texto) => { try { return JSON.parse(texto); } catch { return null; } };

async function copiaLocal() {
  const coord = await armazenamento.lerCoordenacao?.();
  return {
    painel: await armazenamento.lerPainel(), coordenacao: coord ?? null,
    historico: await armazenamento.lerHistorico(), historicoCoordenacao: await armazenamento.lerHistoricoCoordenacao(),
  };
}

async function criarArquivo(token, corpo, tipo) {
  const limite = 'sgediario' + crypto.randomBytes(12).toString('hex');
  const meta = JSON.stringify({ name: N.ARQUIVO, parents: ['appDataFolder'] });
  await api(token, `${ENVIO}?uploadType=multipart`, {
    method: 'POST', headers: { 'content-type': `multipart/related; boundary=${limite}` },
    body: Buffer.concat([
      Buffer.from(`--${limite}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n${meta}\r\n--${limite}\r\nContent-Type: ${tipo}\r\n\r\n`),
      corpo, Buffer.from(`\r\n--${limite}--`),
    ]),
  });
}

/** Versões antigas do desktop gravavam sem senha no nome que hoje é do Android. A cópia do Android fica como está. */
let legadoConferido = false;
async function apagarLegado(token) {
  if (legadoConferido) return true;
  const antigas = [];
  for (const a of await acharArquivos(token, N.ARQUIVO_LEGADO)) if (N.ehFormatoDesktop(lerJson((await baixar(token, a.id)).toString('utf8')))) antigas.push(a);
  legadoConferido = await apagar(token, antigas);
  return legadoConferido;
}

/**
 * `troca` só vem quando a pessoa cria ou troca a senha ({ chave }) ou a retira ({ chave: null }).
 * Devolve o status e `antigaApagada`: false se uma cópia anterior (sem senha, ou com a senha de antes) continuou no Drive.
 */
async function enviarCopia(troca = null) {
  const token = await tokenDeAcesso();
  const s = await lerSessao();
  if (!s) throw new Error('Entre com o Google primeiro.');
  const chave = troca ? troca.chave : s.chave;
  const [atual, ...outras] = await acharArquivos(token);
  const cabecalho = atual ? S.lerCabecalho(await baixar(token, atual.id, S.INICIO_BYTES)) : null;
  const mesma = S.mesmaChave(cabecalho, chave);
  if (!troca && cabecalho && !mesma) {
    senhaPendente = true;
    throw Object.assign(new Error('Envio parado: a cópia no Drive tem uma senha que este computador não conhece.'), { codigo: 'outra-senha' });
  }
  const json = JSON.stringify(N.montarCopia(await copiaLocal(), app.getVersion(), new Date().toISOString()));
  const corpo = chave ? S.cifrar(json, chave) : Buffer.from(json, 'utf8');
  const tipo = chave ? 'application/octet-stream' : 'application/json';
  // Trocar só o conteúdo guardaria a versão anterior, sem senha, no histórico do Drive por cerca de 30 dias.
  const substituir = atual && (mesma || !chave);
  if (substituir) await api(token, `${ENVIO}/${atual.id}?uploadType=media`, { method: 'PATCH', headers: { 'content-type': tipo }, body: corpo });
  else await criarArquivo(token, corpo, tipo);
  await gravarSessao({ ...s, chave, ultimoBackup: new Date().toISOString() });
  senhaPendente = false;
  // A cópia nova já está salva: uma falha daqui em diante não desfaz o envio, só avisa.
  const sobras = await apagar(token, chave ? (substituir ? outras : [atual, ...outras].filter(Boolean)) : []);
  const legado = chave ? await apagarLegado(token).catch(() => false) : true;
  return { ...(await status()), antigaApagada: sobras && legado };
}

async function definirSenha(senha) {
  if (typeof senha !== 'string' || senha.length < S.SENHA_MINIMA) throw new Error(`A senha precisa de pelo menos ${S.SENHA_MINIMA} caracteres.`);
  return enviarCopia({ chave: await S.derivar(senha) });
}

/** Lança `codigo: 'pede-senha'` se a cópia tem uma senha que este computador ainda não conhece. */
async function restaurar(senha = null) {
  const token = await tokenDeAcesso();
  const s = await lerSessao();
  if (!s) throw new Error('Entre com o Google primeiro.');
  let chave = s.chave;
  let remoto = null;
  const [atual] = await acharArquivos(token);
  if (atual) {
    const bytes = await baixar(token, atual.id);
    const cabecalho = S.lerCabecalho(bytes);
    if (cabecalho) {
      const segredo = senha ?? (S.mesmaChave(cabecalho, chave) ? chave : null);
      if (!segredo) throw Object.assign(new Error('Esta cópia tem senha.'), { codigo: 'pede-senha' });
      const aberta = await S.abrir(bytes, segredo);
      chave = aberta.chave;
      remoto = lerJson(aberta.texto);
    } else remoto = lerJson(bytes.toString('utf8'));
    if (!N.ehFormatoDesktop(remoto)) throw new Error('O backup encontrado no Google Drive não está no formato do Desktop.');
  } else {
    // Compatibilidade com backups antigos do desktop salvos no nome legado (sem tocar em backup do Android).
    const [legado] = await acharArquivos(token, N.ARQUIVO_LEGADO);
    const candidato = legado ? lerJson((await baixar(token, legado.id)).toString('utf8')) : null;
    if (N.ehFormatoDesktop(candidato)) remoto = candidato;
  }
  if (!remoto) throw new Error('Ainda não há backup do Desktop no seu Google Drive.');
  await armazenamento.restaurarCopia(N.fundir(await copiaLocal(), remoto));
  // Este computador passa a usar a mesma senha: os próximos envios continuam protegidos.
  if (chave !== s.chave) await gravarSessao({ ...s, chave });
  senhaPendente = false;
  return { ...(await status()), enviadoEm: remoto.enviadoEm ?? null, origem: remoto.origem ?? null };
}

module.exports = {
  status, entrar, sair: naFila(sair), enviar: naFila(() => enviarCopia()), restaurar: naFila(restaurar),
  definirSenha: naFila(definirSenha), retirarSenha: naFila(() => enviarCopia({ chave: null })),
};
