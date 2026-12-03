import { useEffect, useMemo, useState } from 'react';
import { Send, Trash2, Download, Save } from 'lucide-react';
import { sge } from '../lib/sge';

const CAMPO = 'h-10 w-full rounded-xl bg-white px-3 text-sm ring-1 ring-tinta/10 outline-none focus:ring-lavanda';
const brData = (iso) => (iso ? iso.split('-').reverse().join('/') : '');
const hojeIso = () => { const d = new Date(); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`; };
const chaveComp = (t = '') => t.normalize('NFD').replace(/\p{M}+/gu, '').toUpperCase().trim();
const serieDe = (nome = '') => { const m = /^\s*([123])\d\./.exec(nome); return m ? `${m[1]}ª` : null; };
const STATUS = { PENDENTE: ['Neste computador', 'text-tinta-suave'], PREENCHIDO: ['Preenchido, falta salvar', 'text-alerta-texto'], ENVIADO: ['Salvo no SGE', 'text-emdia-texto'], ERRO: ['Não enviado', 'text-pendente-forte'] };
const AVISO_ENVIO = 'O app vai abrir o SGE, preencher e SALVAR em seu nome. Itens já lançados no SGE não são alterados. Deixe a janela do SGE aberta no perfil Servidor até terminar. Continuar?';

function Pilula({ ativo, onClick, children }) {
  return <button type="button" onClick={onClick} aria-pressed={ativo} className={`rounded-full px-4 py-2 text-sm font-medium transition ${ativo ? 'bg-tinta text-white' : 'bg-white/70 text-tinta-suave ring-1 ring-white hover:bg-white'}`}>{children}</button>;
}
function Rotulo({ texto, children }) { return <label className="block text-sm"><span className="mb-1 block font-medium">{texto}</span>{children}</label>; }

/** Professor: rascunhos de conteúdo (Matriz) e chamada feitos sem internet, enviados ao SGE depois. */
export function Lancar() {
  const [d, setD] = useState(null);
  const [aba, setAba] = useState('conteudo');
  const [msg, setMsg] = useState(null);
  const [ocupado, setOcupado] = useState(false);
  const carregar = async () => { const r = await sge.lancamentos(); if (r && !r.erro) setD(r); else if (r?.erro) setMsg(r.erro); };
  useEffect(() => { carregar(); }, []);
  if (!d) return null;
  const aplicar = (r) => { if (r?.erro) setMsg(r.erro); else if (r) setD(r.dados ?? r); };
  const enviar = async (opcoes, confirmar = true) => {
    if (confirmar && !window.confirm(AVISO_ENVIO)) return;
    setOcupado(true); setMsg('Trabalhando na janela do SGE…');
    const r = await sge.enviarLancamentos(opcoes);
    setOcupado(false); setMsg(r?.erro ?? r?.mensagem ?? null); if (r?.dados) setD(r.dados);
  };
  const pendentes = d.conteudos.filter((x) => x.status !== 'ENVIADO').length + d.chamadas.filter((x) => x.status !== 'ENVIADO').length;

  return (
    <div className="space-y-4">
      <section className="vidro rounded-3xl p-5">
        <p className="text-sm text-tinta-suave">Escreva o conteúdo e marque a chamada agora, mesmo sem internet. Depois use <b>Enviar ao SGE</b>: o app abre a turma no SGE, preenche e salva. Antes de salvar ele sempre pede confirmação, e nunca altera o que já está lançado.</p>
        <div className="mt-4 flex flex-wrap items-center gap-2">
          <Pilula ativo={aba === 'conteudo'} onClick={() => setAba('conteudo')}>Conteúdo (Matriz)</Pilula>
          <Pilula ativo={aba === 'chamada'} onClick={() => setAba('chamada')}>Chamada</Pilula>
          <div className="flex-1" />
          <button type="button" disabled={!pendentes || ocupado} onClick={() => enviar({})} className="flex items-center gap-2 rounded-full bg-tinta px-5 py-2 text-sm font-semibold text-white disabled:opacity-40">
            <Send size={16} /> Enviar tudo ao SGE ({pendentes})
          </button>
        </div>
        {msg && <p role="status" className="mt-3 rounded-2xl bg-white/70 px-4 py-2 text-sm">{msg}</p>}
      </section>
      {!d.turmas.length && <p className="vidro rounded-3xl p-5 text-tinta-suave">Sincronize primeiro, para o app conhecer suas turmas.</p>}
      {aba === 'conteudo' ? <FormConteudo d={d} aoSalvar={async (r) => aplicar(await sge.salvarRascunhoConteudo(r))} />
        : <FormChamada d={d} ocupado={ocupado} aoMsg={setMsg} aoDados={setD} aoSalvar={async (c) => aplicar(await sge.salvarChamada(c))} />}
      <Lista d={d} aba={aba} ocupado={ocupado} aoEnviar={enviar} aoRemover={async (t, id) => aplicar(await sge.removerLancamento(t, id))} aoLimpar={async () => aplicar(await sge.limparLancamentos())} />
    </div>
  );
}

function SeletorTurma({ turmas, valor, aoMudar, filtro = () => true }) {
  const lista = turmas.filter(filtro);
  return (
    <select aria-label="Turma" value={valor} onChange={(e) => aoMudar(e.target.value)} className={CAMPO}>
      <option value="">Escolha a turma</option>
      {lista.map((t) => <option key={`${t.id}|${t.disciplina}`} value={`${t.id}|${t.disciplina}`}>{t.nome.split('/')[0]} · {t.disciplina}</option>)}
    </select>
  );
}

function FormConteudo({ d, aoSalvar }) {
  const [turmaK, setTurmaK] = useState('');
  const [data, setData] = useState(hojeIso());
  const [habId, setHabId] = useState('');
  const [obj1, setObj1] = useState(''); const [obj2, setObj2] = useState('');
  const [outros, setOutros] = useState(''); const [ativ, setAtiv] = useState('');
  const turma = d.turmas.find((t) => `${t.id}|${t.disciplina}` === turmaK);
  const comp = chaveComp(turma?.disciplina);
  const serie = serieDe(turma?.nome);
  const habs = useMemo(() => d.matriz.filter((h) => h.serie === serie && h.objetos?.[comp]?.length), [d.matriz, serie, comp]);
  const hab = habs.find((h) => h.id === habId);
  const objetos = hab?.objetos?.[comp] ?? [];
  const valido = turma && data && hab && ativ.trim();
  return (
    <section className="vidro grid gap-3 rounded-3xl p-5 md:grid-cols-2">
      <Rotulo texto="Turma"><SeletorTurma turmas={d.turmas} valor={turmaK} aoMudar={(v) => { setTurmaK(v); setHabId(''); setObj1(''); setObj2(''); }} filtro={(t) => ['QUIMICA', 'FISICA', 'BIOLOGIA'].includes(chaveComp(t.disciplina))} /></Rotulo>
      <Rotulo texto="Data da aula"><input type="date" value={data} onChange={(e) => setData(e.target.value)} className={CAMPO} /></Rotulo>
      <Rotulo texto={`Habilidade da Matriz${serie ? ` (${serie} série)` : ''}`}>
        <select value={habId} onChange={(e) => { setHabId(e.target.value); setObj1(''); setObj2(''); }} disabled={!turma} className={CAMPO}>
          <option value="">{turma ? (habs.length ? 'Escolha a habilidade' : 'Sem habilidades da Matriz para esta turma') : 'Escolha a turma antes'}</option>
          {habs.map((h) => <option key={h.id} value={h.id}>{h.codigo} · {h.objetos[comp][0]}</option>)}
        </select>
      </Rotulo>
      <div className="grid grid-cols-2 gap-2">
        <Rotulo texto="Objeto 1"><select value={obj1} onChange={(e) => setObj1(e.target.value)} disabled={!hab} className={CAMPO}><option value="">—</option>{objetos.map((o) => <option key={o}>{o}</option>)}</select></Rotulo>
        <Rotulo texto="Objeto 2"><select value={obj2} onChange={(e) => setObj2(e.target.value)} disabled={!hab} className={CAMPO}><option value="">—</option>{objetos.map((o) => <option key={o}>{o}</option>)}</select></Rotulo>
      </div>
      {hab && <p className="text-xs text-tinta-suave md:col-span-2">{hab.texto}</p>}
      <Rotulo texto="Outros (opcional)"><input value={outros} onChange={(e) => setOutros(e.target.value)} className={CAMPO} /></Rotulo>
      <Rotulo texto="Atividades / observações"><textarea value={ativ} onChange={(e) => setAtiv(e.target.value)} rows={3} className="w-full rounded-xl bg-white px-3 py-2 text-sm ring-1 ring-tinta/10 outline-none focus:ring-lavanda" /></Rotulo>
      <div className="md:col-span-2">
        <button type="button" disabled={!valido} onClick={async () => { await aoSalvar({ turmaId: turma.id, turma: turma.nome, componente: turma.disciplina, dataIso: data, habilidadeId: hab.id, objetoUm: obj1 || null, objetoDois: obj2 || null, outros: outros.trim() || null, atividadesObs: ativ.trim() }); setAtiv(''); setOutros(''); }}
          className="flex items-center gap-2 rounded-full bg-tinta px-5 py-2 text-sm font-semibold text-white disabled:opacity-40"><Save size={16} /> Guardar rascunho</button>
      </div>
    </section>
  );
}

function FormChamada({ d, ocupado, aoMsg, aoDados, aoSalvar }) {
  const [turmaK, setTurmaK] = useState('');
  const [data, setData] = useState(hojeIso());
  const [faltas, setFaltas] = useState(new Set());
  const [baixando, setBaixando] = useState(false);
  const turma = d.turmas.find((t) => `${t.id}|${t.disciplina}` === turmaK);
  const alunos = turma ? d.alunos?.[turma.id]?.alunos ?? [] : [];
  const alternar = (id) => setFaltas((f) => { const n = new Set(f); if (n.has(id)) n.delete(id); else n.add(id); return n; });
  const baixar = async () => {
    setBaixando(true); aoMsg('Abrindo a Frequência Diária no SGE…');
    const r = await sge.baixarAlunos(turma.id, data);
    setBaixando(false); aoMsg(r?.erro ?? r?.mensagem); if (r?.dados) aoDados(r.dados);
  };
  return (
    <section className="vidro space-y-3 rounded-3xl p-5">
      <div className="grid gap-3 md:grid-cols-[2fr_1fr_auto] md:items-end">
        <Rotulo texto="Turma"><SeletorTurma turmas={d.turmas} valor={turmaK} aoMudar={(v) => { setTurmaK(v); setFaltas(new Set()); }} /></Rotulo>
        <Rotulo texto="Data da aula"><input type="date" value={data} onChange={(e) => { setData(e.target.value); setFaltas(new Set()); }} className={CAMPO} /></Rotulo>
        <button type="button" disabled={!turma || !data || baixando || ocupado} onClick={baixar} className="flex h-10 items-center gap-2 rounded-full bg-white/80 px-4 text-sm font-semibold ring-1 ring-white disabled:opacity-40">
          <Download size={16} /> {alunos.length ? 'Atualizar lista' : 'Baixar lista do SGE'}
        </button>
      </div>
      {turma && !alunos.length && <p className="text-sm text-tinta-suave">Baixe a lista de alunos uma vez, com internet e numa data com aula da turma. Depois ela fica neste computador.</p>}
      {alunos.length > 0 && (
        <>
          <p className="text-sm font-medium">Clique em quem faltou ({faltas.size} falta(s)).</p>
          <div className="grid gap-1.5 [grid-template-columns:repeat(auto-fill,minmax(260px,1fr))]">
            {alunos.map((a) => {
              const falta = faltas.has(a.id);
              return (
                <button key={a.id} type="button" onClick={() => alternar(a.id)} aria-pressed={falta}
                  className={`flex min-h-11 items-center gap-3 rounded-xl px-3 py-2 text-left text-sm ring-1 transition ${falta ? 'bg-rose-50 ring-rose-200' : 'bg-white/80 ring-white hover:bg-white'}`}>
                  <span className="w-6 text-xs text-tinta-suave tabular-nums">{a.numero}</span>
                  <span className="min-w-0 flex-1 truncate">{a.nome}</span>
                  <span className={`text-xs font-semibold ${falta ? 'text-pendente-forte' : 'text-emdia-texto'}`}>{falta ? 'Falta' : 'Presente'}</span>
                </button>
              );
            })}
          </div>
          <button type="button" onClick={async () => { await aoSalvar({ turmaId: turma.id, turma: turma.nome, componente: turma.disciplina, dataIso: data, faltas: [...faltas] }); setFaltas(new Set()); aoMsg('Chamada guardada neste computador.'); }}
            className="flex items-center gap-2 rounded-full bg-tinta px-5 py-2 text-sm font-semibold text-white"><Save size={16} /> Guardar chamada</button>
        </>
      )}
    </section>
  );
}

function Lista({ d, aba, ocupado, aoEnviar, aoRemover, aoLimpar }) {
  const tipo = aba === 'conteudo' ? 'conteudo' : 'chamada';
  const itens = (aba === 'conteudo' ? d.conteudos : d.chamadas).slice().sort((a, b) => a.dataIso.localeCompare(b.dataIso));
  const hab = (id) => d.matriz.find((h) => h.id === id);
  if (!itens.length) return null;
  return (
    <section className="space-y-2">
      <div className="flex items-center justify-between"><h2 className="text-lg font-semibold">{aba === 'conteudo' ? 'Rascunhos de conteúdo' : 'Chamadas guardadas'}</h2>
        {itens.some((x) => x.status === 'ENVIADO') && <button type="button" onClick={aoLimpar} className="text-sm text-tinta-suave underline">Limpar enviados</button>}</div>
      {itens.map((x) => {
        const [rot, cor] = STATUS[x.status] ?? STATUS.PENDENTE;
        return (
          <article key={x.id} className="vidro rounded-2xl p-4">
            <div className="flex flex-wrap items-center gap-2">
              <b>{brData(x.dataIso)} · {x.turma.split('/')[0]} · {x.componente}</b>
              <span className={`text-xs font-semibold ${cor}`}>{rot}</span>
              <div className="flex-1" />
              {x.status !== 'ENVIADO' && <>
                <button type="button" disabled={ocupado} onClick={() => aoEnviar({ tipo, id: x.id, salvar: false }, false)} className="rounded-full bg-white/80 px-3 py-1.5 text-xs font-semibold ring-1 ring-white disabled:opacity-40">Só preencher</button>
                <button type="button" disabled={ocupado} onClick={() => aoEnviar({ tipo, id: x.id, salvar: true })} className="flex items-center gap-1 rounded-full bg-tinta px-3 py-1.5 text-xs font-semibold text-white disabled:opacity-40"><Send size={13} /> Enviar ao SGE</button>
              </>}
              <button type="button" aria-label="Excluir" onClick={() => aoRemover(tipo, x.id)} className="rounded-full p-1.5 text-tinta-suave hover:bg-white/70"><Trash2 size={15} /></button>
            </div>
            <p className="mt-1 text-sm text-tinta-suave">
              {aba === 'conteudo' ? `${hab(x.habilidadeId)?.codigo ?? '?'}${x.objetoUm ? ` · ${x.objetoUm}` : ''} · ${x.atividadesObs}` : `${x.faltas.length} falta(s)`}
            </p>
            {x.erro && <p className="mt-1 text-sm text-pendente-forte">{x.erro}</p>}
          </article>
        );
      })}
    </section>
  );
}
