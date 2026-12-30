/** Busca ativa: textos e agrupamento do aviso de muitas faltas (a conta vem pronta do motor, em `analisarFaltosos`). */
const br = (iso) => (iso ? `${iso.slice(8, 10)}/${iso.slice(5, 7)}` : '');
const curto = (turma) => String(turma ?? '').split('/')[0];

/** "6 dias seguidos sem vir, desde 26/11 · faltou a 32% das aulas (48 de 150)". */
export function descreverFaltas(f) {
  const partes = [];
  if (f.motivos.includes('SEGUIDAS')) {
    const dias = `${f.seguidos}${f.desdeOInicio ? ' ou mais' : ''} dias seguidos sem vir`;
    partes.push(f.emAndamento ? `${dias}, desde ${br(f.de)}` : `${dias}, de ${br(f.de)} a ${br(f.ate)}`);
  }
  if (f.motivos.includes('PERCENTUAL')) partes.push(`faltou a ${f.percentual}% das aulas (${f.faltas} de ${f.aulas})`);
  return partes.join(' · ');
}

/** Quem está sumido agora vem primeiro; os demais ficam para acompanhar. */
export function separarFaltosos(turmas) {
  const todos = (turmas ?? []).flatMap((t) => t.faltosos ?? []);
  const agora = (f) => f.emAndamento && f.motivos.includes('SEGUIDAS');
  return { semVir: todos.filter(agora).sort((a, b) => b.seguidos - a.seguidos || a.aluno.localeCompare(b.aluno)),
    acompanhar: todos.filter((f) => !agora(f)).sort((a, b) => b.percentual - a.percentual || a.aluno.localeCompare(b.aluno)) };
}

/** Texto para copiar e mandar à equipe da busca ativa. */
export function textoBuscaAtiva({ turmas, inicio, fim }) {
  const { semVir, acompanhar } = separarFaltosos(turmas);
  if (!semVir.length && !acompanhar.length) return '';
  const linhas = (l) => l.map((f) => `• ${f.aluno} (${curto(f.turma)}): ${descreverFaltas(f)}`);
  return [`Muitas faltas · ${br(inicio)} a ${br(fim)}`,
    ...(semVir.length ? ['', 'Sem vir agora', ...linhas(semVir)] : []),
    ...(acompanhar.length ? ['', 'Para acompanhar', ...linhas(acompanhar)] : []),
    '', 'Só contam faltas sem justificativa, nas chamadas já lançadas no SGE. Confira antes de falar com a família.'].join('\n');
}
