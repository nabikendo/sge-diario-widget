import { Loader2 } from 'lucide-react';
import { SegmentosPeriodo } from './VidroLiquido';

/** 1º a 4º bimestre para o professor. O atual vem marcado; os outros são lidos do SGE só para consulta. */
export default function SeletorBimestre({ atual, escolhido, lendo, aoEscolher }) {
  return (
    <div className="mb-5">
      <div className="flex flex-wrap items-center gap-2">
        <SegmentosPeriodo rotulo="Bimestre" valor={String(escolhido)} desativado={lendo} aoEscolher={(v) => aoEscolher(Number(v))}
          opcoes={[1, 2, 3, 4].map((n) => ({ valor: String(n), rotulo: `${n}º bimestre`, atual: n === atual }))} />
        {lendo && <span className="flex items-center gap-2 pl-2 text-sm text-tinta-suave" role="status"><Loader2 size={16} className="animate-spin" aria-hidden /> Lendo no SGE…</span>}
      </div>
      {escolhido !== atual && !lendo && <p className="mt-2 text-xs text-tinta-suave">Consulta do {escolhido}º bimestre: Conteúdo e Chamada. Os planos aparecem só no bimestre atual, e os avisos e o histórico seguem o atual.</p>}
    </div>
  );
}
