import { useEffect, useState } from 'react';
import { Copy, Check, ExternalLink, Megaphone, Paperclip } from 'lucide-react';
import EstadoVazio from '../components/EstadoVazio';
import { tempoRelativo } from '../lib/sge';

const ROTULOS = { PUBLICACAO: 'Publicação', AUTOMATICO: 'Aviso automático' };

/** Professor: recados do Mural Informativo do SGE. Abrir a tela marca todos como lidos neste computador (nada muda no SGE). */
export function Mural({ mural, aoLer, aoAbrirSge, aoSincronizar, sincronizando }) {
  const [novos, setNovos] = useState(() => new Set()); // os que eram novos quando a tela abriu continuam marcados nesta visita
  const [copiado, setCopiado] = useState(false);
  const recados = mural?.recados ?? [];
  useEffect(() => {
    const lidos = new Set(mural?.lidos ?? []);
    const ids = (mural?.recados ?? []).map((r) => r.id).filter((id) => !lidos.has(id));
    if (!ids.length) return;
    setNovos((antes) => new Set([...antes, ...ids]));
    aoLer?.();
  }, [mural, aoLer]);

  if (!mural?.atualizadoEm && !mural?.erro) return <EstadoVazio icone={Megaphone} titulo="O Mural ainda não foi lido" texto="Os recados do Mural Informativo do SGE vêm junto com a sincronização do perfil Servidor." acao={aoSincronizar && { rotulo: sincronizando ? 'Sincronizando…' : 'Sincronizar agora', aoClicar: aoSincronizar, desativado: sincronizando }} />;
  const copiar = async () => { await navigator.clipboard.writeText(mural.estrutura); setCopiado(true); setTimeout(() => setCopiado(false), 2500); };
  return (
    <div className="mx-auto max-w-3xl space-y-4">
      <p className="text-sm text-tinta-suave">
        {mural.atualizadoEm ? `Lido do SGE ${tempoRelativo(mural.atualizadoEm)}. Mostra as publicações mais recentes.` : ''} {mural.erro && <span className="text-alerta-texto">{mural.erro}</span>}
      </p>
      {!mural.reconhecido && <p role="status" className="rounded-2xl bg-amber-100/70 px-4 py-3 text-sm text-amber-900">O app ainda não reconhece o formato do Mural. Os recados podem aparecer juntos ou incompletos: confira no SGE.</p>}
      {!recados.length && mural.reconhecido && <EstadoVazio icone={Megaphone} titulo="Nenhum recado no Mural" />}
      {recados.map((r) => (
        <article key={r.id} className="vidro rounded-3xl p-5">
          <p className="text-xs font-medium text-tinta-suave">
            {novos.has(r.id) && <b className="text-lavanda-texto">Novo · </b>}{[ROTULOS[r.origem], r.data].filter(Boolean).join(' · ')}
          </p>
          {r.titulo && <h2 className="mt-1 text-lg font-semibold">{r.titulo}</h2>}
          {r.texto && <p className="mt-2 text-sm leading-relaxed whitespace-pre-line break-words">{r.texto}</p>}
          {r.autor && <p className="mt-3 text-xs text-tinta-suave">{r.autor}</p>}
          {r.temLink && <p className="mt-2 flex items-center gap-1.5 text-xs text-tinta-suave"><Paperclip size={13} aria-hidden />Tem link ou anexo: abra no SGE para ver.</p>}
        </article>
      ))}
      <div className="flex flex-wrap items-center gap-2">
        <button type="button" onClick={aoAbrirSge} title="No SGE, o Mural fica no menu Mural Informativo"
          className="flex h-11 items-center gap-2 rounded-full bg-lavanda-solido px-5 text-sm font-semibold text-[#fff] transition hover:brightness-110 active:scale-[0.97]"><ExternalLink size={16} aria-hidden />Abrir o SGE</button>
        {mural.estrutura && <button type="button" onClick={copiar}
          className="flex h-11 items-center gap-2 rounded-full px-4 text-sm font-medium text-tinta-suave transition hover:bg-tinta/5">{copiado ? <Check size={16} aria-hidden /> : <Copy size={16} aria-hidden />}{copiado ? 'Copiado' : 'Copiar formato do Mural (sem os textos)'}</button>}
      </div>
    </div>
  );
}
