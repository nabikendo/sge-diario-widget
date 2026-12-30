/**
 * Acesso da interface ao motor. No Electron, usa a ponte do preload (window.sgeDesktop).
 * Aberto no navegador (npm run build:ui + vite preview, ou testes de layout), usa dados de exemplo.
 */
import { exemploPainel, exemploHistorico, exemploCoordenacao, exemploHistoricoCoordenacao, exemploAgenda } from './exemplo';

// Prévia no navegador (dados fictícios).
const _it = (turmaId, turma, alunoId, aluno, data, tipo = 'FALTA_ISOLADA') => ({ turmaId, turma, alunoId, aluno, data, tipo,
  destoantes: [{ componente: 'QUÍMICA', aula: 2, professor: 'Professor X' }], faltas: [{ componente: 'QUÍMICA', aula: 2 }], presencas: [{ componente: 'FÍSICA', aula: 1 }, { componente: 'BIOLOGIA', aula: 3 }] });
const exemploFrequencia = {
  geradoEm: new Date().toISOString(), periodo: 'bimestre', inicio: '2026-10-19', fim: '2026-12-03',
  bimestres: [{ numero: 3, inicio: '2026-08-03', fim: '2026-10-08' }, { numero: 4, inicio: '2026-10-19', fim: '2026-12-18' }],
  turmas: [
    { id: 't1', nome: '13.01/EM', componentes: 8, falhas: [], faltosos: [
      { turmaId: 't1', turma: '13.01/EM', alunoId: 'e', aluno: 'Aluno E', motivos: ['SEGUIDAS', 'PERCENTUAL'], seguidos: 6, de: '2026-11-26', ate: '2026-12-03', emAndamento: true, desdeOInicio: false, aulas: 150, faltas: 48, percentual: 32 },
      { turmaId: 't1', turma: '13.01/EM', alunoId: 'a', aluno: 'Aluno A', motivos: ['SEGUIDAS'], seguidos: 3, de: '2026-11-03', ate: '2026-11-05', emAndamento: false, desdeOInicio: false, aulas: 150, faltas: 17, percentual: 11 },
    ], itens: [_it('t1', '13.01/EM', 'a', 'Aluno A', '2026-11-05'), _it('t1', '13.01/EM', 'a', 'Aluno A', '2026-11-12'), _it('t1', '13.01/EM', 'b', 'Aluno B', '2026-10-21', 'MISTO')] },
    { id: 't2', nome: '23.01/EM', componentes: 8, falhas: [], faltosos: [
      { turmaId: 't2', turma: '23.01/EM', alunoId: 'f', aluno: 'Aluno F', motivos: ['PERCENTUAL'], seguidos: 2, de: '2026-11-17', ate: '2026-11-18', emAndamento: false, desdeOInicio: false, aulas: 148, faltas: 41, percentual: 28 },
    ], itens: [_it('t2', '23.01/EM', 'c', 'Aluno C', '2026-11-06'), _it('t2', '23.01/EM', 'd', 'Aluno D', '2026-09-15', 'PRESENCA_ISOLADA')] },
  ],
};
const exemploLancamentos = {
  conteudos: [{ id: 'c1', status: 'PENDENTE', turmaId: 't1', turma: '13.01/EM', componente: 'QUÍMICA', dataIso: '2026-12-03', habilidadeId: 'h1', objetoUm: 'Propriedades da matéria', objetoDois: null, outros: null, atividadesObs: 'Aula prática sobre densidade.' }],
  chamadas: [], matriz: [{ id: 'h1', serie: '1ª', codigo: 'EM13CNT101', bimestre: 1, texto: 'Analisar as transformações da matéria.', objetos: { QUIMICA: ['Propriedades da matéria'] } }],
  turmas: [{ id: 't1', nome: '13.01/EM', disciplina: 'QUÍMICA' }, { id: 't2', nome: '23.01/EM', disciplina: 'FÍSICA' }, { id: 't3', nome: '13.02/EM', disciplina: 'QUÍMICA' }],
  alunos: { t1: { em: new Date().toISOString(), faltosos: [{ alunoId: '2', motivos: ['SEGUIDAS'], seguidos: 4, emAndamento: true, desdeOInicio: false, percentual: 22 }], alunos: [{ id: '1', numero: '1', nome: 'Aluno A' }, { id: '2', numero: '2', nome: 'Aluno B' }, { id: '3', numero: '3', nome: 'Aluno C' }] } } };

const ponte = typeof window !== 'undefined' ? window.sgeDesktop : undefined;
const nada = () => () => {};

/** Exemplo com tudo em dia (?emdia), para ver o cartão de parabéns. */
const exemploEmDia = () => ({ ...exemploPainel, turmas: exemploPainel.turmas.filter((t) => t.status !== 'erro').map((t) => ({ ...t, status: 'em-dia', totalPendencias: 0, pendentes: [], progresso: 1, contagens: Object.fromEntries(Object.keys(t.contagens ?? {}).map((k) => [k, 0])), modulos: {} })) });

const CONFIG_EXEMPLO = { incluirAlternativa: false, verificarAnoTodo: false, conferirHabilidades: true, verificarDescricao: true, parabens: true, introVista: !location.search.includes('intro'), tema: location.search.includes('oled') ? 'oled' : 'sistema', paleta: new URLSearchParams(location.search).get('paleta') || 'lavanda', fecharNaBandeja: true, notificarNovas: true, avisoFimDia: true, horaAviso: '17:30', coordChamada: true, coordPlanos: false, periodoConsistencia: 'semana' };
/** Exemplo do backup (?nuvem: conectado; ?nuvem=parada: a cópia tem outra senha). A senha dele é "exemplo123". */
const nuvemExemplo = { configurado: true, conectado: location.search.includes('nuvem'), email: '', ultimoBackup: null, comSenha: false, senhaPendente: location.search.includes('nuvem=parada') };
const naNuvemExemplo = (mudanca) => (nuvemExemplo.conectado ? { ok: true, antigaApagada: true, ...Object.assign(nuvemExemplo, mudanca) } : { ok: false, mensagem: 'Disponível só no app instalado.' });
export const sge = ponte ?? {
  obterPainel: async () => (location.search.includes('novo') ? null : location.search.includes('emdia') ? exemploEmDia() : exemploPainel),
  sincronizar: async () => exemploPainel,
  sincronizarRapido: async () => ({ ...exemploPainel, rapida: true }),
  nuvemStatus: async () => ({ ...nuvemExemplo }),
  nuvemEntrar: async () => ({ ok: false, mensagem: 'Disponível só no app instalado.' }),
  nuvemSair: async () => ({ configurado: true, conectado: false }),
  nuvemEnviar: async () => naNuvemExemplo({}),
  nuvemRestaurar: async (senha) => (!nuvemExemplo.senhaPendente ? naNuvemExemplo({}) : !senha ? { ok: false, codigo: 'pede-senha', mensagem: 'Esta cópia tem senha.' }
    : senha === 'exemplo123' ? naNuvemExemplo({ comSenha: true, senhaPendente: false }) : { ok: false, codigo: 'senha-errada', mensagem: 'Senha incorreta ou cópia danificada. Nenhum dado foi alterado.' }),
  nuvemDefinirSenha: async () => naNuvemExemplo({ comSenha: true, senhaPendente: false }),
  nuvemRetirarSenha: async () => naNuvemExemplo({ comSenha: false }),
  lerPeriodo: async (n) => ({ ...exemploPainel, periodo: n, bimestre: { ...exemploPainel.bimestre, numero: n } }),
  entrar: async () => {},
  abrirSge: async () => {},
  obterCoordenacao: async () => ({ painel: exemploCoordenacao, turmasEscola: 24 }),
  sincronizarEscola: async () => exemploCoordenacao,
  obterFrequencia: async () => exemploFrequencia,
  verificarFrequencia: async () => null,
  trocarPerfil: async () => 'nao',
  lancamentos: async () => exemploLancamentos,
  salvarRascunhoConteudo: async () => ({ erro: 'Disponível só no app instalado.' }),
  salvarChamada: async () => ({ erro: 'Disponível só no app instalado.' }),
  removerLancamento: async () => ({ conteudos: [], chamadas: [], alunos: {}, turmas: [], matriz: [] }),
  limparLancamentos: async () => ({ conteudos: [], chamadas: [], alunos: {}, turmas: [], matriz: [] }),
  baixarAlunos: async () => ({ ok: false, mensagem: 'Disponível só no app instalado.' }),
  enviarLancamentos: async () => ({ mensagem: 'Disponível só no app instalado.' }),
  instalarAtualizacao: async () => {},
  verificarAtualizacao: async () => {},
  obterPerfil: async () => (location.search.includes('escola') ? 'escola' : null),
  obterAgenda: async () => exemploAgenda,
  aoAgenda: nada,
  obterHistoricoCoordenacao: async () => exemploHistoricoCoordenacao,
  aoPerfil: nada, aoCoordenacao: nada, aoTurmasEscola: nada, aoFimSync: nada, aoAtualizacao: nada,
  sairDoSge: async () => {},
  obterHistorico: async () => exemploHistorico,
  zerarHistorico: async () => {},
  obterDiagnostico: async () => 'SGE Diário (exemplo) · modo de demonstração, sem dados reais.',
  obterConfig: async () => ({ ...CONFIG_EXEMPLO, intervaloMin: 30, incluirDiversificada: false, incluirAee: false, abrirComWindows: false, abrirMaximizado: true, versao: new URLSearchParams(location.search).get('versao') || 'exemplo', pastaDados: '' }),
  salvarConfig: async (c) => ({ ...CONFIG_EXEMPLO, intervaloMin: 30, incluirDiversificada: false, incluirAee: false, abrirComWindows: false, abrirMaximizado: true, versao: new URLSearchParams(location.search).get('versao') || 'exemplo', ...c }),
  abrirPastaDados: async () => {},
  apagarDados: async () => {},
  salvarRelatorio: async () => ({ ok: false, mensagem: 'Disponível só no app instalado.' }),
  salvarEstudantes: async () => ({ ok: false, mensagem: 'Disponível só no app instalado.' }),
  aoProgresso: nada, aoParcial: nada, aoAtalho: nada, aoConcluir: nada, aoSessao: nada, aoErro: nada,
};
export const modoExemplo = !ponte;

/** "agora", "há 5 min", "há 2 h", "ontem"… */
export function tempoRelativo(iso, agora = Date.now()) {
  if (!iso) return 'nunca';
  const min = Math.round((agora - Date.parse(iso)) / 60000);
  if (min < 1) return 'agora';
  if (min < 60) return `há ${min} min`;
  const h = Math.round(min / 60);
  if (h < 24) return `há ${h} h`;
  return h < 48 ? 'ontem' : `há ${Math.round(h / 24)} dias`;
}

/** "2026-11-19" → "19/11". */
export const diaMes = (iso) => iso.slice(8, 10) + '/' + iso.slice(5, 7);

/** Data por extenso curta: "2026-11-19" → "qui., 19/11". */
export const diaSemana = (iso) => new Date(iso + 'T12:00:00').toLocaleDateString('pt-BR', { weekday: 'short', day: '2-digit', month: '2-digit' });

/** Módulos do diário, na ordem do SGE. `modulo` é o índice usado pelo atalho do SGE Web. */
export const MODULOS = [
  { chave: 'conteudo', rotulo: 'Conteúdo', modulo: 0, unidade: ['dia sem conteúdo', 'dias sem conteúdo'] },
  { chave: 'atividades', rotulo: 'Aula sem descrição', modulo: 0, unidade: ['aula sem descrição', 'aulas sem descrição'], ajuda: 'Conteúdo registrado com o campo Atividades/Observações vazio (menos de 4 letras), no bimestre atual ou no ano todo, conforme as Configurações.' },
  { chave: 'frequencia', rotulo: 'Chamada', modulo: 1, unidade: ['dia sem chamada', 'dias sem chamada'] },
  { chave: 'planoAula', rotulo: 'Plano de aula', modulo: 2, unidade: ['plano pendente', 'planos pendentes'] },
  { chave: 'planoCurso', rotulo: 'Plano de curso', modulo: 3, unidade: ['plano pendente', 'planos pendentes'] },
  { chave: 'pei', rotulo: 'PEI', modulo: 4, unidade: ['PEI pendente', 'PEIs pendentes'] },
];

/** Como cada pendência é escrita em todo o app (cartões, Semana, buscas), na ordem do SGE. */
const FRASES = {
  conteudo: ['dia sem conteúdo', 'dias sem conteúdo'],
  atividades: ['aula sem descrição', 'aulas sem descrição'],
  frequencia: ['dia sem chamada', 'dias sem chamada'],
  planoAula: ['plano de aula', 'planos de aula'],
  planoCurso: ['plano de curso', 'planos de curso'],
  pei: ['PEI', 'PEIs'],
};
/** contagens da turma → ["3 dias sem conteúdo", "1 dia sem chamada", ...], só o que tem pendência. */
export function frasesPendencia(contagens = {}, modulos = {}) {
  return MODULOS.filter((m) => !modulos?.[m.chave]?.indisponivel && (contagens?.[m.chave] ?? 0) > 0)
    .map((m) => { const n = contagens[m.chave]; return `${n} ${n === 1 ? FRASES[m.chave][0] : FRASES[m.chave][1]}`; });
}

/** Atalho para o SGE Web abrir direto na tela do módulo da turma. */
export const atalho = (t, modulo, datas = []) => ({ turmaId: t.id, turma: t.nome, componente: t.disciplina, modulo, datas });
