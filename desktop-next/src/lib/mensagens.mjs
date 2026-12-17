/** Mensagens de cobrança (para copiar e colar no WhatsApp). Só texto: o app não envia nada sozinho. */
const brData = (iso) => iso.slice(8, 10) + '/' + iso.slice(5, 7);
const primeiroNome = (nome) => {
  const p = String(nome ?? '').trim().split(/\s+/)[0] ?? '';
  return p ? p.charAt(0).toUpperCase() + p.slice(1).toLowerCase() : '';
};

const MINUSCULAS = new Set(['a', 'as', 'o', 'os', 'e', 'em', 'de', 'da', 'das', 'do', 'dos', 'para', 'com', 'no', 'na', 'nos', 'nas', 'sua', 'suas', 'seu', 'seus', 'ao', 'aos', 'por', 'pela', 'pelo']);
/** "LÍNGUA PORTUGUESA E SUAS LITERATURAS" -> "Língua Portuguesa e suas Literaturas". */
export function nomeLegivel(texto) {
  const limpo = String(texto ?? '').replace(/\s*\.+\s*$/, '').replace(/\s+/g, ' ').trim();
  if (!limpo || limpo !== limpo.toUpperCase()) return limpo; // já veio com maiúsculas e minúsculas: respeita
  return limpo.toLowerCase().split(' ').map((p, i) => {
    if (/^(i{1,3}|iv|v|vi{0,3}|ix|x)$/.test(p)) return p.toUpperCase(); // algarismo romano
    if (i > 0 && MINUSCULAS.has(p)) return p;
    return p.charAt(0).toUpperCase() + p.slice(1);
  }).join(' ');
}

/** Código da turma como aparece no SGE, sem a descrição comprida que vem depois: "115.09/VESP.IFA.PAR.ANL". */
export function codigoDaTurma(turma) {
  const t = String(turma ?? '').trim();
  return t.split(/\s+/)[0].replace(/[-–]+$/, '') || t;
}

const juntar = (itens) => (itens.length < 2 ? itens.join('') : `${itens.slice(0, -1).join(', ')} e ${itens[itens.length - 1]}`);

/** Poucas datas aparecem uma a uma; muitas viram intervalo, para a mensagem caber na tela do celular. */
export function resumirDatas(datas, limite = 4) {
  const lista = [...new Set(datas ?? [])].sort();
  if (!lista.length) return '';
  if (lista.length <= limite) return juntar(lista.map(brData));
  return `de ${brData(lista[0])} a ${brData(lista[lista.length - 1])}`;
}

/** "4 aulas sem conteúdo (03/12, 05/12, 08/12 e 12/12)". */
function linhaDeDatas(datas, um, varios) {
  const lista = [...new Set(datas ?? [])];
  if (!lista.length) return null;
  return `- ${lista.length} ${lista.length === 1 ? um : varios} (${resumirDatas(lista)})`;
}

/** Linhas de pendência de um item da coordenação (turma + componente), no formato do WhatsApp. */
export function linhasDoItem(item) {
  const detalhes = [
    linhaDeDatas(item.datas, 'aula sem conteúdo', 'aulas sem conteúdo'),
    linhaDeDatas(item.atividades, 'aula sem descrição', 'aulas sem descrição'),
  ];
  const chamada = [...new Set(item.chamada ?? [])];
  if (chamada.length === 1) detalhes.push(`- chamada de ${brData(chamada[0])}`);
  else if (chamada.length) detalhes.push(`- chamada de ${chamada.length} dias (${resumirDatas(chamada)})`);
  const p = item.planos;
  const planos = [];
  if (p?.planoAula) planos.push(`${p.planoAula} ${p.planoAula === 1 ? 'plano de aula' : 'planos de aula'}`);
  if (p?.planoCurso) planos.push(`${p.planoCurso} ${p.planoCurso === 1 ? 'plano de curso' : 'planos de curso'}`);
  if (p?.pei) planos.push(`${p.pei} PEI`);
  if (planos.length) detalhes.push(`- ${juntar(planos)}`);
  const linhas = detalhes.filter(Boolean);
  if (!linhas.length) return null;
  const componente = nomeLegivel(item.componente);
  return [`*${codigoDaTurma(item.turma)}*${componente ? ` ${componente}` : ''}`, ...linhas].join('\n');
}

const saudacao = (agora) => { const h = agora.getHours(); return h < 12 ? 'Bom dia' : h < 18 ? 'Boa tarde' : 'Boa noite'; };

/**
 * Mensagem curta, como a coordenação escreveria no WhatsApp: saudação pela hora, o que falta por turma e o prazo.
 * Sem frases prontas ("Tudo bem?", "Se tiver qualquer dúvida") e sem exclamação.
 */
export function mensagemProfessor(prof, { prazo = '', coordenador = '', agora = new Date() } = {}) {
  const blocos = prof.itens.map(linhasDoItem).filter(Boolean);
  if (!blocos.length) return '';
  const nome = primeiroNome(prof.nome);
  const prazoLimpo = String(prazo ?? '').trim().replace(/[?.!]+$/, '');
  return [
    `${saudacao(agora)}${nome ? `, ${nome}` : ''}. Olhei o SGE hoje e ainda falta lançar:`,
    '',
    blocos.join('\n\n'),
    '',
    prazoLimpo ? `Dá para lançar ${prazoLimpo}?` : 'Dá para lançar esta semana?',
    ...(coordenador.trim() ? [coordenador.trim()] : []),
  ].join('\n');
}
/** Todas as mensagens, uma por professor identificado e com pendência. */
export function mensagensEmLote(professores, opcoes) {
  return professores.filter((p) => p.id).map((p) => ({ professor: p.nome, texto: mensagemProfessor(p, opcoes) })).filter((m) => m.texto);
}
