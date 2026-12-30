'use strict';
/** Ponte mínima e congelada entre a interface (sem Node) e o processo principal. */
const { contextBridge, ipcRenderer } = require('electron');

const ouvir = (canal) => (fn) => {
  const h = (_e, dados) => fn(dados);
  ipcRenderer.on(canal, h);
  return () => ipcRenderer.removeListener(canal, h); // para o useEffect desligar
};

contextBridge.exposeInMainWorld('sgeDesktop', Object.freeze({
  obterPainel: () => ipcRenderer.invoke('painel:obter'),
  sincronizar: () => ipcRenderer.invoke('sync:agora'),
  sincronizarRapido: () => ipcRenderer.invoke('sync:rapido'),
  nuvemStatus: () => ipcRenderer.invoke('nuvem:status'),
  nuvemEntrar: () => ipcRenderer.invoke('nuvem:entrar'),
  nuvemSair: () => ipcRenderer.invoke('nuvem:sair'),
  nuvemEnviar: () => ipcRenderer.invoke('nuvem:enviar'),
  nuvemRestaurar: (senha) => ipcRenderer.invoke('nuvem:restaurar', senha ?? null),
  nuvemDefinirSenha: (senha) => ipcRenderer.invoke('nuvem:definirSenha', senha),
  nuvemRetirarSenha: () => ipcRenderer.invoke('nuvem:retirarSenha'),
  lerPeriodo: (n) => ipcRenderer.invoke('professor:periodo', n),
  entrar: () => ipcRenderer.invoke('sge:entrar'),
  abrirSge: (atalho) => ipcRenderer.invoke('sge:abrirWeb', atalho ?? null),
  sairDoSge: () => ipcRenderer.invoke('sge:sair'),
  obterCoordenacao: () => ipcRenderer.invoke('coord:obter'),
  sincronizarEscola: () => ipcRenderer.invoke('coord:sincronizar'),
  obterFrequencia: () => ipcRenderer.invoke('frequencia:obter'),
  verificarFrequencia: () => ipcRenderer.invoke('frequencia:verificar'),
  trocarPerfil: (alvo) => ipcRenderer.invoke('perfil:trocar', alvo),
  lancamentos: () => ipcRenderer.invoke('lancamento:obter'),
  salvarRascunhoConteudo: (r) => ipcRenderer.invoke('lancamento:salvarConteudo', r),
  salvarChamada: (c) => ipcRenderer.invoke('lancamento:salvarChamada', c),
  removerLancamento: (tipo, id) => ipcRenderer.invoke('lancamento:remover', tipo, id),
  limparLancamentos: () => ipcRenderer.invoke('lancamento:limpar'),
  baixarAlunos: (turmaId, dataIso) => ipcRenderer.invoke('lancamento:baixarAlunos', turmaId, dataIso),
  enviarLancamentos: (opcoes) => ipcRenderer.invoke('lancamento:enviar', opcoes),
  verificarAtualizacao: () => ipcRenderer.invoke('app:verificar'),
  obterAgenda: () => ipcRenderer.invoke('agenda:obter'),
  aoAgenda: ouvir('agenda:pronta'),
  obterHistoricoCoordenacao: () => ipcRenderer.invoke('coord:historico'),
  instalarAtualizacao: () => ipcRenderer.invoke('app:atualizar'),
  aoPerfil: ouvir('sge:perfil'),
  aoCoordenacao: ouvir('coord:concluida'),
  aoTurmasEscola: ouvir('coord:turmas'),
  aoFimSync: ouvir('sync:fim'),
  aoAtualizacao: ouvir('app:atualizacao'),
  aoAtalho: ouvir('app:atalho'),
  obterHistorico: () => ipcRenderer.invoke('historico:obter'),
  zerarHistorico: () => ipcRenderer.invoke('historico:zerar'),
  obterConfig: () => ipcRenderer.invoke('config:obter'),
  obterDiagnostico: () => ipcRenderer.invoke('ajuda:diagnostico'),
  salvarConfig: (parcial) => ipcRenderer.invoke('config:salvar', parcial),
  abrirPastaDados: () => ipcRenderer.invoke('dados:abrirPasta'),
  apagarDados: () => ipcRenderer.invoke('dados:apagar'),
  salvarRelatorio: (formato, opcoes) => ipcRenderer.invoke('relatorio:salvar', formato, opcoes),
  salvarEstudantes: () => ipcRenderer.invoke('estudantes:salvar'),
  obterPerfil: () => ipcRenderer.invoke('perfil:obter'),
  aoProgresso: ouvir('sync:progresso'),
  aoParcial: ouvir('sync:parcial'),
  aoConcluir: ouvir('sync:concluida'),
  aoSessao: ouvir('sge:sessao'),
  aoErro: ouvir('sge:erro'),
}));
