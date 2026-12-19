'use strict';
/** Geração e gravação dos relatórios em PDF/CSV (professor e coordenação). */
const fs = require('node:fs/promises');
const path = require('node:path');
const { app, dialog, shell } = require('electron');
const armazenamento = require('../armazenamento');
const motor = require('../motor');
const relatorio = require('../relatorio');
const relatorioProfessor = require('../relatorioProfessor');
const { estado } = require('./estado');

async function salvarRelatorio(formato, opcoes) {
  const porProfessor = formato === 'coord-prof-pdf' || formato === 'coord-prof-pasta';
  const escola = formato === 'coord-csv' || formato === 'coord-pdf' || porProfessor;
  // Professor: o relatório sai do bimestre que está na tela (a interface manda o painel consultado); senão, o atual.
  const doBimestreNaTela = !escola && opcoes?.painel?.turmas && Array.isArray(opcoes.painel.turmas) ? opcoes.painel : null;
  let painel = escola ? (estado.ultimaCoord ?? await armazenamento.lerCoordenacao()) : (doBimestreNaTela ?? estado.ultimoPainel ?? await motor.lerCache());
  if (escola && painel) { const { visaoPeriodo } = await import('../escolaVisao.mjs'); painel = visaoPeriodo(painel, /^(ano|bimestre|[1-4])$/.test(opcoes?.periodo) ? opcoes.periodo : 'bimestre'); } // o relatório sai igual à tela
  if (!painel) return { ok: false, mensagem: escola ? 'Leia a escola na Coordenação antes de gerar o relatório.' : 'Sincronize antes de gerar o relatório.' };
  const dia = new Date().toISOString().slice(0, 10);
  const rotuloPeriodo = painel?.janela ? `${painel.janela.numero} bimestre` : 'ano letivo';
  if (formato === 'coord-prof-pasta') { // um PDF para cada professor, numa pasta escolhida
    const { canceled: cancelou, filePaths } = await dialog.showOpenDialog(estado.vitrine, { title: 'Escolha a pasta para os PDFs dos professores', defaultPath: app.getPath('documents'), properties: ['openDirectory', 'createDirectory'] });
    if (cancelou || !filePaths?.[0]) return { ok: false };
    const profs = (painel.professores ?? []).filter((p) => p.id);
    if (!profs.length) return { ok: false, mensagem: 'Nenhum professor com pendência neste período.' };
    const pasta = path.join(filePaths[0], `SGE Diario - pendencias por professor ${rotuloPeriodo} ${dia}`);
    await fs.mkdir(pasta, { recursive: true });
    for (const p of profs) await fs.writeFile(path.join(pasta, `${relatorioProfessor.nomeDeArquivo(p.nome)}.pdf`), await relatorio.pdfDoProfessor(painel, p));
    shell.openPath(pasta);
    return { ok: true, caminho: pasta, total: profs.length };
  }
  const pdf = formato === 'pdf' || formato === 'coord-pdf' || formato === 'coord-prof-pdf';
  const { canceled, filePath } = await dialog.showSaveDialog(estado.vitrine, {
    title: 'Salvar relatório',
    defaultPath: path.join(app.getPath('documents'), `SGE Diario - ${porProfessor ? `pendencias por professor ${rotuloPeriodo}` : escola ? `pendencias da escola ${rotuloPeriodo}` : 'conteudo aplicado'} ${dia}.${pdf ? 'pdf' : 'csv'}`),
    filters: [pdf ? { name: 'PDF', extensions: ['pdf'] } : { name: 'Planilha (CSV)', extensions: ['csv'] }],
  });
  if (canceled || !filePath) return { ok: false };
  const conteudo = escola ? (porProfessor ? await relatorio.pdfProfessores(painel) : pdf ? await relatorio.pdfCoordenacao(painel) : relatorio.csvCoordenacao(painel)) : (pdf ? await relatorio.pdf(painel) : relatorio.csv(painel));
  await fs.writeFile(filePath, conteudo);
  shell.showItemInFolder(filePath);
  return { ok: true, caminho: filePath };
}

module.exports = { salvarRelatorio };
