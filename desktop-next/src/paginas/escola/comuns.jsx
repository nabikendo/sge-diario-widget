import { ChevronRight } from 'lucide-react';

const brData = (iso) => iso.slice(8, 10) + '/' + iso.slice(5, 7);
const plural = (n, um, varios) => `${n} ${n === 1 ? um : varios}`;

/** Professores em dia, na ordem de quem zerou primeiro, com a data: "Beatriz Lima (desde 09/12)". */
const comDesde = (visao) => (visao.semPendencia ?? []).map((n) => (visao.emDiaDesde?.[n] ? `${n} (desde ${brData(visao.emDiaDesde[n])})` : n));

/** "Conteúdo 18 · Chamada 3 · Planos 2" somando os itens. */
function resumoPorTipo(itens) {
  const c = itens.reduce((s, i) => s + i.datas.length, 0); const f = itens.reduce((s, i) => s + (i.chamada?.length ?? 0), 0);
  const p = itens.reduce((s, i) => s + Object.values(i.planos ?? {}).reduce((a, v) => a + (v ?? 0), 0), 0);
  const a = itens.reduce((s, i) => s + (i.atividades?.length ?? 0), 0);
  return [c && `Conteúdo ${c}`, a && `Sem descrição ${a}`, f && `Chamada ${f}`, p && `Planos ${p}`].filter(Boolean).join(' · ');
}

function Grade({ children, vazio }) {
  const lista = Array.isArray(children) ? children : [children];
  if (!lista.length) return <p className="rounded-2xl bg-white/60 p-6 text-center text-tinta-suave">{vazio}</p>;
  return <div className="grid grid-cols-1 gap-4 lg:grid-cols-2 2xl:grid-cols-3">{children}</div>;
}

function EmDia({ nomes, rotulo }) {
  return <p className="mt-6 text-sm text-tinta-suave"><b className="text-emdia-texto">{rotulo}:</b> {nomes.join(', ')}.</p>;
}

/** Cartão no mesmo estilo dos cartões de turma do professor. */
function Cartao({ sobre, titulo, total, max, chips, resumo, indice, aoAbrir }) {
  return (
    <button type="button" onClick={aoAbrir} style={{ '--atraso': `${Math.min(indice, 8) * 32}ms` }}
      className="surgir vidro cartao-fluido group w-full rounded-3xl p-5 text-left focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-lavanda">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="text-[13px] font-medium text-tinta-suave">{sobre}</p>
          <h2 className="mt-0.5 text-xl leading-snug font-semibold tracking-tight break-words">{titulo}</h2>
        </div>
        <span className="shrink-0 rounded-full bg-rose-50/90 px-3 py-1 text-sm font-semibold text-pendente-forte ring-1 ring-rose-200/70"><b className="tabular-nums">{total}</b> {total === 1 ? 'pendência' : 'pendências'}</span>
      </div>
      <div className="mt-4 h-2.5 overflow-hidden rounded-full bg-tinta/[0.07]">
        <div className="h-full rounded-full bg-lavanda-solido transition-[width] duration-500 ease-(--ease-entrada)" style={{ width: `${Math.max(4, (total / max) * 100)}%` }} />
      </div>
      <div className="mt-3 flex flex-wrap gap-1.5">{chips.map((c) => <span key={c} className="rounded-full bg-lavanda-clara px-2.5 py-1 text-xs font-medium text-lavanda-texto">{c}</span>)}</div>
      <div className="mt-3 flex items-center justify-between gap-3 text-sm text-tinta-suave">
        <p className="truncate">{resumo}</p>
        <ChevronRight size={18} className="shrink-0 text-tinta-suave/60 transition-transform duration-200 group-hover:translate-x-0.5" aria-hidden />
      </div>
    </button>
  );
}

/* ---------- Peças comuns ---------- */
function Variacao({ icone: Icone, cor, titulo, itens, vazio }) {
  return (
    <div>
      <h3 className={`flex items-center gap-1.5 text-sm font-semibold ${cor}`}><Icone size={16} aria-hidden /> {titulo}</h3>
      {itens.length === 0 ? <p className="mt-1 text-sm text-tinta-suave">{vazio}</p> : (
        <ul className="mt-1 space-y-0.5 text-sm">
          {itens.slice(0, 6).map((i) => <li key={i.chave} className="flex justify-between gap-3"><span className="truncate">{i.chave}</span><span className="tabular-nums text-tinta-suave">{i.antes} → <b className={cor}>{i.agora}</b></span></li>)}
          {itens.length > 6 && <li className="text-xs text-tinta-suave">e mais {itens.length - 6}</li>}
        </ul>
      )}
    </div>
  );
}
function Passo({ n, feito, children }) {
  return (
    <li className="flex items-start gap-3 rounded-2xl bg-white/70 px-4 py-3">
      <span className={`flex size-7 shrink-0 items-center justify-center rounded-full text-sm font-bold ${feito ? 'bg-emdia text-[#fff]' : 'bg-lavanda-clara text-lavanda-texto'}`}>{feito ? '✓' : n}</span>
      <span className="pt-0.5">{children}</span>
    </li>
  );
}
function Indicador({ valor, rotulo, cor = 'text-tinta', emFaixa = false }) {
  return (<div className={emFaixa ? 'p-5' : 'surgir vidro rounded-3xl p-5'}><b className={`block text-4xl font-semibold tabular-nums ${cor}`}>{valor}</b><span className="text-sm text-tinta-suave">{rotulo}</span></div>);
}
function Numero({ valor, rotulo, cor = 'text-tinta' }) {
  return (<div className="rounded-2xl bg-white/70 px-2 py-3"><b className={`block text-2xl tabular-nums ${cor}`}>{valor}</b><span className="text-xs text-tinta-suave">{rotulo}</span></div>);
}

export { brData, plural, comDesde, resumoPorTipo, Grade, EmDia, Cartao, Variacao, Passo, Indicador, Numero };
