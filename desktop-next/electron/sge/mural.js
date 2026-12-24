'use strict';
/**
 * Mural Informativo do SGE (rota /muralinformativo): mesma leitura do Android (SgeMural.kt), só de consulta.
 * O HTML de uma publicação ainda não foi visto com o Mural cheio; se não reconhecer os blocos, o app mostra o
 * texto inteiro e avisa, em vez de esconder. Puro e testável.
 */
const crypto = require('node:crypto');
const cheerio = require('cheerio');
const { normalizarSge } = require('./parsing');

const ORIGENS = Object.freeze([
  { id: 'PUBLICACAO', rotulo: 'Publicação', rota: '/MuralInformativo/CarregarListagemDePublicacoes', params: { ultimoIdCarregado: '0' } },
  { id: 'AUTOMATICO', rotulo: 'Aviso automático', rota: '/MuralInformativo/CarregarOcorrenciasAutomaticas', params: {} },
]);
const QUEBRA = '\uE000';
const LIMITE_TEXTO = 4000;
const TAGS_DE_BLOCO = 'div,li,article,section,tr,blockquote';
const ATRIBUTOS_DE_ID = ['data-publicacaoid', 'data-publicacao-id', 'data-idpublicacao', 'data-id-publicacao', 'data-ocorrenciaid', 'data-ocorrencia-id', 'data-id'];
const ID_DE_ITEM = /^(publicacao|post|postagem|ocorrencia|recado|aviso|mural)[-_]?(\d+)$/i;
const CLASSE_DE_ITEM = /^((item|card|box|bloco|panel)[-_]?)?(publicacao|post|postagem|ocorrencia|recado|aviso)([-_]?(item|card|box|bloco|panel))?$/i;
const CLASSES_GENERICAS = new Set(['panel', 'card', 'well', 'jarviswidget', 'media', 'timeline-item', 'message', 'list-group-item', 'alert']);
const DATA_HORA = /\d{2}\/\d{2}\/\d{4}(\s*(às|as|-)?\s*\d{2}:\d{2})?/;
const SO_DATA = new RegExp(`^${DATA_HORA.source}$`);
const PUBLICADO_EM = /(?:publicad|postad|enviad|cadastrad)[oa] em:?\s*(\d{2}\/\d{2}\/\d{4}(?:\s*(?:às|as|-)?\s*\d{2}:\d{2})?)/i;
const PUBLICADO_POR = /(?:publicad|postad|enviad)[oa] por:?\s*([^\n\d]{2,80})/i;
const LINHA_DE_AUTORIA = /^(publicad|postad|enviad)[oa] (por|em)(\s|:|$)/i;
const VAZIO = /^(nao ha|nao existem?|nao foram encontrad\w+|nenhum\w?|sem)\s+(\w+\s+){0,2}(publicac\w*|recados?|avisos?|ocorrenc\w*|informativos?|registros?|mensage\w*|noticias?)\b/;

const limpo = (t) => t.replace(/\s+/g, ' ').trim();
const classes = (e) => (e.attribs?.class ?? '').split(/\s+/).filter(Boolean);

/** Texto com as quebras de linha dos blocos e dos <br>. */
function linhas($, e) {
  const c = $(e).clone();
  c.find('br').after(QUEBRA);
  c.find('p,div,li,tr,h1,h2,h3,h4,h5,h6,blockquote,section,article,header,footer').prepend(QUEBRA).append(QUEBRA);
  return limpo(c.text()).split(QUEBRA).map((l) => l.trim()).filter(Boolean);
}
const texto = ($, e) => linhas($, e).join(' ');

function externos(l) {
  const todos = new Set(l);
  return l.filter((e) => { for (let p = e.parent; p; p = p.parent) if (todos.has(p)) return false; return true; });
}

/** Blocos das publicações, do sinal mais forte ao mais genérico; null se nenhum cobre a maior parte do texto. */
function blocos($, raiz) {
  const tamanho = (e) => texto($, e).length;
  const total = tamanho(raiz);
  const candidatos = $(raiz).find(TAGS_DE_BLOCO).toArray().filter((e) => tamanho(e) > 0);
  const soma = (l) => l.reduce((s, e) => s + tamanho(e), 0);
  // Fica com os blocos de fora; se houver um só envolvendo vários, os de dentro é que são as publicações.
  const separar = (l) => {
    const fora = externos(l);
    if (fora.length !== 1) return fora;
    const dentro = externos(l.filter((e) => e !== fora[0]));
    return dentro.length >= 2 && soma(dentro) >= tamanho(fora[0]) * 0.6 ? dentro : fora;
  };
  const sinais = [
    (e) => ATRIBUTOS_DE_ID.some((a) => e.attribs[a]?.trim()) || ID_DE_ITEM.test(e.attribs.id ?? ''),
    (e) => classes(e).some((c) => CLASSE_DE_ITEM.test(c)),
    (e) => e.name === 'article' || classes(e).some((c) => CLASSES_GENERICAS.has(c.toLowerCase())),
  ];
  for (const sinal of sinais) {
    const l = separar(candidatos.filter(sinal));
    if (l.length && soma(l) >= total * 0.6) return l;
  }
  return null;
}

function recado($, bloco, origem) {
  const todas = linhas($, bloco);
  const completo = todas.join('\n');
  const textos = (seletor) => $(bloco).find(seletor).toArray().map((e) => texto($, e));
  const autor = textos('[class*=autor i],[class*=author i],[class*=usuario i],[class*=username i],[class*=user-name i],[class*=remetente i]').find((t) => t.length >= 2 && t.length <= 80)
    ?? (PUBLICADO_POR.exec(completo)?.[1] ?? '').trim().replace(/ em$/, '');
  // Só vale como data de publicação a que está num elemento de data; datas no meio do texto são do assunto.
  const data = textos('time,[class*=data i],[class*=date i],[class*=hora i],small,.text-muted').map((t) => DATA_HORA.exec(t)?.[0]).find(Boolean) ?? PUBLICADO_EM.exec(completo)?.[1] ?? '';
  const titulo = textos('h1,h2,h3,h4,h5,h6,.panel-title,.card-title,[class*=titulo i],strong,b').find((t) => t.length >= 2 && t.length <= 160 && t !== autor && !SO_DATA.test(t)) ?? '';
  const repetidas = [titulo, autor, data].filter(Boolean);
  const corpo = todas.filter((l) => !repetidas.includes(l) && !SO_DATA.test(l) && !(l.length <= 120 && LINHA_DE_AUTORIA.test(l))).join('\n').slice(0, LIMITE_TEXTO);
  const atributos = bloco.attribs ?? {};
  const numero = ATRIBUTOS_DE_ID.map((a) => atributos[a]?.trim()).find(Boolean) ?? ID_DE_ITEM.exec(atributos.id ?? '')?.[2];
  const id = `${origem.id}:${numero ?? crypto.createHash('sha1').update(`${titulo}|${corpo}|${data}`).digest('hex').slice(0, 12)}`;
  const temLink = $(bloco).find('a[href^=http],a[download],a[href*=nexo],a[href*=ownload],a[href*=rquivo],[onclick*=nexo],[onclick*=ownload]').length > 0;
  return { id, origem: origem.id, titulo, texto: corpo, autor, data, temLink };
}

/** Esqueleto do HTML (marcações, classes e nomes de atributos), sem nenhum texto do Mural: serve para ajustar a leitura. */
function estruturaDe($, raiz) {
  const saida = [];
  const semNumeros = (s) => s.replace(/\d/g, '9').slice(0, 60);
  const visitar = (e, nivel) => {
    if (saida.length >= 120 || nivel > 10) return;
    const atributos = Object.keys(e.attribs ?? {}).filter((a) => !['id', 'class', 'style'].includes(a)).slice(0, 8);
    const proprio = limpo($(e).contents().toArray().filter((n) => n.type === 'text').map((n) => n.data).join(' ')).length;
    saida.push(' '.repeat(nivel) + e.name + (e.attribs?.id ? `#${semNumeros(e.attribs.id)}` : '') + classes(e).slice(0, 5).map((c) => `.${semNumeros(c)}`).join('')
      + (atributos.length ? `[${atributos.join(',')}]` : '') + (proprio ? ` t${proprio}` : ''));
    $(e).children().toArray().forEach((f) => visitar(f, nivel + 1));
  };
  $(raiz).children().toArray().forEach((e) => visitar(e, 0));
  return saida.join('\n') || '(vazio)';
}

/** Lê a resposta de uma das duas consultas (JSON com "html" ou o HTML direto). */
function lerMural(resposta, origem) {
  const t = resposta.trim();
  let json = null;
  if (t.startsWith('{')) { try { json = JSON.parse(t); } catch { /* segue como HTML */ } }
  const html = json ? (typeof json.html === 'string' ? json.html : '') : t;
  if (json && !html.trim() && (json.success === false || json.sucesso === false)) throw new Error('O SGE não devolveu o Mural.');
  const $ = cheerio.load(html);
  const raiz = $('body')[0];
  const estrutura = `${origem.id}: ${json ? `json{${Object.keys(json).join(',')}}\n` : ''}${estruturaDe($, raiz)}`;
  $('script,style,link,meta,noscript,template,input,select,textarea,button,svg,.modal,.dropdown-menu,.hidden,.hide,[class*=comentario i],[id*=comentario i]').remove();
  const tudo = texto($, raiz);
  // JSON sem o campo "html" é um formato que o app não conhece; "html" vazio é Mural sem recados.
  if (!tudo) return { recados: [], reconhecido: !json || 'html' in json, estrutura };
  if (tudo.length <= 120 && VAZIO.test(normalizarSge(tudo))) return { recados: [], reconhecido: true, estrutura };
  const partes = blocos($, raiz);
  const vistos = new Set();
  const recados = (partes ?? [raiz]).map((b) => recado($, b, origem))
    .filter((r) => (r.titulo || r.texto) && !vistos.has(r.id) && vistos.add(r.id));
  return { recados, reconhecido: Boolean(partes), estrutura };
}

const VAZIO_LOCAL = Object.freeze({ atualizadoEm: null, erro: '', reconhecido: true, estrutura: '', lidos: [], recados: [] });

/** Junta a leitura nova com a anterior. Consulta que falhou (null) mantém os recados que já estavam no computador. */
function atualizarMural(antigo, lidas, agora) {
  const base = { ...VAZIO_LOCAL, ...(antigo ?? {}) };
  const ok = Object.values(lidas).filter(Boolean);
  if (!ok.length) return { ...base, erro: 'Não foi possível ler o Mural na última sincronização.' };
  const recados = ORIGENS.flatMap((o) => lidas[o.id]?.recados ?? base.recados.filter((r) => r.origem === o.id));
  const ids = new Set(recados.map((r) => r.id));
  return { atualizadoEm: agora, erro: ok.length < ORIGENS.length ? 'Uma parte do Mural não respondeu na última sincronização.' : '',
    reconhecido: ok.every((l) => l.reconhecido), estrutura: ok.map((l) => l.estrutura).join('\n\n'), lidos: base.lidos.filter((i) => ids.has(i)), recados };
}

module.exports = { ORIGENS, VAZIO_LOCAL, lerMural, atualizarMural };
