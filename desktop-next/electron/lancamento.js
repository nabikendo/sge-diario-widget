'use strict';
/**
 * Lançamento offline no computador (porta de SgeLancamento.kt e SgeChamadaOffline.kt).
 * Rascunhos de Conteúdo (Matriz de Recomposição) e chamadas ficam neste computador.
 * No envio, o mesmo script do Android (dados/sge_automacao.js) roda na janela do SGE:
 * abre a tela da turma, preenche e, só quando o professor confirma, salva.
 * Conteúdo ou chamada já salvos no SGE nunca são alterados.
 */
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const { session } = require('electron');
const armazenamento = require('./armazenamento');
const janelaSge = require('./sge/janelaSge');
const { PARTICAO } = require('./sge/constantes');
const { criarCliente } = require('./sge/cliente');
const { criarLeitor } = require('./sge/leitor');

const SCRIPT = fs.readFileSync(path.join(__dirname, 'dados', 'sge_automacao.js'), 'utf8');
let matriz = null;
function lerMatriz() {
  if (!matriz) matriz = JSON.parse(fs.readFileSync(path.join(__dirname, 'dados', 'matriz.json'), 'utf8')).habilidades;
  return matriz;
}

const STATUS = { PENDENTE: 'PENDENTE', PREENCHIDO: 'PREENCHIDO', ENVIADO: 'ENVIADO', ERRO: 'ERRO' };
const COMPONENTES = {
  'LINGUA PORTUGUESA': 'Língua Portuguesa', MATEMATICA: 'Matemática', CIENCIAS: 'Ciências',
  HISTORIA: 'História', GEOGRAFIA: 'Geografia', ARTE: 'Arte', 'EDUCACAO FISICA': 'Educação Física',
  'LINGUA INGLESA': 'Língua Inglesa', 'ENSINO RELIGIOSO': 'Ensino Religioso', QUIMICA: 'Química',
  FISICA: 'Física', BIOLOGIA: 'Biologia', FILOSOFIA: 'Filosofia', SOCIOLOGIA: 'Sociologia',
  REDACAO: 'Redação',
};
const chaveComponente = (texto = '') => texto.normalize('NFD').replace(/\p{M}+/gu, '').toUpperCase().replace(/[^A-Z ]/g, ' ').replace(/\s+/g, ' ').trim();
function rotuloComponente(texto = '') {
  const t = chaveComponente(texto);
  if (!t) return texto;
  if (COMPONENTES[t]) return COMPONENTES[t];
  if (t.includes('INGLES')) return COMPONENTES['LINGUA INGLESA'];
  if (t.includes('PORTUGUES')) return COMPONENTES['LINGUA PORTUGUESA'];
  if (t.includes('REDACAO') || t.includes('PRODUCAO TEXTUAL') || t.includes('PRODUCAO DE TEXTO')) return COMPONENTES.REDACAO;
  if (t.includes('EDUCACAO FISICA')) return COMPONENTES['EDUCACAO FISICA'];
  if (t.includes('RELIGIOSO')) return COMPONENTES['ENSINO RELIGIOSO'];
  if (t.startsWith('ARTE')) return COMPONENTES.ARTE;
  if (t.startsWith('MATEMATICA')) return COMPONENTES.MATEMATICA;
  if (t.startsWith('CIENCIAS') && !t.includes('HUMANAS')) return COMPONENTES.CIENCIAS;
  return texto;
}

/** Chama uma função do script na janela do SGE e espera o resultado (pela ponte window.SgeBridge). */
async function chamar(funcao, payload, tempoMs = 90000) {
  const id = payload.requestId;
  const js = `(function(){window.__sgeRes=window.__sgeRes||{};
    window.SgeBridge={resultado:function(t){try{var o=JSON.parse(t);window.__sgeRes[o.requestId]=o;}catch(e){}}};
    ${SCRIPT}
    ;window.SgeAutomacao.${funcao}(${JSON.stringify(payload)});return 'iniciado';})()`;
  await janelaSge.executar(js);
  const limite = Date.now() + tempoMs;
  while (Date.now() < limite) {
    await new Promise((r) => setTimeout(r, 700));
    const r = await janelaSge.executar(`(function(){var r=window.__sgeRes&&window.__sgeRes[${JSON.stringify(id)}];if(r)delete window.__sgeRes[${JSON.stringify(id)}];return r||null;})()`).catch(() => null);
    if (r) return r;
  }
  return { requestId: id, status: 'erro', codigo: 'sem_resposta', mensagem: 'O SGE não respondeu a tempo. A janela do SGE está aberta?' };
}

async function obter() {
  const d = await armazenamento.lerLancamentos();
  const painel = await armazenamento.lerPainel();
  const turmas = [...new Map((painel?.turmas ?? []).map((t) => [`${t.id}|${t.disciplina}`, { id: t.id, nome: t.nome, disciplina: t.disciplina }])).values()]
    .sort((a, b) => a.nome.localeCompare(b.nome) || a.disciplina.localeCompare(b.disciplina));
  return { ...d, turmas, matriz: lerMatriz() };
}

async function salvarConteudo(r) {
  const d = await armazenamento.lerLancamentos();
  d.conteudos.push({ id: crypto.randomUUID(), status: STATUS.PENDENTE, erro: null, criadoEm: Date.now(),
    turmaId: String(r.turmaId), turma: String(r.turma), componente: String(r.componente), dataIso: String(r.dataIso),
    habilidadeId: String(r.habilidadeId), objetoUm: r.objetoUm || null, objetoDois: r.objetoDois || null,
    outros: r.outros || null, atividadesObs: String(r.atividadesObs || '') });
  await armazenamento.gravarLancamentos(d);
  return obter();
}

async function salvarChamada(c) {
  const d = await armazenamento.lerLancamentos();
  d.chamadas = d.chamadas.filter((x) => !(x.turmaId === c.turmaId && x.dataIso === c.dataIso && x.componente === c.componente && x.status !== STATUS.ENVIADO));
  d.chamadas.push({ id: crypto.randomUUID(), status: STATUS.PENDENTE, erro: null, criadoEm: Date.now(),
    turmaId: String(c.turmaId), turma: String(c.turma), componente: String(c.componente), dataIso: String(c.dataIso),
    faltas: (c.faltas ?? []).map(String) });
  await armazenamento.gravarLancamentos(d);
  return obter();
}

async function remover(tipo, id) {
  const d = await armazenamento.lerLancamentos();
  if (tipo === 'conteudo') d.conteudos = d.conteudos.filter((x) => x.id !== id);
  else d.chamadas = d.chamadas.filter((x) => x.id !== id);
  await armazenamento.gravarLancamentos(d);
  return obter();
}

async function limparEnviados() {
  const d = await armazenamento.lerLancamentos();
  d.conteudos = d.conteudos.filter((x) => x.status !== STATUS.ENVIADO);
  d.chamadas = d.chamadas.filter((x) => x.status !== STATUS.ENVIADO);
  await armazenamento.gravarLancamentos(d);
  return obter();
}

async function atualizar(tipo, id, status, erro) {
  const d = await armazenamento.lerLancamentos();
  const lista = tipo === 'conteudo' ? d.conteudos : d.chamadas;
  const it = lista.find((x) => x.id === id);
  if (it) { it.status = status; it.erro = erro ?? null; }
  await armazenamento.gravarLancamentos(d);
}

/** Lista de alunos da turma (Frequência Diária na data), guardada neste computador. */
async function baixarAlunos(turmaId, dataIso) {
  const r = await chamar('listarAlunos', { requestId: `alunos-${crypto.randomUUID()}`, turmaId, dataIso });
  if (r.status !== 'ok') return { ok: false, mensagem: r.mensagem || 'Não foi possível ler a lista de alunos.' };
  const alunos = (r.dados?.alunos ?? []).filter((a) => a.ativo !== false).map(({ id, numero, nome }) => ({ id, numero, nome }));
  if (!alunos.length) return { ok: false, mensagem: 'O SGE não listou alunos nessa data.' };
  const d = await armazenamento.lerLancamentos();
  d.alunos = { ...(d.alunos ?? {}), [turmaId]: { em: new Date().toISOString(), alunos } };
  await armazenamento.gravarLancamentos(d);
  return { ok: true, mensagem: `${alunos.length} alunos guardados neste computador.`, dados: await obter() };
}

async function enviarConteudo(l, salvar) {
  const h = lerMatriz().find((x) => x.id === l.habilidadeId);
  const leitor = criarLeitor(criarCliente(session.fromPartition(PARTICAO)));
  let gradeEscolarId;
  try { gradeEscolarId = await leitor.grade({ id: l.turmaId, disciplina: l.componente }); }
  catch (e) { return { status: 'erro', codigo: e.name === 'SessaoExpirada' ? 'sessao' : 'componente', mensagem: e.message }; }
  const item = (t) => (t ? { texto: t, sgeValue: null } : null);
  const r = await chamar('preencherConteudo', {
    requestId: `conteudo-${l.id}`, turmaId: l.turmaId, gradeEscolarId, componente: rotuloComponente(l.componente),
    dataIso: l.dataIso, habilidadeCodigo: h?.codigo ?? null, habilidadeTexto: h ? `(${h.codigo}) ${h.texto}` : null,
    objetoUm: item(l.objetoUm), objetoDois: item(l.objetoDois), outros: l.outros, atividadesObs: l.atividadesObs, navegar: true, salvar,
  });
  const st = r.status === 'salvo' ? STATUS.ENVIADO : r.status === 'ok' || r.status === 'parcial' ? STATUS.PREENCHIDO : STATUS.ERRO;
  await atualizar('conteudo', l.id, st, st === STATUS.ENVIADO ? null : r.status === 'ok' ? null : r.mensagem || r.codigo);
  return r;
}

async function enviarChamada(c, salvar) {
  const r = await chamar('lancarFrequencia', { requestId: `chamada-${c.id}`, turmaId: c.turmaId, dataIso: c.dataIso, componente: c.componente, faltas: c.faltas, salvar });
  const st = r.status === 'salvo' ? STATUS.ENVIADO : r.status === 'ok' ? STATUS.PREENCHIDO : STATUS.ERRO;
  await atualizar('chamada', c.id, st, st === STATUS.ENVIADO || r.status === 'ok' ? null : r.mensagem || r.codigo);
  return r;
}

/**
 * Envia um item (tipo + id) ou tudo o que está pendente. `salvar` só vem da interface depois da confirmação.
 * Para na primeira falha de página, de login ou sem resposta.
 */
async function enviar({ tipo = null, id = null, salvar = false } = {}) {
  const d = await armazenamento.lerLancamentos();
  const fila = [
    ...d.conteudos.filter((x) => x.status !== STATUS.ENVIADO && (!tipo || (tipo === 'conteudo' && x.id === id))).map((x) => ['conteudo', x]),
    ...d.chamadas.filter((x) => x.status !== STATUS.ENVIADO && (!tipo || (tipo === 'chamada' && x.id === id))).map((x) => ['chamada', x]),
  ];
  let ok = 0; let falhas = 0; let parada = null; let ultima = null;
  for (const [t, x] of fila) {
    let r;
    try { r = t === 'conteudo' ? await enviarConteudo(x, salvar) : await enviarChamada(x, salvar); }
    catch (e) { r = { status: 'erro', codigo: e.codigo || 'janela', mensagem: e.message }; await atualizar(t, x.id, STATUS.ERRO, e.message); }
    ultima = r.mensagem;
    if (r.status === 'salvo' || (!salvar && (r.status === 'ok' || r.status === 'parcial'))) ok++; else falhas++;
    if (['pagina_errada', 'sem_resposta', 'login', 'janela', 'sessao'].includes(r.codigo)) { parada = r.mensagem; break; }
  }
  const mensagem = fila.length === 0 ? 'Nada pendente para enviar.'
    : fila.length === 1 ? (ultima || (ok ? 'Feito.' : 'Não foi possível enviar.'))
      : `${ok} lançamento(s) ${salvar ? 'salvo(s) no SGE' : 'preenchido(s)'}.${falhas ? ` ${falhas} não foram: veja o motivo em cada item.` : ''}${parada ? ` Parou: ${parada}` : ''}`;
  return { mensagem, dados: await obter() };
}

module.exports = { obter, salvarConteudo, salvarChamada, remover, limparEnviados, baixarAlunos, enviar, STATUS, rotuloComponente };
