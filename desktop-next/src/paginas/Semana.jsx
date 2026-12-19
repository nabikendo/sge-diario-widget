import { useEffect, useState } from 'react';
import { ArrowUpRight, CalendarOff, CalendarClock, CheckCircle2, Hourglass } from 'lucide-react';
import EstadoVazio from '../components/EstadoVazio';
import { sge, atalho, frasesPendencia } from '../lib/sge';

const rotuloDia = (iso, i) => {
  const d = new Date(iso + 'T12:00:00');
  const extenso = d.toLocaleDateString('pt-BR', { weekday: 'long', day: 'numeric', month: 'long' });
  return `${i === 0 ? 'Hoje' : 'Amanhã'} · ${extenso.charAt(0).toUpperCase() + extenso.slice(1)}`;
};

/** Aulas seguidas da mesma turma e componente viram um bloco só (ex.: 07:00–08:40, 2 aulas). */
export function agruparAulas(aulas = []) {
  const grupos = [];
  for (const a of aulas) {
    const ultimo = grupos[grupos.length - 1];
    if (ultimo && ultimo.turma === a.turma && ultimo.disciplina === a.disciplina && ultimo.fim === a.inicio) {
      ultimo.fim = a.fim; ultimo.quantidade++;
    } else grupos.push({ ...a, quantidade: 1 });
  }
  return grupos;
}

/** Aulas de hoje e de amanhã (horário do SGE) com o que falta registrar de cada turma. */
export function Semana({ painel, aoAbrir, aoSincronizar, sincronizando }) {
  const [agenda, setAgenda] = useState(undefined);
  useEffect(() => {
    sge.obterAgenda().then(setAgenda);
    return sge.aoAgenda(setAgenda);
  }, []);
  if (agenda === undefined) return <p className="text-tinta-suave">Lendo o horário no SGE…</p>;
  if (!agenda) return <EstadoVazio icone={CalendarClock} titulo="O horário ainda não foi lido" texto="O app lê o seu quadro de horário no SGE junto com a sincronização. Entre no SGE com o perfil Servidor e sincronize para ver as aulas de hoje e de amanhã." acao={aoSincronizar && { rotulo: sincronizando ? 'Sincronizando…' : 'Sincronizar agora', aoClicar: aoSincronizar, desativado: sincronizando }} />;
  const turmas = painel?.turmas ?? [];

  return (
    <>
    <div className="grid grid-cols-1 gap-6 xl:grid-cols-2">
      {agenda.dias.map((dia, i) => (
        <section key={dia.data} className="surgir" style={{ '--atraso': `${i * 60}ms` }}>
          <h2 className="mb-3 text-lg font-semibold">{rotuloDia(dia.data, i)}</h2>
          {dia.semAula && <p className="mb-2.5 flex items-center gap-2 rounded-2xl bg-lavanda-clara px-4 py-2.5 text-sm font-medium text-lavanda-texto"><CalendarOff size={16} aria-hidden /> {dia.semAula}: dia sem aula, sem cobrança de registro.</p>}
          {dia.aulas.length === 0 ? (
            <p className="flex items-center gap-3 rounded-2xl bg-white/60 p-5 text-tinta-suave"><CalendarOff size={20} aria-hidden /> {dia.semAula ? 'Sem aulas neste dia.' : 'Sem aulas neste dia no horário do SGE.'}</p>
          ) : (
            <ul className="space-y-2.5">
              {agruparAulas(dia.aulas).map((a) => <Aula key={`${a.inicio}|${a.turma}`} aula={a} dia={dia.data} hoje={i === 0} turma={turmas.find((t) => t.nome === a.turma && t.disciplina === a.disciplina)} aoAbrir={aoAbrir} />)}
            </ul>
          )}
        </section>
      ))}
    </div>
    <MaisAntigas turmas={turmas} aoAbrir={aoAbrir} />
    </>
  );
}

const diasAtras = (iso) => Math.max(0, Math.round((Date.now() - Date.parse(`${iso}T12:00:00`)) / 86_400_000));

/** O que está esperando há mais tempo: ajuda a decidir por onde começar quando sobra um intervalo entre as aulas. */
function MaisAntigas({ turmas, aoAbrir }) {
  const lista = turmas
    .filter((t) => t.status === 'pendente')
    .map((t) => {
      const datas = [...(t.pendentes ?? []), ...(t.modulos?.frequencia?.datas ?? []), ...(t.modulos?.atividades?.datas ?? [])].filter(Boolean).sort();
      return { t, antiga: datas[0] };
    })
    .filter((x) => x.antiga)
    .sort((a, b) => a.antiga.localeCompare(b.antiga))
    .slice(0, 6);
  if (!lista.length) return null;
  return (
    <section aria-label="Pendências mais antigas" className="mt-8">
      <h2 className="mb-3 flex items-center gap-2 text-lg font-semibold"><Hourglass size={18} aria-hidden /> Esperando há mais tempo</h2>
      <ul className="grid grid-cols-1 gap-2.5 xl:grid-cols-2">
        {lista.map(({ t, antiga }) => {
          const n = diasAtras(antiga);
          return (
            <li key={`${t.id}/${t.disciplina}`} className="vidro flex items-center gap-4 rounded-2xl p-4">
              <div className="w-24 shrink-0 text-center">
                <b className="block text-lg tabular-nums text-pendente-forte">{n}</b>
                <span className="text-xs text-tinta-suave">{n === 1 ? 'dia' : 'dias'}</span>
              </div>
              <div className="min-w-0 flex-1">
                <p className="truncate font-semibold">Turma {t.nome.split('/')[0]} <span className="font-normal text-tinta-suave">· {t.disciplina}</span></p>
                <p className="line-clamp-2 text-sm text-tinta-suave">{frasesPendencia(t.contagens, t.modulos).join(' · ')}</p>
              </div>
              <button type="button" onClick={() => aoAbrir(atalho(t, 0, t.pendentes ?? []))}
                className="flex shrink-0 items-center gap-1 rounded-full bg-lavanda-clara px-3 py-1.5 text-xs font-semibold text-lavanda-texto transition hover:bg-lavanda-solido hover:text-[#fff]">
                Abrir no SGE <ArrowUpRight size={14} aria-hidden />
              </button>
            </li>
          );
        })}
      </ul>
    </section>
  );
}

function Aula({ aula, dia, hoje, turma, aoAbrir }) {
  const falta = [];
  if (turma && turma.status !== 'erro') {
    if (hoje && turma.pendentes?.includes(dia)) falta.push({ texto: 'Conteúdo de hoje', forte: true });
    if (hoje && turma.modulos?.frequencia?.datas?.includes(dia)) falta.push({ texto: 'Chamada de hoje', forte: true });
    for (const texto of frasesPendencia(turma.contagens, turma.modulos)) falta.push({ texto });
  }
  const modulo = turma?.modulos?.frequencia?.datas?.includes(dia) && hoje ? 1 : 0;
  return (
    <li className="vidro flex items-center gap-4 rounded-2xl p-4">
      <div className="w-24 shrink-0 text-center">
        <b className="block text-lg tabular-nums">{aula.inicio}</b>
        <span className="text-xs text-tinta-suave tabular-nums">até {aula.fim}</span>
        {aula.quantidade > 1 && <span className="block text-xs font-medium text-tinta-suave">{aula.quantidade} aulas</span>}
      </div>
      <div className="min-w-0 flex-1">
        <p className="truncate font-semibold">Turma {aula.turma} <span className="font-normal text-tinta-suave">· {aula.disciplina}</span></p>
        {!turma ? <p className="text-sm text-tinta-suave">Turma não lida na última sincronização.</p>
          : turma.status === 'erro' ? <p className="text-sm text-alerta-texto">Não foi possível ler esta turma.</p>
          : falta.length === 0 ? <p className="flex items-center gap-1.5 text-sm text-emdia-texto"><CheckCircle2 size={15} aria-hidden /> Nada pendente</p>
          : <div className="mt-1 flex flex-wrap gap-1.5">{falta.map((f) => <span key={f.texto} className={`rounded-full px-2.5 py-0.5 text-xs font-medium ${f.forte ? 'bg-pendente-forte text-[#fff]' : 'bg-rose-50 text-pendente-forte'}`}>{f.texto}</span>)}</div>}
      </div>
      {turma && (
        <button type="button" onClick={() => aoAbrir(atalho(turma, modulo, modulo === 0 ? turma.pendentes ?? [] : []))}
          className="flex shrink-0 items-center gap-1 rounded-full bg-lavanda-clara px-3 py-1.5 text-xs font-semibold text-lavanda-texto transition hover:bg-lavanda-solido hover:text-[#fff]">
          Abrir no SGE <ArrowUpRight size={14} aria-hidden />
        </button>
      )}
    </li>
  );
}
