import { useEffect, useRef, useState, useSyncExternalStore } from 'react';
import { GlassTabs } from './liquid-glass/glass-tabs';
import { GlassInput } from './liquid-glass/glass-input';
import { GlassButton } from './liquid-glass/glass-button';

/**
 * Liquid Glass (WebGL2) só na camada que flutua sobre o conteúdo: a barra de bimestres e a busca.
 * Quem pede menos transparência, mais contraste ou cores forçadas no sistema recebe os controles sólidos de antes;
 * sem WebGL2, a própria biblioteca mostra um vidro fosco simples. Menos movimento é tratado pela biblioteca.
 */
const CONSULTA = '(prefers-reduced-transparency: reduce), (prefers-contrast: more), (forced-colors: active)';
const temWebgl2 = (() => {
  try { return typeof document !== 'undefined' && !!document.createElement('canvas').getContext('webgl2'); } catch { return false; }
})();
const assinar = (mudou) => {
  const q = matchMedia(CONSULTA);
  q.addEventListener('change', mudou);
  return () => q.removeEventListener('change', mudou);
};
export function useVidroLiquido() {
  const solido = useSyncExternalStore(assinar, () => matchMedia(CONSULTA).matches, () => true);
  return temWebgl2 && !solido;
}

/**
 * Período em segmentos (1º a 4º bimestre, Ano letivo): a seleção desliza como uma lente de vidro.
 * `opcoes`: [{ valor, rotulo, atual?, titulo? }]. Sem vidro, pílulas sólidas.
 */
export function SegmentosPeriodo({ opcoes, valor, aoEscolher, desativado = false, rotulo = 'Período' }) {
  const vidro = useVidroLiquido();
  const marca = (o) => o.atual && <span className="ml-1.5 inline-block size-1.5 rounded-full bg-emdia align-middle" aria-label="bimestre atual" />;
  if (vidro) {
    return (
      <GlassTabs aria-label={rotulo} size="lg" value={valor}
        onValueChange={(v) => { if (!desativado) aoEscolher(v); }}
        highlightClassName="bg-white dark:bg-neutral-700"
        className={desativado ? 'opacity-60' : ''}
        options={opcoes.map((o) => ({ value: o.valor, label: <span title={o.titulo}>{o.rotulo}{marca(o)}</span>, 'aria-label': o.atual ? `${o.rotulo}, atual` : o.rotulo }))} />
    );
  }
  return (
    <div className="flex flex-wrap items-center gap-2" role="group" aria-label={rotulo}>
      {opcoes.map((o) => {
        const sel = o.valor === valor;
        return (
          <button key={o.valor} type="button" disabled={desativado} onClick={() => aoEscolher(o.valor)} aria-pressed={sel} title={o.titulo}
            className={`rounded-full px-4 py-2 text-sm font-medium transition-all duration-200 ease-(--ease-mola) active:scale-[0.96] disabled:opacity-60 ${sel ? 'bg-tinta text-white shadow-sm' : 'bg-white/70 text-tinta-suave ring-1 ring-white hover:bg-white'}`}>
            {o.rotulo}{marca(o)}
          </button>
        );
      })}
    </div>
  );
}

/** Campo de busca: vidro líquido (com botão de limpar que se desprende como gota) ou o campo sólido de antes. */
export function CampoBusca({ valor, aoMudar, refCampo, dica, icone, atalho }) {
  const vidro = useVidroLiquido();
  if (vidro) {
    return (
      <GlassInput size="lg" className="w-full" optics={{ shadow: 0.55, shadowSoftness: 3 }} value={valor} onValueChange={(v) => aoMudar(v)} ref={refCampo}
        placeholder={dica} aria-label={dica} clearLabel="Limpar busca" start={icone}
        end={atalho && !valor ? <kbd className="hidden rounded-md bg-tinta/5 px-1.5 py-0.5 text-xs xl:inline">{atalho}</kbd> : null} />
    );
  }
  return (
    <label className="vidro-real flex h-12 items-center gap-3 rounded-full px-5 text-tinta-suave transition-all duration-200 ease-(--ease-mola) focus-within:ring-2 focus-within:ring-lavanda/40">
      {icone}
      <input ref={refCampo} value={valor} onChange={(e) => aoMudar(e.target.value)} placeholder={dica} aria-label={dica}
        className="w-full bg-transparent text-[15px] text-tinta outline-none placeholder:text-tinta-suave" />
      {atalho && <kbd className="hidden rounded-md bg-tinta/5 px-1.5 py-0.5 text-xs xl:inline">{atalho}</kbd>}
    </label>
  );
}

/**
 * Botão do topo: vidro líquido (incha sob o cursor, cresce ao apertar). `material="tinted"` pinta o vidro com a cor
 * do próprio botão (classe bg-*). Sem vidro, o botão sólido de antes (`classeSolida`).
 */
export function BotaoVidro({ material = 'clear', className = '', classeSolida = '', icone = null, children, ...resto }) {
  const vidro = useVidroLiquido();
  if (vidro) {
    return (
      <GlassButton size="lg" material={material} icon={icone} pull={false} className={className} {...resto}>
        {children}
      </GlassButton>
    );
  }
  return <button type="button" className={classeSolida} {...resto}>{icone}{children}</button>;
}

/**
 * Lente de vidro que acompanha o cursor (e o foco do teclado) sobre as opções de um menu: desliza até o item sob o
 * mouse e some quando ele sai. Os itens marcam-se com `data-lente`. Só CSS (desfoque e brilho), sem WebGL; com menos
 * movimento ela pula sem deslizar, e com menos transparência vira um fundo sólido discreto.
 */
export function useLenteCursor() {
  const [alvo, setAlvo] = useState(null); // { x, y, w, h } relativo ao contêiner
  const ref = useRef(null);
  useEffect(() => {
    const caixa = ref.current;
    if (!caixa) return undefined;
    const medir = (el) => {
      const a = caixa.getBoundingClientRect(); const b = el.getBoundingClientRect();
      const novo = { x: b.left - a.left + caixa.scrollLeft, y: b.top - a.top + caixa.scrollTop, w: b.width, h: b.height };
      // Só redesenha se a lente mudou de lugar (evita render a cada movimento do mouse sobre a mesma opção).
      setAlvo((v) => (v && v.x === novo.x && v.y === novo.y && v.w === novo.w && v.h === novo.h ? v : novo));
    };
    const sobre = (e) => { const el = e.target.closest?.('[data-lente]'); if (el && caixa.contains(el)) medir(el); };
    const sair = () => setAlvo((v) => (v ? null : v));
    const foco = (e) => { if (e.target.matches?.(':focus-visible') && e.target.closest?.('[data-lente]')) medir(e.target.closest('[data-lente]')); };
    caixa.addEventListener('pointerover', sobre);
    caixa.addEventListener('pointerleave', sair);
    caixa.addEventListener('focusin', foco);
    caixa.addEventListener('focusout', sair);
    return () => { caixa.removeEventListener('pointerover', sobre); caixa.removeEventListener('pointerleave', sair); caixa.removeEventListener('focusin', foco); caixa.removeEventListener('focusout', sair); };
  }, []);
  const lente = (
    <span aria-hidden className="lente-cursor" data-visivel={alvo ? '' : undefined}
      style={alvo ? { transform: `translate(${alvo.x}px, ${alvo.y}px)`, width: alvo.w, height: alvo.h } : undefined} />
  );
  return { ref, lente };
}
