'use strict';
/**
 * Áreas da BNCC e referência de periodicidade entre componentes afins (porta de `SgeAreas.kt`).
 * Coordenação: quando um professor nunca cadastrou um tipo de plano (o SGE ainda não tem a periodicidade dele),
 * a periodicidade vem de um colega da mesma área na mesma turma; sem colega, vale a bimestral.
 */
const { normalizarSge } = require('./parsing');

const AREAS = [
  ['Ciências Humanas', ['historia', 'geografia', 'filosofia', 'sociologia']],
  ['Ciências da Natureza', ['quimica', 'fisica', 'biologia', 'ciencias']],
  ['Linguagens', ['lingua portuguesa', 'portugues', 'lingua inglesa', 'ingles', 'lingua espanhola', 'espanhol', 'arte', 'artes', 'educacao fisica']],
  ['Matemática', ['matematica']],
];

/** Área da BNCC do componente, ou null (Parte Diversificada, eletivas, Projeto de Vida, AEE…). */
function areaBncc(componente) {
  const c = normalizarSge(String(componente ?? '')).toLowerCase();
  if (!c) return null;
  // Pelo começo do nome: "Língua Portuguesa e suas Literaturas – Redação" é Linguagens; "Letramento em Língua Portuguesa" não.
  for (const [area, nomes] of AREAS) if (nomes.some((n) => c === n || c.startsWith(`${n} `))) return area;
  return null;
}

/** Áreas que a coordenação pode escolher, na ordem da tela. */
const NOMES_AREAS = ['Linguagens', 'Matemática', 'Ciências da Natureza', 'Ciências Humanas'];

/** Área para a escolha da coordenação: a da BNCC, e Redação (que o SGE lista à parte) em Linguagens. */
const areaDaCoordenacao = (componente) => areaBncc(componente)
  ?? (/^(redacao|producao (textual|de texto))/.test(normalizarSge(String(componente ?? '')).toLowerCase()) ? 'Linguagens' : null);

/** O componente é da área escolhida? Sem área escolhida (''), todos são. */
const daArea = (area, componente) => !area || areaDaCoordenacao(componente) === area;

/**
 * Habilidades que vários componentes da área usam no Ensino Médio: Ciências da Natureza (CNT), Humanas (CHS) e
 * Linguagens (LGG). No Fundamental, e em EM13LP e EM13MAT, cada código é de um componente só: não há o que comparar.
 */
const HABILIDADE_DA_AREA = /^EM13(CNT|CHS|LGG)\d/;

/**
 * Habilidades alinhadas por área: a Matriz de Recomposição pede a mesma habilidade para os componentes da área.
 * `registros` = [{ componente, data, codigos }] de uma turma, já dentro do período. Só entram as áreas com dois ou mais
 * componentes que registraram habilidade da área; `sozinhos` são os que não têm nenhuma em comum com os colegas.
 */
function alinhamentoPorArea(registros) {
  const porArea = new Map();
  for (const r of registros ?? []) {
    const area = areaBncc(r.componente);
    const codigos = (r.codigos ?? []).filter((c) => HABILIDADE_DA_AREA.test(c));
    if (!area || !codigos.length) continue;
    const comps = porArea.get(area) ?? porArea.set(area, new Map()).get(area);
    const usados = comps.get(r.componente) ?? comps.set(r.componente, new Set()).get(r.componente);
    codigos.forEach((c) => usados.add(c));
  }
  const lista = [];
  for (const [area, comps] of porArea) {
    if (comps.size < 2) continue;
    const vezes = new Map();
    for (const usados of comps.values()) for (const c of usados) vezes.set(c, (vezes.get(c) ?? 0) + 1);
    const componentes = [...comps].map(([componente, usados]) => ({ componente, codigos: [...usados].sort(), emComum: [...usados].filter((c) => vezes.get(c) > 1).sort() }))
      .sort((a, b) => a.componente.localeCompare(b.componente));
    lista.push({ area, componentes, comuns: [...vezes].filter(([, n]) => n > 1).map(([c]) => c).sort(), sozinhos: componentes.filter((c) => !c.emComum.length).map((c) => c.componente) });
  }
  return lista.sort((a, b) => NOMES_AREAS.indexOf(a.area) - NOMES_AREAS.indexOf(b.area));
}

/** Projeto integrador (ex.: "PROJETO INTEGRADOR", "Projetos Integradores II"): só o Plano de curso é cobrado. */
const ehProjetoIntegrador = (componente) => /projetos? integrador/.test(normalizarSge(String(componente ?? '')).toLowerCase());

/**
 * Referência para um componente sem periodicidade: o primeiro colega (ordem alfabética) da mesma área,
 * na mesma turma, com periodicidade definida para o mesmo tipo de plano.
 * `colegas`: [{ componente, codigo }] da mesma turma e do mesmo tipo. Devolve { codigo, base } ou
 * { codigo: null, base: 'bimestral' }; null quando o componente não tem área da BNCC (fica como hoje).
 */
function escolherReferencia(componente, colegas = [], padrao = 'bimestral') {
  const area = areaBncc(componente);
  if (!area) return null;
  const proprio = normalizarSge(componente).toLowerCase();
  const afins = colegas
    .filter((c) => c.codigo && areaBncc(c.componente) === area && normalizarSge(c.componente).toLowerCase() !== proprio)
    .sort((a, b) => String(a.componente).localeCompare(String(b.componente), 'pt-BR'));
  return afins.length ? { codigo: String(afins[0].codigo), base: afins[0].componente } : { codigo: null, base: padrao };
}

/**
 * Coordenação: itens (turma × componente) que precisam de estimativa, com a referência de cada um.
 * `lidos`: [{ item: { turmaId, componente }, resultados: { [chave]: resultado de leitor.planos } }].
 * Só entra quem não tem periodicidade (naoDefinida) e nenhum registro do tipo (total 0).
 */
function pedidosDeEstimativa(lidos = [], chaves = []) {
  const pedidos = [];
  for (const { item, resultados } of lidos) {
    for (const chave of chaves) {
      const r = resultados?.[chave];
      if (!r?.naoDefinida || r.total !== 0) continue;
      const colegas = lidos.filter((o) => o.item.turmaId === item.turmaId && o.item !== item)
        .map((o) => ({ componente: o.item.componente, codigo: o.resultados?.[chave]?.periodicidadeCodigo ?? null }));
      // PEI é semestral na rede; planos de aula e de curso, bimestrais.
      const referencia = escolherReferencia(item.componente, colegas, chave === 'pei' ? 'semestral' : 'bimestral');
      if (referencia) pedidos.push({ item, chave, referencia });
    }
  }
  return pedidos;
}

/** Texto da marca mostrada ao lado da pendência estimada. */
const rotuloEstimado = (base) => `estimado · base: ${base}`;

/**
 * PEI: só estudantes cursando contam. `elegiveis` vem do SGE ({ Codigo, nome?, situação? }); `alunos` é o Diário de
 * Classe ({ id = AlunoTurmaId, nome, cursando }). Cada elegível é procurado no diário pelo código e, se o SGE mandar o
 * nome, também pelo nome. Quem foi transferido ou não aparece no diário não conta, mesmo que tenha cursado um período
 * anterior, desde que o formato dos códigos esteja confirmado: algum elegível (desta ou de outra turma, `formatoConfirmado`)
 * ou algum estudante de PEI já cadastrado (`idsConhecidos`) bate com o diário. Sem essa confirmação, um código que não
 * bate pode ser só formato diferente: conta como antes e devolve conferido = false (o app avisa), em vez de zerar.
 */
const nomeChave = (n) => normalizarSge(String(n ?? '')).toLowerCase().replace(/\s+/g, ' ').trim();

/** Código do elegível -> nome normalizado (o que o SGE mandar, ou o do Diário de Classe com o mesmo código). */
function nomesDosElegiveis(elegiveis = [], alunos = []) {
  const doDiario = new Map(alunos.map((a) => [String(a.id), a.nome]));
  return new Map(elegiveis.map((e) => {
    const k = Object.keys(e ?? {}).find((x) => /nome|name/i.test(x) && typeof e[x] === 'string' && e[x].trim());
    return [String(e.Codigo), nomeChave(k ? e[k] : doDiario.get(String(e.Codigo)))];
  }).filter(([, n]) => n));
}

function filtrarCursando(elegiveis = [], alunos = [], { idsConhecidos = [], formatoConfirmado = false } = {}) {
  const texto = (a, re) => {
    const k = Object.keys(a ?? {}).find((x) => re.test(x) && typeof a[x] === 'string' && a[x].trim());
    return k ? a[k] : '';
  };
  // Situação que o próprio SGE manda junto (quando manda) vale primeiro.
  const pelaSituacao = elegiveis.filter((a) => { const s = texto(a, /situa|status/i); return !s || /cursando/i.test(s); });
  const todosCodigos = pelaSituacao.map((a) => String(a.Codigo));
  if (!alunos.length) return { codigos: todosCodigos, conferido: false, formatoConfirmado };
  const porId = new Map(alunos.map((a) => [String(a.id), a]));
  const nomeChave = (n) => normalizarSge(String(n ?? '')).toLowerCase();
  const porNome = new Map(alunos.filter((a) => a.nome).map((a) => [nomeChave(a.nome), a]));
  let peloId = false;
  const achados = pelaSituacao.map((e) => {
    const id = porId.get(String(e.Codigo));
    if (id) { peloId = true; return id; }
    const nome = texto(e, /nome|name/i);
    return nome ? porNome.get(nomeChave(nome)) ?? null : null;
  });
  const confirmado = formatoConfirmado || peloId || idsConhecidos.some((x) => porId.has(String(x)));
  const algumPeloNome = achados.some(Boolean);
  if (!confirmado && !algumPeloNome && pelaSituacao.length) return { codigos: todosCodigos, conferido: false, formatoConfirmado: false };
  return { codigos: pelaSituacao.filter((e, i) => achados[i]?.cursando).map((e) => String(e.Codigo)), conferido: true, formatoConfirmado: confirmado };
}

module.exports = { ehProjetoIntegrador, areaBncc, NOMES_AREAS, areaDaCoordenacao, daArea, alinhamentoPorArea, escolherReferencia, pedidosDeEstimativa, rotuloEstimado, filtrarCursando, nomesDosElegiveis, nomeChave };
