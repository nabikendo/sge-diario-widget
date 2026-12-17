import { PenLine, Clock, ListChecks, Home, CalendarDays, Users, School, History, FileText, Settings, Search, RefreshCw, LogIn, LogOut, BookOpenCheck, Eye, LayoutDashboard, GraduationCap, Library, Presentation, Zap, ChevronDown } from 'lucide-react';
import { tempoRelativo } from '../lib/sge';
import { MenuSuspenso } from './Menu';
import { BotaoVidro, CampoBusca, useLenteCursor } from './VidroLiquido';

/** Texto do atalho como o sistema mostra: ⌘R no Mac, Ctrl+R no Windows e no Linux. */
const noMac = typeof navigator !== 'undefined' && /Mac/i.test(navigator.platform);
const atalhoTeclas = (tecla) => (noMac ? `⌘${tecla}` : `Ctrl+${tecla.replace('⇧', 'Shift+')}`);

/** Perfil Servidor (professor). */
export const SECOES_PROFESSOR = [
  { id: 'home', rotulo: 'Home', icone: Home },
  { id: 'semana', rotulo: 'Semana', icone: CalendarDays },
  { id: 'turmas', rotulo: 'Turmas', icone: Users },
  { id: 'horario', rotulo: 'Horário', icone: Clock },
  { id: 'lancar', rotulo: 'Lançar aula', icone: PenLine },
  { id: 'historico', rotulo: 'Histórico', icone: History },
  { id: 'relatorios', rotulo: 'Relatórios', icone: FileText },
];
/** Perfil Unidade escolar (coordenação): só consulta. */
export const SECOES_ESCOLA = [
  { id: 'visao', rotulo: 'Visão geral', icone: LayoutDashboard },
  { id: 'professores', rotulo: 'Professores', icone: GraduationCap },
  { id: 'turmas-escola', rotulo: 'Turmas', icone: School },
  { id: 'componentes', rotulo: 'Componentes', icone: Library },
  { id: 'frequencia', rotulo: 'Frequência', icone: ListChecks },
  { id: 'historico', rotulo: 'Histórico', icone: History },
  { id: 'direcao', rotulo: 'Direção', icone: Presentation },
  { id: 'relatorios', rotulo: 'Relatórios', icone: FileText },
];

/**
 * Perfil Servidor: abas em pílula numa barra de vidro, fixa no topo da área rolável (o conteúdo passa por baixo).
 * Configurações fica no fim, separada. Todas as abas mostram o nome; em janelas estreitas ficam mais compactas e,
 * no limite, a barra rola de lado.
 */
export function AbasTopo({ ativa, aoTrocar, secoes }) {
  const { ref, lente } = useLenteCursor();
  // Função de desenho (não componente): um componente declarado aqui dentro seria remontado a cada render da lente,
  // e a remontagem durante o clique fazia o botão perder o clique (abas e Configurações sem responder).
  const aba = ({ id, rotulo, icone: Icone }) => {
    const sel = ativa === id;
    return (
      <button key={id} type="button" data-lente onClick={() => aoTrocar(id)} aria-current={sel ? 'page' : undefined} title={rotulo} aria-label={rotulo}
        className={`relative z-10 flex h-10 shrink-0 items-center gap-1.5 rounded-full px-2.5 text-[13px] font-medium whitespace-nowrap transition-all duration-200 ease-(--ease-mola) active:scale-[0.96] min-[1200px]:gap-2 min-[1200px]:px-3.5 min-[1200px]:text-[13.5px]
          ${sel ? 'bg-tinta text-white shadow-[0_6px_16px_-8px_rgb(20_18_28/0.55)] dark:bg-[#ececf0] dark:text-[#17171b]' : 'text-tinta-suave hover:text-tinta'}`}>
        <Icone size={17} strokeWidth={sel ? 2.2 : 1.9} aria-hidden />
        <span>{rotulo}</span>
      </button>
    );
  };
  return (
    <nav aria-label="Seções" data-nao-imprimir className="sticky top-0 z-20 mb-5 pt-0.5">
      <div ref={ref} className="vidro-real relative flex items-center gap-1 overflow-x-auto rounded-full p-1.5 [scrollbar-width:none]">
        {lente}
        {secoes.map(aba)}
        <span className="mx-1 h-6 w-px shrink-0 bg-tinta/10" aria-hidden />
        <div className="flex-1" />
        {aba({ id: 'configuracoes', rotulo: 'Configurações', icone: Settings })}
      </div>
    </nav>
  );
}

/**
 * Perfil Unidade escolar: menu lateral com ícone e rótulo lado a lado (como a barra lateral do Finder e do Ajustes),
 * item ativo em pílula sólida. Configurações no fim. No Mac, o topo fica livre para os botões da janela.
 */
export function BarraLateral({ ativa, aoTrocar, secoes }) {
  const { ref, lente } = useLenteCursor();
  const item = ({ id, rotulo, icone: Icone }) => {
    const sel = ativa === id;
    return (
      <button key={id} type="button" data-lente onClick={() => aoTrocar(id)} aria-current={sel ? 'page' : undefined}
        className={`group relative z-10 flex h-10 w-full items-center gap-3 rounded-xl px-3 text-left text-[14px] font-medium transition-all duration-200 ease-(--ease-mola) active:scale-[0.98]
          ${sel ? 'bg-white text-tinta shadow-[0_2px_8px_-4px_rgb(20_18_28/0.25)] ring-1 ring-black/5' : 'text-tinta-suave hover:text-tinta'}`}>
        <Icone size={18} strokeWidth={sel ? 2.2 : 1.8} className={sel ? 'text-lavanda-texto' : ''} aria-hidden />
        <span className="truncate">{rotulo}</span>
      </button>
    );
  };
  return (
    <nav ref={ref} aria-label="Seções" data-nao-imprimir className="arrastar-mac relative flex h-full w-[208px] flex-col gap-1 rounded-[22px] bg-tinta/[0.035] p-2.5 pt-4 [&_.lente-cursor]:rounded-xl">
      {lente}
      <p className="mb-2 px-3 text-xs font-semibold tracking-[0.06em] text-tinta-suave uppercase">Escola</p>
      {secoes.map(item)}
      <div className="flex-1" />
      {item({ id: 'configuracoes', rotulo: 'Configurações', icone: Settings })}
    </nav>
  );
}

/** Barra superior: título, busca global e botão de status da sincronização. */
export function BarraSuperior({ titulo, subtitulo, busca, aoBuscar, refBusca, painel, sincronizando, logado, modoEscola, aoSincronizar, aoSincronizarRapido, aoEntrar, aoSair, aoAbrirSge }) {
  return (
    <header data-nao-imprimir className="arrastar-mac grid grid-cols-[minmax(150px,1fr)_minmax(180px,360px)_auto] items-center gap-3 xl:gap-6">
      <div className="min-w-0">
        <h1 key={titulo} className="pagina-entrar truncate text-[28px] leading-tight font-semibold tracking-tight">{titulo}</h1>
        {subtitulo && <p className="line-clamp-2 text-sm leading-snug text-tinta-suave" title={subtitulo}>{subtitulo}</p>}
      </div>

      <CampoBusca valor={busca} aoMudar={aoBuscar} refCampo={refBusca} atalho="/"
        dica={modoEscola ? 'Buscar professor, turma…' : 'Buscar turma ou disciplina'} icone={<Search size={18} aria-hidden />} />

      <div className="flex justify-end gap-2">
        <BotaoVidro material="tinted" onClick={aoAbrirSge}
          title={modoEscola ? 'Abrir o SGE dentro do app para consultar e corrigir' : 'Abrir o SGE dentro do app para fazer o diário'}
          aria-label={modoEscola ? 'Consultar no SGE' : 'Fazer diário'}
          className="bg-lavanda-solido px-4 font-semibold text-[#fff] xl:px-5"
          classeSolida="flex h-12 items-center gap-2 whitespace-nowrap rounded-full bg-lavanda-solido px-4 text-sm font-semibold xl:px-5 text-[#fff] shadow-[0_8px_20px_-8px_rgb(107_84_238/0.7)] transition-all duration-200 ease-(--ease-mola) hover:-translate-y-0.5 hover:brightness-110 active:translate-y-0 active:scale-[0.97]"
          icone={modoEscola ? <Eye size={18} aria-hidden /> : <BookOpenCheck size={18} aria-hidden />}>
          <span className="hidden lg:inline">{modoEscola ? 'Consultar no SGE' : 'Fazer diário'}</span>
        </BotaoVidro>
        {logado === false ? (
          <BotaoVidro material="tinted" onClick={aoEntrar} className="bg-tinta px-5 font-semibold text-[#fff] dark:text-[#17171b]"
            classeSolida="flex h-12 items-center gap-2 rounded-full bg-tinta px-5 text-sm font-semibold text-white shadow-lg transition-all duration-200 ease-(--ease-mola) hover:-translate-y-0.5 hover:opacity-90 active:translate-y-0 active:scale-[0.97]"
            icone={<LogIn size={18} aria-hidden />}>Entrar no SGE</BotaoVidro>
        ) : (
          <>
            <BotaoVidro onClick={aoSincronizar} disabled={sincronizando}
              title={sincronizando ? 'Sincronizando…' : painel ? `Sincronizado ${tempoRelativo(painel.atualizadoEm)}. Clique para sincronizar tudo agora.` : 'Sincronizar'}
              aria-label={sincronizando ? 'Sincronizando' : 'Sincronizar agora'}
              className="px-4 font-medium xl:px-5"
              classeSolida="vidro-forte flex h-12 items-center gap-2.5 whitespace-nowrap rounded-full px-4 text-sm font-medium xl:px-5 transition-all duration-200 ease-(--ease-mola) hover:-translate-y-0.5 hover:bg-white active:translate-y-0 active:scale-[0.97] disabled:cursor-default">
              <span className={`size-2 rounded-full transition-colors duration-300 ${sincronizando ? 'bg-lavanda-solido animate-pulse' : painel ? 'bg-emdia' : 'bg-tinta-suave/40'}`} aria-hidden />
              <span className="hidden xl:inline">{sincronizando ? 'Sincronizando…' : painel ? `Sincronizado ${tempoRelativo(painel.atualizadoEm)}` : 'Sincronizar'}</span>
              <RefreshCw size={16} className={`text-tinta-suave ${sincronizando ? 'animate-spin' : ''}`} aria-hidden />
            </BotaoVidro>
            {!modoEscola && aoSincronizarRapido && (
              // Verificação rápida fica no menu do Sincronizar: um botão a menos no topo (Ctrl+Shift+R continua).
              <MenuSuspenso rotulo="Mais opções de sincronização" itens={[
                { rotulo: 'Sincronizar tudo', atalho: atalhoTeclas('R'), icone: RefreshCw, aoEscolher: aoSincronizar, desativado: sincronizando },
                { rotulo: 'Verificação rápida', atalho: atalhoTeclas('⇧R'), icone: Zap, aoEscolher: aoSincronizarRapido, desativado: sincronizando },
              ]} gatilho={
                <button type="button" title="Mais opções de sincronização"
                  className="vidro-forte -ml-1.5 flex size-12 items-center justify-center rounded-full text-tinta-suave transition-all duration-200 ease-(--ease-mola) hover:-translate-y-0.5 hover:bg-white active:translate-y-0 active:scale-[0.97]">
                  <ChevronDown size={18} aria-hidden />
                </button>
              } />
            )}
          </>
        )}
        {logado !== false && aoSair && (
          <BotaoVidro onClick={aoSair} title="Sair do SGE para entrar com outra conta" aria-label="Trocar de conta"
            className="px-4 font-medium"
            classeSolida="vidro-forte flex h-12 items-center gap-2 whitespace-nowrap rounded-full px-4 text-sm font-medium transition-all duration-200 ease-(--ease-mola) hover:-translate-y-0.5 hover:bg-white active:translate-y-0 active:scale-[0.97]"
            icone={<LogOut size={16} className="text-tinta-suave" aria-hidden />}>
            <span className="hidden 2xl:inline">Trocar de conta</span>
          </BotaoVidro>
        )}
      </div>
    </header>
  );
}
