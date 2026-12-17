import { useEffect, useRef, useState } from 'react';
import { CheckCircle2 } from 'lucide-react';
import { sge } from '../lib/sge';

const CHAVE = 'sgeParabens'; // 'comemorado' depois do confete; volta a 'pendente' quando aparece pendência

/** Guarda se a pessoa está com pendência, para comemorar de novo na próxima vez que zerar. */
export function marcarPendente() { try { localStorage.setItem(CHAVE, 'pendente'); } catch { /* sem armazenamento */ } }

/** Cartão "Tudo em dia" da Home. Na primeira vez que zera, solta confete por 2 s (sem som; nada com "reduzir movimento"). */
export default function Parabens({ painel, turmas }) {
  const [ligado, setLigado] = useState(true);
  const [confete, setConfete] = useState(false);
  useEffect(() => { sge.obterConfig().then((c) => setLigado(c.parabens !== false)).catch(() => {}); }, []);
  useEffect(() => {
    if (!ligado) return;
    let visto = null; try { visto = localStorage.getItem(CHAVE); } catch { /* */ }
    if (visto === 'comemorado') return;
    try { localStorage.setItem(CHAVE, 'comemorado'); } catch { /* */ }
    if (!matchMedia('(prefers-reduced-motion: reduce)').matches) setConfete(true);
  }, [ligado]);
  if (!ligado) return null;
  const n = painel?.bimestre?.numero;
  const hora = painel?.atualizadoEm ? new Date(painel.atualizadoEm).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' }) : '';
  return (
    <>
      <section role="status" className="mb-5 flex items-center gap-4 rounded-2xl bg-emerald-50 p-5 ring-1 ring-emerald-200">
        <CheckCircle2 size={34} strokeWidth={2} className="shrink-0 text-emdia-texto" aria-hidden />
        <div>
          <h2 className="text-lg font-semibold text-emerald-900">Tudo em dia{n ? ` no ${n}º bimestre` : ''}</h2>
          <p className="text-sm text-tinta-suave">
            {turmas.length} {turmas.length === 1 ? 'turma' : 'turmas'} com conteúdo, chamada e planos lançados{hora ? `. Conferido às ${hora}.` : '.'}
          </p>
        </div>
      </section>
      {confete && <Confete aoTerminar={() => setConfete(false)} />}
    </>
  );
}

const CORES = ['#6b54ee', '#4cc38f', '#f2b84b', '#f2827a', '#58a6ff'];

function Confete({ aoTerminar }) {
  const ref = useRef(null);
  useEffect(() => {
    const tela = ref.current; const ctx = tela.getContext('2d');
    const dpr = window.devicePixelRatio || 1;
    tela.width = innerWidth * dpr; tela.height = innerHeight * dpr; ctx.scale(dpr, dpr);
    const pedacos = Array.from({ length: 140 }, () => ({
      x: innerWidth * (0.2 + Math.random() * 0.6), y: innerHeight * 0.32,
      vx: (Math.random() - 0.5) * 11, vy: -6 - Math.random() * 9, g: 0.32 + Math.random() * 0.1,
      r: Math.random() * Math.PI, vr: (Math.random() - 0.5) * 0.3, w: 6 + Math.random() * 5, h: 3 + Math.random() * 4,
      cor: CORES[Math.floor(Math.random() * CORES.length)],
    }));
    const inicio = performance.now(); let quadro;
    const desenhar = (t) => {
      const passou = t - inicio;
      ctx.clearRect(0, 0, innerWidth, innerHeight);
      ctx.globalAlpha = passou > 1600 ? Math.max(0, 1 - (passou - 1600) / 600) : 1;
      for (const p of pedacos) {
        p.vy += p.g; p.vx *= 0.99; p.x += p.vx; p.y += p.vy; p.r += p.vr;
        ctx.save(); ctx.translate(p.x, p.y); ctx.rotate(p.r); ctx.fillStyle = p.cor; ctx.fillRect(-p.w / 2, -p.h / 2, p.w, p.h); ctx.restore();
      }
      if (passou < 2200) quadro = requestAnimationFrame(desenhar); else aoTerminar();
    };
    quadro = requestAnimationFrame(desenhar);
    return () => cancelAnimationFrame(quadro);
  }, [aoTerminar]);
  return <canvas ref={ref} aria-hidden className="pointer-events-none fixed inset-0 z-50 h-full w-full" />;
}
