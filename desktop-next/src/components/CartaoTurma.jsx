import { ChevronRight, PanelRightOpen, ArrowUpRight, PenLine, Copy } from 'lucide-react';
import { MenuDeContexto } from './Menu';
import { useAcoesTurma } from '../lib/acoesTurma';
import { diaMes, frasesPendencia } from '../lib/sge';

/** Cores por estado: o verde sempre significa "em dia" (igual ao app Android). */
const ESTADOS = {
  'em-dia':   { rotulo: 'Em dia',   ponto: 'bg-emdia',    texto: 'text-emdia-texto' },
  'pendente': { rotulo: 'Pendente', ponto: 'bg-pendente', texto: 'text-pendente-forte' },
  'erro':     { rotulo: 'Não lida', ponto: 'bg-alerta',   texto: 'text-alerta-texto' },
};

/**
 * Cartão compacto para a grade de turmas: componente, turma em destaque, turno e a situação numa linha.
 * Os módulos com pendência viram texto ("Conteúdo 2 · Chamada 1"); o detalhe completo fica no painel da turma.
 */
export default function CartaoTurma({ turma, indice = 0, aoAbrir }) {
  const estado = ESTADOS[turma.status] ?? ESTADOS.erro;
  const [codigo, turno = ''] = String(turma.nome ?? '').split('/');
  const qtd = turma.pendentes?.length ?? 0;
  const modulos = turma.contagens ? frasesPendencia(turma.contagens, turma.modulos) : [];
  const total = turma.contagens ? Object.values(turma.contagens).reduce((s, n) => s + (n ?? 0), 0) : qtd;
  const situacao = turma.status === 'erro' ? (turma.erro ?? 'Não foi possível ler esta turma.')
    : turma.status === 'em-dia' ? `${turma.registradas ?? 0} aulas com conteúdo`
    : modulos.join(' · ') || `${qtd} ${qtd === 1 ? 'dia' : 'dias'} sem conteúdo`;

  const acoes = useAcoesTurma();
  // Botão direito: as mesmas ações do detalhe, sem abrir o painel (no computador, é onde as pessoas procuram).
  const resumo = `Turma ${turma.nome} · ${turma.disciplina}: ${turma.status === 'em-dia' ? 'em dia' : situacao}`;
  const itens = [
    { rotulo: 'Ver detalhes', icone: PanelRightOpen, aoEscolher: () => aoAbrir?.(turma) },
    acoes.abrirSge && { rotulo: 'Abrir no SGE', icone: ArrowUpRight, aoEscolher: () => acoes.abrirSge(turma) },
    acoes.lancar && { rotulo: 'Lançar aula', icone: PenLine, aoEscolher: () => acoes.lancar(turma) },
    { rotulo: 'Copiar resumo', icone: Copy, aoEscolher: () => navigator.clipboard?.writeText(resumo) },
  ].filter(Boolean);

  return (
    <MenuDeContexto itens={itens}>
    <button
      type="button"
      onClick={() => aoAbrir?.(turma)}
      style={{ '--atraso': `${Math.min(indice, 10) * 26}ms` }}
      aria-label={`Turma ${turma.nome}, ${turma.disciplina}. ${turma.carregando ? 'Verificando no SGE.' : `${estado.rotulo}. ${situacao}`}`}
      className="surgir vidro cartao-fluido group flex w-full flex-col rounded-2xl p-4 text-left"
    >
      <div className="flex items-center justify-between gap-2">
        <p className="truncate text-xs font-semibold tracking-[0.04em] text-tinta-suave uppercase">{turma.disciplina}</p>
        <ChevronRight size={16} className="shrink-0 text-tinta-suave/50 transition-transform duration-200 ease-(--ease-mola) group-hover:translate-x-1 group-hover:text-lavanda-texto" aria-hidden />
      </div>
      <h2 className="mt-1 text-2xl leading-tight font-semibold tracking-tight">{codigo}</h2>
      <p className="truncate text-xs text-tinta-suave">{turno || turma.escola}</p>
      {turma.carregando ? (
        <div className="mt-4 space-y-2">
          <div className="esqueleto h-4 w-24 rounded-full" />
          <div className="esqueleto h-3 w-36 rounded-full" />
        </div>
      ) : (
        <>
          <div className="mt-4 flex items-center gap-2 text-sm">
            <span className={`size-2 shrink-0 rounded-full transition-colors duration-300 ${estado.ponto}`} aria-hidden />
            <span className={`font-medium transition-colors duration-300 ${turma.status === 'em-dia' ? 'text-tinta' : estado.texto}`}>
              {turma.status === 'pendente' ? `${total} ${total === 1 ? 'pendência' : 'pendências'}` : estado.rotulo}
            </span>
          </div>
          <p className="mt-1 line-clamp-2 text-xs leading-snug text-tinta-suave" title={situacao}>
            {turma.status === 'pendente' ? (modulos.join(' · ') || turma.pendentes.slice(0, 3).map(diaMes).join(', ')) : situacao}
          </p>
        </>
      )}
    </button>
    </MenuDeContexto>
  );
}
