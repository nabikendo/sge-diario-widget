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
  const carregandoInicial = sincronizando && !painel;

  return (
    <section aria-label="Resumo do diário" className="surgir">
      <div className="grid grid-cols-2 gap-3 xl:grid-cols-4">
        {carregandoInicial ? (
          Array.from({ length: 4 }, (_, i) => (
            <div key={i} className="vidro rounded-2xl p-5 space-y-2.5" style={{ '--atraso': `${i * 35}ms` }}>
              <div className="esqueleto h-3.5 w-28 rounded-full" />
              <div className="esqueleto h-9 w-16 rounded-xl" />
              <div className="esqueleto h-3 w-24 rounded-full" />
            </div>
          ))
        ) : (
          <>
            <Indicador indice={0} rotulo="Dias sem conteúdo" valor={dias} cor={dias ? 'text-pendente' : 'text-emdia-texto'}
              nota={dias === 0 ? 'Tudo registrado' : maisAntiga ? `Mais antigo: ${diaMes(maisAntiga)}` : null} />
            <Indicador indice={1} rotulo="Turmas com pendência" valor={comPendencia} nota={`de ${turmas.length} ${turmas.length === 1 ? 'turma' : 'turmas'}`} />
            <Indicador indice={2} rotulo="Turmas em dia" valor={emDia} cor={emDia ? 'text-emdia-texto' : undefined} nota={turmas.length ? `${Math.round((emDia / turmas.length) * 100)}% das turmas` : null} />
            <Indicador indice={3} rotulo={b ? `${b.numero}º bimestre` : 'Bimestre'} valor={pctBimestre == null ? '—' : `${Math.round(pctBimestre * 100)}%`}
              nota={b ? `${diaMes(b.inicio)} – ${diaMes(b.fim)}` : 'datas não lidas'}>
              {pctBimestre != null && (
                <div className="mt-3 h-1.5 overflow-hidden rounded-full bg-tinta/[0.08]" role="img" aria-label={`Bimestre ${Math.round(pctBimestre * 100)}% concluído`}>
                  <div className="h-full rounded-full bg-lavanda-solido transition-[width] duration-500 ease-(--ease-mola)" style={{ width: `${pctBimestre * 100}%` }} />
                </div>
              )}
            </Indicador>
          </>
        )}
      </div>
      <div className="mt-3 flex min-h-6 items-center gap-3 px-1 text-xs text-tinta-suave" role="status">
        {sincronizando ? (
          <>
            <span className="shrink-0 font-medium text-tinta">{progresso?.etapa ?? 'Sincronizando…'}{progresso?.total ? ` · ${progresso.feitas} de ${progresso.total}` : ''}</span>
            <div className="relative h-1.5 flex-1 overflow-hidden rounded-full bg-tinta/[0.08]">
              {pctSync == null ? (
                <div className="barra-indeterminada h-full rounded-full bg-lavanda-solido" />
              ) : (
                <div className="h-full rounded-full bg-lavanda-solido transition-[width] duration-350 ease-(--ease-mola)" style={{ width: `${Math.max(4, pctSync * 100)}%` }} />
              )}
            </div>
          </>
        ) : (
          <span>
            {painel ? `Última leitura do SGE ${tempoRelativo(painel.atualizadoEm)}${painel.rapida ? ' (verificação rápida: Conteúdo e Chamada)' : ''}.` : 'Ainda sem dados. Entre no SGE para a primeira leitura.'}
          </span>
        )}
      </div>
    </section>
  );
}

function Indicador({ indice = 0, rotulo, valor, nota, cor = 'text-tinta', children }) {
  return (
    <div style={{ '--atraso': `${indice * 35}ms` }} className="surgir vidro rounded-2xl p-5 transition-shadow duration-200 hover:shadow-[0_6px_18px_-10px_rgb(30_22_70/0.16)]">
      <p className="text-[13px] text-tinta-suave">{rotulo}</p>
      <p className={`mt-1 text-[34px] leading-tight font-semibold tracking-tight tabular-nums transition-colors duration-300 ${cor}`}>{valor}</p>
      {nota && <p className="mt-0.5 text-xs text-tinta-suave">{nota}</p>}
      {children}
    </div>
  );
}
