'use strict';
/** Contas de pendências do painel (sem Electron nem rede): usadas pela leitura do SGE e pela sincronização com o celular. */

/**
 * Plano/PEI sem leitura confiável = null ("não verificado"), nunca 0. Quando a cobertura falha (ex.: o professor ainda
 * não definiu a periodicidade) e não há registro pendente, o 0 viria só de "não existe plano cadastrado" e apareceria
 * como "Em dia". Se já há registros pendentes, o número segue valendo como mínimo.
 */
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

/** Turma do painel do professor com os totais e os campos de resumo usados nos cartões (Conteúdo Aplicado). */
function resumirTurma(t, m) {
  const n = contagens(m);
  const totalPendencias = Object.values(n).reduce((s, v) => s + (v ?? 0), 0);
  const reg = m.conteudo?.registradas ?? 0;
  const pend = m.conteudo?.pendentes?.length ?? 0;
  return {
    ...t,
    modulos: m, contagens: n, totalPendencias,
    pendentes: m.conteudo?.pendentes ?? [], registradas: reg,
    progresso: reg + pend ? reg / (reg + pend) : 1,
    status: m.conteudo?.erro ? 'erro' : totalPendencias > 0 ? 'pendente' : 'em-dia',
    erro: m.conteudo?.erro,
  };
}

const soma = (o) => Object.values(o ?? {}).reduce((s, v) => s + (v ?? 0), 0);
const pendenciasDoItem = (it) => it.datas.length + (it.chamada?.length ?? 0) + soma(it.planos) + (it.atividades?.length ?? 0);

/** Coordenação: itens (turma + componente, cada um com o seu professor) → lista de professores com pendência. */
function montarProfessores(itens) {
  const porProfessor = new Map();
  const emDiaPor = new Map(); // turmas/componentes do professor sem pendência: o relatório lista como "em dia"
  for (const it of itens) {
    if (!pendenciasDoItem(it)) {
      if (it.professor.id) (emDiaPor.get(it.professor.id) ?? emDiaPor.set(it.professor.id, []).get(it.professor.id)).push({ turma: it.turma, componente: it.componente });
      continue;
    }
    const { professor, ...resto } = it;
    if (!porProfessor.has(professor.id)) porProfessor.set(professor.id, { ...professor, itens: [] });
    porProfessor.get(professor.id).itens.push({ ...resto, datas: resto.datas.sort(), atividades: resto.atividades.sort() });
  }
  return [...porProfessor.values()].map((p) => {
    const lista = p.itens.sort((a, b) => pendenciasDoItem(b) - pendenciasDoItem(a) || a.turma.localeCompare(b.turma));
    return {
      id: p.id, nome: p.nome, itens: lista,
      emDia: (emDiaPor.get(p.id) ?? []).sort((a, b) => a.turma.localeCompare(b.turma) || a.componente.localeCompare(b.componente)),
      dias: lista.reduce((s, i) => s + i.datas.length, 0),
      chamadas: lista.reduce((s, i) => s + (i.chamada?.length ?? 0), 0),
      planos: lista.reduce((s, i) => s + soma(i.planos), 0),
      atividades: lista.reduce((s, i) => s + (i.atividades?.length ?? 0), 0),
      total: lista.reduce((s, i) => s + pendenciasDoItem(i), 0),
    };
  }).sort((a, b) => (a.id === '') - (b.id === '') || b.total - a.total || a.nome.localeCompare(b.nome));
}

module.exports = { pendentesDoPlano, contagens, resumirTurma, montarProfessores };
