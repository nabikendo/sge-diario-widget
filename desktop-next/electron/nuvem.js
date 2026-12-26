'use strict';
/**
 * Backup no Google Drive. Guarda uma cópia (painéis e históricos, nunca a sessão do SGE nem senhas) na pasta
 * privada do app no Drive ("appDataFolder"), que só este app enxerga. Login pelo navegador do sistema (OAuth + PKCE).
 */
const { app, shell, safeStorage } = require('electron');
const http = require('node:http');
const crypto = require('node:crypto');
const fs = require('node:fs/promises');
const path = require('node:path');
const N = require('./nuvemNucleo');
const S = require('./sincroniaNucleo');
const armazenamento = require('./armazenamento');

const arquivoToken = () => path.join(app.getPath('userData'), 'nuvem.json');

async function segredoDoCliente() {
  if (process.env.GOOGLE_CLIENT_SECRET) return process.env.GOOGLE_CLIENT_SECRET;
  try { return JSON.parse(await fs.readFile(path.join(__dirname, 'google.segredo.json'), 'utf8')).segredo || null; } catch { return null; }
}
const configurado = async () => Boolean(await segredoDoCliente());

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
    return { email: bruto.email, ultimoBackup: bruto.ultimoBackup ?? null, refresh };
  } catch { return null; }
}
async function gravarSessao({ refresh, email, ultimoBackup }) {
  if (!(await armazenamentoSeguro())) throw new Error(process.platform === 'linux'
    ? 'O Linux não ofereceu um chaveiro para guardar o login. Instale e desbloqueie o GNOME Keyring ou o KWallet.'
    : 'O Windows não ofereceu armazenamento seguro para guardar o login.');
  const cifrado = await safeStorage.encryptStringAsync(refresh);
  await fs.writeFile(arquivoToken(), JSON.stringify({ email, ultimoBackup: ultimoBackup ?? null, refresh: Buffer.from(cifrado).toString('base64') }));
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
  return status();
}

async function status() {
  const s = await lerSessao();
  return { configurado: await configurado(), conectado: Boolean(s), email: s?.email ?? '', ultimoBackup: s?.ultimoBackup ?? null };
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

async function acharArquivo(token, nome = N.ARQUIVO) {
  const q = encodeURIComponent(`name='${nome}'`);
  const j = await (await api(token, `https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=${q}&fields=files(id,modifiedTime)`)).json();
  return j.files?.[0] ?? null;
}

async function copiaLocal() {
  const coord = await armazenamento.lerCoordenacao?.();
  return {
    painel: await armazenamento.lerPainel(), coordenacao: coord ?? null,
    historico: await armazenamento.lerHistorico(), historicoCoordenacao: await armazenamento.lerHistoricoCoordenacao(),
  };
}

async function enviar() {
  const token = await tokenDeAcesso();
  const corpo = JSON.stringify({ formato: 1, origem: 'desktop', enviadoEm: new Date().toISOString(), ...(await copiaLocal()) });
  const existente = await acharArquivo(token);
  if (existente) {
    await api(token, `https://www.googleapis.com/upload/drive/v3/files/${existente.id}?uploadType=media`, { method: 'PATCH', headers: { 'content-type': 'application/json' }, body: corpo });
  } else {
    const limite = 'sgediario' + crypto.randomBytes(6).toString('hex');
    const meta = JSON.stringify({ name: N.ARQUIVO, parents: ['appDataFolder'] });
    await api(token, 'https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart', {
      method: 'POST', headers: { 'content-type': `multipart/related; boundary=${limite}` },
      body: `--${limite}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n${meta}\r\n--${limite}\r\nContent-Type: application/json\r\n\r\n${corpo}\r\n--${limite}--`,
    });
  }
  const s = await lerSessao();
  await gravarSessao({ ...s, ultimoBackup: new Date().toISOString() });
  return status();
}

async function restaurar() {
  const token = await tokenDeAcesso();
  let arq = await acharArquivo(token, N.ARQUIVO);
  let remoto = arq ? await (await api(token, `https://www.googleapis.com/drive/v3/files/${arq.id}?alt=media`)).json() : null;
  // Compatibilidade com backups antigos do desktop salvos no nome legado (sem tocar em backup do Android).
  if (!remoto && N.ARQUIVO_LEGADO) {
    const legado = await acharArquivo(token, N.ARQUIVO_LEGADO);
    if (legado) {
      const candidato = await (await api(token, `https://www.googleapis.com/drive/v3/files/${legado.id}?alt=media`)).json().catch(() => null);
      if (N.ehFormatoDesktop(candidato)) remoto = candidato;
    }
  }
  if (!remoto) throw new Error('Ainda não há backup do Desktop no seu Google Drive.');
  if (!N.ehFormatoDesktop(remoto)) throw new Error('O backup encontrado no Google Drive não está no formato do Desktop.');
  const f = N.fundir(await copiaLocal(), remoto);
  await armazenamento.restaurarCopia(f);
  return { ...(await status()), enviadoEm: remoto.enviadoEm ?? null, origem: remoto.origem ?? null };
}

/* ---------- Sincronização com o app do celular ---------- */
/** Backup que o app Android gravou na mesma pasta privada, ou null se ele ainda não enviou nada. */
async function baixarDoCelular(token) {
  const arq = await acharArquivo(token, N.ARQUIVO_CELULAR);
  if (!arq) return null;
  const j = await (await api(token, `https://www.googleapis.com/drive/v3/files/${arq.id}?alt=media`)).json().catch(() => null);
  return S.ehFormatoCelular(j) ? j : null; // versões antigas do desktop usavam o mesmo nome de arquivo
}

/**
 * Traz do Drive o que o celular leu depois deste computador e envia o resultado, para o celular buscar.
 * Devolve o status com { mudou, celular, outroProfessor }; `celular` = data do envio do celular (null = nada lá).
 */
async function sincronizarUmaVez() {
  const doCelular = await baixarDoCelular(await tokenDeAcesso());
  let mudou = false, outroProfessor = false;
  if (doCelular) {
    const config = await armazenamento.lerConfig();
    const tipos = (await armazenamento.lerEstado()).tiposDeTurma ?? null;
    // Lê o painel daqui só depois da rede: uma leitura do SGE pode ter terminado durante o download.
    const p = S.fundirPainel(await armazenamento.lerPainel(), doCelular, { config, tipos });
    if (p.mudou) await armazenamento.gravarPainel(p.painel);
    outroProfessor = p.outroProfessor;
    if (!outroProfessor) {
      const c = S.fundirCoordenacao(await armazenamento.lerCoordenacao(), doCelular, { config });
      if (c.mudou) await armazenamento.gravarCoordenacao(c.coordenacao);
      mudou = p.mudou || c.mudou;
    }
  }
  return { ...(await enviar()), mudou, celular: doCelular?.criado ?? null, outroProfessor };
}
let emSincronia = null; // o botão e a sincronização automática nunca gravam ao mesmo tempo
const sincronizar = () => (emSincronia ??= sincronizarUmaVez().finally(() => { emSincronia = null; }));

module.exports = { status, entrar, sair, enviar, restaurar, sincronizar };
