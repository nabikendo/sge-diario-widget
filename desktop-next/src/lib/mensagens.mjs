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

/** Poucas datas aparecem uma a uma; muitas viram contagem e intervalo, para a mensagem caber na tela. */
export function resumirDatas(datas, limite = 4) {
  const lista = [...new Set(datas ?? [])].sort();
  if (!lista.length) return '';
  if (lista.length <= limite) return juntar(lista.map(brData));
  return `${lista.length} dias, entre ${brData(lista[0])} e ${brData(lista[lista.length - 1])}`;
}

/** Linhas de pendência de um item da coordenação (turma + componente). */
export function linhasDoItem(item) {
  const detalhes = [];
  const conteudo = resumirDatas(item.datas);
  if (conteudo) detalhes.push(`Conteúdo: ${conteudo}`);
  const chamada = resumirDatas(item.chamada);
  if (chamada) detalhes.push(`Chamada: ${chamada}`);
  const p = item.planos;
  const planos = [];
  if (p?.planoAula) planos.push(`${p.planoAula} ${p.planoAula === 1 ? 'plano de aula' : 'planos de aula'}`);
  if (p?.planoCurso) planos.push(`${p.planoCurso} ${p.planoCurso === 1 ? 'plano de curso' : 'planos de curso'}`);
  if (p?.pei) planos.push(`${p.pei} PEI`);
  if (planos.length) detalhes.push(`Planejamento: ${juntar(planos)}`);
  if (!detalhes.length) return null;
  const componente = nomeLegivel(item.componente);
  return [`*${codigoDaTurma(item.turma)}*${componente ? ` · ${componente}` : ''}`, ...detalhes].join('\n');
}

export function mensagemProfessor(prof, { prazo = '', coordenador = '' } = {}) {
  const blocos = prof.itens.map(linhasDoItem).filter(Boolean);
  if (!blocos.length) return '';
  const nome = primeiroNome(prof.nome);
  return [
    `Olá${nome ? `, ${nome}` : ''}! Tudo bem?`,
    'Dei uma olhada no SGE e ainda tem pendência no seu diário:',
    '',
    blocos.join('\n\n'),
    '',
    prazo ? `Consegue regularizar ${prazo}?` : 'Consegue regularizar assim que puder?',
    'Se tiver qualquer dúvida, é só me chamar.',
    coordenador ? `Obrigado!\n${coordenador}` : 'Obrigado!',
  ].join('\n');
}

/** Todas as mensagens, uma por professor identificado e com pendência. */
export function mensagensEmLote(professores, opcoes) {
  return professores.filter((p) => p.id).map((p) => ({ professor: p.nome, texto: mensagemProfessor(p, opcoes) })).filter((m) => m.texto);
}
