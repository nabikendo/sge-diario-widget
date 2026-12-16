import { PenLine, Clock, ListChecks, Home, CalendarDays, Users, School, History, FileText, Settings, Search, RefreshCw, LogIn, LogOut, BookOpenCheck, Eye, LayoutDashboard, GraduationCap, Library, Presentation, Zap } from 'lucide-react';
import { tempoRelativo } from '../lib/sge';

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

/** Menu lateral: ícone + rótulo, item ativo em "pílula" de vidro. */
export function BarraLateral({ ativa, aoTrocar, secoes }) {
  const Item = ({ id, rotulo, icone: Icone }) => {
    const sel = ativa === id;
    return (
      <button
        type="button"
        onClick={() => aoTrocar(id)}
        aria-current={sel ? 'page' : undefined}
        className={`group relative flex w-[76px] flex-col items-center gap-1 rounded-2xl px-2 py-2.5 text-[11.5px] font-medium transition-all duration-200 ease-(--ease-mola) active:scale-[0.95]
          ${sel ? 'vidro-forte text-tinta shadow-[0_8px_22px_-10px_rgb(60_45_140/0.42)]' : 'text-tinta-suave hover:bg-white/55 hover:text-tinta'}`}
      >
        <span aria-hidden className={`absolute top-1/2 left-0 h-5 w-1 -translate-y-1/2 rounded-r-full bg-lavanda-solido transition-all duration-250 ease-(--ease-mola) ${sel ? 'scale-y-100 opacity-100' : 'scale-y-0 opacity-0'}`} />
        <Icone size={22} strokeWidth={sel ? 2.2 : 1.8} className="transition-transform duration-200 ease-(--ease-mola) group-hover:scale-105" aria-hidden />
        {rotulo}
      </button>
    );
  };
  return (
    <nav aria-label="Seções" data-nao-imprimir className="flex h-full flex-col items-center gap-1.5 pt-2 pb-4">
      {secoes.map((s) => <Item key={s.id} {...s} />)}
      <div className="flex-1" />
      <Item id="configuracoes" rotulo="Configurações" icone={Settings} />
    </nav>
  );
}

/** Barra superior: título, busca global e botão de status da sincronização. */
export function BarraSuperior({ titulo, subtitulo, busca, aoBuscar, refBusca, painel, sincronizando, logado, modoEscola, aoSincronizar, aoSincronizarRapido, aoEntrar, aoSair, aoAbrirSge }) {
  return (
    <header data-nao-imprimir className="grid grid-cols-[minmax(150px,1fr)_minmax(180px,360px)_auto] items-center gap-3 xl:gap-6">
      <div className="min-w-0">
        <h1 key={titulo} className="pagina-entrar truncate text-[28px] leading-tight font-semibold tracking-tight">{titulo}</h1>
        {subtitulo && <p className="truncate text-sm text-tinta-suave">{subtitulo}</p>}
      </div>

      <label className="vidro-forte flex h-12 items-center gap-3 rounded-full px-5 text-tinta-suave transition-all duration-200 ease-(--ease-mola) focus-within:ring-2 focus-within:ring-lavanda/40 focus-within:shadow-[0_6px_20px_-10px_rgb(107_84_238/0.35)]">
        <Search size={18} aria-hidden />
        <input
          ref={refBusca}
          value={busca}
          onChange={(e) => aoBuscar(e.target.value)}
          placeholder={modoEscola ? 'Buscar professor, turma…' : 'Buscar turma ou disciplina'}
          className="w-full bg-transparent text-[15px] text-tinta outline-none placeholder:text-tinta-suave"
        />
        <kbd className="hidden rounded-md bg-tinta/5 px-1.5 py-0.5 text-xs xl:inline">/</kbd>
      </label>

      <div className="flex justify-end gap-2">
        <button type="button" onClick={aoAbrirSge}
          title={modoEscola ? 'Abrir o SGE dentro do app para consultar e corrigir' : 'Abrir o SGE dentro do app para fazer o diário'}
          aria-label={modoEscola ? 'Consultar no SGE' : 'Fazer diário'}
          className="flex h-12 items-center gap-2 whitespace-nowrap rounded-full bg-lavanda-solido px-4 text-sm font-semibold xl:px-5 text-[#fff] shadow-[0_8px_20px_-8px_rgb(107_84_238/0.7)] transition-all duration-200 ease-(--ease-mola) hover:-translate-y-0.5 hover:brightness-110 active:translate-y-0 active:scale-[0.97]">
          {modoEscola ? <Eye size={18} aria-hidden /> : <BookOpenCheck size={18} aria-hidden />}<span className="hidden lg:inline">{modoEscola ? 'Consultar no SGE' : 'Fazer diário'}</span>
        </button>
        {logado === false ? (
          <button type="button" onClick={aoEntrar}
            className="flex h-12 items-center gap-2 rounded-full bg-tinta px-5 text-sm font-semibold text-white shadow-lg transition-all duration-200 ease-(--ease-mola) hover:-translate-y-0.5 hover:opacity-90 active:translate-y-0 active:scale-[0.97]">
            <LogIn size={18} aria-hidden /> Entrar no SGE
          </button>
        ) : (
          <>
            {!modoEscola && aoSincronizarRapido && (
              <button type="button" onClick={aoSincronizarRapido} disabled={sincronizando}
                title="Verificação rápida: atualiza só Conteúdo Aplicado e Chamada em poucos segundos (mantém Planos e PEI salvos)."
                aria-label="Verificação rápida do SGE"
                className="vidro-forte flex h-12 items-center gap-2 whitespace-nowrap rounded-full px-4 text-sm font-medium text-lavanda-texto transition-all duration-200 ease-(--ease-mola) hover:-translate-y-0.5 hover:bg-lavanda-clara/70 active:translate-y-0 active:scale-[0.97] disabled:cursor-default disabled:opacity-50">
                <Zap size={16} className={sincronizando ? 'animate-pulse' : ''} aria-hidden />
                <span className="hidden lg:inline">Rápida</span>
              </button>
            )}
            <button type="button" onClick={aoSincronizar} disabled={sincronizando}
              title={sincronizando ? 'Sincronizando…' : painel ? `Sincronizado ${tempoRelativo(painel.atualizadoEm)}. Clique para sincronizar tudo agora.` : 'Sincronizar'}
              aria-label={sincronizando ? 'Sincronizando' : 'Sincronizar agora'}
              className="vidro-forte flex h-12 items-center gap-2.5 whitespace-nowrap rounded-full px-4 text-sm font-medium xl:px-5 transition-all duration-200 ease-(--ease-mola) hover:-translate-y-0.5 hover:bg-white active:translate-y-0 active:scale-[0.97] disabled:cursor-default">
              <span className={`size-2 rounded-full transition-colors duration-300 ${sincronizando ? 'bg-lavanda-solido animate-pulse' : painel ? 'bg-emdia' : 'bg-tinta-suave/40'}`} aria-hidden />
              <span className="hidden xl:inline">{sincronizando ? 'Sincronizando…' : painel ? `Sincronizado ${tempoRelativo(painel.atualizadoEm)}` : 'Sincronizar'}</span>
              <RefreshCw size={16} className={`text-tinta-suave ${sincronizando ? 'animate-spin' : ''}`} aria-hidden />
            </button>
          </>
        )}
        {logado !== false && aoSair && (
          <button type="button" onClick={aoSair} title="Sair do SGE para entrar com outra conta" aria-label="Trocar de conta"
            className="vidro-forte flex h-12 items-center gap-2 whitespace-nowrap rounded-full px-4 text-sm font-medium transition-all duration-200 ease-(--ease-mola) hover:-translate-y-0.5 hover:bg-white active:translate-y-0 active:scale-[0.97]">
            <LogOut size={16} className="text-tinta-suave" aria-hidden /><span className="hidden 2xl:inline">Trocar de conta</span>
          </button>
        )}
      </div>
    </header>
  );
}
