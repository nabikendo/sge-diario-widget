'use strict';
/**
 * Lista de estudantes de todas as turmas num arquivo só, para importar no Atlas e no EducLib.
 * Colunas Número;Nome;Turma: é o formato que os dois já entendem (o Atlas lê o número no começo da linha;
 * o EducLib acha Nome e Turma pelo título). O Android gera o mesmo arquivo em SgeListaTurmas.kt.
 */
const { campoCsv } = require('./csv');

const curto = (nome) => String(nome ?? '').split('/')[0].trim();
const limpo = (texto) => String(texto ?? '').replace(/\s+/g, ' ').trim();
const ordem = (numero) => (/^\d+$/.test(numero) ? Number(numero) : Infinity);

/** Uma entrada por turma que já tem lista guardada. O nome curto só vale quando não se repete em outra turma. */
function turmasComLista(turmas, listas) {
  const unicas = [...new Map((turmas ?? []).map((t) => [String(t.id), t])).values()]
    .map((t) => ({ id: String(t.id), nome: limpo(t.nome), escola: limpo(t.escola), alunos: listas?.[t.id]?.alunos ?? [] }))
    .filter((t) => t.nome && t.alunos.length);
  const repetido = (chave) => { const vistos = new Map(); for (const t of unicas) vistos.set(chave(t), (vistos.get(chave(t)) ?? 0) + 1); return (t) => vistos.get(chave(t)) > 1; };
  const curtoRepete = repetido((t) => curto(t.nome)); const nomeRepete = repetido((t) => t.nome);
  return unicas.map((t) => ({ ...t, nome: !curtoRepete(t) ? curto(t.nome) : !nomeRepete(t) || !t.escola ? t.nome : `${t.nome} · ${t.escola}` }))
    .sort((a, b) => a.nome.localeCompare(b.nome, 'pt-BR'));
}

/** { csv, turmas, estudantes } — csv vazio quando nenhuma turma tem a lista guardada. */
function listaDeEstudantes(turmas, listas) {
  const comLista = turmasComLista(turmas, listas);
  const linhas = comLista.flatMap((t) => t.alunos
    .map((a) => ({ numero: /^\d+$/.test(limpo(a.numero)) ? String(Number(a.numero)) : '', nome: limpo(a.nome) }))
    .filter((a) => a.nome)
    .sort((a, b) => ordem(a.numero) - ordem(b.numero) || a.nome.localeCompare(b.nome, 'pt-BR'))
    .map((a) => [a.numero, campoCsv(a.nome), campoCsv(t.nome)].join(';')));
  return { csv: linhas.length ? `\uFEFF${['Número;Nome;Turma', ...linhas].join('\r\n')}\r\n` : '', turmas: comLista.length, estudantes: linhas.length };
}

module.exports = { listaDeEstudantes };
