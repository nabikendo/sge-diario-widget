import { useEffect, useState } from 'react';
import { CalendarClock, ChevronRight } from 'lucide-react';
import { sge, frasesPendencia } from '../lib/sge';
import { agruparAulas } from '../paginas/Semana';

/** Agenda de hoje e de amanhã (horário do SGE), compartilhada pela Semana e pela Home. undefined = lendo; null = indisponível. */
export function useAgenda() {
  const [agenda, setAgenda] = useState(undefined);
  useEffect(() => { sge.obterAgenda().then(setAgenda); return sge.aoAgenda(setAgenda); }, []);
  return agenda;
}

const rotulo = (iso, i) => {
  const extenso = new Date(`${iso}T12:00:00`).toLocaleDateString('pt-BR', { weekday: 'long', day: 'numeric', month: 'long' });
  return `${i === 0 ? 'Hoje' : 'Amanhã'} · ${extenso}`;
};

/**
 * Coluna da Home em telas largas: as aulas de hoje e de amanhã, o que falta em cada uma e um toque para abrir a turma.
 * É conteúdo (cartão opaco), não vidro.
 */
export default function ColunaHoje({ painel, aoAbrir }) {
  const agenda = useAgenda();
  const turmas = painel?.turmas ?? [];
  if (!agenda) {
    return (
      <aside aria-label="Aulas de hoje" className="vidro rounded-3xl p-5">
        <h2 className="flex items-center gap-2 text-[15px] font-semibold"><CalendarClock size={17} aria-hidden /> Hoje</h2>
        <p className="mt-2 text-sm text-tinta-suave">{agenda === undefined ? 'Lendo o horário…' : 'O horário ainda não foi lido. Sincronize para ver as aulas aqui.'}</p>
      </aside>
    );
  }
  return (
    <aside aria-label="Aulas de hoje e de amanhã" className="space-y-5">
      {agenda.dias.map((dia, i) => {
        const aulas = agruparAulas(dia.aulas);
        return (
          <section key={dia.data} className="vidro rounded-3xl p-5">
            <h2 className="flex items-center gap-2 text-[15px] font-semibold first-letter:uppercase"><CalendarClock size={17} aria-hidden /> {rotulo(dia.data, i)}</h2>
            {dia.semAula && <p className="mt-2 text-sm text-lavanda-texto">{dia.semAula}: dia sem aula.</p>}
            {!aulas.length ? <p className="mt-2 text-sm text-tinta-suave">{dia.semAula ? 'Sem cobrança de registro.' : 'Sem aulas neste dia.'}</p> : (
              <ul className="mt-3 divide-y divide-tinta/[0.07]">
                {aulas.map((a) => {
                  const turma = turmas.find((t) => t.nome === a.turma && t.disciplina === a.disciplina);
                  const falta = turma && turma.status !== 'erro' ? frasesPendencia(turma.contagens, turma.modulos) : [];
                  return (
                    <li key={`${a.inicio}|${a.turma}`}>
                      <button type="button" disabled={!turma} onClick={() => aoAbrir?.(turma)} className="group flex w-full items-center gap-3 py-2.5 text-left disabled:cursor-default">
                        <span className="w-14 shrink-0 text-sm font-semibold tabular-nums">{a.inicio}</span>
                        <span className="min-w-0 flex-1">
                          <span className="block truncate text-sm font-medium">{a.turma.split('/')[0]} <span className="font-normal text-tinta-suave">· {a.disciplina}{a.quantidade > 1 ? ` · ${a.quantidade} aulas` : ''}</span></span>
                          <span className={`line-clamp-2 block text-xs ${falta.length ? 'text-pendente-forte' : 'text-emdia-texto'}`}>
                            {!turma ? 'Turma não lida' : turma.status === 'erro' ? 'Não foi possível ler' : falta.length ? falta.join(' · ') : 'Nada pendente'}
                          </span>
                        </span>
                        {turma && <ChevronRight size={15} className="shrink-0 text-tinta-suave transition group-hover:translate-x-0.5" aria-hidden />}
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}
          </section>
        );
      })}
    </aside>
  );
}
