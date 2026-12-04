/* Frequência entre componentes: organização da tela (sem dependências; usada pela interface e pelos testes). */
const normalizar = (t = '') => t.normalize('NFD').replace(/\p{M}+/gu, '').toLowerCase().trim();

/**
 * Organização da tela: bimestre > mês > turma > estudante (cada estudante com os dias a conferir).
 * Mais recente primeiro; turmas pelo nome; estudantes com mais dias primeiro.
 */
export function agruparConsistencia(itens, bimestres = []) {
  const porChave = (lista, chave) => lista.reduce((m, x) => { const k = chave(x); if (!m.has(k)) m.set(k, []); m.get(k).push(x); return m; }, new Map());
  const bimDe = (data) => bimestres.find((b) => data >= b.inicio && data <= b.fim) ?? null;
  return [...porChave(itens, (i) => bimDe(i.data)?.numero ?? 0)].map(([numero, doBim]) => {
    const b = bimestres.find((x) => x.numero === numero) ?? null;
    const meses = [...porChave(doBim, (i) => i.data.slice(0, 7))].sort((a, z) => z[0].localeCompare(a[0])).map(([mes, doMes]) => {
      const turmas = [...porChave(doMes, (i) => i.turmaId)].map(([id, daTurma]) => {
        const alunos = [...porChave(daTurma, (i) => i.alunoId)].map(([alunoId, dias]) => ({
          alunoId, aluno: dias[0].aluno, dias: dias.sort((a, z) => a.data.localeCompare(z.data)),
        })).sort((a, z) => z.dias.length - a.dias.length || normalizar(a.aluno).localeCompare(normalizar(z.aluno)));
        return { id, nome: daTurma[0].turma, alunos, ocorrencias: daTurma.length };
      }).sort((a, z) => normalizar(a.nome).localeCompare(normalizar(z.nome)));
      return { mes, turmas, ocorrencias: doMes.length };
    });
    return { numero: b ? numero : null, inicio: b?.inicio ?? null, fim: b?.fim ?? null, meses, ocorrencias: doBim.length };
  }).sort((a, z) => (z.numero ?? 0) - (a.numero ?? 0));
}

