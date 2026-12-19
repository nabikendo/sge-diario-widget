'use strict';
/**
 * Processo principal do SGE Diário Desktop (autônomo).
 *
 *  - Vitrine: janela principal visível (React + Tailwind), carregada do Vite em desenvolvimento
 *    ou de dist/ no app empacotado. Não tem acesso a Node; fala com o main só pelo preload.
 *  - Motor: janela oculta do SGE (sge/janelaOculta.js) + leituras HTTP com a sessão logada
 *    (sge/cliente.js), orquestradas por motor.js.
 *  - Login: janela visível do SGE, só quando a sessão expira. A senha é digitada na própria
 *    página do SGE; o app não lê nem guarda a senha (mesma regra do Android).
 *
 * As janelas, a bandeja, os relatórios e as pontes IPC ficam em `./main/`; aqui fica o ciclo
 * de vida do app e a sincronização automática.
 */
const { app, BrowserWindow, Menu, nativeTheme, net, powerMonitor } = require('electron');
const motor = require('./motor');
const armazenamento = require('./armazenamento');
const janelaOculta = require('./sge/janelaOculta');
const atualizador = require('./atualizador');
const avisos = require('./avisos');
const calendario = require('./calendario');
const nuvem = require('./nuvem');
const { estado, enviar, TEMAS } = require('./main/estado');
const { criarVitrine, mostrarVitrine, menuDoMac } = require('./main/janelas');
const { criarBandeja, contadorDoProfessor, contadorDaEscola, notificar } = require('./main/bandeja');
const { registrarIpc } = require('./main/ipc');

let relogioAutomatico = null;
let semRede = false; // a última sincronização automática foi pulada por falta de rede

const hojeLocal = () => { const d = new Date(); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`; };

/** Aviso do fim da tarde: confere a cada minuto; uma vez por dia útil depois da hora combinada. */
async function conferirFimDoDia() {
  const config = estado.configAtual ?? await armazenamento.lerConfig();
  if (!config.avisoFimDia) return;
  const estadoSalvo = await armazenamento.lerEstado();
  if (!avisos.deveAvisarFimDia(new Date(), config.horaAviso, estadoSalvo.ultimoAvisoFimDia)) return;
  if (calendario.motivoSemAula(hojeLocal(), config)) return; // feriado ou dia sem aula: não incomoda
  let painel = estado.ultimoPainel ?? await motor.lerCache();
  if (!painel || Date.now() - Date.parse(painel.atualizadoEm) > 2 * 3600_000) painel = (await sincronizarEAvisar()) ?? painel; // dados frescos, se a sessão permitir
  await armazenamento.gravarEstado({ ultimoAvisoFimDia: hojeLocal() });
  if (!painel) return;
  // Com o horário do dia em mãos, o aviso diz quantas aulas foram dadas e o que falta registrar delas.
  let resumo = null;
  try { const hoje = (await motor.agenda()).dias.find((d) => d.data === hojeLocal()); resumo = avisos.resumoDoDia(hoje?.aulas, painel, hojeLocal()); } catch { /* sem sessão: usa o aviso geral */ }
  notificar(resumo ? avisos.textoResumoDia(resumo, painel) : avisos.textoFimDia(painel));
}

// ---------- Sincronização ----------
/** Com o Google conectado e a opção ligada, manda o backup depois de cada leitura. Falha em silêncio: o botão da tela mostra o erro. */
let ultimoEnvioNuvem = 0;
async function backupAutomatico() {
  try {
    if (!(estado.configAtual ?? await armazenamento.lerConfig()).nuvemAuto) return;
    if (Date.now() - ultimoEnvioNuvem < 5 * 60_000) return; // no máximo a cada 5 minutos
    if (!(await nuvem.status()).conectado) return;
    ultimoEnvioNuvem = Date.now();
    await nuvem.enviar();
  } catch { /* tenta de novo na próxima leitura */ }
}

/** Espera a rede voltar (até `limiteMs`). Devolve true se há rede. */
async function esperarRede(limiteMs) {
  const fim = Date.now() + limiteMs;
  while (!net.isOnline() && Date.now() < fim) await new Promise((r) => setTimeout(r, 2_000));
  return net.isOnline();
}

async function sincronizarEAvisar({ manual = false, rapido = false } = {}) {
  // Automática sem rede: não mostra erro; a próxima tentativa vem no intervalo ou quando a rede voltar.
  if (!manual && !net.isOnline()) { semRede = true; return null; }
  semRede = false;
  try {
    const anterior = estado.ultimoPainel ?? await motor.lerCache();
    estado.ultimoPainel = await motor.sincronizar((p) => enviar('sync:progresso', p), { manual, rapido, aoParcial: (p) => enviar('sync:parcial', p) });
    enviar('sge:perfil', { escola: false });
    armazenamento.gravarEstado({ perfil: 'professor' });
    enviar('sync:concluida', estado.ultimoPainel);
    contadorDoProfessor(estado.ultimoPainel);
    backupAutomatico();
    // Pendência nova vira notificação, a não ser que a pessoa já esteja olhando o app.
    const novas = avisos.novasPendencias(anterior, estado.ultimoPainel);
    if (novas.length && estado.configAtual?.notificarNovas && !(estado.vitrine?.isVisible() && estado.vitrine.isFocused())) notificar(avisos.textoNovas(novas));
    motor.agenda().then((a) => enviar('agenda:pronta', a)).catch(() => {});
    return estado.ultimoPainel;
  } catch (e) {
    if (e instanceof motor.SessaoExpirada) {
      enviar('sge:sessao', { logado: false });
      return null;
    }
    if (e instanceof motor.PerfilEscola) {
      // Perfil Unidade escolar: o diário pessoal fica como estava e a escola é lida no lugar.
      enviar('sge:perfil', { escola: true });
      armazenamento.gravarEstado({ perfil: 'escola' });
      await sincronizarEscolaEAvisar({ manual });
      return null;
    }
    console.error('[sync]', e);
    enviar('sge:erro', { mensagem: e.message || 'Falha ao sincronizar.' });
    return null;
  }
}

async function sincronizarEscolaEAvisar({ manual = true } = {}) {
  try {
    if (!manual) {
      // Leitura automática da escola inteira é pesada: só se a lista de turmas já existe e a última leitura tem mais de 1 hora.
      const conhecidas = await armazenamento.lerTurmasEscola();
      const ultima = estado.ultimaCoord ?? (estado.ultimaCoord = await armazenamento.lerCoordenacao());
      const recente = ultima && Date.now() - Date.parse(ultima.atualizadoEm) < 60 * 60_000;
      if (!conhecidas.length || recente) { enviar('sync:fim', {}); return null; }
    }
    estado.ultimaCoord = await motor.sincronizarEscola((p) => enviar('sync:progresso', p));
    enviar('coord:concluida', estado.ultimaCoord);
    contadorDaEscola(estado.ultimaCoord);
    enviar('sync:fim', {});
    return estado.ultimaCoord;
  } catch (e) {
    if (e instanceof motor.SessaoExpirada) { enviar('sge:sessao', { logado: false }); return null; }
    console.error('[coord]', e);
    enviar('sge:erro', { mensagem: e.message || 'Falha ao ler a escola.' });
    return null;
  }
}

/** (Re)agenda a sincronização automática conforme a configuração (0 = só manual). */
function agendar(config) {
  clearInterval(relogioAutomatico);
  relogioAutomatico = config.intervaloMin > 0 ? setInterval(() => sincronizarEAvisar(), config.intervaloMin * 60_000) : null;
}

registrarIpc({ sincronizarEAvisar, sincronizarEscolaEAvisar, agendar });

// ---------- Ciclo de vida ----------
const unico = app.requestSingleInstanceLock();
if (!unico) app.exit(0); // segunda cópia: sai já, sem abrir janela nem sincronizar
app.on('second-instance', mostrarVitrine);
app.on('before-quit', () => { estado.saindo = true; }); // atualização e Sair precisam poder fechar de verdade

if (unico) app.whenReady().then(async () => {
  const config = estado.configAtual = await armazenamento.lerConfig();
  app.setAppUserModelId('br.to.seduc.sgediariowidget.desktop');
  // Windows e Linux: sem a barra "File, Edit, View…" do Electron; os atalhos (Ctrl+, e Ctrl+R) ficam na própria tela.
  // No Mac o menu é obrigatório (Cmd+C, Cmd+V, Cmd+Q dependem dele): Ajustes… (Cmd+,), Sincronizar (Cmd+R) e
  // Verificação rápida (Shift+Cmd+R) ficam nele. O "Recarregar" padrão sai, para Cmd+R não recarregar a página.
  Menu.setApplicationMenu(process.platform === 'darwin' ? Menu.buildFromTemplate(menuDoMac()) : null);
  nativeTheme.themeSource = TEMAS[config.tema] ?? 'system';
  criarBandeja(sincronizarEAvisar);
  criarVitrine(config);
  setInterval(() => conferirFimDoDia().catch(() => {}), 60_000);
  motor.lerCache().then((p) => p && contadorDoProfessor(p));
  // Primeira leitura ao abrir; depois no intervalo escolhido e ao voltar da suspensão.
  estado.vitrine.webContents.once('did-finish-load', () => sincronizarEAvisar());
  agendar(config);
  let versaoAvisada = null;
  atualizador.iniciar((info) => {
    enviar('app:atualizacao', info);
    // Com a janela na bandeja ninguém vê a faixa dentro do app: avisa também pelo sistema, uma vez por versão.
    if (info.estado === 'pronta' && info.versao !== versaoAvisada) {
      versaoAvisada = info.versao;
      notificar({ titulo: 'Nova versão do SGE Diário', corpo: `A versão ${info.versao} está pronta. Abra o app e clique em Reiniciar agora, ou ela será instalada ao sair.` });
    }
  });
  // Ao voltar da suspensão, sincroniza assim que a rede voltar (Wi-Fi costuma levar alguns segundos).
  powerMonitor.on('resume', () => setTimeout(async () => { if (await esperarRede(90_000)) sincronizarEAvisar(); else semRede = true; }, 10_000));
  // Uma sincronização automática pulada por falta de rede roda quando a conexão volta.
  setInterval(() => { if (semRede && net.isOnline()) sincronizarEAvisar(); }, 30_000);
  app.on('activate', async () => { if (BrowserWindow.getAllWindows().length === 0) criarVitrine(await armazenamento.lerConfig()); });
});

app.on('window-all-closed', () => {
  janelaOculta.fechar();
  if (process.platform !== 'darwin') app.quit();
});
