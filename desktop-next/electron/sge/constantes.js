'use strict';

/** Endereço do SGE 3.0 (Seduc-TO). Mesmo usado pelo app Android. */
const SGE = 'https://sge.seduc.to.pontoid.com.br';
/** Partição persistente: os cookies do login ficam aqui (a mesma do desktop atual, então quem já entrou continua logado). */
const PARTICAO = 'persist:sge-oficial';
const CAMINHO_LOGIN = '/Acesso/Entrar';
const ORIGEM_SGE = new URL(SGE).origin;

/**
 * O endereço é do próprio SGE? Compara a origem (protocolo + domínio + porta), não o começo do texto:
 * "https://sge.seduc.to.pontoid.com.br.outro-site.com" e "https://sge.seduc.to.pontoid.com.br@outro-site.com"
 * começam com o endereço do SGE, mas são de outro site.
 */
function ehSge(url) {
  try { return new URL(String(url)).origin === ORIGEM_SGE; } catch { return false; }
}

module.exports = { SGE, PARTICAO, CAMINHO_LOGIN, ehSge };
