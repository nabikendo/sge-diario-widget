'use strict';
/**
 * "Sair do SGE" também no servidor (mesma regra de SgeEncerrarSessao.kt). O app não adivinha o endereço de saída:
 * usa o "Sair" que a própria página do SGE oferece. Sem ele, a saída vale só neste computador, como sempre foi.
 *
 * Quem chama já apagou a sessão da partição do app. Aqui os cookies vivem numa partição só de memória, que some no fim.
 */
const { BrowserWindow, net, session } = require('electron');
const { SGE } = require('./constantes');
const { carregar, naTelaDeLogin } = require('./janelaOculta');

const ESPERA_MS = 8_000;

/** Só lê a página: procura o formulário ou o link de saída do próprio SGE e devolve o que ele enviaria. */
const SCRIPT = String.raw`(function(){
var caminho=/\/(sair|logoff|logout|signout|deslogar|desconectar|encerrarsessao)(\/|$)/i;
var nome=/^(sair|sair do sge|sair do sistema|encerrar sess[ãa]o|logout|logoff)$/i;
function aqui(u){try{var x=new URL(u,location.href);return u&&x.origin===location.origin&&x.pathname!=='/'?x:null;}catch(e){return null;}}
function link(u){return {url:u.href,post:false,campos:{}};}
var i,u,fs=document.forms;
for(i=0;i<fs.length;i++){
  u=aqui(fs[i].getAttribute('action'));
  if(!u||!caminho.test(u.pathname))continue;
  var campos={};
  [].forEach.call(fs[i].elements,function(e){if(e.name&&e.type==='hidden')campos[e.name]=e.value;});
  return {url:u.href,post:(fs[i].getAttribute('method')||'').toLowerCase()==='post',campos:campos};
}
var as=document.querySelectorAll('a,button'),reserva=null;
for(i=0;i<as.length;i++){
  var h=as[i].getAttribute('href')||'';
  if(!h||h.charAt(0)==='#'||/^javascript:/i.test(h)){
    var m=(h+' '+(as[i].getAttribute('onclick')||'')).match(/['"](\/[^'"]+)['"]/);
    h=m?m[1]:'';
  }
  u=aqui(h);
  if(!u)continue;
  if(caminho.test(u.pathname))return link(u);
  if(!reserva&&nome.test((as[i].textContent||as[i].title||'').replace(/\s+/g,' ').trim()))reserva=u;
}
return reserva?link(reserva):null;
})()`;

/** O pedido leva a sessão: endereço de outro site, ou a própria tela de login, é descartado. */
function pedidoValido(p, base = SGE) {
  try { return typeof p.post === 'boolean' && Boolean(p.campos) && new URL(p.url).origin === new URL(base).origin && !naTelaDeLogin(p.url); } catch { return false; }
}

/** Cookie lido de uma partição, no formato que outra aceita. */
function paraGravar({ name, value, path = '/', domain, hostOnly, secure, httpOnly, sameSite, expirationDate }, base = SGE) {
  return { url: new URL(path, base).href, name, value, path, secure, httpOnly, sameSite, ...(hostOnly ? {} : { domain }), ...(expirationDate ? { expirationDate } : {}) };
}

/** A resposta é um redirecionamento para o login? O fetch do Electron não informa o endereço final; o pedido direto, sim. */
function mandaParaLogin(sessao, url) {
  return new Promise((resolve) => {
    const pedido = net.request({ url, session: sessao, useSessionCookies: true, redirect: 'manual' });
    const responder = (valor) => { clearTimeout(tempo); resolve(valor); pedido.abort(); };
    const tempo = setTimeout(() => responder(false), ESPERA_MS);
    pedido.on('redirect', (_status, _metodo, destino) => responder(naTelaDeLogin(destino)));
    pedido.on('response', () => responder(false));
    pedido.on('error', () => { clearTimeout(tempo); resolve(false); });
    pedido.end();
  });
}

let vez = 0;
/** Devolve true só se, depois do pedido, o SGE mandar esta sessão de volta para o login. Nunca lança. */
async function encerrarNoServidor(cookies, base = SGE) {
  if (!cookies?.length) return false;
  const nome = `sge-saida-${++vez}`; // sem "persist:", nada vai para o disco
  const sessao = session.fromPartition(nome);
  let janela = null;
  try {
    for (const c of cookies) await sessao.cookies.set(paraGravar(c, base));
    janela = new BrowserWindow({ show: false, webPreferences: { partition: nome, contextIsolation: true, nodeIntegration: false, sandbox: true } });
    janela.webContents.setAudioMuted(true);
    janela.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
    janela.webContents.on('will-navigate', (e) => e.preventDefault());
    if (naTelaDeLogin(await carregar(janela, base + '/', ESPERA_MS))) return false; // já tinha vencido
    let pedido = null;
    for (let i = 0; i < 6 && !pedido; i++) { // o menu do SGE pode chegar um pouco depois da página
      if (i) await new Promise((r) => setTimeout(r, 400));
      pedido = await janela.webContents.executeJavaScript(SCRIPT, true);
    }
    if (!pedidoValido(pedido, base)) return false;
    const campos = new URLSearchParams(pedido.campos).toString();
    const url = new URL(pedido.url);
    if (!pedido.post && campos) url.search = campos;
    await sessao.fetch(url.href, {
      credentials: 'include', signal: AbortSignal.timeout(ESPERA_MS),
      ...(pedido.post ? { method: 'POST', headers: { 'content-type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: campos } : {}),
    });
    // Os cookies de antes, e não os que a resposta apagou: é isto que mostra se o servidor esqueceu a sessão.
    for (const c of cookies) await sessao.cookies.set(paraGravar(c, base));
    return await mandaParaLogin(sessao, base + '/');
  } catch { return false; } finally {
    if (janela && !janela.isDestroyed()) janela.destroy();
    await sessao.clearStorageData().catch(() => {});
  }
}

module.exports = { encerrarNoServidor, SCRIPT, pedidoValido, paraGravar };
