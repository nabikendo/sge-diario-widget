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
  for (const [area, nomes] of AREAS) if (nomes.includes(c)) return area;
  return null;
}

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
 * PEI: só estudantes cursando contam. `elegiveis` vem do SGE ({ Codigo, ... }); `alunos` é o Diário de Classe
 * ({ id = AlunoTurmaId, cursando }). Quem foi transferido ou não aparece no diário não conta, mesmo que tenha
 * cursado um período anterior. Só sem lista de alunos o filtro não é aplicado (conferido = false).
 */
function filtrarCursando(elegiveis = [], alunos = []) {
  const situacaoTexto = (a) => {
    const k = Object.keys(a ?? {}).find((x) => /situa|status/i.test(x) && typeof a[x] === 'string' && a[x].trim());
    return k ? a[k] : '';
  };
  // Situação que o próprio SGE manda junto (quando manda) vale primeiro.
  const pelaSituacao = elegiveis.filter((a) => { const s = situacaoTexto(a); return !s || /cursando/i.test(s); });
  if (!alunos.length) return { codigos: pelaSituacao.map((a) => String(a.Codigo)), conferido: false };
  const cursando = new Set(alunos.filter((a) => a.cursando).map((a) => String(a.id)));
  return { codigos: pelaSituacao.map((a) => String(a.Codigo)).filter((c) => cursando.has(c)), conferido: true };
}

module.exports = { areaBncc, escolherReferencia, pedidosDeEstimativa, rotuloEstimado, filtrarCursando };
