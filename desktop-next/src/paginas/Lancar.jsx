import { useEffect, useMemo, useRef, useState } from 'react';
import { Send, Trash2, Download, Save, Check } from 'lucide-react';
import * as Dialog from '@radix-ui/react-dialog';
import { sge } from '../lib/sge';

/*
 * Lançar aula (professor): uma tela só, em 3 passos, que funciona sem internet.
 * 1. Qual aula  2. Chamada (lista de estudantes baixada sozinha na sincronização)  3. Conteúdo com a Matriz (opcional).
 * "Guardar aula" deixa tudo neste computador; "Enviar ao SGE" lança tudo de uma vez, com confirmação.
 */

const CAMPO = 'h-10 w-full rounded-xl bg-white px-3 text-sm ring-1 ring-tinta/10 outline-none focus:ring-lavanda';
const hojeIso = (deslocar = 0) => { const d = new Date(); d.setDate(d.getDate() + deslocar); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`; };
const diaCurto = (iso) => { try { return new Date(`${iso}T12:00:00`).toLocaleDateString('pt-BR', { weekday: 'short', day: '2-digit', month: '2-digit' }); } catch { return iso; } };
const semAcento = (t = '') => t.normalize('NFD').replace(/\p{M}+/gu, '').toUpperCase().replace(/[^A-Z ]/g, ' ').replace(/\s+/g, ' ').trim();
const ROTULOS = { 'LINGUA PORTUGUESA': 'Língua Portuguesa', MATEMATICA: 'Matemática', CIENCIAS: 'Ciências', HISTORIA: 'História', GEOGRAFIA: 'Geografia', ARTE: 'Arte', 'EDUCACAO FISICA': 'Educação Física', 'LINGUA INGLESA': 'Língua Inglesa', 'ENSINO RELIGIOSO': 'Ensino Religioso', QUIMICA: 'Química', FISICA: 'Física', BIOLOGIA: 'Biologia', FILOSOFIA: 'Filosofia', SOCIOLOGIA: 'Sociologia', REDACAO: 'Redação' };

/** Mesmo critério do Android (Componente.deTexto): texto do SGE -> chave da Matriz. */
export function componenteDe(texto) {
  const t = semAcento(texto);
  if (!t) return '';
  if (ROTULOS[t]) return t;
  if (t.includes('INGLES')) return 'LINGUA INGLESA';
  if (t.includes('PORTUGUES')) return 'LINGUA PORTUGUESA';
  if (t.includes('REDACAO') || t.includes('PRODUCAO TEXTUAL') || t.includes('PRODUCAO DE TEXTO')) return 'REDACAO';
  if (t.includes('EDUCACAO FISICA')) return 'EDUCACAO FISICA';
  if (t.includes('RELIGIOSO')) return 'ENSINO RELIGIOSO';
  if (t.startsWith('ARTE')) return 'ARTE';
  if (t.startsWith('MATEMATICA')) return 'MATEMATICA';
  if (t.startsWith('CIENCIAS') && !t.includes('HUMANAS')) return 'CIENCIAS';
  return t;
}

/** 13.02/EM… -> "1ª"; 61.01/EF… -> "6º ano" (mesmo critério do Android). */
export function serieDe(nome = '') {
  const m = /^\s*(\d)(\d)\.\d/.exec(nome);
  if (!m) return null;
  const s = nome.toUpperCase();
  const medio = /\bEM\b|M[ÉE]DIO/.test(s) || (m[2] === '3' && !/\bEF\b|FUNDAMENTAL/.test(s));
  if (medio) return ['1', '2', '3'].includes(m[1]) ? `${m[1]}ª` : null;
  return Number(m[1]) >= 1 ? `${m[1]}º ano` : null;
}

const STATUS = { PENDENTE: ['Neste computador', 'bg-tinta/5 text-tinta-suave'], PREENCHIDO: ['Preenchido, falta salvar', 'bg-amber-50 text-alerta-texto'], ENVIADO: ['Lançado no SGE', 'bg-emerald-50 text-emdia-texto'], ERRO: ['Não foi', 'bg-rose-50 text-pendente-forte'] };
/** Confirmação antes de salvar no SGE. "Cancelar" recebe o foco ao abrir, então Enter sozinho não envia. */
function ConfirmarEnvio({ conteudos, chamadas, aoCancelar, aoConfirmar }) {
  const cancelar = useRef(null);
  const partes = [conteudos && `${conteudos} ${conteudos === 1 ? 'conteúdo de aula' : 'conteúdos de aula'}`, chamadas && `${chamadas} ${chamadas === 1 ? 'chamada' : 'chamadas'}`].filter(Boolean).join(' e ');
  return (
    <Dialog.Root open onOpenChange={(aberto) => { if (!aberto) aoCancelar(); }}>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 z-40 flex items-center justify-center bg-tinta/20 p-6 backdrop-blur-[2px]">
          <Dialog.Content aria-describedby="envio-desc" onOpenAutoFocus={(e) => { e.preventDefault(); cancelar.current?.focus(); }} style={{ outline: 'none' }} className="surgir vidro-forte max-w-md rounded-[28px] p-6 shadow-2xl">
            <Dialog.Title className="text-lg font-semibold">Salvar no SGE?</Dialog.Title>
            <Dialog.Description id="envio-desc" className="mt-2 text-sm text-tinta-suave">
              O app vai abrir o SGE e <b className="text-tinta">salvar {partes}</b> em seu nome. O que já está lançado no SGE não é alterado. Deixe a janela do SGE aberta no perfil Servidor até terminar.
            </Dialog.Description>
            <div className="mt-5 flex justify-end gap-2">
              <button ref={cancelar} type="button" onClick={aoCancelar} className="rounded-full bg-white px-5 py-2.5 text-sm font-semibold ring-1 ring-tinta/15 hover:bg-tinta/5">Cancelar</button>
              <button type="button" onClick={aoConfirmar} className="rounded-full bg-tinta px-5 py-2.5 text-sm font-semibold text-white">Salvar no SGE</button>
            </div>
          </Dialog.Content>
        </Dialog.Overlay>
      </Dialog.Portal>
    </Dialog.Root>
  );
}

function Pilula({ ativo, onClick, children }) {
  return <button type="button" onClick={onClick} aria-pressed={ativo} className={`shrink-0 rounded-full px-4 py-2 text-sm font-medium transition ${ativo ? 'bg-tinta text-white' : 'bg-white/70 text-tinta-suave ring-1 ring-white hover:bg-white'}`}>{children}</button>;
}

function Passo({ n, titulo, children }) {
  return (
    <section className="vidro space-y-3 rounded-3xl p-5">
      <h2 className="flex items-center gap-2 text-base font-semibold"><span className="grid h-6 w-6 place-items-center rounded-full bg-tinta text-xs text-white">{n}</span>{titulo}</h2>
      {children}
    </section>
  );
}

export function Lancar() {
  const [d, setD] = useState(null);
  const [msg, setMsg] = useState(null);
  const [ocupado, setOcupado] = useState(false);
  const [confirmando, setConfirmando] = useState(false);
  const [turmaK, setTurmaK] = useState('');
  const [data, setData] = useState(hojeIso());
  const [faltas, setFaltas] = useState(new Set());
  const [semChamada, setSemChamada] = useState(false);
  const [verConteudo, setVerConteudo] = useState(false);
  const [serieEscolhida, setSerieEscolhida] = useState(null);
  const [busca, setBusca] = useState('');
  const [habId, setHabId] = useState('');
  const [objetos, setObjetos] = useState([]);
  const [ativ, setAtiv] = useState('');

  useEffect(() => { (async () => { const r = await sge.lancamentos(); if (r && !r.erro) { setD(r); setTurmaK((k) => k || (r.turmas[0] ? `${r.turmas[0].id}|${r.turmas[0].disciplina}` : '')); } else if (r?.erro) setMsg(r.erro); })(); }, []);

  const turma = d?.turmas.find((t) => `${t.id}|${t.disciplina}` === turmaK);
  const comp = componenteDe(turma?.disciplina);
  const serie = serieDe(turma?.nome) ?? serieEscolhida;
  const series = useMemo(() => [...new Set((d?.matriz ?? []).map((h) => h.serie))].sort((a, b) => (a.endsWith('ª') - b.endsWith('ª')) || a.localeCompare(b)), [d?.matriz]);
  const habs = useMemo(() => {
    if (!d || !serie) return [];
    const daSerie = d.matriz.filter((h) => h.serie === serie);
    const doComp = daSerie.filter((h) => h.objetos?.[comp]?.length);
    return doComp.length ? doComp : daSerie;
  }, [d, serie, comp]);
  const filtradas = useMemo(() => {
    const alvo = semAcento(busca);
    return alvo ? habs.filter((h) => semAcento(`${h.codigo} ${h.texto} ${Object.values(h.objetos ?? {}).flat().join(' ')}`).includes(alvo)) : habs;
  }, [habs, busca]);
  const hab = habs.find((h) => h.id === habId);
  const listaObjetos = hab ? (hab.objetos?.[comp] ?? Object.values(hab.objetos ?? {}).flat()) : [];

  if (!d) return null;
  const alunos = turma ? d.alunos?.[turma.id]?.alunos ?? [] : [];
  const listaEm = turma ? d.alunos?.[turma.id]?.em : null;
  const pendentes = d.conteudos.filter((x) => x.status !== 'ENVIADO').length + d.chamadas.filter((x) => x.status !== 'ENVIADO').length;

  const trocarTurma = (k) => { setTurmaK(k); setFaltas(new Set()); setSemChamada(false); setHabId(''); setObjetos([]); setSerieEscolhida(null); setBusca(''); };
  const alternar = (id) => setFaltas((f) => { const n = new Set(f); if (n.has(id)) n.delete(id); else n.add(id); return n; });
  const alternarObjeto = (o) => setObjetos((l) => (l.includes(o) ? l.filter((x) => x !== o) : l.length < 2 ? [...l, o] : [l[1], o]));

  const temChamada = !semChamada && alunos.length > 0;
  const temConteudo = verConteudo && hab && ativ.trim();
  const falta = verConteudo && !hab && ativ.trim() ? 'Escolha a habilidade para guardar o conteúdo.'
    : verConteudo && hab && !ativ.trim() ? 'Escreva o que foi feito na aula.'
      : !temChamada && !temConteudo ? 'Faça a chamada ou registre o conteúdo.' : null;

  const guardar = async () => {
    let r = null; const partes = [];
    if (temChamada) { r = await sge.salvarChamada({ turmaId: turma.id, turma: turma.nome, componente: turma.disciplina, dataIso: data, faltas: [...faltas] }); partes.push(`chamada (${faltas.size} falta(s))`); }
    if (temConteudo) { r = await sge.salvarRascunhoConteudo({ turmaId: turma.id, turma: turma.nome, componente: turma.disciplina, dataIso: data, habilidadeId: hab.id, objetoUm: objetos[0] || null, objetoDois: objetos[1] || null, outros: null, atividadesObs: ativ.trim() }); partes.push('conteúdo'); }
    if (r?.erro) { setMsg(r.erro); return; }
    if (r) setD(r.dados ?? r);
    setFaltas(new Set()); setAtiv(''); setHabId(''); setObjetos([]); setVerConteudo(false);
    setMsg(`Guardado: ${partes.join(' e ')}. Envie ao SGE quando tiver internet.`);
  };
  const enviar = async () => {
    setConfirmando(false);
    setOcupado(true); setMsg('Lançando na janela do SGE…');
    const r = await sge.enviarLancamentos({ salvar: true });
    setOcupado(false); setMsg(r?.erro ?? r?.mensagem ?? null); if (r?.dados) setD(r.dados);
  };
  const baixar = async () => {
    setOcupado(true); setMsg('Lendo a lista na Frequência Diária do SGE…');
    const r = await sge.baixarAlunos(turma.id, data);
    setOcupado(false); setMsg(r?.erro ?? r?.mensagem); if (r?.dados) setD(r.dados);
  };

  return (
    <div className="space-y-4">
      <section className="vidro flex flex-wrap items-center gap-3 rounded-3xl p-5">
        <p className="min-w-60 flex-1 text-sm text-tinta-suave">Funciona sem internet. Marque as faltas, registre o conteúdo e guarde. Depois, com internet, <b>Enviar ao SGE</b> lança tudo de uma vez.</p>
        {pendentes > 0 && (
          <button type="button" disabled={ocupado} onClick={() => setConfirmando(true)} className="flex items-center gap-2 rounded-full bg-tinta px-5 py-2.5 text-sm font-semibold text-white disabled:opacity-40">
            <Send size={16} /> Enviar ao SGE ({pendentes})
          </button>
        )}
        {confirmando && <ConfirmarEnvio conteudos={d.conteudos.filter((x) => x.status !== 'ENVIADO').length} chamadas={d.chamadas.filter((x) => x.status !== 'ENVIADO').length} aoCancelar={() => setConfirmando(false)} aoConfirmar={enviar} />}
        {msg && <p role="status" className="w-full rounded-2xl bg-white/70 px-4 py-2 text-sm">{msg}</p>}
      </section>

      {!d.turmas.length ? (
        <p className="vidro rounded-3xl p-5 text-tinta-suave">Suas turmas ainda não estão neste computador. Entre no SGE no perfil Servidor e sincronize uma vez: o app guarda as turmas e as listas de estudantes sozinho.</p>
      ) : (
        <>
          <Passo n={1} titulo="Qual aula?">
            <div className="flex flex-wrap gap-2">
              {d.turmas.map((t) => { const k = `${t.id}|${t.disciplina}`; return <Pilula key={k} ativo={k === turmaK} onClick={() => trocarTurma(k)}>{t.nome.split('/')[0]} · {ROTULOS[componenteDe(t.disciplina)] ?? t.disciplina}</Pilula>; })}
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <Pilula ativo={data === hojeIso()} onClick={() => setData(hojeIso())}>Hoje</Pilula>
              <Pilula ativo={data === hojeIso(-1)} onClick={() => setData(hojeIso(-1))}>Ontem</Pilula>
              <input type="date" aria-label="Outro dia" value={data} onChange={(e) => { setData(e.target.value); setFaltas(new Set()); }} className={`${CAMPO} max-w-48`} />
            </div>
          </Passo>

          <Passo n={2} titulo="Chamada">
            {!alunos.length ? (
              <div className="flex flex-wrap items-center gap-3">
                <p className="flex-1 text-sm text-tinta-suave">A lista de estudantes desta turma ainda não chegou. Ela é baixada sozinha quando o app sincroniza no perfil Servidor.</p>
                <button type="button" disabled={ocupado} onClick={baixar} className="flex items-center gap-2 rounded-full bg-white/80 px-4 py-2 text-sm font-semibold ring-1 ring-white disabled:opacity-40"><Download size={16} /> Baixar agora pelo SGE</button>
              </div>
            ) : semChamada ? (
              <div className="flex items-center gap-3 text-sm"><span className="flex-1">Sem chamada nesta aula.</span><button type="button" onClick={() => setSemChamada(false)} className="underline">Fazer chamada</button></div>
            ) : (
              <>
                <div className="flex items-center gap-3 text-sm">
                  <span className="flex-1">Clique em quem faltou</span>
                  <b className={faltas.size ? 'text-pendente-forte' : 'text-emdia-texto'}>{alunos.length - faltas.size} presentes · {faltas.size} faltas</b>
                </div>
                <div className="grid gap-1.5 [grid-template-columns:repeat(auto-fill,minmax(260px,1fr))]">
                  {alunos.map((a) => {
                    const f = faltas.has(a.id);
                    return (
                      <button key={a.id} type="button" onClick={() => alternar(a.id)} aria-pressed={f}
                        className={`flex min-h-11 items-center gap-3 rounded-xl px-3 py-2 text-left text-sm ring-1 transition ${f ? 'bg-rose-50 ring-rose-200' : 'bg-white/80 ring-white hover:bg-white'}`}>
                        <span className="w-6 text-xs text-tinta-suave tabular-nums">{a.numero}</span>
                        <span className="min-w-0 flex-1 truncate">{a.nome}</span>
                        <span className={`text-xs font-semibold ${f ? 'text-pendente-forte' : 'text-emdia-texto'}`}>{f ? 'Faltou' : 'Presente'}</span>
                      </button>
                    );
                  })}
                </div>
                <div className="flex items-center gap-3 text-xs text-tinta-suave">
                  <span className="flex-1">{listaEm ? `Lista do SGE de ${new Date(listaEm).toLocaleDateString('pt-BR')}` : ''}</span>
                  <button type="button" onClick={() => { setSemChamada(true); setFaltas(new Set()); }} className="underline">Não fazer chamada</button>
                </div>
              </>
            )}
          </Passo>

          <Passo n={3} titulo="Conteúdo (opcional)">
            {!verConteudo ? (
              <button type="button" onClick={() => setVerConteudo(true)} className="w-full rounded-xl bg-white/80 px-4 py-2.5 text-sm font-semibold ring-1 ring-white hover:bg-white">Registrar o conteúdo com a Matriz</button>
            ) : (
              <div className="space-y-3">
                {!serieDe(turma?.nome) && (
                  <label className="block text-sm"><span className="mb-1 block font-medium">Ano ou série da turma</span>
                    <select value={serieEscolhida ?? ''} onChange={(e) => { setSerieEscolhida(e.target.value || null); setHabId(''); }} className={CAMPO}>
                      <option value="">Escolha</option>{series.map((s) => <option key={s} value={s}>{s.endsWith('ª') ? `${s} série (EM)` : s}</option>)}
                    </select>
                  </label>
                )}
                <label className="block text-sm"><span className="mb-1 block font-medium">Habilidade de {ROTULOS[comp] ?? turma?.disciplina}{serie ? ` · ${serie}` : ''}</span>
                  <input value={busca} onChange={(e) => setBusca(e.target.value)} placeholder="Buscar pelo código (ex.: EM13CNT101) ou por uma palavra" className={CAMPO} />
                </label>
                {!hab ? (
                  <div className="max-h-72 space-y-1 overflow-y-auto">
                    {serie && !filtradas.length && <p className="text-sm text-tinta-suave">Nada encontrado na Matriz.</p>}
                    {filtradas.slice(0, 80).map((h) => (
                      <button key={h.id} type="button" onClick={() => { setHabId(h.id); setObjetos([]); }} className="block w-full rounded-xl bg-white/70 px-3 py-2 text-left text-sm ring-1 ring-white hover:bg-white">
                        <b>{h.codigo}</b>{h.bimestre ? <span className="text-tinta-suave"> · {h.bimestre}º bim.</span> : null} · {(h.objetos?.[comp] ?? [])[0] ?? h.texto}
                      </button>
                    ))}
                  </div>
                ) : (
                  <div className="space-y-2">
                    <div className="flex items-start gap-3 rounded-xl bg-white/80 p-3 text-sm ring-1 ring-white">
                      <p className="flex-1"><b>{hab.codigo}</b> {hab.texto}</p>
                      <button type="button" onClick={() => { setHabId(''); setObjetos([]); }} className="text-xs underline">Trocar</button>
                    </div>
                    {listaObjetos.length > 0 && <p className="text-sm font-medium">Objetos de conhecimento (até 2)</p>}
                    {listaObjetos.map((o) => {
                      const m = objetos.includes(o);
                      return (
                        <button key={o} type="button" onClick={() => alternarObjeto(o)} aria-pressed={m} className={`flex w-full items-start gap-2 rounded-xl px-3 py-2 text-left text-sm ring-1 ${m ? 'bg-lavanda/20 ring-lavanda' : 'bg-white/70 ring-white hover:bg-white'}`}>
                          <span className="mt-0.5 w-4">{m ? <Check size={14} /> : '○'}</span><span className="flex-1">{o}</span>
                        </button>
                      );
                    })}
                  </div>
                )}
                <label className="block text-sm"><span className="mb-1 block font-medium">O que foi feito na aula</span>
                  <textarea value={ativ} onChange={(e) => setAtiv(e.target.value)} rows={3} className="w-full rounded-xl bg-white px-3 py-2 text-sm ring-1 ring-tinta/10 outline-none focus:ring-lavanda" />
                </label>
              </div>
            )}
          </Passo>

          <div className="flex flex-wrap items-center gap-3">
            <button type="button" disabled={!!falta || ocupado} onClick={guardar} className="flex items-center gap-2 rounded-full bg-tinta px-6 py-3 text-sm font-semibold text-white disabled:opacity-40"><Save size={16} /> Guardar aula</button>
            {falta && (alunos.length > 0 || verConteudo) && <span className="text-sm text-tinta-suave">{falta}</span>}
          </div>
        </>
      )}

      <Guardadas d={d} aoRemover={async (tipo, id) => { const r = await sge.removerLancamento(tipo, id); if (r && !r.erro) setD(r); }} aoLimpar={async () => { const r = await sge.limparLancamentos(); if (r && !r.erro) setD(r); }} />
    </div>
  );
}

/** Chamada e conteúdo do mesmo dia e turma aparecem juntos. */
function Guardadas({ d, aoRemover, aoLimpar }) {
  const itens = useMemo(() => {
    const conteudos = [...d.conteudos];
    const r = d.chamadas.map((c) => {
      const i = conteudos.findIndex((x) => x.turmaId === c.turmaId && x.dataIso === c.dataIso && componenteDe(x.componente) === componenteDe(c.componente));
      const par = i >= 0 ? conteudos.splice(i, 1)[0] : null;
      return { dataIso: c.dataIso, turma: c.turma, componente: c.componente, chamada: c, conteudo: par };
    }).concat(conteudos.map((x) => ({ dataIso: x.dataIso, turma: x.turma, componente: x.componente, chamada: null, conteudo: x })));
    const enviado = (i) => [i.chamada, i.conteudo].every((x) => !x || x.status === 'ENVIADO');
    return r.map((i) => ({ ...i, enviado: enviado(i) })).sort((a, b) => (a.enviado - b.enviado) || b.dataIso.localeCompare(a.dataIso));
  }, [d]);
  if (!itens.length) return null;
  const hab = (id) => d.matriz.find((h) => h.id === id);
  const Linha = ({ texto, x }) => { const [rot, cls] = STATUS[x.status] ?? STATUS.PENDENTE; return (<><div className="flex items-center gap-2 text-sm"><span className="flex-1">{texto}</span><span className={`rounded-full px-2.5 py-0.5 text-xs font-semibold ${cls}`}>{rot}</span></div>{x.erro && <p className="text-xs text-pendente-forte">{x.erro}</p>}</>); };
  return (
    <section className="space-y-2">
      <div className="flex items-center justify-between"><h2 className="text-lg font-semibold">Aulas guardadas</h2>
        {itens.some((i) => i.enviado) && <button type="button" onClick={aoLimpar} className="text-sm text-tinta-suave underline">Limpar enviadas</button>}</div>
      {itens.map((i) => (
        <article key={`${i.chamada?.id ?? ''}${i.conteudo?.id ?? ''}`} className="vidro space-y-1.5 rounded-2xl p-4">
          <div className="flex items-center gap-2">
            <b className="flex-1">{diaCurto(i.dataIso)} · {i.turma.split('/')[0]} · {ROTULOS[componenteDe(i.componente)] ?? i.componente}</b>
            <button type="button" aria-label="Excluir" onClick={async () => { if (i.chamada) await aoRemover('chamada', i.chamada.id); if (i.conteudo) await aoRemover('conteudo', i.conteudo.id); }} className="rounded-full p-1.5 text-tinta-suave hover:bg-white/70"><Trash2 size={15} /></button>
          </div>
          {i.chamada && <Linha texto={`Chamada · ${i.chamada.faltas.length} falta(s)`} x={i.chamada} />}
          {i.conteudo && <Linha texto={`Conteúdo · ${hab(i.conteudo.habilidadeId)?.codigo ?? ''}`} x={i.conteudo} />}
        </article>
      ))}
    </section>
  );
}
