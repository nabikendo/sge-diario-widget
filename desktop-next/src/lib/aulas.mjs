/**
 * Lançar aula: regras puras de turma, componente e série, e a cópia de um conteúdo para outras turmas.
 * Ficam fora da tela para o teste conferir sem navegador.
 */
export const semAcento = (t = '') => t.normalize('NFD').replace(/\p{M}+/gu, '').toUpperCase().replace(/[^A-Z ]/g, ' ').replace(/\s+/g, ' ').trim();
/** Para procurar na Matriz: sem acento, mas com os números, para o código (EM13CNT101) achar só ele. */
export const paraBusca = (t = '') => t.normalize('NFD').replace(/\p{M}+/gu, '').toUpperCase().replace(/[^A-Z0-9 ]/g, ' ').replace(/\s+/g, ' ').trim();
export const ROTULOS = { 'LINGUA PORTUGUESA': 'Língua Portuguesa', MATEMATICA: 'Matemática', CIENCIAS: 'Ciências', HISTORIA: 'História', GEOGRAFIA: 'Geografia', ARTE: 'Arte', 'EDUCACAO FISICA': 'Educação Física', 'LINGUA INGLESA': 'Língua Inglesa', 'ENSINO RELIGIOSO': 'Ensino Religioso', QUIMICA: 'Química', FISICA: 'Física', BIOLOGIA: 'Biologia', FILOSOFIA: 'Filosofia', SOCIOLOGIA: 'Sociologia', REDACAO: 'Redação' };

/** Mesmo critério do Android (Componente.deTexto): texto do SGE -> chave da Matriz. */
export function componenteDe(texto) {
  const t = semAcento(texto);
  if (!t) return '';
  if (ROTULOS[t]) return t;
  if (t.includes('INGLES')) return 'LINGUA INGLESA';
  if (t.includes('PORTUGUES')) return 'LINGUA PORTUGUESA';
  if (t.includes('REDACAO') || t.includes('PRODUCAO TEXTUAL') || t.includes('PRODUCAO DE TEXTO')) return 'REDACAO';
  if (t.includes('EDUCACAO FISICA')) return 'EDUCACAO FISICA';
  if (t.includes('RELIGIOSO')) return 'ENSINO RELIGIOSO';
  if (t.startsWith('ARTE')) return 'ARTE';
  if (t.startsWith('MATEMATICA')) return 'MATEMATICA';
  if (t.startsWith('CIENCIAS') && !t.includes('HUMANAS')) return 'CIENCIAS';
  return t;
}

/** 13.02/EM… -> "1ª"; 61.01/EF… -> "6º ano" (mesmo critério do Android). */
export function serieDe(nome = '') {
  const m = /^\s*(\d)(\d)\.\d/.exec(nome);
  if (!m) return null;
  const s = nome.toUpperCase();
  const medio = /\bEM\b|M[ÉE]DIO/.test(s) || (m[2] === '3' && !/\bEF\b|FUNDAMENTAL/.test(s));
  if (medio) return ['1', '2', '3'].includes(m[1]) ? `${m[1]}ª` : null;
  return Number(m[1]) >= 1 ? `${m[1]}º ano` : null;
}

/**
 * Turmas para onde um conteúdo guardado pode ir: as outras turmas do professor com o mesmo componente e a mesma série
 * (a habilidade da Matriz é de uma série só). Turma cuja série o nome não informa também entra, com `serie: null`.
 */
export function destinosDaCopia(turmas, conteudo) {
  const comp = componenteDe(conteudo.componente);
  const serie = serieDe(conteudo.turma);
  return (turmas ?? []).filter((t) => t.id !== conteudo.turmaId && componenteDe(t.disciplina) === comp)
    .map((t) => ({ ...t, serie: serieDe(t.nome) })).filter((t) => !t.serie || !serie || t.serie === serie);
}

/**
 * Conteúdos novos a guardar para as turmas escolhidas, com a data de cada uma. Turma que já tem conteúdo guardado no
 * mesmo dia volta em `repetidas`: a pessoa decide se exclui o antigo, o app não sobrescreve.
 */
export function copiasDoConteudo(conteudo, destinos, guardados) {
  const novas = []; const repetidas = [];
  for (const { turma, dataIso } of destinos) {
    const existe = (guardados ?? []).some((x) => x.turmaId === turma.id && x.dataIso === dataIso && componenteDe(x.componente) === componenteDe(turma.disciplina));
    if (existe) { repetidas.push(turma); continue; }
    novas.push({ turmaId: turma.id, turma: turma.nome, componente: turma.disciplina, dataIso, habilidadeId: conteudo.habilidadeId,
      objetoUm: conteudo.objetoUm ?? null, objetoDois: conteudo.objetoDois ?? null, outros: conteudo.outros ?? null, atividadesObs: conteudo.atividadesObs });
  }
  return { novas, repetidas };
}

/** Aviso ao lado do estudante na chamada: "4 dias seguidos sem vir" ou "faltou a 30% das aulas". */
export function avisoDeFaltas(f) {
  if (!f) return null;
  if (f.emAndamento && f.motivos?.includes('SEGUIDAS')) return `${f.seguidos}${f.desdeOInicio ? ' ou mais' : ''} dias seguidos sem vir`;
  return f.motivos?.includes('PERCENTUAL') ? `faltou a ${f.percentual}% das aulas` : null;
}
