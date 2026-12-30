import { createContext, useContext, useEffect, useMemo, useState } from 'react';
import { FileSpreadsheet, FileText, FolderOpen, LogOut, Trash2, Info, TrendingDown, TrendingUp, RefreshCw, Cloud, CloudUpload, CloudDownload, RefreshCcw, Bell, Palette, CalendarDays, School, HardDrive, KeyRound, UserRound, Users } from 'lucide-react';
import { referenciaSemanal, diferencas } from '../lib/comparacao.mjs';
import CartaoTurma from '../components/CartaoTurma';
import { GradeResumo } from '../components/CardsTopo';
import * as Interruptor from '@radix-ui/react-switch';
import GraficoBarras from '../components/GraficoBarras';
import { sge, diaMes, frasesPendencia } from '../lib/sge';
import { aplicarTema, aplicarPaleta, PALETAS } from '../lib/tema';
import Parabens, { marcarPendente } from '../components/Parabens';
import ColunaHoje from '../components/ColunaHoje';
import CentralDeAjuda from './Ajuda';
import { pedirConfirmacao } from '../components/Confirmacao';
import { CriarSenhaBackup, AbrirBackup } from '../components/SenhaBackup';

const PESO = { pendente: 0, erro: 1, 'em-dia': 2 };
const ordenar = (lista) => [...lista].sort((a, b) => PESO[a.status] - PESO[b.status]
  || (b.pendentes?.length ?? 0) - (a.pendentes?.length ?? 0) || a.nome.localeCompare(b.nome));

function GradeTurmas({ turmas, aoAbrir, vazio = 'Nenhuma turma encontrada.' }) {
  if (!turmas.length) return <p className="rounded-2xl bg-white/60 p-6 text-center text-tinta-suave">{vazio}</p>;
  return (
    <div className="grid grid-cols-[repeat(auto-fill,minmax(220px,1fr))] gap-3">
      {turmas.map((t, i) => <CartaoTurma key={`${t.id}/${t.disciplina}`} turma={t} indice={i} aoAbrir={aoAbrir} />)}
    </div>
  );
}

function Titulo({ children, direita }) {
  return (
    <div className="mt-8 mb-3 flex items-baseline justify-between first:mt-0">
      <h2 className="text-lg font-semibold">{children}</h2>
      {direita && <span className="text-sm text-tinta-suave">{direita}</span>}
    </div>
  );
}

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

/* ---------- Turmas ---------- */
const FILTROS = [
  { id: 'todas', rotulo: 'Todas', f: () => true },
  { id: 'pendente', rotulo: 'Pendentes', f: (t) => t.status === 'pendente' },
  { id: 'em-dia', rotulo: 'Em dia', f: (t) => t.status === 'em-dia' },
  { id: 'erro', rotulo: 'Não lidas', f: (t) => t.status === 'erro' },
];

/** Filtros por tipo de pendência (só aparecem os que têm alguma turma). */
const TIPOS = [
  { chave: 'conteudo', rotulo: 'Sem conteúdo' }, { chave: 'atividades', rotulo: 'Sem descrição' },
  { chave: 'frequencia', rotulo: 'Sem chamada' }, { chave: 'planoAula', rotulo: 'Plano de aula' },
  { chave: 'planoCurso', rotulo: 'Plano de curso' }, { chave: 'pei', rotulo: 'PEI' },
];

export function Turmas({ turmas, aoAbrir }) {
  const [filtro, setFiltro] = useState('todas');
  const [tipo, setTipo] = useState(null);
  const [porEscola, setPorEscola] = useState(true);
  const comTipo = (t, k) => (t.contagens?.[k] ?? 0) > 0;
  const tipos = TIPOS.map((x) => ({ ...x, n: turmas.filter((t) => comTipo(t, x.chave)).length })).filter((x) => x.n > 0);
  const lista = turmas.filter(FILTROS.find((x) => x.id === filtro).f).filter((t) => !tipo || comTipo(t, tipo));
  const grupos = porEscola ? Object.entries(Object.groupBy?.(lista, (t) => t.escola || 'Sem escola') ?? { Todas: lista }) : [['', lista]];
  return (
    <>
      <div className="mb-5 flex flex-wrap items-center gap-2">
        {FILTROS.map((x) => {
          const n = turmas.filter(x.f).length;
          const sel = filtro === x.id;
          return (
            <button key={x.id} type="button" onClick={() => setFiltro(x.id)} aria-pressed={sel}
              className={`rounded-full px-4 py-2 text-sm font-medium transition-all duration-200 ease-(--ease-mola) active:scale-[0.96] ${sel ? 'bg-tinta text-white shadow-sm' : 'bg-white/70 text-tinta-suave ring-1 ring-white hover:-translate-y-0.5 hover:bg-white'}`}>
              {x.rotulo} <span className={`ml-1 tabular-nums ${sel ? 'text-white/70' : ''}`}>{n}</span>
            </button>
          );
        })}
        <label className="ml-auto flex items-center gap-2 text-sm text-tinta-suave">
          <input type="checkbox" checked={porEscola} onChange={(e) => setPorEscola(e.target.checked)} className="size-4 accent-lavanda" />
          Agrupar por escola
        </label>
      </div>
      {tipos.length > 0 && (
        <div role="group" aria-label="Filtrar por tipo de pendência" className="-mt-2 mb-5 flex flex-wrap items-center gap-1.5">
          <span className="mr-1 text-xs text-tinta-suave">Pendência:</span>
          {tipos.map((x) => {
            const sel = tipo === x.chave;
            return (
              <button key={x.chave} type="button" aria-pressed={sel} onClick={() => setTipo(sel ? null : x.chave)}
                className={`rounded-full px-3 py-1.5 text-xs font-medium transition-colors ${sel ? 'bg-pendente-forte text-[#fff]' : 'bg-rose-50 text-pendente-forte hover:bg-rose-100'}`}>
                {x.rotulo} <span className="tabular-nums opacity-80">{x.n}</span>
              </button>
            );
          })}
          {tipo && <button type="button" onClick={() => setTipo(null)} className="ml-1 text-xs text-tinta-suave underline-offset-2 hover:underline">Limpar</button>}
        </div>
      )}
      {grupos.map(([escola, ts]) => (
        <section key={escola} className="mb-6">
          {escola && <Titulo direita={`${ts.length} ${ts.length === 1 ? 'turma' : 'turmas'}`}>{escola}</Titulo>}
          <GradeTurmas turmas={ordenar(ts)} aoAbrir={aoAbrir} />
        </section>
      ))}
    </>
  );
}

/* ---------- Histórico ---------- */
export function Historico() {
  const [lista, setLista] = useState(null);
  useEffect(() => { sge.obterHistorico().then(setLista); }, []);
  const zerar = async () => { if (await pedirConfirmacao({ titulo: 'Zerar o histórico de sincronizações?', texto: 'Apaga só o histórico deste computador. O painel atual e os dados no SGE não são afetados.', sim: 'Zerar', perigo: true })) { await sge.zerarHistorico(); setLista([]); } };
  // Uma barra por dia: o último registro de cada dia.
  const porDia = useMemo(() => {
    const m = new Map();
    for (const h of lista ?? []) m.set(h.em.slice(0, 10), h);
    return [...m.entries()].slice(-30);
  }, [lista]);
  if (!lista) return null;
  if (!lista.length) return <p className="rounded-2xl bg-white/60 p-6 text-center text-tinta-suave">O histórico começa a ser registrado a partir da próxima sincronização.</p>;
  const ultimo = lista[lista.length - 1];
  const ref = referenciaSemanal(lista.slice(0, -1));
  const semana = ref && ref.porTurma && ultimo.porTurma ? diferencas(ultimo.porTurma, ref.porTurma) : null;
  return (
    <>
      <div data-nao-imprimir className="mb-3 flex justify-end"><Botao icone={Trash2} perigo onClick={zerar}>Zerar histórico</Botao></div>
      {semana && (
        <section className="surgir vidro mb-5 rounded-3xl p-6">
          <h2 className="text-[15px] font-semibold">Desde a semana passada <span className="font-normal text-tinta-suave">· comparado com {new Date(ref.em).toLocaleDateString('pt-BR', { day: '2-digit', month: '2-digit' })}</span></h2>
          <p className="mt-1 text-sm text-tinta-suave">Dias sem conteúdo: de {semana.totalAntes} para <b className="text-tinta">{semana.totalAgora}</b>.</p>
          <div className="mt-3 grid gap-4 md:grid-cols-2">
            <Variacao icone={TrendingDown} cor="text-emdia-texto" titulo="Melhoraram" vazio="Nenhuma turma reduziu." itens={semana.melhoraram} />
            <Variacao icone={TrendingUp} cor="text-pendente" titulo="Pioraram" vazio="Nenhuma turma piorou." itens={semana.pioraram} />
          </div>
        </section>
      )}
      <section className="surgir vidro rounded-3xl p-6">
        <div className="flex items-baseline justify-between">
          <h2 className="text-[15px] font-semibold">Dias sem conteúdo ao longo do tempo</h2>
          <span className="text-xs text-tinta-suave">último registro de cada dia</span>
        </div>
        <GraficoBarras descricao="Gráfico de dias sem conteúdo por dia" unidade=" dias" dados={porDia.map(([dia, h]) => ({ rotulo: dia.slice(8, 10) + '/' + dia.slice(5, 7), valor: h.dias, titulo: `${dia.split('-').reverse().join('/')}: ${h.dias} dias` }))} />
      </section>
      <Titulo direita={`${lista.length} sincronizações`}>Sincronizações</Titulo>
      <div className="overflow-hidden rounded-3xl bg-white/60">
        <table className="w-full text-sm">
          <thead className="text-left text-xs tracking-wide text-tinta-suave uppercase">
            <tr><th className="px-5 py-3">Quando</th><th className="px-3 py-3 text-right">Dias sem conteúdo</th><th className="px-3 py-3 text-right">Pendentes</th><th className="px-3 py-3 text-right">Em dia</th><th className="px-5 py-3 text-right">Não lidas</th></tr>
          </thead>
          <tbody>
            {[...lista].reverse().slice(0, 50).map((h) => (
              <tr key={h.em} className="border-t border-white">
                <td className="px-5 py-2.5">{new Date(h.em).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' })}</td>
                <td className="px-3 py-2.5 text-right font-semibold tabular-nums">{h.dias}</td>
                <td className="px-3 py-2.5 text-right tabular-nums text-pendente">{h.pendentes}</td>
                <td className="px-3 py-2.5 text-right tabular-nums text-emdia-texto">{h.emDia}</td>
                <td className="px-5 py-2.5 text-right tabular-nums text-alerta-texto">{h.erros || '—'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  );
}

function Variacao({ icone: Icone, cor, titulo, itens, vazio }) {
  return (
    <div>
      <h3 className={`flex items-center gap-1.5 text-sm font-semibold ${cor}`}><Icone size={16} aria-hidden /> {titulo}</h3>
      {itens.length === 0 ? <p className="mt-1 text-sm text-tinta-suave">{vazio}</p> : (
        <ul className="mt-1 space-y-0.5 text-sm">
          {itens.slice(0, 6).map((i) => <li key={i.chave} className="flex justify-between gap-3"><span className="truncate">{i.chave}</span><span className="tabular-nums text-tinta-suave">{i.antes} → <b className={cor}>{i.agora}</b></span></li>)}
        </ul>
      )}
    </div>
  );
}

/* ---------- Relatórios ---------- */
export function Relatorios({ painel }) {
  const [aviso, setAviso] = useState(null);
  const salvar = async (formato) => {
    setAviso(null);
    const r = await sge.salvarRelatorio(formato, { painel });
    if (r?.ok) setAviso({ ok: true, texto: `Relatório salvo em ${r.caminho}` });
    else if (r?.mensagem) setAviso({ ok: false, texto: r.mensagem });
  };
  const salvarEstudantes = async () => {
    setAviso(null);
    const r = await sge.salvarEstudantes();
    if (r?.ok) setAviso({ ok: true, texto: `${r.estudantes} ${r.estudantes === 1 ? 'estudante' : 'estudantes'} de ${r.turmas} ${r.turmas === 1 ? 'turma' : 'turmas'} em ${r.caminho}` });
    else if (r?.mensagem) setAviso({ ok: false, texto: r.mensagem });
  };
  const Opcao = ({ icone: Icone, titulo, texto, formato }) => (
    <button type="button" onClick={() => salvar(formato)} disabled={!painel}
      className="surgir vidro group flex items-start gap-4 rounded-3xl p-6 text-left transition hover:-translate-y-0.5 hover:bg-white/75 disabled:opacity-50">
      <span className="rounded-2xl bg-lavanda-clara p-3 text-lavanda-texto"><Icone size={26} /></span>
      <span><b className="block text-lg">{titulo}</b><span className="text-sm text-tinta-suave">{texto}</span></span>
    </button>
  );
  const turmas = [...(painel?.turmas ?? [])].sort((a, b) => (b.totalPendencias ?? 0) - (a.totalPendencias ?? 0) || a.nome.localeCompare(b.nome));
  const b = painel?.bimestre;
  return (
    <>
      <p className="mb-5 text-tinta-suave">{b ? `${b.numero}º bimestre (${diaMes(b.inicio)} a ${diaMes(b.fim)})` : 'Bimestre'}: o que sai no relatório. Escolha outro bimestre acima para ver e exportar.{!painel && ' Sincronize primeiro.'}</p>
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <Opcao icone={FileText} titulo="Salvar em PDF" texto="Pronto para imprimir ou enviar à coordenação." formato="pdf" />
        <Opcao icone={FileSpreadsheet} titulo="Exportar planilha" texto="Arquivo CSV que abre no Excel ou no Google Planilhas." formato="csv" />
      </div>
      <section aria-label="Lista de estudantes" className="vidro mt-4 flex flex-wrap items-center gap-4 rounded-3xl p-6">
        <span className="rounded-2xl bg-lavanda-clara p-3 text-lavanda-texto"><Users size={26} /></span>
        <span className="min-w-60 flex-1"><b className="block text-lg">Levar as turmas para o Atlas e o EducLib</b>
          <span className="text-sm text-tinta-suave">Um arquivo com número, nome e turma dos seus estudantes, para importar nos dois apps sem digitar. Guarde em local restrito e apague depois de usar.</span></span>
        <button type="button" onClick={salvarEstudantes} className="rounded-full bg-tinta/5 px-5 py-2.5 text-sm font-semibold ring-1 ring-tinta/10 transition hover:bg-tinta/10">Salvar lista</button>
      </section>
      {aviso && <p role="status" className={`mt-4 rounded-2xl px-4 py-3 text-sm ${aviso.ok ? 'bg-emerald-50 text-emerald-900' : 'bg-rose-50 text-rose-900'}`}>{aviso.texto}</p>}
      {turmas.length > 0 && (
        <section aria-label="Prévia do relatório" className="vidro mt-6 overflow-hidden rounded-3xl">
          <table className="w-full text-left text-sm">
            <caption className="px-5 pt-4 pb-2 text-left text-[15px] font-semibold">Prévia · {turmas.length} {turmas.length === 1 ? 'turma' : 'turmas'}</caption>
            <thead className="text-xs text-tinta-suave"><tr><th className="px-5 py-2 font-medium">Turma</th><th className="py-2 font-medium">Componente</th><th className="py-2 font-medium">Situação</th><th className="py-2 pr-5 font-medium">O que falta</th></tr></thead>
            <tbody>
              {turmas.map((t) => {
                const falta = frasesPendencia(t.contagens, t.modulos);
                return (
                  <tr key={`${t.id}/${t.disciplina}`} className="border-t border-tinta/[0.06] align-top">
                    <td className="px-5 py-2.5 font-medium whitespace-nowrap">{t.nome.split('/')[0]}</td>
                    <td className="py-2.5 pr-3">{t.disciplina}</td>
                    <td className={`py-2.5 pr-3 whitespace-nowrap ${t.status === 'em-dia' ? 'text-emdia-texto' : t.status === 'erro' ? 'text-alerta-texto' : 'text-pendente-forte'}`}>{t.status === 'em-dia' ? 'Em dia' : t.status === 'erro' ? 'Não lida' : `${t.totalPendencias} ${t.totalPendencias === 1 ? 'pendência' : 'pendências'}`}</td>
                    <td className="py-2.5 pr-5 text-tinta-suave">{t.status === 'erro' ? (t.erro ?? '—') : falta.length ? falta.join(' · ') : '—'}{t.pendentes?.length > 0 && <span className="block text-xs">Sem conteúdo: {t.pendentes.slice(-8).map(diaMes).join(', ')}{t.pendentes.length > 8 ? '…' : ''}</span>}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </section>
      )}
    </>
  );
}

/* ---------- Configurações ---------- */
export function Configuracoes({ logado, aoSair, atualizacao, aoVerTutorial }) {
  const [c, setC] = useState(null);
  const [categoria, setCategoria] = useState(() => { try { return localStorage.getItem('sge:config-categoria') || 'geral'; } catch { return 'geral'; } });
  const escolher = (id) => { setCategoria(id); try { localStorage.setItem('sge:config-categoria', id); } catch { /* sem armazenamento: fica só nesta sessão */ } };
  useEffect(() => { sge.obterConfig().then(setC); }, []);
  if (!c) return null;
  const sistema = c.sistema ?? 'Windows'; // nome do sistema nos textos (Windows ou Linux)
  const mudar = async (parcial) => {
    const nova = await sge.salvarConfig(parcial);
    if ('tema' in parcial) aplicarTema(nova.tema);
    if ('paleta' in parcial) aplicarPaleta(nova.paleta);
    setC(nova);
  };

  const grupos = {
    geral: (
      <>
        <Grupo titulo="Sincronização">
          <Linha titulo="Sincronizar automaticamente" texto="Além de ao abrir o app e ao voltar da suspensão.">
            <select aria-label="Intervalo de sincronização" value={c.intervaloMin} onChange={(e) => mudar({ intervaloMin: Number(e.target.value) })} className={CAMPO}>
              <option value={15}>A cada 15 min</option><option value={30}>A cada 30 min</option>
              <option value={60}>A cada 1 hora</option><option value={120}>A cada 2 horas</option><option value={0}>Só manualmente</option>
            </select>
          </Linha>
          <Linha titulo="Incluir turmas da Parte Diversificada" texto="Turmas do tipo Diversificada no SGE (ex.: 115.01, itinerários formativos). Vale a partir da próxima sincronização.">
            <Chave ligada={c.incluirDiversificada} aoMudar={(v) => mudar({ incluirDiversificada: v })} />
          </Linha>
          <Linha titulo="Incluir turmas de AEE" texto="Turmas do tipo AEE no SGE (ex.: 116.01).">
            <Chave ligada={c.incluirAee} aoMudar={(v) => mudar({ incluirAee: v })} />
          </Linha>
          <Linha titulo="Incluir turmas de Jornada Ampliada" texto="Turmas do tipo Alternativa no SGE (ex.: 1111.01, Jornada Ampliada). Vale a partir da próxima sincronização.">
            <Chave ligada={Boolean(c.incluirAlternativa)} aoMudar={(v) => mudar({ incluirAlternativa: v })} />
          </Linha>
          <Linha titulo="Verificar aulas sem descrição" texto="Aponta aulas registradas com o campo Atividades/Observações vazio (menos de 4 letras), no bimestre atual. Vale para professor e coordenação, a partir da próxima sincronização.">
            <Chave ligada={c.verificarDescricao !== false} aoMudar={(v) => mudar({ verificarDescricao: v })} />
          </Linha>
          <Linha titulo="Conferir habilidades com o plano de aula" texto="Avisa quando a habilidade de um conteúdo do bimestre não está no plano de aula do mesmo período. É só um aviso: não entra no total de pendências. Na coordenação, precisa da leitura dos planos ligada.">
            <Chave ligada={c.conferirHabilidades !== false} aoMudar={(v) => mudar({ conferirHabilidades: v })} />
          </Linha>
          <Linha titulo="Verificar todos os bimestres" texto="Aulas sem descrição e habilidades fora do plano passam a ser conferidas desde o 1º bimestre, e as aulas sem descrição entram no total. Habilidades do ano todo abrem mais planos no SGE: a sincronização fica mais lenta.">
            <Chave ligada={Boolean(c.verificarAnoTodo)} aoMudar={(v) => mudar({ verificarAnoTodo: v })} />
          </Linha>
          <Linha titulo="Verificar o Projeto Integrador" texto="Oculto por padrão. Ative para contar chamada, conteúdo e planos dele também. Vale a partir da próxima sincronização.">
            <Chave ligada={Boolean(c.incluirProjetoIntegrador)} aoMudar={(v) => mudar({ incluirProjetoIntegrador: v })} />
          </Linha>
        </Grupo>
        <Grupo titulo="Janela">
          <Linha titulo="Abrir maximizado"><Chave ligada={c.abrirMaximizado} aoMudar={(v) => mudar({ abrirMaximizado: v })} /></Linha>
          <Linha titulo={`Abrir junto com o ${sistema}`} texto={`O app abre quando você entra no ${sistema} e já sincroniza se a sessão do SGE estiver ativa.`}><Chave ligada={c.abrirComWindows} aoMudar={(v) => mudar({ abrirComWindows: v })} /></Linha>
          <Linha titulo="Manter na bandeja ao fechar" texto="Fechar a janela deixa o app ao lado do relógio, com o número de pendências no ícone. Para sair de vez: clique com o botão direito no ícone → Sair.">
            <Chave ligada={c.fecharNaBandeja} aoMudar={(v) => mudar({ fecharNaBandeja: v })} />
          </Linha>
        </Grupo>
      </>
    ),
    notificacoes: (
      <Grupo titulo="Notificações">
        <Linha titulo="Notificar pendência nova" texto={`Notificação do ${sistema} quando a sincronização achar uma pendência que não existia (se o app não estiver à sua frente).`}>
          <Chave ligada={c.notificarNovas} aoMudar={(v) => mudar({ notificarNovas: v })} />
        </Linha>
        <Linha titulo="Resumo no fim da tarde" texto="Uma notificação por dia letivo: quantas aulas você deu hoje e o que falta registrar delas.">
          <Chave ligada={c.avisoFimDia} aoMudar={(v) => mudar({ avisoFimDia: v })} />
        </Linha>
        <Linha titulo="Horário do resumo">
          <input type="time" aria-label="Horário do resumo" value={c.horaAviso} disabled={!c.avisoFimDia} onChange={(e) => e.target.value && mudar({ horaAviso: e.target.value })} className={`${CAMPO} disabled:opacity-40`} />
        </Linha>
      </Grupo>
    ),
    aparencia: (
      <Grupo titulo="Aparência">
        <Linha titulo="Cor do tema" texto="Muda o destaque e o fundo colorido que aparece através do vidro do menu e dos painéis. Vale para claro, escuro e OLED (no OLED o fundo continua preto).">
          <div role="radiogroup" aria-label="Cor do tema" className="flex flex-wrap justify-end gap-2">
            {PALETAS.map((p) => {
              const sel = (c.paleta ?? 'lavanda') === p.id;
              return (
                <button key={p.id} type="button" role="radio" aria-checked={sel} title={p.rotulo} onClick={() => mudar({ paleta: p.id })}
                  className={`flex w-[72px] flex-col items-center gap-1.5 rounded-2xl p-2 text-xs font-medium transition ${sel ? 'bg-lavanda-clara text-lavanda-texto ring-2 ring-lavanda' : 'text-tinta-suave ring-1 ring-tinta/10 hover:bg-tinta/[0.04]'}`}>
                  <span aria-hidden className="relative size-10 overflow-hidden rounded-full ring-1 ring-black/10"
                    style={{ background: `radial-gradient(circle at 20% 20%, ${p.fundo[0]}, transparent 70%), radial-gradient(circle at 85% 25%, ${p.fundo[1]}, transparent 65%), radial-gradient(circle at 60% 95%, ${p.fundo[2]}, transparent 70%), #f4f4f8` }}>
                    <span className="absolute right-1 bottom-1 size-3.5 rounded-full ring-2 ring-white" style={{ background: p.destaque }} />
                  </span>
                  {p.rotulo}
                </button>
              );
            })}
          </div>
        </Linha>
        <Linha titulo="Claro, escuro ou OLED" texto={`Do ${sistema}, claro, escuro ou escuro OLED (preto puro, economiza bateria em telas OLED).`}>
          <select aria-label="Tema" value={c.tema} onChange={(e) => mudar({ tema: e.target.value })} className={CAMPO}>
            <option value="sistema">Do {sistema}</option><option value="claro">Claro</option><option value="escuro">Escuro</option><option value="oled">Escuro OLED</option>
          </select>
        </Linha>
        <Linha titulo="Comemorar quando ficar tudo em dia" texto="Mostra um cartão de parabéns na Home e, na primeira vez que as pendências zeram, um confete rápido.">
          <Chave ligada={c.parabens !== false} aoMudar={(v) => mudar({ parabens: v })} />
        </Linha>
      </Grupo>
    ),
    calendario: (
      <Grupo titulo="Calendário escolar">
        <div className="px-4 py-3.5">
          <p className="font-medium">Dias sem aula</p>
          <p className="text-sm text-tinta-suave">Feriados nacionais, de Tocantins, Carnaval, Sexta-feira Santa e Corpus Christi já são considerados: não entram nas pendências nem geram aviso. Acrescente aqui recessos e reuniões, uma data por linha (ex.: 27/11/2026 Recesso).</p>
          <textarea aria-label="Dias sem aula" key={`s${c.versao}`} rows={3} defaultValue={c.diasSemAula} onBlur={(e) => e.target.value !== c.diasSemAula && mudar({ diasSemAula: e.target.value })} placeholder="27/11/2026 Recesso"
            className="mt-2 w-full rounded-xl bg-white px-4 py-2.5 text-sm ring-1 ring-tinta/10 outline-none focus:ring-lavanda" />
        </div>
        <div className="px-4 py-3.5">
          <p className="font-medium">Sábados letivos e feriados trabalhados</p>
          <p className="text-sm text-tinta-suave">Estas datas voltam a ser dias de aula (ex.: 21/11/2026).</p>
          <textarea aria-label="Sábados letivos e feriados trabalhados" key={`l${c.versao}`} rows={2} defaultValue={c.diasLetivos} onBlur={(e) => e.target.value !== c.diasLetivos && mudar({ diasLetivos: e.target.value })} placeholder="21/11/2026"
            className="mt-2 w-full rounded-xl bg-white px-4 py-2.5 text-sm ring-1 ring-tinta/10 outline-none focus:ring-lavanda" />
        </div>
      </Grupo>
    ),
    coordenacao: (
      <Grupo titulo="Coordenação (perfil Unidade escolar)">
        <Linha titulo="Área que você coordena" texto="Mostra só os professores e componentes da área. Vale a partir da próxima sincronização. Eletivas, Projeto de Vida e outros componentes sem área ficam de fora; a tela Frequência continua com a turma inteira. No site do SGE nada muda: ele continua mostrando a escola toda.">
          <select aria-label="Área que você coordena" value={c.coordArea ?? ''} onChange={(e) => mudar({ coordArea: e.target.value })} className={CAMPO}>
            <option value="">A escola inteira</option>
            {['Linguagens', 'Matemática', 'Ciências da Natureza', 'Ciências Humanas'].map((a) => <option key={a}>{a}</option>)}
          </select>
        </Linha>
        <Linha titulo="Ler também a Chamada" texto="Inclui as chamadas não concluídas de cada professor (bimestre atual). Faz mais consultas ao SGE; a leitura da escola fica mais lenta.">
          <Chave ligada={c.coordChamada} aoMudar={(v) => mudar({ coordChamada: v })} />
        </Linha>
        <Linha titulo="Ler também Plano de aula, Plano de curso e PEI" texto="Muitas consultas por professor e componente: a primeira leitura pode levar vários minutos.">
          <Chave ligada={c.coordPlanos} aoMudar={(v) => mudar({ coordPlanos: v })} />
        </Linha>
        <Linha titulo="Frequência entre componentes: período" texto="Período comparado ao procurar presença numa aula e falta em outra no mesmo dia. Semana é o padrão; mês e bimestre demoram mais.">
          <select aria-label="Período da frequência entre componentes" value={c.periodoConsistencia ?? 'semana'} onChange={(e) => mudar({ periodoConsistencia: e.target.value })} className={CAMPO}>
            <option value="semana">Semana (últimos 7 dias)</option><option value="mes">Mês atual</option><option value="bimestre">Bimestre atual</option>
          </select>
        </Linha>
      </Grupo>
    ),
    dados: (
      <>
        <Grupo titulo="Conta">
          <Linha titulo={logado === false ? 'Você não está conectado ao SGE' : 'Sair do SGE neste computador'} texto="Apaga a sessão do SGE guardada no app. A senha nunca é guardada.">
            <Botao icone={LogOut} onClick={aoSair} disabled={logado === false}>Sair</Botao>
          </Linha>
          <Linha titulo="Trocar de perfil no SGE" texto="Abre o SGE e clica no perfil escolhido; o próprio SGE pede para confirmar.">
            <div className="flex gap-2">
              <Botao onClick={() => sge.trocarPerfil('servidor')} disabled={logado === false}>Servidor</Botao>
              <Botao onClick={() => sge.trocarPerfil('unidade')} disabled={logado === false}>Unidade escolar</Botao>
            </div>
          </Linha>
        </Grupo>
        <BackupNuvem c={c} mudar={mudar} />
        <Grupo titulo="Dados neste computador">
          <Linha titulo="Pasta de dados" texto="Configurações, último painel e histórico ficam neste computador.">
            <Botao icone={FolderOpen} onClick={() => sge.abrirPastaDados()}>Abrir</Botao>
          </Linha>
          <Linha titulo="Zerar histórico" texto="Apaga só o histórico de sincronizações (professor e coordenação). O painel atual fica. Não afeta nada no SGE.">
            <Botao icone={Trash2} perigo onClick={async () => { if (await pedirConfirmacao({ titulo: 'Zerar o histórico de sincronizações?', texto: 'Apaga só o histórico deste computador. O painel atual e os dados no SGE não são afetados.', sim: 'Zerar', perigo: true })) await sge.zerarHistorico(); }}>Zerar</Botao>
          </Linha>
          <Linha titulo="Apagar histórico e painel salvo" texto="Não afeta nada no SGE.">
            <Botao icone={Trash2} perigo onClick={async () => { if (await pedirConfirmacao({ titulo: 'Apagar o histórico e o painel salvo?', texto: 'Apaga os dados guardados neste computador. Nada é alterado no SGE.', sim: 'Apagar', perigo: true })) await sge.apagarDados(); }}>Apagar</Botao>
          </Linha>
        </Grupo>
      </>
    ),
    sobre: (
      <>
        <Grupo titulo="Atualizações">
          <Linha titulo={`Versão ${c.versao}`} texto={textoAtualizacao(atualizacao)}>
            {atualizacao?.estado === 'pronta'
              ? <Botao icone={RefreshCw} onClick={() => sge.instalarAtualizacao()}>Reiniciar e instalar</Botao>
              : <Botao icone={RefreshCw} onClick={() => sge.verificarAtualizacao()} disabled={atualizacao?.estado === 'procurando' || atualizacao?.estado === 'baixando'}>Verificar agora</Botao>}
          </Linha>
        </Grupo>
        <Grupo titulo="Ajuda">
          <Linha titulo="Tutorial de introdução" texto="Revê o passo a passo de boas-vindas."><Botao icone={Info} onClick={aoVerTutorial}>Ver de novo</Botao></Linha>
        </Grupo>
        <CentralDeAjuda />
        <p className="flex items-center justify-center gap-2 pt-6 text-xs text-tinta-suave"><Info size={14} /> SGE Diário Desktop {c.versao} · ler as pendências nunca altera o SGE; só o “Enviar ao SGE” salva, depois da sua confirmação.</p>
      </>
    ),
  };
  const atual = CATEGORIAS.some((x) => x.id === categoria) ? categoria : 'geral';

  return (
    <div className="mx-auto grid max-w-5xl grid-cols-[210px_minmax(0,1fr)] items-start gap-6">
      <nav aria-label="Categorias das configurações" className="sticky top-0 space-y-0.5">
        {CATEGORIAS.map(({ id, rotulo, icone: Icone }) => {
          const sel = id === atual;
          return (
            <button key={id} type="button" onClick={() => escolher(id)} aria-current={sel ? 'page' : undefined}
              className={`flex w-full items-center gap-3 rounded-xl px-3 py-2 text-left text-sm transition ${sel ? 'bg-lavanda-solido font-medium text-[#fff]' : 'text-tinta hover:bg-tinta/5'}`}>
              <Icone size={17} aria-hidden className={sel ? '' : 'text-tinta-suave'} /> {rotulo}
            </button>
          );
        })}
      </nav>
      <div key={atual} className="surgir min-w-0 space-y-5">{grupos[atual]}</div>
    </div>
  );
}

/** Categorias das Configurações, na ordem da barra lateral. */
const CATEGORIAS = [
  { id: 'geral', rotulo: 'Geral', icone: RefreshCcw },
  { id: 'notificacoes', rotulo: 'Notificações', icone: Bell },
  { id: 'aparencia', rotulo: 'Aparência', icone: Palette },
  { id: 'calendario', rotulo: 'Calendário escolar', icone: CalendarDays },
  { id: 'coordenacao', rotulo: 'Coordenação', icone: School },
  { id: 'dados', rotulo: 'Conta e dados', icone: HardDrive },
  { id: 'sobre', rotulo: 'Sobre e ajuda', icone: UserRound },
];
const CAMPO = 'rounded-lg bg-white px-3 py-1.5 text-sm ring-1 ring-tinta/10 outline-none focus:ring-lavanda';

function textoAtualizacao(a) {
  if (!a) return 'O app procura versões novas sozinho e instala ao fechar.';
  return { procurando: 'Procurando versão nova…', baixando: `Baixando a versão ${a.versao}…`, pronta: `A versão ${a.versao} está pronta para instalar.`,
    atual: 'Você está na versão mais recente.', erro: a.mensagem, indisponivel: a.mensagem }[a.estado] ?? '';
}

function Grupo({ titulo, children }) {
  return (
    <section>
      <h2 className="mb-2 px-1 text-[13px] font-semibold text-tinta-suave">{titulo}</h2>
      <div className="vidro divide-y divide-tinta/[0.06] rounded-2xl">{children}</div>
    </section>
  );
}
const RotuloCtx = createContext('');
function Linha({ titulo, texto, children }) {
  return (
    <RotuloCtx.Provider value={titulo}>
    <div className="flex flex-wrap items-center gap-x-6 gap-y-3 px-4 py-3.5">
      {/* Sem espaço ao lado do texto (janela estreita, vários botões), os botões descem. */}
      <div className="min-w-52 flex-1"><p className="font-medium">{titulo}</p>{texto && <p className="text-sm text-tinta-suave">{texto}</p>}</div>
      <div className="ml-auto max-w-full shrink-0">{children}</div>
    </div>
    </RotuloCtx.Provider>
  );
}
function Chave({ ligada, aoMudar }) {
  const rotulo = useContext(RotuloCtx);
  return (
    <Interruptor.Root checked={ligada} onCheckedChange={aoMudar} aria-label={rotulo || undefined}
      className={`relative h-7 w-12 rounded-full transition-colors duration-200 ${ligada ? 'bg-lavanda-solido' : 'bg-tinta/15'}`}>
      <Interruptor.Thumb className={`block size-6 rounded-full bg-white shadow transition-transform duration-200 ease-(--ease-padrao) ${ligada ? 'translate-x-[22px]' : 'translate-x-0.5'}`} />
    </Interruptor.Root>
  );
}
function Botao({ icone: Icone, children, perigo, ...props }) {
  return (
    <button type="button" {...props}
      className={`flex items-center gap-2 rounded-lg px-3 py-1.5 text-sm font-medium ring-1 transition disabled:opacity-40 ${perigo ? 'text-pendente-forte ring-rose-200 hover:bg-rose-50' : 'bg-white ring-tinta/10 hover:bg-tinta/[0.03]'}`}>
      {Icone && <Icone size={16} />} {children}
    </button>
  );
}


/* ---------- Backup no Google Drive ---------- */
function BackupNuvem({ c, mudar }) {
  const [n, setN] = useState(null);
  const [ocupado, setOcupado] = useState(false);
  const [aviso, setAviso] = useState(null);
  const [janela, setJanela] = useState(null); // { tipo: 'criar' | 'abrir', erro }
  useEffect(() => { sge.nuvemStatus().then(setN); }, []);
  /** `aoFalhar` devolve true quando já mostrou o erro em outro lugar (dentro da janela da senha). */
  const rodar = async (fn, ok, aoFalhar) => {
    setOcupado(true); setAviso(null);
    const r = await fn();
    if (r?.ok !== false) { setJanela(null); setAviso(ok ? { ok: true, texto: ok(r) } : null); }
    else if (!aoFalhar?.(r)) setAviso({ ok: false, texto: r.mensagem });
    setN(await sge.nuvemStatus());
    setOcupado(false);
  };
  const restaurar = (senha) => rodar(() => sge.nuvemRestaurar(senha), () => 'Dados restaurados e unidos aos deste computador.', (r) => {
    if (!senha && !['pede-senha', 'senha-errada'].includes(r.codigo)) return false;
    setJanela({ tipo: 'abrir', erro: r.codigo === 'pede-senha' ? '' : r.mensagem });
    return true;
  });
  const criarSenha = (senha) => rodar(() => sge.nuvemDefinirSenha(senha), (r) => (r.antigaApagada === false
    ? 'Backup enviado com senha, mas a cópia anterior continua no Drive. Clique em Enviar agora mais tarde para apagá-la.'
    : 'Backup enviado com senha. A cópia anterior foi apagada do Drive.'), (r) => { setJanela({ tipo: 'criar', erro: r.mensagem }); return true; });
  const retirarSenha = async () => {
    if (!(await pedirConfirmacao({ titulo: 'Retirar a senha do backup?', texto: 'A cópia no Drive será trocada por uma sem senha, que abre para quem entrar na sua conta Google.', sim: 'Retirar a senha', perigo: true }))) return;
    rodar(() => sge.nuvemRetirarSenha(), () => 'Backup enviado sem senha.');
  };
  if (!n) return null;
  const quando = n.ultimoBackup ? new Date(n.ultimoBackup).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' }) : 'ainda não enviado';
  return (
    <Grupo titulo="Backup no Google Drive">
      {!n.configurado ? (
        <Linha titulo="Indisponível nesta versão" texto="Esta instalação não traz a configuração do Google. Atualize o app." />
      ) : !n.conectado ? (
        <Linha titulo="Guarde uma cópia dos seus dados no seu Google Drive" texto="Painéis e históricos ficam numa pasta privada do app, que só ele enxerga. Sua senha do SGE nunca vai para lá. O login é feito no navegador.">
          <Botao icone={Cloud} disabled={ocupado} onClick={() => rodar(() => sge.nuvemEntrar(), () => 'Conectado ao Google Drive.')}>{ocupado ? 'Aguardando o navegador…' : 'Entrar com o Google'}</Botao>
        </Linha>
      ) : (
        <>
          <Linha titulo={`Conectado${n.email ? `: ${n.email}` : ''}`} texto={`Último backup: ${quando}.`}>
            <div className="flex flex-wrap justify-end gap-2">
              <Botao icone={CloudUpload} disabled={ocupado} onClick={() => rodar(() => sge.nuvemEnviar(), () => (n.comSenha ? 'Backup enviado com senha.' : 'Backup enviado.'))}>Enviar agora</Botao>
              <Botao icone={CloudDownload} disabled={ocupado} onClick={() => restaurar()}>Restaurar</Botao>
              <Botao icone={LogOut} perigo disabled={ocupado} onClick={() => rodar(() => sge.nuvemSair(), () => 'Desconectado do Google Drive.')}>Sair</Botao>
            </div>
          </Linha>
          {n.senhaPendente ? (
            <Linha titulo="O envio está parado" texto="A cópia no Drive tem uma senha que este computador não conhece. Digite essa senha para continuar, ou crie outra e troque a cópia pela deste computador.">
              <div className="flex flex-wrap justify-end gap-2">
                <Botao icone={KeyRound} disabled={ocupado} onClick={() => setJanela({ tipo: 'abrir', erro: '' })}>Digitar a senha</Botao>
                <Botao disabled={ocupado} onClick={() => setJanela({ tipo: 'criar', erro: '' })}>Criar outra</Botao>
              </div>
            </Linha>
          ) : (
            <Linha titulo="Senha do backup" texto={n.comSenha ? 'A cópia no Drive só abre com a senha. Os envios deste computador já saem protegidos.' : 'Com senha, nem quem entrar na sua conta Google consegue ler a cópia.'}>
              <div className="flex flex-wrap justify-end gap-2">
                <Botao icone={KeyRound} disabled={ocupado} onClick={() => setJanela({ tipo: 'criar', erro: '' })}>{n.comSenha ? 'Trocar a senha' : 'Criar senha'}</Botao>
                {n.comSenha && <Botao perigo disabled={ocupado} onClick={retirarSenha}>Retirar</Botao>}
              </div>
            </Linha>
          )}
          <Linha titulo="Enviar automaticamente" texto="Depois de cada leitura do SGE (no máximo a cada 5 minutos).">
            <Chave ligada={c.nuvemAuto} aoMudar={(v) => mudar({ nuvemAuto: v })} />
          </Linha>
        </>
      )}
      {aviso && <p role="status" className={`mx-4 mb-3 rounded-2xl px-4 py-3 text-sm ${aviso.ok ? 'bg-emerald-50 text-emerald-900' : 'bg-rose-50 text-rose-900'}`}>{aviso.texto}</p>}
      {janela?.tipo === 'criar' && <CriarSenhaBackup troca={n.comSenha || n.senhaPendente} ocupado={ocupado} erro={janela.erro} aoCriar={criarSenha} aoCancelar={() => setJanela(null)} />}
      {janela?.tipo === 'abrir' && <AbrirBackup ocupado={ocupado} erro={janela.erro} aoAbrir={restaurar} aoCancelar={() => setJanela(null)} />}
    </Grupo>
  );
}
