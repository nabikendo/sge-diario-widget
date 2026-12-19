import { useState } from 'react';
import { FileSpreadsheet, FileText } from 'lucide-react';
import { sge, diaMes, frasesPendencia } from '../lib/sge';

/* ---------- Relatórios ---------- */
export function Relatorios({ painel }) {
  const [aviso, setAviso] = useState(null);
  const salvar = async (formato) => {
    setAviso(null);
    const r = await sge.salvarRelatorio(formato, { painel });
    if (r?.ok) setAviso({ ok: true, texto: `Relatório salvo em ${r.caminho}` });
    else if (r?.mensagem) setAviso({ ok: false, texto: r.mensagem });
  };
  const Opcao = ({ icone: Icone, titulo, texto, formato }) => (
    <button type="button" onClick={() => salvar(formato)} disabled={!painel}
      className="surgir vidro group flex items-start gap-4 rounded-3xl p-6 text-left transition hover:-translate-y-0.5 hover:bg-white/75 disabled:opacity-50">
      <span className="rounded-2xl bg-lavanda-clara p-3 text-lavanda-texto"><Icone size={26} /></span>
      <span><b className="block text-lg">{titulo}</b><span className="text-sm text-tinta-suave">{texto}</span></span>
    </button>
  );
  const turmas = [...(painel?.turmas ?? [])].sort((a, b) => (b.totalPendencias ?? 0) - (a.totalPendencias ?? 0) || a.nome.localeCompare(b.nome));
  const b = painel?.bimestre;
  return (
    <>
      <p className="mb-5 text-tinta-suave">{b ? `${b.numero}º bimestre (${diaMes(b.inicio)} a ${diaMes(b.fim)})` : 'Bimestre'}: o que sai no relatório. Escolha outro bimestre acima para ver e exportar.{!painel && ' Sincronize primeiro.'}</p>
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <Opcao icone={FileText} titulo="Salvar em PDF" texto="Pronto para imprimir ou enviar à coordenação." formato="pdf" />
        <Opcao icone={FileSpreadsheet} titulo="Exportar planilha" texto="Arquivo CSV que abre no Excel ou no Google Planilhas." formato="csv" />
      </div>
      {aviso && <p role="status" className={`mt-4 rounded-2xl px-4 py-3 text-sm ${aviso.ok ? 'bg-emerald-50 text-emerald-900' : 'bg-rose-50 text-rose-900'}`}>{aviso.texto}</p>}
      {turmas.length > 0 && (
        <section aria-label="Prévia do relatório" className="vidro mt-6 overflow-hidden rounded-3xl">
          <table className="w-full text-left text-sm">
            <caption className="px-5 pt-4 pb-2 text-left text-[15px] font-semibold">Prévia · {turmas.length} {turmas.length === 1 ? 'turma' : 'turmas'}</caption>
            <thead className="text-xs text-tinta-suave"><tr><th className="px-5 py-2 font-medium">Turma</th><th className="py-2 font-medium">Componente</th><th className="py-2 font-medium">Situação</th><th className="py-2 pr-5 font-medium">O que falta</th></tr></thead>
            <tbody>
              {turmas.map((t) => {
                const falta = frasesPendencia(t.contagens, t.modulos);
                return (
                  <tr key={`${t.id}/${t.disciplina}`} className="border-t border-tinta/[0.06] align-top">
                    <td className="px-5 py-2.5 font-medium whitespace-nowrap">{t.nome.split('/')[0]}</td>
                    <td className="py-2.5 pr-3">{t.disciplina}</td>
                    <td className={`py-2.5 pr-3 whitespace-nowrap ${t.status === 'em-dia' ? 'text-emdia-texto' : t.status === 'erro' ? 'text-alerta-texto' : 'text-pendente-forte'}`}>{t.status === 'em-dia' ? 'Em dia' : t.status === 'erro' ? 'Não lida' : `${t.totalPendencias} ${t.totalPendencias === 1 ? 'pendência' : 'pendências'}`}</td>
                    <td className="py-2.5 pr-5 text-tinta-suave">{t.status === 'erro' ? (t.erro ?? '—') : falta.length ? falta.join(' · ') : '—'}{t.pendentes?.length > 0 && <span className="block text-xs">Sem conteúdo: {t.pendentes.slice(-8).map(diaMes).join(', ')}{t.pendentes.length > 8 ? '…' : ''}</span>}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </section>
      )}
    </>
  );
}
