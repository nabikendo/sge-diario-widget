import { useEffect, useMemo, useState } from 'react';
import { RefreshCw, Copy, Check, ChevronDown, CalendarClock } from 'lucide-react';
import EstadoVazio from '../components/EstadoVazio';
import { agruparConsistencia } from '../lib/consistencia.mjs';
import { descreverFaltas, separarFaltosos, textoBuscaAtiva } from '../lib/buscaAtiva.mjs';
import { sge, tempoRelativo } from '../lib/sge';

const brData = (iso) => (iso ? `${iso.slice(8, 10)}/${iso.slice(5, 7)}` : '');
const NOMES_BIM = { Primeiro: '1º', Segundo: '2º', Terceiro: '3º', Quarto: '4º' };
const TIPOS = {
  FALTA_ISOLADA: { titulo: 'Falta isolada', explicacao: 'Presente nas outras aulas do dia e com falta em uma só.' },
  PRESENCA_ISOLADA: { titulo: 'Presença isolada', explicacao: 'Com falta nas outras aulas do dia e presença em uma só.' },
  MISTO: { titulo: 'Presença e falta no mesmo dia', explicacao: 'Pode ser atraso ou saída antecipada.' },
};
const PERIODOS = { semana: 'Semana', mes: 'Mês', bimestre: 'Bimestre' };
const MESES = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro', 'novembro', 'dezembro'];
const nomeMes = (ym) => { const n = MESES[Number(ym.slice(5, 7)) - 1] ?? ym; return n[0].toUpperCase() + n.slice(1); };
const plural = (n, um, varios) => `${n} ${n === 1 ? um : varios}`;
const rotuloAula = (a) => (a.aula > 0 ? `${a.componente} (${a.aula}ª aula)` : a.componente);

function Pilula({ ativo, onClick, children }) {
  return (
    <button type="button" onClick={onClick} aria-pressed={ativo}
      className={`rounded-full px-4 py-2 text-sm font-medium transition ${ativo ? 'bg-tinta text-white' : 'bg-white/70 text-tinta-suave ring-1 ring-white hover:bg-white'}`}>
      {children}
    </button>
  );
}

/** Detalhe da turma do professor: o que mais o SGE informa sobre o componente. */
export function MaisDoSge({ c }) {
  if (!c) return null;
  const linhas = [];
  const bim = c.bimestre;
  // Totais e bimestres do Resumo são da turma inteira; só "Por componente" vale para este componente.
  const r = c.resumoComponente;
  if (r) linhas.push({ t: `Resumo do SGE (ano letivo, até hoje): ${r.registrados ?? 0} de ${r.previstos ?? 0} conteúdos registrados, ${r.faltantes ?? 0} faltando.` });
  const s = c.situacao;
  if (s && s.naoEnviados + s.aguardando + s.aprovados + s.reprovados > 0) {
    const partes = [s.naoEnviados && `${s.naoEnviados} não enviado(s)`, s.reprovados && `${s.reprovados} reprovado(s)`, s.aguardando && `${s.aguardando} aguardando avaliação`, `${s.aprovados} aprovado(s)`].filter(Boolean);
    linhas.push({ t: `Conteúdos registrados: ${partes.join(', ')}.`, alerta: s.naoEnviados + s.reprovados > 0 });
  }
  const atrasadas = Object.entries(c.notasAtrasadas ?? {});
  if (atrasadas.length) linhas.push({ t: `Notas não lançadas em bimestre encerrado: ${atrasadas.map(([b, n]) => `${NOMES_BIM[b] ?? b} bimestre, ${n} estudante(s)`).join('; ')}.`, erro: true });
  const atualNome = Object.keys(c.notas ?? {}).find((b) => ({ Primeiro: 1, Segundo: 2, Terceiro: 3, Quarto: 4 })[b] === bim);
  if (atualNome) { const n = c.notas[atualNome]; linhas.push({ t: n ? `Notas do ${bim}º bimestre: ${n} estudante(s) ainda sem nota (bimestre em andamento).` : `Notas do ${bim}º bimestre: todas lançadas.`, suave: true }); }
  const per = Object.entries(c.periodicidade ?? {});
  if (per.length) linhas.push({ t: `Periodicidade no SGE: ${per.map(([tipo, p]) => `${/PEI/i.test(tipo) ? 'PEI' : /CURSO/i.test(tipo) ? 'plano de curso' : 'plano de aula'} ${p}`).join(', ')}.`, suave: true });
  if (c.foraDoCalendario?.length) linhas.push({ t: `Pendências em dia não letivo no calendário da escola: ${c.foraDoCalendario.map(brData).join(', ')}. Confira com a secretaria.`, alerta: true });
  if (!linhas.length) return null;
  return (
    <section className="rounded-2xl bg-white/70 p-4">
      <h3 className="font-semibold">Mais do SGE</h3>
      <ul className="mt-2 space-y-1.5 text-sm">
        {linhas.map((l, i) => <li key={i} className={l.erro ? 'text-pendente-forte' : l.alerta ? 'text-alerta-texto' : l.suave ? 'text-tinta-suave' : ''}>{l.t}</li>)}
      </ul>
    </section>
  );
}

/** Professor: quadro de horário completo lido do SGE. */
export function MeuHorario({ painel, aoSincronizar, sincronizando }) {
  const aulas = painel?.horario ?? [];
  const dias = [...new Set(aulas.map((a) => a.dia))];
  if (!aulas.length) return <EstadoVazio icone={CalendarClock} titulo="Seu horário ainda não foi lido" texto="O quadro de horário vem do SGE junto com a sincronização: as aulas da semana, por dia e por turma." acao={aoSincronizar && { rotulo: sincronizando ? 'Sincronizando…' : 'Sincronizar agora', aoClicar: aoSincronizar, desativado: sincronizando }} />;
  return (
    <div className="grid gap-4 [grid-template-columns:repeat(auto-fill,minmax(240px,1fr))]">
      {dias.map((d) => (
        <section key={d} className="surgir vidro rounded-3xl p-5">
          <h2 className="text-lg font-semibold">{d || 'Dia'}</h2>
          <ul className="mt-3 space-y-3">
            {aulas.filter((a) => a.dia === d).map((a, i) => (
              <li key={i} className="flex gap-3">
                <span className="w-28 shrink-0 text-sm tabular-nums text-tinta-suave">{a.horario}</span>
                <span className="min-w-0"><b className="block font-medium">{a.componente}</b><span className="text-sm text-tinta-suave">{a.turma}</span></span>
              </li>
            ))}
          </ul>
        </section>
      ))}
    </div>
  );
}

/** Coordenação: quem está faltando muito (busca ativa), com as mesmas chamadas da comparação abaixo. */
function MuitasFaltas({ dados }) {
  const [copiado, setCopiado] = useState(false);
  const [tudo, setTudo] = useState(false);
  const { semVir, acompanhar } = useMemo(() => separarFaltosos(dados?.turmas), [dados]);
  if (!dados?.turmas?.some((t) => t.faltosos)) return null; // verificação feita por uma versão anterior do app
  const copiar = async () => { try { await navigator.clipboard.writeText(textoBuscaAtiva(dados)); setCopiado(true); setTimeout(() => setCopiado(false), 2000); } catch { /* sem área de transferência */ } };
  const lista = (itens) => (
    <ul className="divide-y divide-tinta/5">
      {itens.map((f) => (
        <li key={`${f.turmaId}|${f.alunoId}`} className="py-2 text-sm">
          <b className="font-medium">{f.aluno}</b> <span className="text-tinta-suave">· {f.turma.split('/')[0]}</span>
          <span className="block text-xs text-tinta-suave first-letter:uppercase">{descreverFaltas(f)}</span>
        </li>
      ))}
    </ul>
  );
  const total = semVir.length + acompanhar.length;
  return (
    <section aria-labelledby="muitas-faltas" className="vidro space-y-3 rounded-3xl p-5">
      <header className="flex flex-wrap items-center gap-3">
        <h2 id="muitas-faltas" className="flex-1 text-xl font-semibold">Muitas faltas</h2>
        {total > 0 && <button type="button" onClick={copiar} className="flex items-center gap-2 rounded-full bg-white/70 px-4 py-2 text-sm font-semibold ring-1 ring-white">{copiado ? <Check size={16} /> : <Copy size={16} />} {copiado ? 'Copiado' : 'Copiar lista'}</button>}
      </header>
      {!total && <p className="text-sm text-tinta-suave">Ninguém com três dias seguidos sem vir, nem com um quarto das aulas perdidas, no período.</p>}
      {semVir.length > 0 && <div><h3 className="text-sm font-semibold text-pendente-forte">Sem vir agora ({semVir.length})</h3>{lista(semVir)}</div>}
      {acompanhar.length > 0 && (
        <div><h3 className="text-sm font-semibold">Para acompanhar ({acompanhar.length})</h3>{lista(tudo ? acompanhar : acompanhar.slice(0, 8))}
          {acompanhar.length > 8 && <button type="button" onClick={() => setTudo((v) => !v)} className="mt-1 text-sm underline">{tudo ? 'Mostrar menos' : `Mostrar os outros ${acompanhar.length - 8}`}</button>}</div>
      )}
      <p className="text-xs text-tinta-suave">Aparece quem ficou três dias seguidos ou mais sem vir, ou perdeu 25% das aulas em pelo menos dez dias com chamada. Faltas justificadas e abonos não contam.{dados.periodo === 'semana' ? ' Para ver a porcentagem, verifique o mês ou o bimestre.' : ''}</p>
    </section>
  );
}

/** Coordenação: estudantes com presença numa aula e falta em outra no mesmo dia, por bimestre > mês > turma. */
export function FrequenciaEntreComponentes({ sincronizando }) {
  const [dados, setDados] = useState(null);
  const [config, setConfig] = useState(null);
  const [tipo, setTipo] = useState(null);
  const [abertos, setAbertos] = useState(() => new Set());
  const [lendo, setLendo] = useState(false);
  const [copiado, setCopiado] = useState(false);
  useEffect(() => { sge.obterFrequencia().then(setDados); sge.obterConfig().then(setConfig); }, []);
  const verificar = async () => { setLendo(true); const r = await sge.verificarFrequencia(); if (r) setDados(r); setLendo(false); };
  const mudarPeriodo = async (p) => setConfig(await sge.salvarConfig({ periodoConsistencia: p }));
  const itens = (dados?.turmas ?? []).flatMap((t) => t.itens);
  const visiveis = itens.filter((i) => !tipo || i.tipo === tipo);
  const grupos = useMemo(() => agruparConsistencia(visiveis, dados?.bimestres ?? []), [visiveis, dados?.bimestres]);
  const incompletas = (dados?.turmas ?? []).filter((t) => t.erro || t.falhas?.length);
  const justificativas = (dados?.turmas ?? []).flatMap((t) => t.justificativas ?? []);
  const pendentes = justificativas.filter((j) => j.situacao !== 'JUSTIFICADA');
  const justificadasCount = justificativas.filter((j) => j.situacao === 'JUSTIFICADA').length;
  const alternar = (k) => setAbertos((s) => { const n = new Set(s); if (n.has(k)) n.delete(k); else n.add(k); return n; });
  const texto = () => [
    `Frequência entre componentes · ${brData(dados.inicio)} a ${brData(dados.fim)}`,
    ...grupos.flatMap((b) => [``, b.numero ? `${b.numero}º bimestre` : 'Fora dos bimestres', ...b.meses.flatMap((m) => [
      `  ${nomeMes(m.mes)}`, ...m.turmas.flatMap((t) => [`    ${t.nome.split('/')[0]}`, ...t.alunos.map((a) => `      • ${a.aluno}: ${a.dias.map((i) => `${brData(i.data)} ${i.tipo === 'PRESENCA_ISOLADA' ? 'presença só em' : 'falta em'} ${i.destoantes.map(rotuloAula).join(', ')}`).join('; ')}`)])])]),
    '', 'Itens a conferir, não erros confirmados. Justificadas e abonos não entram na comparação.',
  ].join('\n');
  const copiar = async () => { try { await navigator.clipboard.writeText(texto()); setCopiado(true); setTimeout(() => setCopiado(false), 2000); } catch { /* sem área de transferência */ } };
  const ocupado = lendo || sincronizando;
  const nAlunos = new Set(visiveis.map((i) => `${i.turmaId}|${i.alunoId}`)).size;
  const nTurmas = new Set(visiveis.map((i) => i.turmaId)).size;
  return (
    <div className="space-y-5">
      <section className="vidro rounded-3xl p-5">
        <p className="text-sm text-tinta-suave">Estudante com presença numa aula e falta em outra no mesmo dia. São itens a conferir: atraso, saída antecipada e atividade externa explicam parte deles.</p>
        <div className="mt-4 flex flex-wrap items-center gap-2">
          <div role="radiogroup" aria-label="Período" className="flex rounded-full bg-white/60 p-1 ring-1 ring-white">
            {Object.entries(PERIODOS).map(([id, rotulo]) => {
              const ativo = (config?.periodoConsistencia ?? 'semana') === id;
              return <button key={id} type="button" role="radio" aria-checked={ativo} disabled={ocupado} onClick={() => mudarPeriodo(id)}
                className={`rounded-full px-4 py-1.5 text-sm font-medium transition ${ativo ? 'bg-tinta text-white' : 'text-tinta-suave hover:text-tinta'}`}>{rotulo}</button>;
            })}
          </div>
          <div className="flex-1" />
          <button type="button" onClick={copiar} disabled={!visiveis.length} className="flex items-center gap-2 rounded-full bg-white/70 px-4 py-2 text-sm font-semibold ring-1 ring-white disabled:opacity-40">
            {copiado ? <Check size={16} /> : <Copy size={16} />} {copiado ? 'Copiado' : 'Copiar'}
          </button>
          <button type="button" onClick={verificar} disabled={ocupado} className="flex items-center gap-2 rounded-full bg-tinta px-5 py-2 text-sm font-semibold text-white disabled:opacity-50">
            <RefreshCw size={16} className={ocupado ? 'animate-spin' : ''} /> {ocupado ? 'Verificando…' : 'Verificar'}
          </button>
        </div>
        {dados && <p className="mt-3 text-xs text-tinta-suave">Consultado {tempoRelativo(dados.geradoEm)}: {brData(dados.inicio)} a {brData(dados.fim)}. Mês e bimestre demoram mais.</p>}
      </section>

      {justificativas.length > 0 && (
        <section className="vidro space-y-3 rounded-3xl p-5">
          <header className="flex flex-wrap items-baseline justify-between gap-2">
            <h2 className="text-base font-semibold">Faltas e justificativas</h2>
            <span className="text-xs text-tinta-suave">{plural(pendentes.length, 'dia sem justificativa', 'dias sem justificativa')} · {plural(justificadasCount, 'dia justificado', 'dias justificados')}</span>
          </header>
          {pendentes.length === 0 ? (
            <p className="text-sm text-tinta-suave">Todas as faltas do período já têm justificativa lançada.</p>
          ) : (
            <ul className="divide-y divide-tinta/5 text-sm">
              {pendentes.map((j) => (
                <li key={`${j.turmaId}|${j.alunoId}|${j.data}`} className="py-2">
                  <b>{brData(j.data)}</b> · {j.aluno} <span className="text-tinta-suave">· {j.turma.split('/')[0]}</span>
                  <div className="text-xs text-tinta-suave">
                    Sem justificativa em {j.pendentes.map(rotuloAula).join(', ')}
                    {j.justificadas.length > 0 && <> · justificada em {j.justificadas.map(rotuloAula).join(', ')}</>}
                  </div>
                </li>
              ))}
            </ul>
          )}
        </section>
      )}
      <MuitasFaltas dados={dados} />

      {itens.length > 0 && (
        <div className="flex flex-wrap items-center gap-2">
          <p className="mr-2 text-base font-semibold">{plural(visiveis.length, 'dia a conferir', 'dias a conferir')} · {plural(nAlunos, 'estudante', 'estudantes')} · {plural(nTurmas, 'turma', 'turmas')}</p>
          <Pilula ativo={!tipo} onClick={() => setTipo(null)}>Todos</Pilula>
          {Object.entries(TIPOS).map(([id, t]) => { const n = itens.filter((i) => i.tipo === id).length; return n ? <Pilula key={id} ativo={tipo === id} onClick={() => setTipo(tipo === id ? null : id)}>{t.titulo} ({n})</Pilula> : null; })}
        </div>
      )}

      {grupos.map((b) => (
        <section key={b.numero ?? 'fora'} className="space-y-3">
          <header className="flex items-baseline justify-between border-b border-tinta/10 pb-1">
            <h2 className="text-xl font-semibold">{b.numero ? `${b.numero}º bimestre` : 'Fora do calendário de bimestres'}</h2>
            {b.inicio && <span className="text-xs text-tinta-suave">{brData(b.inicio)} a {brData(b.fim)}</span>}
          </header>
          {b.meses.map((m) => (
            <div key={m.mes} className="space-y-2">
              <h3 className="text-xs font-semibold uppercase tracking-wide text-tinta-suave">{nomeMes(m.mes)} · {plural(m.ocorrencias, 'dia', 'dias')}</h3>
              <div className="grid items-start gap-2 [grid-template-columns:repeat(auto-fill,minmax(300px,1fr))]">
                {m.turmas.map((t) => {
                  const k = `${m.mes}|${t.id}`; const aberto = abertos.has(k);
                  return (
                    <article key={k} className="vidro overflow-hidden rounded-2xl">
                      <button type="button" aria-expanded={aberto} onClick={() => alternar(k)} className="flex min-h-14 w-full items-center gap-3 px-4 py-3 text-left hover:bg-white/40">
                        <span className="flex-1"><span className="block font-semibold">{t.nome.split('/')[0]}</span>
                          <span className="text-xs text-tinta-suave">{plural(t.alunos.length, 'estudante', 'estudantes')} · {plural(t.ocorrencias, 'dia', 'dias')}</span></span>
                        <ChevronDown size={18} className={`text-tinta-suave transition ${aberto ? 'rotate-180' : ''}`} aria-hidden />
                      </button>
                      {aberto && (
                        <ul className="divide-y divide-tinta/5 border-t border-tinta/10">
                          {t.alunos.map((a) => {
                            const ka = `${k}|${a.alunoId}`; const det = abertos.has(ka);
                            return (
                              <li key={a.alunoId}>
                                <button type="button" aria-expanded={det} onClick={() => alternar(ka)} className="flex min-h-11 w-full items-center gap-3 px-4 py-2 text-left text-sm hover:bg-white/40">
                                  <span className="min-w-0 flex-1 truncate">{a.aluno}</span>
                                  <span className="rounded-full bg-tinta/5 px-2 py-0.5 text-xs font-semibold tabular-nums">{a.dias.length}</span>
                                </button>
                                {det && (
                                  <ul className="space-y-1 px-4 pb-3 text-xs text-tinta-suave">
                                    {a.dias.map((i) => (
                                      <li key={i.data}><b className="text-tinta">{brData(i.data)}</b> · {i.tipo === 'PRESENCA_ISOLADA' ? 'Presença só em' : 'Falta em'} {i.destoantes.map((x) => rotuloAula(x) + (x.professor ? ` (${x.professor})` : '')).join(', ')}</li>
                                    ))}
                                  </ul>
                                )}
                              </li>
                            );
                          })}
                        </ul>
                      )}
                    </article>
                  );
                })}
              </div>
            </div>
          ))}
        </section>
      ))}
      {dados && !itens.length && !ocupado && <p className="vidro rounded-3xl p-6 text-tinta-suave">Nenhum estudante com presença numa aula e falta em outra no mesmo dia.</p>}
      {incompletas.length > 0 && (
        <section className="vidro rounded-3xl p-5 text-sm">
          <h3 className="font-semibold">Leitura incompleta</h3>
          <ul className="mt-1">{incompletas.map((t) => <li key={t.id}>• {t.nome.split('/')[0]}: {t.erro ?? `componentes não lidos: ${t.falhas.join(', ')}`}</li>)}</ul>
        </section>
      )}
      <p className="text-xs text-tinta-suave">Justificadas (J) e abonos (A) não entram na comparação. O app só lê o Diário de Classe; correções são feitas pelo professor no SGE.</p>
    </div>
  );
}
