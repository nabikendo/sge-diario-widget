import { X, ArrowUpRight, CheckCircle2, AlertTriangle } from 'lucide-react';
import Painel from './Painel';
import { MaisDoSge } from '../paginas/Complementos';
import { diaSemana, diaMes, MODULOS, atalho } from '../lib/sge';

/**
 * Painel lateral da turma: cada módulo do diário com o que falta e um botão que abre
 * o SGE dentro do app, já na tela certa. Fecha com Esc ou clicando fora.
 */
export default function DetalheTurma({ turma, aoFechar, aoAbrirSge }) {
  if (!turma) return null;
  const pct = Math.round((turma.progresso ?? 0) * 100);
  const modulos = turma.modulos ?? { conteudo: { pendentes: turma.pendentes ?? [], registradas: turma.registradas, erro: turma.status === 'erro' ? turma.erro : undefined } };

  return (
    <Painel rotulo={`Turma ${turma.nome}`} aoFechar={aoFechar} className="w-[min(480px,94vw)]">
      <>
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <p className="text-sm text-tinta-suave">{turma.disciplina}</p>
            <h2 className="text-2xl font-semibold tracking-tight break-words">Turma {turma.nome}</h2>
            <p className="text-xs text-tinta-suave">{turma.escola}</p>
          </div>
          <button type="button" onClick={aoFechar} aria-label="Fechar" className="rounded-full p-2 text-tinta-suave hover:bg-tinta/5"><X size={20} /></button>
        </div>

        <div className="mt-5 grid grid-cols-3 gap-2 text-center">
          <Numero valor={turma.registradas ?? 0} rotulo="com conteúdo" />
          <Numero valor={turma.totalPendencias ?? turma.pendentes?.length ?? 0} rotulo="pendências" cor={(turma.totalPendencias ?? turma.pendentes?.length) ? 'text-pendente' : undefined} />
          <Numero valor={turma.status === 'erro' ? '—' : `${pct}%`} rotulo="conteúdo em dia" />
        </div>

        <div className="mt-5 min-h-0 flex-1 space-y-3 overflow-y-auto pr-1">
          {MODULOS.map((m) => {
            const dado = modulos[m.chave];
            if (!dado || dado.indisponivel) return null;
            return <Modulo key={m.chave} def={m} dado={dado} aoAbrir={(datas) => aoAbrirSge(atalho(turma, m.modulo, datas))} />;
          })}
          <MaisDoSge c={modulos.complementos} />
        </div>

        <button type="button" onClick={() => aoAbrirSge(atalho(turma, 0, turma.pendentes ?? []))}
          className="mt-4 flex h-11 items-center justify-center gap-2 rounded-full bg-tinta text-sm font-semibold text-white transition hover:opacity-90 active:scale-[0.98]">
          <ArrowUpRight size={18} /> Fazer o diário desta turma no SGE
        </button>
      </>
    </Painel>
  );
}

function Modulo({ def, dado, aoAbrir }) {
  const datas = def.chave === 'conteudo' ? dado.pendentes ?? [] : def.chave === 'frequencia' || def.chave === 'atividades' ? dado.datas ?? [] : null;
  const n = dado.erro ? null : datas ? datas.length : dado.pendentes ?? 0;
  return (
    <section className="rounded-2xl bg-white/70 p-4">
      <div className="flex items-center justify-between gap-3">
        <h3 className="flex items-center gap-2 font-semibold">
          {dado.erro ? <AlertTriangle size={17} className="text-alerta-texto" /> : n > 0 ? <span className="size-2 rounded-full bg-pendente" /> : <CheckCircle2 size={17} className="text-emdia-texto" />}
          {def.rotulo}
        </h3>
        {def.ajuda && <span className="sr-only">{def.ajuda}</span>}
        <button type="button" onClick={() => aoAbrir(datas ?? [])}
          className="flex items-center gap-1 rounded-full bg-lavanda-clara px-3 py-1.5 text-xs font-semibold text-lavanda-texto transition hover:bg-lavanda-solido hover:text-[#fff]">
          Abrir no SGE <ArrowUpRight size={14} />
        </button>
      </div>
      <div className="mt-2 text-sm text-tinta-suave">
        {dado.erro ? <p className="text-alerta-texto">{dado.erro}</p>
          : datas ? (n === 0 ? <p>{dado.anoTodo ? 'Nada pendente no ano.' : 'Nada pendente no bimestre.'}</p> : (
            <div className="flex flex-wrap gap-1.5">
              {[...datas].reverse().slice(0, 12).map((d) => (
                <button key={d} type="button" onClick={() => aoAbrir([d])} title={`${diaSemana(d)} · abrir este dia no SGE`}
                  className="rounded-full bg-rose-50 px-2 py-0.5 text-xs font-medium text-pendente-forte capitalize transition hover:bg-pendente-forte hover:text-[#fff]">{diaMes(d)}</button>
              ))}
              {datas.length > 12 && <span className="text-xs">+{datas.length - 12}</span>}
            </div>
          ))
          : (
            <p>
              <b className={n ? 'text-pendente' : 'text-tinta'}>{n}</b> {n === 1 ? def.unidade[0] : def.unidade[1]}
              {dado.ausentes ? ` (${dado.ausentes} a criar)` : ''} · {dado.aguardando ?? 0} aguardando avaliação · {dado.aprovados ?? 0} aprovados
              {dado.parcial && <span className="block text-xs text-alerta-texto">Alguns períodos não tinham datas reconhecíveis e não foram contados.</span>}
              {dado.coberturaErro && <span className="block text-xs text-alerta-texto">Cobertura não verificada: {dado.coberturaErro}</span>}
            </p>
          )}
        {def.chave === 'planoAula' && <HabilidadesForaDoPlano h={dado.habilidades} />}
      </div>
    </section>
  );
}

/** Aviso (fora do total): conteúdos do bimestre com habilidade que não está no plano de aula do mesmo período. */
function HabilidadesForaDoPlano({ h }) {
  if (!h) return null;
  if (h.erro) return <p className="mt-2 text-xs text-alerta-texto">Habilidades não conferidas: {h.erro}</p>;
  if (!h.fora?.length) return h.conferidos ? <p className="mt-2 text-xs text-emdia-texto">Habilidades dos conteúdos batem com o plano ({h.conferidos} {h.conferidos === 1 ? 'aula conferida' : 'aulas conferidas'}).</p> : null;
  return (
    <div className="mt-3 rounded-xl bg-amber-50 p-3 ring-1 ring-amber-200">
      <p className="text-xs font-semibold text-alerta-texto">Habilidade fora do plano · {h.fora.length} de {h.conferidos} {h.conferidos === 1 ? 'aula' : 'aulas'}</p>
      <ul className="mt-1.5 space-y-0.5 text-xs text-amber-900">
        {h.fora.slice(-8).reverse().map((f) => <li key={f.data}><b className="tabular-nums">{diaMes(f.data)}</b> {f.codigos.join(', ')}</li>)}
      </ul>
      {h.fora.length > 8 && <p className="mt-1 text-xs text-tinta-suave">e mais {h.fora.length - 8}</p>}
      <p className="mt-1.5 text-xs text-tinta-suave">Aviso para conferir: não entra no total de pendências.</p>
    </div>
  );
}

function Numero({ valor, rotulo, cor = 'text-tinta' }) {
  return (
    <div className="rounded-2xl bg-white/70 px-2 py-3">
      <b className={`block text-2xl tabular-nums ${cor}`}>{valor}</b>
      <span className="text-xs text-tinta-suave">{rotulo}</span>
    </div>
  );
}
