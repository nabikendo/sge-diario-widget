import { useEffect, useMemo, useState } from 'react';
import { X, Copy, Check } from 'lucide-react';
import Painel from '../../components/Painel';
import { mensagensEmLote } from '../../lib/mensagens.mjs';

/* ---------- Mensagens de cobrança ---------- */
function Cobranca({ professores, aoFechar }) {
  const [prazo, setPrazo] = useState('até sexta-feira');
  // A assinatura fica guardada neste computador para as próximas vezes.
  const [coordenador, setCoordenador] = useState(() => { try { return localStorage.getItem('sgeAssinatura') ?? ''; } catch { return ''; } });
  useEffect(() => { try { localStorage.setItem('sgeAssinatura', coordenador); } catch { /* */ } }, [coordenador]);
  const [copiado, setCopiado] = useState(null);
  const mensagens = useMemo(() => mensagensEmLote(professores, { prazo, coordenador }), [professores, prazo, coordenador]);
  const copiar = async (chave, texto) => { await navigator.clipboard.writeText(texto); setCopiado(chave); setTimeout(() => setCopiado((c) => (c === chave ? null : c)), 1800); };
  return (
    <Painel rotulo="Mensagens de cobrança" lado="centro" aoFechar={aoFechar} className="w-[min(760px,100%)]">
      <>
        <div className="flex items-start justify-between gap-3">
          <div><h2 className="text-xl font-semibold">Mensagens de cobrança</h2><p className="text-sm text-tinta-suave">Uma por professor, no período escolhido, pronta para colar no WhatsApp. O app não envia nada.</p></div>
          <button type="button" onClick={aoFechar} aria-label="Fechar" className="rounded-full p-2 text-tinta-suave hover:bg-tinta/5"><X size={20} /></button>
        </div>
        <div className="mt-4 grid gap-3 sm:grid-cols-2">
          <label className="text-sm text-tinta-suave">Prazo<input value={prazo} onChange={(ev) => setPrazo(ev.target.value)} placeholder="até sexta-feira" className="mt-1 w-full rounded-xl bg-white/80 px-3 py-2 text-tinta ring-1 ring-white outline-none focus:ring-lavanda/40" /></label>
          <label className="text-sm text-tinta-suave">Assinatura (opcional)<input value={coordenador} onChange={(ev) => setCoordenador(ev.target.value)} placeholder="Coordenação pedagógica" className="mt-1 w-full rounded-xl bg-white/80 px-3 py-2 text-tinta ring-1 ring-white outline-none focus:ring-lavanda/40" /></label>
        </div>
        <div className="mt-4 min-h-0 flex-1 space-y-3 overflow-y-auto pr-1">
          {mensagens.length === 0 && <p className="rounded-2xl bg-white/60 p-5 text-center text-tinta-suave">Nenhum professor identificado com pendência.</p>}
          {mensagens.map((m) => (
            <article key={m.professor} className="rounded-2xl bg-white/70 p-4">
              <div className="mb-2 flex items-center justify-between gap-3"><b>{m.professor}</b>
                <button type="button" onClick={() => copiar(m.professor, m.texto)} className="flex items-center gap-1.5 rounded-full bg-lavanda-clara px-3 py-1.5 text-xs font-semibold text-lavanda-texto hover:bg-lavanda-solido hover:text-[#fff]">
                  {copiado === m.professor ? <><Check size={14} aria-hidden /> Copiado</> : <><Copy size={14} aria-hidden /> Copiar</>}</button></div>
              <pre className="font-sans text-sm whitespace-pre-wrap text-tinta">{m.texto}</pre>
            </article>
          ))}
        </div>
        {mensagens.length > 1 && (
          <button type="button" onClick={() => copiar('todas', mensagens.map((m) => `*${m.professor}*\n${m.texto}`).join('\n\n———\n\n'))} className="mt-4 flex h-11 items-center justify-center gap-2 rounded-full bg-tinta text-sm font-semibold text-white hover:opacity-90">
            {copiado === 'todas' ? <><Check size={18} aria-hidden /> Copiado</> : <><Copy size={18} aria-hidden /> Copiar todas</>}</button>
        )}
      </>
    </Painel>
  );
}

export { Cobranca };
