import { useState } from 'react';
import { GradeTurmas, Titulo, ordenar } from './paginasComuns';

/* ---------- Turmas ---------- */
const FILTROS = [
  { id: 'todas', rotulo: 'Todas', f: () => true },
  { id: 'pendente', rotulo: 'Pendentes', f: (t) => t.status === 'pendente' },
  { id: 'em-dia', rotulo: 'Em dia', f: (t) => t.status === 'em-dia' },
  { id: 'erro', rotulo: 'Não lidas', f: (t) => t.status === 'erro' },
];

/** Filtros por tipo de pendência (só aparecem os que têm alguma turma). */
const TIPOS = [
  { chave: 'conteudo', rotulo: 'Sem conteúdo' }, { chave: 'atividades', rotulo: 'Sem descrição' },
  { chave: 'frequencia', rotulo: 'Sem chamada' }, { chave: 'planoAula', rotulo: 'Plano de aula' },
  { chave: 'planoCurso', rotulo: 'Plano de curso' }, { chave: 'pei', rotulo: 'PEI' },
];

export function Turmas({ turmas, aoAbrir }) {
  const [filtro, setFiltro] = useState('todas');
  const [tipo, setTipo] = useState(null);
  const [porEscola, setPorEscola] = useState(true);
  const comTipo = (t, k) => (t.contagens?.[k] ?? 0) > 0;
  const tipos = TIPOS.map((x) => ({ ...x, n: turmas.filter((t) => comTipo(t, x.chave)).length })).filter((x) => x.n > 0);
  const lista = turmas.filter(FILTROS.find((x) => x.id === filtro).f).filter((t) => !tipo || comTipo(t, tipo));
  const grupos = porEscola ? Object.entries(Object.groupBy?.(lista, (t) => t.escola || 'Sem escola') ?? { Todas: lista }) : [['', lista]];
  return (
    <>
      <div className="mb-5 flex flex-wrap items-center gap-2">
        {FILTROS.map((x) => {
          const n = turmas.filter(x.f).length;
          const sel = filtro === x.id;
          return (
            <button key={x.id} type="button" onClick={() => setFiltro(x.id)} aria-pressed={sel}
              className={`rounded-full px-4 py-2 text-sm font-medium transition-all duration-200 ease-(--ease-mola) active:scale-[0.96] ${sel ? 'bg-tinta text-white shadow-sm' : 'bg-white/70 text-tinta-suave ring-1 ring-white hover:-translate-y-0.5 hover:bg-white'}`}>
              {x.rotulo} <span className={`ml-1 tabular-nums ${sel ? 'text-white/70' : ''}`}>{n}</span>
            </button>
          );
        })}
        <label className="ml-auto flex items-center gap-2 text-sm text-tinta-suave">
          <input type="checkbox" checked={porEscola} onChange={(e) => setPorEscola(e.target.checked)} className="size-4 accent-lavanda" />
          Agrupar por escola
        </label>
      </div>
      {tipos.length > 0 && (
        <div role="group" aria-label="Filtrar por tipo de pendência" className="-mt-2 mb-5 flex flex-wrap items-center gap-1.5">
          <span className="mr-1 text-xs text-tinta-suave">Pendência:</span>
          {tipos.map((x) => {
            const sel = tipo === x.chave;
            return (
              <button key={x.chave} type="button" aria-pressed={sel} onClick={() => setTipo(sel ? null : x.chave)}
                className={`rounded-full px-3 py-1.5 text-xs font-medium transition-colors ${sel ? 'bg-pendente-forte text-[#fff]' : 'bg-rose-50 text-pendente-forte hover:bg-rose-100'}`}>
                {x.rotulo} <span className="tabular-nums opacity-80">{x.n}</span>
              </button>
            );
          })}
          {tipo && <button type="button" onClick={() => setTipo(null)} className="ml-1 text-xs text-tinta-suave underline-offset-2 hover:underline">Limpar</button>}
        </div>
      )}
      {grupos.map(([escola, ts]) => (
        <section key={escola} className="mb-6">
          {escola && <Titulo direita={`${ts.length} ${ts.length === 1 ? 'turma' : 'turmas'}`}>{escola}</Titulo>}
          <GradeTurmas turmas={ordenar(ts)} aoAbrir={aoAbrir} />
        </section>
      ))}
    </>
  );
}
