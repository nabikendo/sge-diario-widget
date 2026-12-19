import { useEffect, useMemo, useState } from 'react';
import { School, MessageSquareText } from 'lucide-react';
import { sge } from '../lib/sge';
import { pedirConfirmacao } from '../components/Confirmacao';
import { FrequenciaEntreComponentes } from './Complementos';
import { SegmentosPeriodo } from '../components/VidroLiquido';
import { visaoPeriodo } from '../../electron/escolaVisao.mjs';
import { brData, Passo } from './escola/comuns';
import { VisaoGeral } from './escola/VisaoGeral';
import { Professores, Turmas, Componentes } from './escola/Listas';
import { Detalhe } from './escola/Detalhe';
import { HistoricoEscola, RelatoriosEscola } from './escola/HistoricoRelatorios';
import { Direcao } from './escola/Direcao';
import { Cobranca } from './escola/Cobranca';

/* ---------- Dados e período ---------- */
function useEscola() {
  const [dados, setDados] = useState(null);
  const [historico, setHistorico] = useState([]);
  const [periodo, setPeriodoEstado] = useState(() => { try { const v = localStorage.getItem('periodoEscola'); return /^(ano|[1-4])$/.test(v) ? v : 'bimestre'; } catch { return 'bimestre'; } });
  const setPeriodo = (p) => { setPeriodoEstado(p); try { localStorage.setItem('periodoEscola', p); } catch { /* sem armazenamento: só nesta sessão */ } };
  useEffect(() => {
    const carregar = () => { sge.obterCoordenacao().then(setDados); sge.obterHistoricoCoordenacao().then(setHistorico); };
    carregar();
    const desligar = [sge.aoCoordenacao(carregar), sge.aoTurmasEscola(carregar)];
    return () => desligar.forEach((f) => f());
  }, []);
  const painel = dados?.painel ?? null;
  const visao = useMemo(() => (painel ? visaoPeriodo(painel, periodo) : null), [painel, periodo]);
  const zerarHistorico = async () => { if (await pedirConfirmacao({ titulo: 'Zerar o histórico de sincronizações?', texto: 'Apaga só o histórico deste computador. O painel atual e os dados no SGE não são afetados.', sim: 'Zerar', perigo: true })) { await sge.zerarHistorico(); setHistorico([]); } };
  return { dados, historico, zerarHistorico, periodo: visao?.periodo ?? periodo, escolhido: periodo, setPeriodo, painel, visao };
}

/** Coordenação (perfil Unidade escolar): só consulta. Uma seção por vez; todas partem dos mesmos dados lidos do SGE. */
export function Escola({ secao, busca, perfilEscola, sincronizando, aoAbrirSge, foco, aoFocar }) {
  const e = useEscola();
  const [detalhe, setDetalhe] = useState(null); // { tipo: 'professor'|'turma'|'componente', chave }
  const [cobranca, setCobranca] = useState(false);
  useEffect(() => setDetalhe(foco ?? null), [secao]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { if (foco) { setDetalhe(foco); aoFocar?.(null); } }, [foco]); // eslint-disable-line react-hooks/exhaustive-deps
  if (!e.dados) return null;
  if (!e.painel) return <PrimeiraLeitura turmasEscola={e.dados.turmasEscola} perfilEscola={perfilEscola} sincronizando={sincronizando} aoAbrirSge={aoAbrirSge} />;
  const { visao, periodo } = e;

  if (secao === 'frequencia') return <FrequenciaEntreComponentes sincronizando={sincronizando} />;
  const Secao = { visao: VisaoGeral, professores: Professores, 'turmas-escola': Turmas, componentes: Componentes, historico: HistoricoEscola, relatorios: RelatoriosEscola, direcao: Direcao }[secao] ?? VisaoGeral;
  return (
    <>
      <Barra e={e} sincronizando={sincronizando} aoCobranca={() => setCobranca(true)} mostrarAcoes={!['relatorios', 'historico', 'direcao', 'frequencia'].includes(secao)} />
      <Secao e={e} busca={busca} aoAbrir={(tipo, chave) => setDetalhe({ tipo, chave })} aoIr={(tipo, chave) => setDetalhe({ tipo, chave })} />
      {detalhe && <Detalhe visao={visao} {...detalhe} periodo={periodo} aoFechar={() => setDetalhe(null)} />}
      {cobranca && <Cobranca professores={visao.professores} aoFechar={() => setCobranca(false)} />}
    </>
  );
}

/* ---------- Barra: período e ações ---------- */
function Barra({ e, sincronizando, aoCobranca, mostrarAcoes }) {
  const { painel, periodo, setPeriodo, visao } = e;
  const lista = painel.bimestres?.length ? painel.bimestres : painel.bimestre ? [painel.bimestre] : [];
  const j = visao.janela;
  return (
    <div className="mb-5" data-nao-imprimir>
      <div className="flex flex-wrap items-center gap-2">
        {/* "bimestre" (o padrão) é o bimestre atual: a lente fica nele. */}
        <SegmentosPeriodo rotulo="Período" valor={periodo === 'bimestre' ? String(painel.bimestre?.numero) : periodo} aoEscolher={setPeriodo}
          opcoes={[...lista.map((b) => ({ valor: String(b.numero), rotulo: `${b.numero}º bimestre`, atual: b.numero === painel.bimestre?.numero, titulo: `${brData(b.inicio)} a ${brData(b.fim)}` })),
            { valor: 'ano', rotulo: 'Ano letivo' }]} />
        {mostrarAcoes && (
          <div className="ml-auto flex flex-wrap items-center gap-2">
            <button type="button" onClick={aoCobranca} className="flex items-center gap-1.5 rounded-full bg-lavanda-solido px-4 py-2 text-sm font-semibold text-[#fff] hover:brightness-110">
              <MessageSquareText size={16} aria-hidden /> Mensagens de cobrança
            </button>
            <button type="button" onClick={() => sge.sincronizarEscola()} disabled={sincronizando}
              className="rounded-full bg-tinta px-4 py-2 text-sm font-semibold text-white disabled:opacity-40">{sincronizando ? 'Lendo…' : 'Ler de novo'}</button>
          </div>
        )}
      </div>
      <p className="mt-2 text-xs text-tinta-suave">
        {j ? `${j.numero}º bimestre, de ${brData(j.inicio)} a ${brData(j.fim)}` : 'Ano letivo inteiro'} · lido em {new Date(painel.atualizadoEm).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' })} · {e.dados.turmasEscola} turmas
        {j && j.numero !== painel.bimestre?.numero && ' · Chamada e planos só aparecem no bimestre atual e no ano letivo'}
        {!(painel.detalhes?.chamada || painel.detalhes?.planos) && ' · só Conteúdo Aplicado (Chamada e planos: Configurações)'}
      </p>
    </div>
  );
}

/* ---------- Primeira leitura ---------- */
function PrimeiraLeitura({ turmasEscola, perfilEscola, sincronizando, aoAbrirSge }) {
  return (
    <div className="mx-auto max-w-2xl py-8">
      <div className="text-center">
        <School size={48} className="mx-auto text-lavanda" strokeWidth={1.5} />
        <h2 className="mt-4 text-2xl font-semibold">Coordenação</h2>
        <p className="mt-2 text-tinta-suave">Pendências da escola inteira, por professor, turma e componente. O app só consulta: o coordenador corrige no SGE.</p>
      </div>
      <ol className="mt-8 space-y-3">
        <Passo n={1} feito={perfilEscola}>Entre no SGE com o perfil <b>Unidade escolar</b>.</Passo>
        <Passo n={2} feito={turmasEscola > 0}>No SGE, abra <b>Escola → Conteúdo Aplicado</b>. O app lê a lista de turmas sozinho{turmasEscola > 0 ? ` (${turmasEscola} turmas lidas).` : '.'}</Passo>
        <Passo n={3}>Clique em <b>Ler a escola</b>. Nada é gravado no SGE.</Passo>
      </ol>
      <div className="mt-8 flex justify-center gap-3">
        <button type="button" onClick={() => aoAbrirSge()} className="rounded-full bg-white px-5 py-2.5 text-sm font-semibold ring-1 ring-tinta/10 hover:bg-white/70">Abrir o SGE para consulta</button>
        <button type="button" onClick={() => sge.sincronizarEscola()} disabled={!turmasEscola || sincronizando} className="rounded-full bg-tinta px-5 py-2.5 text-sm font-semibold text-white disabled:opacity-40">Ler a escola</button>
      </div>
    </div>
  );
}
