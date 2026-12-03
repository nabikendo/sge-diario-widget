import { ChevronRight } from 'lucide-react';
import { diaMes, MODULOS } from '../lib/sge';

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
  const modulos = turma.contagens
    ? MODULOS.filter((m) => !turma.modulos?.[m.chave]?.indisponivel && (turma.contagens[m.chave] ?? 0) > 0)
      .map((m) => `${m.rotulo} ${turma.contagens[m.chave]}`)
    : [];
  const total = turma.contagens ? Object.values(turma.contagens).reduce((s, n) => s + (n ?? 0), 0) : qtd;
  const situacao = turma.status === 'erro' ? (turma.erro ?? 'Não foi possível ler esta turma.')
    : turma.status === 'em-dia' ? `${turma.registradas ?? 0} aulas com conteúdo`
    : modulos.join(' · ') || `${qtd} ${qtd === 1 ? 'dia' : 'dias'} sem conteúdo`;

  return (
    <button
      type="button"
      onClick={() => aoAbrir?.(turma)}
      style={{ '--atraso': `${Math.min(indice, 8) * 30}ms` }}
      aria-label={`Turma ${turma.nome}, ${turma.disciplina}. ${estado.rotulo}. ${situacao}`}
      className="surgir vidro group flex w-full flex-col rounded-2xl p-4 text-left transition duration-200 ease-(--ease-padrao)
                 hover:shadow-[0_6px_20px_-8px_rgb(0_0_0/0.18)] active:scale-[0.99]"
    >
      <div className="flex items-center justify-between gap-2">
        <p className="truncate text-xs font-semibold tracking-[0.06em] text-tinta-suave uppercase">{turma.disciplina}</p>
        <ChevronRight size={16} className="shrink-0 text-tinta-suave/50 transition-transform duration-200 group-hover:translate-x-0.5" aria-hidden />
      </div>
      <h2 title={codigo} className="mt-1 line-clamp-2 min-h-[2lh] text-2xl leading-tight font-semibold tracking-tight">{codigo}</h2>
      <p className="truncate text-xs text-tinta-suave">{turno || turma.escola}</p>
      <div className="mt-4 flex items-center gap-2 text-sm">
        <span className={`size-2 shrink-0 rounded-full ${estado.ponto}`} aria-hidden />
        <span className={`font-medium ${turma.status === 'em-dia' ? 'text-tinta' : estado.texto}`}>
          {turma.status === 'pendente' ? `${total} ${total === 1 ? 'pendência' : 'pendências'}` : estado.rotulo}
        </span>
      </div>
      <p className="mt-1 truncate text-xs text-tinta-suave" title={situacao}>
        {turma.status === 'pendente' ? (modulos.join(' · ') || turma.pendentes.slice(0, 3).map(diaMes).join(', ')) : situacao}
      </p>
    </button>
  );
}
