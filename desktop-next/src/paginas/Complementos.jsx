import { useEffect, useState } from 'react';
import { RefreshCw, Copy, Check } from 'lucide-react';
import { sge, tempoRelativo } from '../lib/sge';

const brData = (iso) => (iso ? `${iso.slice(8, 10)}/${iso.slice(5, 7)}` : '');
const NOMES_BIM = { Primeiro: '1º', Segundo: '2º', Terceiro: '3º', Quarto: '4º' };
const TIPOS = {
  FALTA_ISOLADA: { titulo: 'Falta isolada', explicacao: 'Presente nas outras aulas do dia e com falta em uma só.' },
  PRESENCA_ISOLADA: { titulo: 'Presença isolada', explicacao: 'Com falta nas outras aulas do dia e presença em uma só.' },
  MISTO: { titulo: 'Presença e falta no mesmo dia', explicacao: 'Pode ser atraso ou saída antecipada.' },
};
const PERIODOS = { semana: 'Semana (últimos 7 dias)', mes: 'Mês atual', bimestre: 'Bimestre atual' };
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
  const r = c.resumo;
  if (r && (r.previstos != null || r.registrados != null)) {
    linhas.push(bim && r.previstosPorBimestre?.[bim] != null
      ? { t: `Resumo do SGE (${bim}º bimestre): ${r.registradosPorBimestre?.[bim] ?? 0} de ${r.previstosPorBimestre[bim]} conteúdos registrados, ${r.faltantesPorBimestre?.[bim] ?? 0} faltando.` }
      : { t: `Resumo do SGE: ${r.registrados ?? 0} de ${r.previstos ?? 0} conteúdos registrados, ${r.faltantes ?? 0} faltando.` });
  }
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
export function MeuHorario({ painel }) {
  const aulas = painel?.horario ?? [];
  const dias = [...new Set(aulas.map((a) => a.dia))];
  if (!aulas.length) return <p className="vidro rounded-3xl p-6 text-tinta-suave">Sincronize para ler o seu horário no SGE.</p>;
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

/** Coordenação: turmas ordenadas pelos conteúdos faltantes (Resumo de Registros do SGE). */
export function FilaFaltantes({ e }) {
  const [so, setSo] = useState(true);
  const fila = e.painel?.fila ?? [];
  const n = (t) => t.faltantesBimestre ?? t.faltantes;
  const lista = so ? fila.filter((t) => n(t) > 0) : fila;
  return (
    <div className="space-y-4">
      <p className="text-sm text-tinta-suave">Usa o Resumo de Registros do próprio SGE. O número da turma é do bimestre em andamento; o de cada componente, do ano. Atualiza a cada sincronização da Coordenação.</p>
      <div className="flex gap-2"><Pilula ativo={so} onClick={() => setSo(true)}>Com faltantes</Pilula><Pilula ativo={!so} onClick={() => setSo(false)}>Todas</Pilula></div>
      {!fila.length && <p className="vidro rounded-3xl p-6 text-tinta-suave">Sincronize a Coordenação para montar a fila.</p>}
      {lista.map((t) => (
        <section key={t.id} className="surgir vidro rounded-3xl p-5">
          <h2 className="text-lg font-semibold">{t.nome.split('/')[0]} · {n(t)} faltando{t.faltantesBimestre != null ? ` no ${t.bimestre}º bimestre` : ''}</h2>
          <ul className="mt-2 space-y-1 text-sm">
            {t.componentes.filter((c) => !so || c.faltantes > 0).map((c) => (
              <li key={c.componente} className={c.faltantes > 0 ? 'text-alerta-texto' : 'text-tinta-suave'}>
                {c.componente}: {c.faltantes} · {c.professor ?? 'professor não identificado'}
              </li>
            ))}
          </ul>
        </section>
      ))}
    </div>
  );
}

/** Coordenação: estudantes com presença numa aula e falta em outra no mesmo dia. */
export function FrequenciaEntreComponentes({ sincronizando }) {
  const [dados, setDados] = useState(null);
  const [config, setConfig] = useState(null);
  const [tipo, setTipo] = useState(null);
  const [turma, setTurma] = useState(null);
  const [lendo, setLendo] = useState(false);
  const [copiado, setCopiado] = useState(false);
  useEffect(() => { sge.obterFrequencia().then(setDados); sge.obterConfig().then(setConfig); }, []);
  const verificar = async () => { setLendo(true); const r = await sge.verificarFrequencia(); if (r) setDados(r); setLendo(false); };
  const mudarPeriodo = async (p) => setConfig(await sge.salvarConfig({ periodoConsistencia: p }));
  const itens = (dados?.turmas ?? []).flatMap((t) => t.itens);
  const visiveis = itens.filter((i) => (!tipo || i.tipo === tipo) && (!turma || i.turmaId === turma));
  const incompletas = (dados?.turmas ?? []).filter((t) => t.erro || t.falhas?.length);
  const texto = () => [
    `Frequência entre componentes · ${brData(dados.inicio)} a ${brData(dados.fim)}`,
    ...visiveis.map((i) => `• ${i.turma.split('/')[0]} · ${brData(i.data)} · ${i.aluno} · ${TIPOS[i.tipo].titulo}: ${i.destoantes.map((a) => rotuloAula(a) + (a.professor ? ` – ${a.professor}` : '')).join(', ')}`),
    '', 'Itens a conferir, não erros confirmados. Justificadas e abonos não entram na comparação.',
  ].join('\n');
  const copiar = async () => { try { await navigator.clipboard.writeText(texto()); setCopiado(true); setTimeout(() => setCopiado(false), 2000); } catch { /* sem área de transferência */ } };
  const ocupado = lendo || sincronizando;
  return (
    <div className="space-y-4">
      <section className="vidro rounded-3xl p-5">
        <p className="text-sm text-tinta-suave">Compara as marcações de todas as aulas da turma no mesmo dia. São itens a conferir: atraso, saída antecipada e atividade externa explicam parte deles. Só lê o Diário de Classe.</p>
        <div className="mt-4 flex flex-wrap items-center gap-2">
          {Object.entries(PERIODOS).map(([id, rotulo]) => <Pilula key={id} ativo={(config?.periodoConsistencia ?? 'semana') === id} onClick={() => !ocupado && mudarPeriodo(id)}>{rotulo}</Pilula>)}
          <div className="flex-1" />
          <button type="button" onClick={verificar} disabled={ocupado} className="flex items-center gap-2 rounded-full bg-tinta px-5 py-2 text-sm font-semibold text-white disabled:opacity-50">
            <RefreshCw size={16} className={ocupado ? 'animate-spin' : ''} /> {ocupado ? 'Verificando…' : 'Verificar'}
          </button>
          <button type="button" onClick={copiar} disabled={!visiveis.length} className="flex items-center gap-2 rounded-full bg-white/70 px-5 py-2 text-sm font-semibold ring-1 ring-white disabled:opacity-40">
            {copiado ? <Check size={16} /> : <Copy size={16} />} {copiado ? 'Copiado' : 'Copiar lista'}
          </button>
        </div>
        {dados && <p className="mt-3 text-xs text-tinta-suave">Consultado {tempoRelativo(dados.geradoEm)}: {brData(dados.inicio)} a {brData(dados.fim)} · {PERIODOS[dados.periodo]}. Mês e bimestre demoram mais.</p>}
      </section>

      {itens.length > 0 && (
        <div className="flex flex-wrap gap-2">
          <Pilula ativo={!tipo} onClick={() => setTipo(null)}>Todos ({itens.length})</Pilula>
          {Object.entries(TIPOS).map(([id, t]) => <Pilula key={id} ativo={tipo === id} onClick={() => setTipo(id)}>{t.titulo} ({itens.filter((i) => i.tipo === id).length})</Pilula>)}
          <select aria-label="Turma" value={turma ?? ''} onChange={(ev) => setTurma(ev.target.value || null)} className="rounded-full bg-white/70 px-4 py-2 text-sm ring-1 ring-white">
            <option value="">Todas as turmas</option>
            {(dados?.turmas ?? []).filter((t) => t.itens.length).map((t) => <option key={t.id} value={t.id}>{t.nome.split('/')[0]} ({t.itens.length})</option>)}
          </select>
        </div>
      )}

      <div className="grid gap-3 [grid-template-columns:repeat(auto-fill,minmax(320px,1fr))]">
        {visiveis.map((i) => (
          <section key={`${i.turmaId}|${i.alunoId}|${i.data}`} className="surgir vidro rounded-3xl p-5">
            <p className="text-sm text-tinta-suave">{i.turma.split('/')[0]} · {brData(i.data)}</p>
            <h3 className="font-semibold">{i.aluno}</h3>
            <p className="mt-1 text-sm">{TIPOS[i.tipo].titulo}: {TIPOS[i.tipo].explicacao}</p>
            <p className="mt-2 text-sm font-medium">{i.tipo === 'PRESENCA_ISOLADA' ? 'Presença em' : 'Falta em'}:</p>
            <ul className="text-sm">{i.destoantes.map((a) => <li key={`${a.componente}|${a.aula}`}>• {rotuloAula(a)}{a.professor ? ` – ${a.professor}` : ''}</li>)}</ul>
            <p className="mt-2 text-xs text-tinta-suave">Presenças: {i.presencas.map(rotuloAula).join(', ')}</p>
            <p className="text-xs text-tinta-suave">Faltas: {i.faltas.map(rotuloAula).join(', ')}</p>
          </section>
        ))}
      </div>
      {dados && !itens.length && !ocupado && <p className="vidro rounded-3xl p-6 text-tinta-suave">Nenhuma diferença encontrada no período.</p>}
      {incompletas.length > 0 && (
        <section className="vidro rounded-3xl p-5 text-sm">
          <h3 className="font-semibold">Leitura incompleta</h3>
          <ul className="mt-1">{incompletas.map((t) => <li key={t.id}>• {t.nome.split('/')[0]}: {t.erro ?? `componentes não lidos: ${t.falhas.join(', ')}`}</li>)}</ul>
        </section>
      )}
    </div>
  );
}
