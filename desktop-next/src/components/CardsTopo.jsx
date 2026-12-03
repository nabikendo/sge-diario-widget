import { tempoRelativo, diaMes } from '../lib/sge';

/**
 * Resumo da Home em grade de indicadores (estilo Ajustes/Saúde do iPhone): quatro números simples,
 * sem degradê nem ícones decorativos. A sincronização em andamento aparece numa linha fina embaixo.
 */
export function GradeResumo({ painel, progresso, sincronizando }) {
  const turmas = painel?.turmas ?? [];
  const dias = turmas.reduce((s, t) => s + (t.pendentes?.length ?? 0), 0);
  const comPendencia = turmas.filter((t) => t.status === 'pendente').length;
  const emDia = turmas.filter((t) => t.status === 'em-dia').length;
  const maisAntiga = turmas.flatMap((t) => t.pendentes ?? []).sort()[0];
  const b = painel?.bimestre;
  const pctBimestre = b ? Math.min(1, Math.max(0, (Date.now() - Date.parse(b.inicio)) / (Date.parse(b.fim) - Date.parse(b.inicio)))) : null;
  const pctSync = progresso?.total ? progresso.feitas / progresso.total : null;

  return (
    <section aria-label="Resumo do diário" className="surgir">
      <div className="grid grid-cols-2 gap-3 xl:grid-cols-4">
        <Indicador rotulo="Dias sem conteúdo" valor={dias} cor={dias ? 'text-pendente' : 'text-emdia-texto'}
          nota={dias === 0 ? 'Tudo registrado' : maisAntiga ? `Mais antigo: ${diaMes(maisAntiga)}` : null} />
        <Indicador rotulo="Turmas com pendência" valor={comPendencia} nota={`de ${turmas.length} ${turmas.length === 1 ? 'turma' : 'turmas'}`} />
        <Indicador rotulo="Turmas em dia" valor={emDia} cor={emDia ? 'text-emdia-texto' : undefined} nota={turmas.length ? `${Math.round((emDia / turmas.length) * 100)}% das turmas` : null} />
        <Indicador rotulo={b ? `${b.numero}º bimestre` : 'Bimestre'} valor={pctBimestre == null ? '—' : `${Math.round(pctBimestre * 100)}%`}
          nota={b ? `${diaMes(b.inicio)} – ${diaMes(b.fim)}` : 'datas não lidas'}>
          {pctBimestre != null && (
            <div className="mt-3 h-1.5 overflow-hidden rounded-full bg-tinta/[0.08]" role="img" aria-label={`Bimestre ${Math.round(pctBimestre * 100)}% concluído`}>
              <div className="h-full rounded-full bg-lavanda-solido" style={{ width: `${pctBimestre * 100}%` }} />
            </div>
          )}
        </Indicador>
      </div>
      <div className="mt-3 flex min-h-5 items-center gap-3 px-1 text-xs text-tinta-suave" role="status">
        {sincronizando ? (
          <>
            <span className="shrink-0">{progresso?.etapa ?? 'Sincronizando…'}{progresso?.total ? ` · ${progresso.feitas} de ${progresso.total}` : ''}</span>
            <div className="h-1 flex-1 overflow-hidden rounded-full bg-tinta/[0.08]">
              <div className="h-full rounded-full bg-lavanda-solido transition-[width] duration-300" style={{ width: `${(pctSync ?? 0.05) * 100}%` }} />
            </div>
          </>
        ) : (
          <span>{painel ? `Última leitura do SGE ${tempoRelativo(painel.atualizadoEm)}.` : 'Ainda sem dados. Entre no SGE para a primeira leitura.'}</span>
        )}
      </div>
    </section>
  );
}

function Indicador({ rotulo, valor, nota, cor = 'text-tinta', children }) {
  return (
    <div className="vidro rounded-2xl p-5">
      <p className="text-[13px] text-tinta-suave">{rotulo}</p>
      <p className={`mt-1 text-[34px] leading-tight font-semibold tracking-tight tabular-nums ${cor}`}>{valor}</p>
      {nota && <p className="mt-0.5 text-xs text-tinta-suave">{nota}</p>}
      {children}
    </div>
  );
}
