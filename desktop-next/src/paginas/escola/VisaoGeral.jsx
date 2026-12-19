import { useMemo } from 'react';
import { TrendingDown, TrendingUp, ChevronRight } from 'lucide-react';
import { referenciaSemanal, diferencas } from '../../lib/comparacao.mjs';
import { porProfessor, porTurma, porComponente } from '../../../electron/escolaVisao.mjs';
import { Indicador, Variacao, comDesde, plural } from './comuns';

/* ---------- Visão geral ---------- */
function VisaoGeral({ e, aoIr }) {
  const { visao, historico, periodo } = e;
  const total = visao.professores.reduce((s, p) => s + p.total, 0);
  const prof = porProfessor(visao); const turmas = porTurma(visao); const comps = porComponente(visao);
  const semana = useMemo(() => {
    if (e.escolhido !== 'bimestre' && periodo !== String(visao.bimestre?.numero)) return null;
    const ref = referenciaSemanal(historico.filter((h) => h.em !== visao.atualizadoEm));
    if (!ref) return null;
    const atual = Object.fromEntries(visao.professores.filter((p) => p.id).map((p) => [p.nome, p.total]));
    return { ref, ...diferencas(atual, ref.porProfessor) };
  }, [visao, historico, periodo, e.escolhido]);

  return (
    <>
      {/* Faixa única de números, como na Home do professor. */}
      <div className="surgir vidro faixa-numeros grid grid-cols-2 overflow-hidden rounded-3xl xl:grid-cols-4">
        <Indicador emFaixa valor={total} rotulo={periodo === 'ano' ? 'pendências no ano letivo' : `pendências no ${periodo}º bimestre`} cor="text-pendente" />
        <Indicador emFaixa valor={`${prof.filter((p) => p.id).length}/${visao.totalProfessores}`} rotulo="professores com pendência" />
        <Indicador emFaixa valor={`${turmas.length}/${visao.turmas.length}`} rotulo="turmas com pendência" />
        <Indicador emFaixa valor={comps.length} rotulo="componentes com pendência" />
      </div>

      {semana && (
        <section className="surgir vidro mt-5 rounded-3xl p-5">
          <h2 className="text-[15px] font-semibold">Desde a semana passada <span className="font-normal text-tinta-suave">· comparado com {new Date(semana.ref.em).toLocaleDateString('pt-BR', { day: '2-digit', month: '2-digit' })}</span></h2>
          <p className="mt-1 text-sm text-tinta-suave">Total de {semana.totalAntes} para <b className="text-tinta">{semana.totalAgora}</b> pendências.</p>
          <div className="mt-3 grid gap-4 md:grid-cols-2">
            <Variacao icone={TrendingDown} cor="text-emdia-texto" titulo="Melhoraram" vazio="Ninguém reduziu as pendências." itens={semana.melhoraram} />
            <Variacao icone={TrendingUp} cor="text-pendente" titulo="Pioraram" vazio="Ninguém piorou." itens={semana.pioraram} />
          </div>
        </section>
      )}

      <div className="mt-6 grid gap-5 xl:grid-cols-2">
        <Ranking titulo="Professores com mais pendências" itens={prof.filter((p) => p.id).slice(0, 6)} aoAbrir={(g) => aoIr('professor', g.chave)} detalhe={(g) => plural(g.turmas.length, 'turma', 'turmas')} />
        <Ranking titulo="Turmas com mais pendências" itens={turmas.slice(0, 6)} aoAbrir={(g) => aoIr('turma', g.chave)} detalhe={(g) => plural(g.componentes.length, 'componente', 'componentes')} />
      </div>
      {visao.semPendencia?.length > 0 && <p className="mt-6 text-sm text-tinta-suave"><b className="text-emdia-texto">Em dia:</b> {comDesde(visao).join(', ')}.</p>}
    </>
  );
}

function Ranking({ titulo, itens, aoAbrir, detalhe }) {
  const max = Math.max(1, ...itens.map((i) => i.total));
  return (
    <section className="surgir vidro rounded-3xl p-5">
      <h2 className="mb-3 text-[15px] font-semibold">{titulo}</h2>
      {itens.length === 0 ? <p className="text-sm text-tinta-suave">Nenhuma pendência.</p> : (
        <ul className="space-y-1">
          {itens.map((g) => (
            <li key={g.chave}>
              <button type="button" onClick={() => aoAbrir(g)} className="group flex w-full items-center gap-3 rounded-xl px-2 py-2 text-left transition-all duration-200 ease-(--ease-mola) hover:bg-white/70 active:scale-[0.99]">
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-sm font-medium">{g.rotulo}</span>
                  <span className="mt-1 block h-1.5 overflow-hidden rounded-full bg-tinta/[0.07]"><span className="block h-full rounded-full bg-lavanda-solido transition-[width] duration-500 ease-(--ease-mola)" style={{ width: `${(g.total / max) * 100}%` }} /></span>
                </span>
                <span className="w-28 shrink-0 text-right text-xs text-tinta-suave"><b className="text-sm tabular-nums text-pendente-forte">{g.total}</b> · {detalhe(g)}</span>
                <ChevronRight size={16} className="shrink-0 text-tinta-suave/60 transition-transform duration-200 ease-(--ease-mola) group-hover:translate-x-1 group-hover:text-lavanda-texto" aria-hidden />
              </button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export { VisaoGeral };
