'use strict';
/**
 * Relatório do mês para a coordenação: um PDF com o quadro da escola e, por professor, o que ficou pendente
 * (HTML puro, sem Electron; o PDF é gerado em relatorio.js). Recebe o recorte de visaoMes.mjs. Sem nomes de estudantes.
 */

const { esc, plural } = require('./relatorioProfessor');
const br = (iso) => `${iso.slice(8, 10)}/${iso.slice(5, 7)}`;
const dias = (lista) => lista.map((d) => d.slice(8, 10)).join(', ');
const PLANOS = [['planoAula', 'plano de aula', 'planos de aula'], ['planoCurso', 'plano de curso', 'planos de curso'], ['pei', 'PEI', 'PEIs']];

function linhasDoMes(it) {
  return [
    it.datas.length > 0 && `<b>Conteúdo:</b> ${plural(it.datas.length, 'dia', 'dias')} (${dias(it.datas)})`,
    it.atividades?.length > 0 && `<b>Sem descrição:</b> ${plural(it.atividades.length, 'dia', 'dias')} (${dias(it.atividades)})`,
    it.chamada?.length > 0 && `<b>Chamada:</b> ${plural(it.chamada.length, 'dia', 'dias')} (${dias(it.chamada)})`,
  ].filter(Boolean);
}

function linhasDaSituacao(it) {
  const planos = PLANOS.filter(([k]) => it.planos?.[k] > 0)
    .map(([k, um, varios]) => `${plural(it.planos[k], um, varios)}${it.planosEstimado?.[k] ? ' <i>(estimado)</i>' : ''}`);
  const notas = it.notas.map((n) => `<b>Notas do ${n.bimestre}º bimestre:</b> ${plural(n.estudantes, 'estudante sem nota', 'estudantes sem nota')}`);
  return [...planos, ...notas];
}

const celula = (linhas) => (linhas.length ? linhas.map((l) => `<div>${l}</div>`).join('') : '<span class="nada">—</span>');

function blocoProfessor(v, p) {
  const t = p.totais;
  const resumo = [t.mes ? `${plural(t.mes, 'pendência', 'pendências')} no mês` : 'nada pendente no mês', t.planos > 0 && plural(t.planos, 'plano ou PEI', 'planos ou PEIs'), t.notas > 0 && plural(t.notas, 'nota em aberto', 'notas em aberto')].filter(Boolean).join(' · ');
  return `<section class="prof"><h2>${esc(p.id ? p.nome : 'Sem professor identificado no horário')} <small>${resumo}</small></h2>
    <table><thead><tr><th class="t">Turma e componente</th><th>Em ${esc(v.rotulo)}</th><th class="s">Situação em ${br(v.lidoAte)}</th></tr></thead><tbody>${
    p.itens.map((it) => `<tr><td><b>${esc(it.turma.split('/')[0])}</b><br>${esc(it.componente)}</td><td>${celula(linhasDoMes(it))}</td><td>${celula(linhasDaSituacao(it))}</td></tr>`).join('')}</tbody></table></section>`;
}

/** O que não dá para concluir deste relatório: nada disso pode ser lido como "em dia". */
function avisos(v) {
  const c = v.cobertura; const a = [];
  if (v.emAndamento) a.push(`O mês ainda não tinha terminado na leitura: os números vão até ${br(v.lidoAte)}.`);
  const parte = (nome, x, comoLer) => {
    if (!x.lida) a.push(`${nome}: não verificada neste mês. ${comoLer}`);
    else if (!x.completa) a.push(`${nome}: lida só de ${br(x.de)} a ${br(x.ate)}. ${comoLer}`);
  };
  parte('Chamada', c.chamada, 'O app lê a Chamada da escola só no bimestre em andamento, com a opção ligada em Configurações › Coordenação.');
  parte('Aula sem descrição', c.atividades, 'Para ler o ano todo, ligue a opção em Configurações.');
  if (!c.planos) a.push('Planos e PEI: não verificados. Ligue a leitura em Configurações › Coordenação.');
  if (!c.notas) a.push('Notas: não verificadas. Ligue a leitura em Configurações › Coordenação.');
  if (v.turmasNaoLidas.length) a.push(`Turmas que o SGE não devolveu na leitura: ${esc(v.turmasNaoLidas.map((t) => t.split('/')[0]).join(', '))}.`);
  if (v.naoVerificados.length) {
    a.push(`Itens que o SGE não respondeu: ${v.naoVerificados.slice(0, 12).map((n) => esc(`${n.professor}, ${n.turma.split('/')[0]} ${n.componente} (${n.modulos.join(', ')})`)).join('; ')}${
      v.naoVerificados.length > 12 ? ` e mais ${v.naoVerificados.length - 12}` : ''}.`);
  }
  return a;
}

const ESTILO = `
  body{font:10pt "Segoe UI",system-ui,sans-serif;color:#14121c;margin:0}
  h1{font-size:20pt;margin:0 0 2px}header p{margin:0;color:#5f5a78;font-size:9.5pt}
  .caixas{display:grid;grid-template-columns:repeat(6,1fr);gap:8px;margin:14px 0}
  .caixa{border-radius:10px;padding:8px 6px;text-align:center;font-size:8.5pt;background:#fdecea;color:#a4352e}.caixa b{display:block;font-size:18pt}
  .caixa.ok{background:#e6f5ee;color:#17714c}.caixa.nl{background:#f0eff5;color:#6b6780}
  table{width:100%;border-collapse:collapse;table-layout:fixed}thead{display:table-header-group}tr{break-inside:avoid}
  th{font-size:8.5pt;color:#5f5a78;text-align:left;padding:5px 6px;border-bottom:1px solid #cfcbe0}
  td{font-size:9.5pt;padding:5px 6px;border-bottom:1px solid #e9e6f3;vertical-align:top;overflow-wrap:anywhere}
  .quadro th:first-child,.quadro td:first-child{width:34%;text-align:left}.quadro th,.quadro td{text-align:right}.quadro td.mes{font-weight:700;color:#a4352e}
  .prof{margin-top:16px}h2{font-size:12.5pt;margin:0 0 3px;break-after:avoid}h2 small{font-weight:400;font-size:9pt;color:#a4352e;margin-left:6px}
  th.t{width:27%}th.s{width:33%}.nada{color:#8a869c}i{color:#5f5a78}
  .nota{margin-top:12px;padding:8px 12px;background:#f5f3ff;border-radius:10px;font-size:9pt;color:#4a4566}.nota p{margin:2px 0}
  .detalhe{margin-top:22px;padding-top:4px;border-top:2px solid #14121c}`;

function htmlMensal(v) {
  const c = v.cobertura; const t = v.totais;
  const num = (lida, n) => (lida ? n : '—');
  const caixa = (lida, n, rotulo) => `<div class="caixa ${!lida ? 'nl' : n ? '' : 'ok'}"><b>${num(lida, n)}</b>${rotulo}</div>`;
  const comMes = v.professores.filter((p) => p.id && p.totais.mes > 0).length;
  const lista = avisos(v);
  const linhas = v.professores.map((p) => `<tr><td>${esc(p.id ? p.nome : 'Sem professor identificado')}</td><td>${p.totais.conteudo}</td><td>${num(c.atividades.lida, p.totais.atividades)}</td><td>${num(c.chamada.lida, p.totais.chamada)}</td><td class="mes">${p.totais.mes}</td><td>${num(c.planos, p.totais.planos)}</td><td>${num(c.notas, p.totais.notas)}</td></tr>`).join('');
  return `<!doctype html><html lang="pt-BR"><meta charset="utf-8"><title>Pendências do diário em ${esc(v.rotulo)}</title><style>${ESTILO}</style><body>
  <header><h1>Pendências do diário em ${esc(v.rotulo)}</h1><p>Relatório para a coordenação · dados do SGE lidos em ${new Date(v.atualizadoEm).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' })}</p></header>
  <div class="caixas">${caixa(true, t.conteudo, 'dias sem conteúdo')}${caixa(c.atividades.lida, t.atividades, 'dias sem descrição')}${caixa(c.chamada.lida, t.chamada, 'dias sem chamada')}${caixa(true, comMes, `professores com pendência no mês${v.totalProfessores ? `, de ${v.totalProfessores}` : ''}`)}${caixa(c.planos, t.planos, 'planos e PEI pendentes')}${caixa(c.notas, t.notas, 'notas em aberto')}</div>
  ${v.professores.length ? `<table class="quadro"><thead><tr><th>Professor</th><th>Conteúdo</th><th>Sem descrição</th><th>Chamada</th><th>Total no mês</th><th>Planos e PEI*</th><th>Notas*</th></tr></thead><tbody>${linhas}</tbody></table>` : '<p>Nenhuma pendência encontrada no que foi lido.</p>'}
  <div class="nota"><p>* Planos, PEI e notas não têm dia no SGE: mostram a situação em ${br(v.lidoAte)} e ficam fora do total do mês. Notas: estudantes ativos sem nota em bimestre já encerrado.</p>${lista.map((x) => `<p>${x}</p>`).join('')}</div>
  ${v.semPendencia.length ? `<div class="nota"><p><b>Sem pendência no que foi lido:</b> ${esc(v.semPendencia.join(', '))}.</p></div>` : ''}
  ${v.professores.length ? `<div class="detalhe"></div>${v.professores.map((p) => blocoProfessor(v, p)).join('')}` : ''}
  </body></html>`;
}

module.exports = { htmlMensal, avisos };
