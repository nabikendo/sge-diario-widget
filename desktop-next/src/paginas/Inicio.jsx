import { useEffect } from 'react';
import { GradeResumo } from '../components/CardsTopo';
import Parabens, { marcarPendente } from '../components/Parabens';
import ColunaHoje from '../components/ColunaHoje';
import { GradeTurmas, Titulo } from './paginasComuns';

/* ---------- Home ---------- */
export function Inicio({ painel, turmas, progresso, sincronizando, aoAbrir }) {
  const urgentes = turmas.filter((t) => t.status !== 'em-dia');
  const carregandoInicial = sincronizando && !turmas.length;
  // Parabéns só com a leitura completa do bimestre atual (não numa consulta de outro bimestre nem durante a sincronização).
  const tudoEmDia = !sincronizando && !painel?.periodo && !painel?.parcial && turmas.length > 0 && urgentes.length === 0;
  useEffect(() => { if (!sincronizando && urgentes.length && !painel?.periodo) marcarPendente(); }, [sincronizando, urgentes.length, painel?.periodo]);
  return (
    <>
      {tudoEmDia && <Parabens painel={painel} turmas={turmas} />}
      <GradeResumo painel={painel} progresso={progresso} sincronizando={sincronizando} />
      {/* Telas largas: os cartões à esquerda e, à direita, as aulas de hoje e de amanhã (em vez de deixar a metade da tela vazia). */}
      <div className="mt-5 grid gap-6 xl:grid-cols-[minmax(0,1fr)_340px]">
      <div className="min-w-0">
      <Titulo direita={carregandoInicial ? 'verificando…' : `${urgentes.length} de ${turmas.length}`}>Precisam de atenção</Titulo>
      {carregandoInicial ? (
        <div className="grid grid-cols-[repeat(auto-fill,minmax(220px,1fr))] gap-3">
          {Array.from({ length: 4 }, (_, i) => (
            <div key={i} className="vidro rounded-2xl p-4 space-y-2.5">
              <div className="esqueleto h-3 w-24 rounded-full" />
              <div className="esqueleto h-7 w-20 rounded-xl" />
              <div className="esqueleto h-3 w-32 rounded-full" />
              <div className="pt-2"><div className="esqueleto h-4 w-28 rounded-full" /></div>
            </div>
          ))}
        </div>
      ) : (
        <GradeTurmas turmas={urgentes} aoAbrir={aoAbrir} vazio="Todas as turmas estão em dia." />
      )}
      </div>
      <div className="xl:pt-9"><ColunaHoje painel={painel} aoAbrir={aoAbrir} /></div>
      </div>
    </>
  );
}
