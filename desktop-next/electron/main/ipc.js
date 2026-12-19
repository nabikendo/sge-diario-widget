'use strict';
/** Pontes entre a interface (janela visível) / SGE Web e o motor de leitura. */
const { app, ipcMain, session, shell, nativeTheme } = require('electron');
const { PARTICAO } = require('../sge/constantes');
const motor = require('../motor');
const lancamento = require('../lancamento');
const armazenamento = require('../armazenamento');
const janelaSge = require('../sge/janelaSge');
const janelaOculta = require('../sge/janelaOculta');
const atualizador = require('../atualizador');
const nuvem = require('../nuvem');
const plataforma = require('../plataforma');
const { estado, enviar, TEMAS } = require('./estado');
const { abrirLogin } = require('./janelas');
const { atualizarContador, contadorDoProfessor } = require('./bandeja');
const { salvarRelatorio } = require('./relatorios');

function registrarIpc({ sincronizarEAvisar, sincronizarEscolaEAvisar, agendar }) {
  // SGE Web dentro do app: guarda a lista de turmas da escola e avisa quando a pessoa entrou.
  janelaSge.configurar({
    turmasEscola: async (lista) => {
      const n = await armazenamento.gravarTurmasEscola(lista);
      if (n) enviar('coord:turmas', { quantidade: n });
    },
    login: () => { if (!estado.logadoNaJanela) { estado.logadoNaJanela = true; enviar('sge:sessao', { logado: true }); } },
  });

  ipcMain.handle('painel:obter', async () => estado.ultimoPainel ?? (estado.ultimoPainel = await motor.lerCache()));
  ipcMain.handle('professor:periodo', async (_e, n) => {
    if (!Number.isInteger(n) || n < 1 || n > 4) return null;
    try { return await motor.sincronizar((p) => enviar('sync:progresso', p), { periodo: n }); } catch (e) {
      enviar('sge:erro', { mensagem: e.message || 'Falha ao ler o bimestre.' }); return null;
    } finally { enviar('sync:fim'); }
  });
  ipcMain.handle('nuvem:status', () => nuvem.status());
  ipcMain.handle('nuvem:entrar', async () => { try { return { ok: true, ...(await nuvem.entrar()) }; } catch (e) { return { ok: false, mensagem: e.message }; } });
  ipcMain.handle('nuvem:sair', () => nuvem.sair());
  ipcMain.handle('nuvem:enviar', async () => { try { return { ok: true, ...(await nuvem.enviar()) }; } catch (e) { return { ok: false, mensagem: e.message }; } });
  ipcMain.handle('nuvem:restaurar', async () => {
    try {
      const r = await nuvem.restaurar();
      estado.ultimoPainel = await motor.lerCache(); estado.ultimaCoord = await armazenamento.lerCoordenacao();
      if (estado.ultimoPainel) { enviar('sync:concluida', estado.ultimoPainel); contadorDoProfessor(estado.ultimoPainel); }
      enviar('coord:concluida', estado.ultimaCoord);
      return { ok: true, ...r };
    } catch (e) { return { ok: false, mensagem: e.message }; }
  });
  ipcMain.handle('sync:agora', () => sincronizarEAvisar({ manual: true }));
  ipcMain.handle('sync:rapido', () => sincronizarEAvisar({ manual: true, rapido: true }));
  ipcMain.handle('sge:entrar', () => abrirLogin(sincronizarEAvisar));
  ipcMain.handle('sge:abrirWeb', (_e, atalho) => {
    // Só aceita atalhos no formato esperado (vêm da interface, mas a ponte é a fronteira).
    const ok = atalho && typeof atalho.turmaId === 'string' && typeof atalho.turma === 'string' && typeof atalho.componente === 'string'
      && Number.isInteger(atalho.modulo) && atalho.modulo >= 0 && atalho.modulo <= 4;
    janelaSge.abrir(ok ? { turmaId: atalho.turmaId, turma: atalho.turma, componente: atalho.componente, modulo: atalho.modulo,
      datas: Array.isArray(atalho.datas) ? atalho.datas.filter((d) => /^\d{4}-\d{2}-\d{2}$/.test(d)).slice(0, 5) : [],
      horario: typeof atalho.horario === 'string' ? atalho.horario.slice(0, 5) : '' } : null);
  });
  ipcMain.handle('coord:obter', async () => ({ painel: estado.ultimaCoord ?? (estado.ultimaCoord = await armazenamento.lerCoordenacao()), turmasEscola: (await armazenamento.lerTurmasEscola()).length }));
  ipcMain.handle('coord:sincronizar', () => sincronizarEscolaEAvisar({ manual: true }));
  // Frequência entre componentes (coordenação): verificação sob pedido, com progresso na barra do app.
  ipcMain.handle('frequencia:obter', () => armazenamento.lerConsistencia());
  ipcMain.handle('frequencia:verificar', async () => {
    try {
      const r = await motor.verificarFrequencia((p) => enviar('sync:progresso', p));
      enviar('sync:fim', {});
      return r;
    } catch (e) {
      enviar('sync:fim', {});
      if (e instanceof motor.SessaoExpirada) { enviar('sge:sessao', { logado: false }); return null; }
      enviar('sge:erro', { mensagem: e.message || 'Falha ao comparar a frequência.' });
      return null;
    }
  });
  // Lançamento offline (rascunhos de conteúdo e chamada). Salvar no SGE só chega aqui depois da confirmação na interface.
  const tentar = (fn) => async (...a) => { try { return await fn(...a); } catch (e) { return { erro: e.message || 'Falha.' }; } };
  // O lançamento é só do perfil Servidor (professor): a coordenação consulta, não lança.
  const soProfessor = (fn) => tentar(async (...a) => {
    if ((await armazenamento.lerEstado()).perfil === 'escola') throw new Error('O lançamento é só do perfil Servidor (professor).');
    return fn(...a);
  });
  ipcMain.handle('lancamento:obter', tentar(() => lancamento.obter()));
  ipcMain.handle('lancamento:salvarConteudo', soProfessor((_e, r) => lancamento.salvarConteudo(r)));
  ipcMain.handle('lancamento:salvarChamada', soProfessor((_e, c) => lancamento.salvarChamada(c)));
  ipcMain.handle('lancamento:remover', tentar((_e, tipo, id) => lancamento.remover(tipo, id)));
  ipcMain.handle('lancamento:limpar', tentar(() => lancamento.limparEnviados()));
  ipcMain.handle('lancamento:baixarAlunos', soProfessor((_e, turmaId, dataIso) => lancamento.baixarAlunos(String(turmaId), String(dataIso))));
  ipcMain.handle('lancamento:enviar', soProfessor((_e, opcoes) => lancamento.enviar({ tipo: opcoes?.tipo ?? null, id: opcoes?.id ?? null, salvar: opcoes?.salvar === true })));  // só salva no SGE quando a interface confirma; sem isso, só preenche
  ipcMain.handle('perfil:trocar', (_e, alvo) => janelaSge.trocarPerfil(alvo === 'servidor' ? 'servidor' : 'unidade'));
  ipcMain.handle('app:atualizar', () => atualizador.instalarAgora());
  ipcMain.handle('app:verificar', () => atualizador.verificar());
  ipcMain.handle('agenda:obter', async () => {
    try { return await motor.agenda(); } catch (e) {
      if (e instanceof motor.SessaoExpirada) return (await armazenamento.lerAgenda()) ?? null;
      return (await armazenamento.lerAgenda()) ?? null;
    }
  });
  ipcMain.handle('perfil:obter', async () => {
    const salvo = (await armazenamento.lerEstado()).perfil;
    if (salvo) return salvo;
    // Instalações anteriores ainda sem o perfil guardado: deduz pelo que já foi lido.
    if (await motor.lerCache()) return 'professor';
    return (await armazenamento.lerCoordenacao()) ? 'escola' : null;
  });
  // Diagnóstico para pedir ajuda: sem nomes de pessoas nem a sessão do SGE (ver diagnostico.js).
  ipcMain.handle('ajuda:diagnostico', async () => {
    const { montarDiagnostico } = require('../diagnostico');
    const os = require('node:os');
    const config = await armazenamento.lerConfig();
    const estadoSalvo = await armazenamento.lerEstado();
    return montarDiagnostico({
      versao: app.getVersion(), sistema: `${plataforma.nomeSistema} ${os.release()} ${process.arch}`, electron: process.versions.electron, chrome: process.versions.chrome,
      perfil: estadoSalvo.perfil ?? null, config, painel: estado.ultimoPainel ?? await motor.lerCache(), coordenacao: estado.ultimaCoord ?? await armazenamento.lerCoordenacao(),
    });
  });
  ipcMain.handle('coord:historico', () => armazenamento.lerHistoricoCoordenacao());
  ipcMain.handle('sge:sair', async () => {
    // Apaga só a sessão do SGE (cookies e armazenamento da partição); a próxima sincronização pede login.
    await session.fromPartition(PARTICAO).clearStorageData();
    estado.logadoNaJanela = false;
    janelaOculta.fechar();
    enviar('sge:sessao', { logado: false });
  });
  ipcMain.handle('historico:obter', () => armazenamento.lerHistorico());
  ipcMain.handle('historico:zerar', () => armazenamento.zerarHistorico());
  ipcMain.handle('config:obter', async () => ({ ...(await armazenamento.lerConfig()), versao: app.getVersion(), pastaDados: app.getPath('userData'), sistema: plataforma.nomeSistema }));
  ipcMain.handle('config:salvar', async (_e, parcial) => {
    const config = await armazenamento.gravarConfig(parcial);
    estado.configAtual = config;
    nativeTheme.themeSource = TEMAS[config.tema] ?? 'system';
    plataforma.abrirComSistema(config.abrirComWindows);
    agendar(config);
    return { ...config, versao: app.getVersion(), pastaDados: app.getPath('userData'), sistema: plataforma.nomeSistema };
  });
  ipcMain.handle('dados:abrirPasta', () => shell.openPath(app.getPath('userData')));
  ipcMain.handle('dados:apagar', async () => { await armazenamento.apagarDados(); estado.ultimoPainel = null; estado.ultimaCoord = null; enviar('coord:concluida', null); atualizarContador(0, 'sem dados'); });
  ipcMain.handle('relatorio:salvar', (_e, formato, opcoes) => salvarRelatorio(formato, opcoes));
}

module.exports = { registrarIpc };
