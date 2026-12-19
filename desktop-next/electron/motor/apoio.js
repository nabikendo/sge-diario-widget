'use strict';
/** Peças comuns do motor: paralelismo controlado, contagens e aplicação das leituras de planos. */
const areas = require('../sge/areas');

const PLANOS = [
  { chave: 'planoAula', tipo: 'PLANO DE AULA' },
  { chave: 'planoCurso', tipo: 'PLANO DE CURSO' },
  { chave: 'pei', tipo: 'PEI - Plano de Ensino Individualizado' },
];
const VALIDADE_PLANOS_MS = 24 * 60 * 60 * 1000; // planos mudam pouco: na sincronização automática, relê 1x por dia
const CONCORRENCIA = 4; // paralelismo controlado: bem mais rápido sem sobrecarregar o SGE

/** Executa tarefas com no máximo `limite` ao mesmo tempo (para não sobrecarregar o SGE). */
async function emParalelo(itens, limite, fn) {
  const resultados = new Array(itens.length);
  let proximo = 0;
  await Promise.all(Array.from({ length: Math.min(limite, itens.length) }, async () => {
    while (proximo < itens.length) { const i = proximo++; resultados[i] = await fn(itens[i], i); }
  }));
  return resultados;
}

/**
 * Plano/PEI sem leitura confiável = null ("não verificado"), nunca 0. Quando a cobertura falha (ex.: o professor ainda
 * não definiu a periodicidade) e não há registro pendente, o 0 viria só de "não existe plano cadastrado" e apareceria
 * como "Em dia". Se já há registros pendentes, o número segue valendo como mínimo.
 */
/** Coordenação: grava a contagem de um tipo de plano no item, com aviso de cobertura e a marca "estimado". */
function aplicarPlano(it, chave, r) {
  it.planos[chave] = r.erro || r.indisponivel ? null : pendentesDoPlano(r) ?? (r.coberturaErro ? null : 0);
  // Motivo de não ter lido (aparece no relatório no lugar de só "Não verificado").
  const motivo = r.indisponivel ? 'Esta turma não tem esse tipo de plano no SGE.' : r.erro ? `O SGE não respondeu à consulta (${r.erro}).` : r.coberturaErro;
  if (motivo && it.planos[chave] === null) (it.planosAviso ??= {})[chave] = motivo;
  else if (it.planosAviso?.[chave]) delete it.planosAviso[chave];
  if (r.estimado) (it.planosEstimado ??= {})[chave] = areas.rotuloEstimado(r.estimado);
  if (r.avisoCursando) (it.planosObs ??= {})[chave] = r.avisoCursando; // contado, mas sem o filtro de cursando
}

function pendentesDoPlano(r) {
  if (!r || r.erro || r.indisponivel) return null;
  if (r.coberturaErro && !(r.pendentes > 0)) return null;
  return r.pendentes ?? null;
}

/** Quantidade pendente de cada módulo (null = não lido). */
function contagens(m) {
  return {
    conteudo: m.conteudo?.erro ? null : m.conteudo?.pendentes?.length ?? null,
    frequencia: m.frequencia?.erro ? null : m.frequencia?.datas?.length ?? null,
    planoAula: pendentesDoPlano(m.planoAula),
    planoCurso: pendentesDoPlano(m.planoCurso),
    pei: pendentesDoPlano(m.pei),
    atividades: m.atividades?.erro ? null : m.atividades?.datas?.length ?? null,
  };
}

/**
 * Projeto Integrador fica oculto por padrão: na maioria das turmas ninguém lança chamada nem conteúdo nele,
 * e ele inflava as pendências de quem aparece vinculado. Liga em Configurações.
 */
const { normalizarSge } = require('../sge/parsing');
const ehProjetoIntegrador = (componente) => normalizarSge(componente || '').startsWith('projeto integrador');
const componentePermitido = (config) => (componente) => Boolean(config.incluirProjetoIntegrador) || !ehProjetoIntegrador(componente);

module.exports = { PLANOS, VALIDADE_PLANOS_MS, CONCORRENCIA, emParalelo, aplicarPlano, pendentesDoPlano, contagens, ehProjetoIntegrador, componentePermitido };
