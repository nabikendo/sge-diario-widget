'use strict';
/**
 * Backup fechado com senha (sem Electron nem rede). O arquivo é o mesmo do Android, descrito em docs/backup.md:
 * uma linha com o cabeçalho JSON, `\n` e o texto cifrado AES-256-GCM; o cabeçalho é o dado autenticado.
 *
 * O envio automático acontece sem ninguém por perto para digitar a senha. Por isso o computador guarda a chave que
 * saiu dela (`derivar`), nunca a senha. Cada envio sorteia um IV novo.
 */
const crypto = require('node:crypto');
const { promisify } = require('node:util');
const pbkdf2 = promisify(crypto.pbkdf2);

const FORMATO = 'sge-diario-backup-cifrado';
const CONTEUDO = 'backup-desktop-json';
const ITERACOES = 600_000;
const SENHA_MINIMA = 8;
const SELO_BYTES = 16;
/** O cabeçalho tem perto de 300 bytes: isto basta para reconhecer a cópia sem baixá-la inteira. */
const INICIO_BYTES = 1024;

const erroDeSenha = () => Object.assign(new Error('Senha incorreta ou cópia danificada. Nenhum dado foi alterado.'), { codigo: 'senha-errada' });

/** Chave a partir da senha. Sem `sal`, sorteia um novo. */
async function derivar(senha, sal = crypto.randomBytes(16).toString('base64'), iteracoes = ITERACOES) {
  return { chave: await pbkdf2(Buffer.from(String(senha), 'utf8'), Buffer.from(sal, 'base64'), iteracoes, 32, 'sha256'), sal, iteracoes };
}

function cifrar(json, { chave, sal, iteracoes }) {
  const iv = crypto.randomBytes(12);
  const cabecalho = Buffer.from(JSON.stringify({
    formato: FORMATO, versao: 1, kdf: 'PBKDF2-HMAC-SHA256', iteracoes, cifra: 'AES-256-GCM', salt: sal, iv: iv.toString('base64'), conteudo: CONTEUDO,
  }), 'utf8');
  const c = crypto.createCipheriv('aes-256-gcm', chave, iv);
  c.setAAD(cabecalho);
  return Buffer.concat([cabecalho, Buffer.from('\n'), c.update(json, 'utf8'), c.final(), c.getAuthTag()]);
}

/** Cabeçalho da cópia com senha, ou null se `bytes` não for uma. Aceita só o começo do arquivo. */
function lerCabecalho(bytes) {
  const fim = bytes.indexOf(10);
  if (fim <= 0) return null;
  try {
    const c = JSON.parse(bytes.subarray(0, fim).toString('utf8'));
    return c?.formato === FORMATO ? c : null;
  } catch { return null; }
}

/** `segredo` é a senha digitada ou a chave já guardada. Devolve o texto e a chave usada. */
async function abrir(bytes, segredo) {
  const c = lerCabecalho(bytes);
  const iv = Buffer.from(String(c?.iv ?? ''), 'base64');
  // O teto de iterações impede que um arquivo forjado trave o computador.
  if (!c || c.versao !== 1 || c.kdf !== 'PBKDF2-HMAC-SHA256' || c.cifra !== 'AES-256-GCM' || typeof c.salt !== 'string' || iv.length !== 12
    || !Number.isInteger(c.iteracoes) || c.iteracoes < 100_000 || c.iteracoes > 2_000_000) throw new Error('Esta cópia com senha não é compatível com esta versão do app.');
  const chave = typeof segredo === 'string' ? await derivar(segredo, c.salt, c.iteracoes) : segredo;
  const fim = bytes.indexOf(10);
  if (bytes.length <= fim + 1 + SELO_BYTES) throw erroDeSenha();
  try {
    const d = crypto.createDecipheriv('aes-256-gcm', chave.chave, iv, { authTagLength: SELO_BYTES });
    d.setAAD(bytes.subarray(0, fim));
    d.setAuthTag(bytes.subarray(-SELO_BYTES));
    return { texto: Buffer.concat([d.update(bytes.subarray(fim + 1, -SELO_BYTES)), d.final()]).toString('utf8'), chave };
  } catch { throw erroDeSenha(); }
}

/** A cópia foi fechada com esta mesma chave? */
const mesmaChave = (cabecalho, chave) => Boolean(cabecalho && chave && cabecalho.salt === chave.sal && cabecalho.iteracoes === chave.iteracoes);

module.exports = { FORMATO, SENHA_MINIMA, INICIO_BYTES, derivar, cifrar, lerCabecalho, abrir, mesmaChave };
