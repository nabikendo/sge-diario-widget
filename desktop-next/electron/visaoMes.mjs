/**
 * Recorte mensal do painel da Coordenação, para o relatório em PDF do mês (relatorioMensal.js) e para a tela Relatórios.
 * Módulo sem dependências de Electron: usado pela interface, pelo processo principal e pelos testes.
 *
 * Só o que tem data entra na conta do mês: Conteúdo Aplicado, aula sem descrição e Chamada. Planos, PEI e notas não têm
 * dia no SGE: vão como situação na data da leitura, fora do total do mês. O que não foi lido no mês fica null
 * ("não verificado"), nunca zero.
 */
import { norm } from './escolaVisao.mjs';

const MESES = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro', 'novembro', 'dezembro'];
const dois = (n) => String(n).padStart(2, '0');
const menor = (a, b) => (a < b ? a : b);
const maior = (a, b) => (a > b ? a : b);

export const mesValido = (mes) => /^\d{4}-(0[1-9]|1[0-2])$/.test(mes ?? '');
/** "2026-11" -> "novembro de 2026". */
export const rotuloMes = (mes) => `${MESES[Number(mes.slice(5, 7)) - 1]} de ${mes.slice(0, 4)}`;
/** Dia da leitura no fuso do computador (o painel guarda o instante em UTC). */
export function diaDaLeitura(painel) {
  const d = new Date(painel.atualizadoEm);
  return `${d.getFullYear()}-${dois(d.getMonth() + 1)}-${dois(d.getDate())}`;
}
const limitesDoMes = (mes) => ({ inicio: `${mes}-01`, fim: `${mes}-${dois(new Date(Number(mes.slice(0, 4)), Number(mes.slice(5, 7)), 0).getDate())}` });

/** Meses do ano letivo já começados na data da leitura, do mais novo ao mais antigo. */
export function mesesDoPainel(painel) {
  if (!painel?.atualizadoEm) return [];
  const lido = diaDaLeitura(painel);
  const inicios = (painel.bimestres ?? []).map((b) => b.inicio);
  const fins = (painel.bimestres ?? []).map((b) => b.fim);
  const datas = (painel.professores ?? []).flatMap((p) => p.itens.flatMap((i) => i.datas ?? []));
  const primeiro = [...inicios, ...datas].sort()[0] ?? lido;
  const ultimo = fins.length ? menor(lido, fins.sort().at(-1)) : lido;
  const r = [];
  for (let [a, m] = primeiro.slice(0, 7).split('-').map(Number); `${a}-${dois(m)}` <= ultimo.slice(0, 7); m === 12 ? (a++, m = 1) : m++) r.push(`${a}-${dois(m)}`);
  return r.reverse().map((valor) => ({ valor, rotulo: rotuloMes(valor) }));
}

/**
 * Quanto do mês uma leitura feita na janela [de, ate] cobre. `lida` = alcança algum dia de aula do mês;
 * `completa` = alcança todos os dias do mês que estão dentro de um bimestre, até a data da leitura.
 */
function cobertura(janela, mes, bimestres, lidoAte) {
  const m = limitesDoMes(mes);
  const fim = menor(m.fim, lidoAte);
  const trechos = (bimestres?.length ? bimestres : [m])
    .map((b) => ({ de: maior(b.inicio, m.inicio), ate: menor(b.fim, fim) })).filter((t) => t.de <= t.ate);
  const de = maior(janela.inicio, m.inicio); const ate = menor(janela.fim, fim);
  return { lida: de <= ate, completa: de <= ate && trechos.every((t) => t.de >= de && t.ate <= ate), de, ate };
}
const NAO_LIDA = { lida: false, completa: false };
const ANO = { inicio: '0000-01-01', fim: '9999-12-31' };

/** Painel recortado num mês, por professor. `professores` traz só quem tem algo pendente no mês ou na situação atual de planos e notas. */
export function visaoMes(painel, mes) {
  const { inicio, fim } = limitesDoMes(mes);
  const lidoAte = diaDaLeitura(painel);
  const d = painel.detalhes ?? {};
  const bims = painel.bimestres ?? [];
  // O motor lê a Chamada e as aulas sem descrição só no bimestre atual; sem bimestre em andamento, a Chamada vai do início do ano até a leitura.
  const cob = {
    conteudo: cobertura(ANO, mes, bims, lidoAte),
    atividades: d.descricao === false ? NAO_LIDA : d.anoTodo ? cobertura(ANO, mes, bims, lidoAte)
      : painel.bimestre ? cobertura({ inicio: painel.bimestre.inicio, fim: ANO.fim }, mes, bims, lidoAte) : NAO_LIDA,
    chamada: d.chamada ? cobertura(painel.bimestre ?? ANO, mes, bims, lidoAte) : NAO_LIDA,
    planos: Boolean(d.planos), notas: Boolean(d.notas),
  };
  const noMes = (x) => x >= inicio && x <= fim;
  const profs = new Map();
  const prof = (id, nome) => { const k = id || nome; if (!profs.has(k)) profs.set(k, { id, nome, itens: [] }); return profs.get(k); };
  const chave = (it) => `${it.turmaId ?? it.turma}|${norm(it.componente)}`;

  for (const p of painel.professores ?? []) {
    for (const it of p.itens) {
      prof(p.id, p.nome).itens.push({
        turmaId: it.turmaId, turma: it.turma, componente: it.componente,
        datas: (it.datas ?? []).filter(noMes).sort(),
        atividades: cob.atividades.lida ? (it.atividades ?? []).filter(noMes).sort() : null,
        chamada: cob.chamada.lida && it.chamada ? it.chamada.filter(noMes).sort() : null,
        planos: cob.planos ? it.planos ?? null : null, planosEstimado: it.planosEstimado, notas: [],
      });
    }
  }
  // Notas em aberto de bimestres encerrados (lista própria do painel: não entram no total de pendências do app).
  for (const n of painel.notas ?? []) {
    const p = prof(n.professorId, n.professor);
    let it = p.itens.find((i) => chave(i) === chave(n));
    if (!it) p.itens.push(it = { turmaId: n.turmaId, turma: n.turma, componente: n.componente, datas: [], atividades: null, chamada: null, planos: null, notas: [], soNotas: true });
    it.notas = Object.entries(n.atrasadas).map(([b, q]) => ({ bimestre: Number(b), estudantes: q })).sort((a, b) => a.bimestre - b.bimestre);
  }

  const tam = (l) => l?.length ?? 0;
  const somaPlanos = (pl) => Object.values(pl ?? {}).reduce((s, v) => s + (v ?? 0), 0);
  const somaNotas = (ns) => ns.reduce((s, n) => s + n.estudantes, 0);
  const totais = (itens) => {
    const t = { conteudo: 0, atividades: 0, chamada: 0, planos: 0, notas: 0 };
    for (const i of itens) { t.conteudo += tam(i.datas); t.atividades += tam(i.atividades); t.chamada += tam(i.chamada); t.planos += somaPlanos(i.planos); t.notas += somaNotas(i.notas); }
    return { ...t, mes: t.conteudo + t.atividades + t.chamada };
  };
  const temAlgo = (i) => tam(i.datas) + tam(i.atividades) + tam(i.chamada) + somaPlanos(i.planos) + somaNotas(i.notas) > 0;

  const professores = []; const semPendencia = new Set(painel.semPendencia ?? []);
  for (const p of profs.values()) {
    const itens = p.itens.filter(temAlgo).sort((a, b) => a.turma.localeCompare(b.turma) || a.componente.localeCompare(b.componente));
    if (!itens.length) { if (p.id) semPendencia.add(p.nome); continue; }
    if (p.id) semPendencia.delete(p.nome);
    professores.push({ ...p, itens, totais: totais(itens) });
  }
  professores.sort((a, b) => (a.id === '') - (b.id === '') || b.totais.mes - a.totais.mes || a.nome.localeCompare(b.nome));

  return {
    mes, rotulo: rotuloMes(mes), inicio, fim, lidoAte, atualizadoEm: painel.atualizadoEm, emAndamento: lidoAte < fim, cobertura: cob,
    professores, semPendencia: [...semPendencia].sort((a, b) => a.localeCompare(b)), totais: totais(professores.flatMap((p) => p.itens)),
    totalProfessores: painel.totalProfessores ?? null,
    turmasNaoLidas: (painel.turmas ?? []).filter((t) => t.erro).map((t) => t.nome).sort(),
    naoVerificados: painel.naoVerificados ?? [],
  };
}
