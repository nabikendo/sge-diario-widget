import { useMemo, useState } from 'react';
import { FileText, FileSpreadsheet, Files, Trash2 } from 'lucide-react';
import { sge } from '../../lib/sge';
import GraficoBarras from '../../components/GraficoBarras';
import { brData } from './comuns';

/* ---------- Histórico e relatórios da escola ---------- */
function HistoricoEscola({ e }) {
  const lista = e.historico;
  const porDia = useMemo(() => { const m = new Map(); for (const h of lista) m.set(h.em.slice(0, 10), h); return [...m.entries()].slice(-30); }, [lista]);
  if (!lista.length) return <p className="rounded-2xl bg-white/60 p-6 text-center text-tinta-suave">O histórico da escola começa a ser registrado a cada leitura. Volte depois de algumas leituras.</p>;
  return (
    <>
      <div data-nao-imprimir className="mb-3 flex justify-end">
        <button type="button" onClick={e.zerarHistorico} className="flex items-center gap-2 rounded-lg px-3 py-1.5 text-sm font-medium text-pendente-forte ring-1 ring-rose-200 transition hover:bg-rose-50"><Trash2 size={16} /> Zerar histórico</button>
      </div>
      <section className="surgir vidro rounded-3xl p-6">
        <div className="flex items-baseline justify-between"><h2 className="text-[15px] font-semibold">Pendências da escola no bimestre</h2><span className="text-xs text-tinta-suave">última leitura de cada dia</span></div>
        <GraficoBarras descricao="Gráfico de pendências da escola por dia" dados={porDia.map(([dia, h]) => ({ rotulo: brData(dia), valor: h.total, titulo: `${brData(dia)}: ${h.total}` }))} />
      </section>
      <div className="mt-5 overflow-hidden rounded-3xl bg-white/60">
        <table className="w-full text-sm">
          <thead className="text-left text-xs tracking-wide text-tinta-suave uppercase"><tr><th className="px-5 py-3">Quando</th><th className="px-3 py-3 text-right">Pendências</th><th className="px-5 py-3 text-right">Professores com pendência</th></tr></thead>
          <tbody>{[...lista].reverse().slice(0, 40).map((h) => (
            <tr key={h.em} className="border-t border-white"><td className="px-5 py-2.5">{new Date(h.em).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' })}</td>
              <td className="px-3 py-2.5 text-right font-semibold tabular-nums">{h.total}</td><td className="px-5 py-2.5 text-right tabular-nums">{Object.keys(h.porProfessor ?? {}).length}</td></tr>))}</tbody>
        </table>
      </div>
    </>
  );
}

function RelatoriosEscola({ e }) {
  const [aviso, setAviso] = useState(null);
  const salvar = async (formato) => {
    setAviso(null);
    const r = await sge.salvarRelatorio(formato, { periodo: e.periodo });
    if (r?.ok) setAviso({ ok: true, texto: r.total ? `${r.total} PDFs salvos em ${r.caminho}` : `Relatório salvo em ${r.caminho}` }); else if (r?.mensagem) setAviso({ ok: false, texto: r.mensagem });
  };
  const Opcao = ({ icone: Icone, titulo, texto, formato }) => (
    <button type="button" onClick={() => salvar(formato)} className="surgir vidro flex items-start gap-4 rounded-3xl p-6 text-left transition hover:-translate-y-0.5 hover:bg-white/75">
      <span className="rounded-2xl bg-lavanda-clara p-3 text-lavanda-texto"><Icone size={26} /></span>
      <span><b className="block text-lg">{titulo}</b><span className="text-sm text-tinta-suave">{texto}</span></span>
    </button>
  );
  return (
    <>
      <p className="mb-5 text-tinta-suave">Pendências da escola por professor, turma e componente, no período escolhido acima ({e.periodo === 'ano' ? 'ano letivo' : `${e.periodo}º bimestre`}).</p>
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <Opcao icone={FileText} titulo="PDF por professor" texto="Uma página para cada professor, com Conteúdo, Chamada, Plano de aula, Plano de curso e PEI por turma. Para imprimir e entregar." formato="coord-prof-pdf" />
        <Opcao icone={Files} titulo="Um PDF para cada professor" texto="Cria uma pasta com um arquivo por professor, pronto para enviar a cada um pelo WhatsApp ou e-mail." formato="coord-prof-pasta" />
        <Opcao icone={FileText} titulo="PDF geral (lista)" texto="Lista única da escola, para a reunião pedagógica." formato="coord-pdf" />
        <Opcao icone={FileSpreadsheet} titulo="Exportar planilha" texto="Arquivo CSV que abre no Excel ou no Google Planilhas." formato="coord-csv" />
      </div>
      {aviso && <p role="status" className={`mt-4 rounded-2xl px-4 py-3 text-sm ${aviso.ok ? 'bg-emerald-50 text-emerald-900' : 'bg-rose-50 text-rose-900'}`}>{aviso.texto}</p>}
      <PreviaRelatorio visao={e.visao} />
    </>
  );
}

/** Prévia do que sai nos relatórios: uma linha por professor com o que falta, no período escolhido. */
function PreviaRelatorio({ visao }) {
  const profs = (visao?.professores ?? []).filter((p) => p.id);
  if (!profs.length) return null;
  const colunas = [['dias', 'Conteúdo'], ['atividades', 'Sem descrição'], ['chamadas', 'Chamada'], ['planos', 'Planos']];
  return (
    <section aria-label="Prévia do relatório" className="vidro mt-6 overflow-hidden rounded-3xl">
      <table className="w-full text-left text-sm">
        <caption className="px-5 pt-4 pb-2 text-left text-[15px] font-semibold">Prévia · {profs.length} {profs.length === 1 ? 'professor' : 'professores'} com pendência</caption>
        <thead className="text-xs text-tinta-suave"><tr><th className="px-5 py-2 font-medium">Professor</th>{colunas.map(([, r]) => <th key={r} className="py-2 text-right font-medium">{r}</th>)}<th className="py-2 pr-5 text-right font-medium">Total</th></tr></thead>
        <tbody>
          {profs.map((p) => (
            <tr key={p.id} className="border-t border-tinta/[0.06]">
              <td className="px-5 py-2.5 font-medium">{p.nome}</td>
              {colunas.map(([k]) => <td key={k} className="py-2.5 text-right tabular-nums text-tinta-suave">{p[k] || '—'}</td>)}
              <td className="py-2.5 pr-5 text-right font-semibold tabular-nums text-pendente-forte">{p.total}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {visao.semPendencia?.length > 0 && <p className="border-t border-tinta/[0.06] px-5 py-3 text-sm text-tinta-suave"><b className="text-emdia-texto">Em dia:</b> {visao.semPendencia.join(', ')}.</p>}
    </section>
  );
}

export { HistoricoEscola, RelatoriosEscola };
