'use strict';
/** Mural do SGE: consulta com a sessão logada e guarda em mural.json (só neste computador; não vai para o backup). */
const { session } = require('electron');
const { PARTICAO } = require('./sge/constantes');
const { criarCliente, SessaoExpirada } = require('./sge/cliente');
const { ORIGENS, VAZIO_LOCAL, lerMural, atualizarMural } = require('./sge/mural');
const armazenamento = require('./armazenamento');

const obter = async () => ({ ...VAZIO_LOCAL, ...((await armazenamento.lerMural()) ?? {}) });

async function ler() {
  const cliente = criarCliente(session.fromPartition(PARTICAO));
  const lidas = {};
  for (const o of ORIGENS) {
    try {
      // Mural sem recados pode responder com o corpo vazio, que o cliente trata como erro.
      const resposta = await cliente.requisicao(o.rota, o.params).catch((e) => { if (/resposta vazia/.test(e.message)) return ''; throw e; });
      lidas[o.id] = lerMural(resposta, o);
    } catch (e) { if (e instanceof SessaoExpirada) throw e; lidas[o.id] = null; }
  }
  const novo = atualizarMural(await obter(), lidas, new Date().toISOString());
  await armazenamento.gravarMural(novo);
  return novo;
}

async function marcarLidos() {
  const m = await obter();
  const novo = { ...m, lidos: m.recados.map((r) => r.id) };
  if (novo.lidos.length !== m.lidos.length) await armazenamento.gravarMural(novo);
  return novo;
}

module.exports = { obter, ler, marcarLidos };
