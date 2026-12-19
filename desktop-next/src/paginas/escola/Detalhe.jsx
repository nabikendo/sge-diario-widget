import { useState } from 'react';
import { X, ChevronDown, ChevronRight } from 'lucide-react';
import Painel from '../../components/Painel';
import { porProfessor, porTurma, porComponente, resumoDatas } from '../../../electron/escolaVisao.mjs';
import { brData, plural, Numero } from './comuns';

/* ---------- Painel lateral de detalhe ---------- */
function Detalhe({ visao, tipo, chave, periodo, aoFechar }) {
  const grupo = { professor: porProfessor, turma: porTurma, componente: porComponente }[tipo](visao).find((g) => g.chave === chave);
  if (!grupo) return null;
  // Como organizar por dentro: professor → turmas; turma → componentes; componente → turmas.
  const secaoDe = { professor: (i) => i.turma, turma: (i) => i.componente, componente: (i) => i.turma }[tipo];
  const linhaDe = { professor: (i) => i.componente, turma: (i) => i.professor.nome, componente: (i) => i.professor.nome }[tipo];
  const secoes = new Map();
  grupo.itens.forEach((i) => { const k = secaoDe(i); if (!secoes.has(k)) secoes.set(k, []); secoes.get(k).push(i); });
  const sobre = { professor: 'Professor', turma: 'Turma', componente: 'Componente' }[tipo];

  return (
    <Painel rotulo={`${sobre} ${grupo.rotulo}`} aoFechar={aoFechar} className="w-[min(560px,94vw)]">
      <>
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <p className="text-sm text-tinta-suave">{sobre} · {periodo === 'ano' ? 'ano letivo' : `${periodo}º bimestre`}</p>
            <h2 className="text-2xl font-semibold tracking-tight break-words">{grupo.rotulo}</h2>
          </div>
          <button type="button" onClick={aoFechar} aria-label="Fechar" className="rounded-full p-2 text-tinta-suave hover:bg-tinta/5"><X size={20} /></button>
        </div>
        <div className="mt-4 grid grid-cols-3 gap-2 text-center">
          <Numero valor={grupo.total} rotulo="pendências" cor="text-pendente" />
          <Numero valor={grupo.turmas.length} rotulo={grupo.turmas.length === 1 ? 'turma' : 'turmas'} />
          <Numero valor={tipo === 'professor' ? grupo.componentes.length : grupo.professores.length} rotulo={tipo === 'professor' ? 'componentes' : 'professores'} />
        </div>
        <div className="mt-5 min-h-0 flex-1 space-y-3 overflow-y-auto pr-1">
          {[...secoes.entries()].map(([titulo, itens]) => (
            <section key={titulo} className="rounded-2xl bg-white/70 p-4">
              <h3 className="mb-1 font-semibold">{titulo}</h3>
              <div className="divide-y divide-tinta/5">{itens.map((i) => <LinhaItem key={`${i.turmaId}|${i.componente}|${i.professor.id}`} item={i} rotulo={linhaDe(i)} />)}</div>
            </section>
          ))}
        </div>
      </>
    </Painel>
  );
}

function LinhaItem({ item, rotulo }) {
  const [aberto, setAberto] = useState(false);
  const p = item.planos ?? {};
  // Professor que nunca cadastrou o tipo: contagem pela periodicidade de um colega da mesma área (ou bimestral).
  const est = (chave) => (item.planosEstimado?.[chave] ? ` (${item.planosEstimado[chave]})` : '');
  const partes = [
    item.datas.length > 0 && resumoDatas(item.datas),
    item.atividades?.length > 0 && `${plural(item.atividades.length, 'aula sem descrição', 'aulas sem descrição')}`,
    item.chamada?.length > 0 && `Chamada: ${plural(item.chamada.length, 'dia', 'dias')}`,
    p.planoAula > 0 && `${plural(p.planoAula, 'plano de aula', 'planos de aula')}${est('planoAula')}`, p.planoCurso > 0 && `${plural(p.planoCurso, 'plano de curso', 'planos de curso')}${est('planoCurso')}`, p.pei > 0 && `${p.pei} PEI${est('pei')}`,
  ].filter(Boolean);
  return (
    <div className="py-2.5">
      <button type="button" onClick={() => setAberto(!aberto)} aria-expanded={aberto} className="flex w-full items-start gap-3 text-left">
        <span className="min-w-0 flex-1">
          <span className="block text-sm font-medium break-words">{rotulo}</span>
          <span className="block text-xs text-tinta-suave">{partes.join(' · ')}</span>
          {item.habilidadesFora?.length > 0 && <span className="block text-xs text-alerta-texto">Aviso: {item.habilidadesFora.length} {item.habilidadesFora.length === 1 ? 'aula com habilidade' : 'aulas com habilidade'} fora do plano de aula</span>}
        </span>
        <span className="shrink-0 rounded-full bg-rose-50 px-2.5 py-0.5 text-xs font-semibold text-pendente-forte tabular-nums">{item.total}</span>
        {aberto ? <ChevronDown size={16} className="mt-0.5 shrink-0 text-tinta-suave" aria-hidden /> : <ChevronRight size={16} className="mt-0.5 shrink-0 text-tinta-suave" aria-hidden />}
      </button>
      {aberto && (
        <div className="mt-2 flex flex-wrap gap-1">
          {item.datas.map((d) => <Etiqueta key={`c${d}`}>Conteúdo {brData(d)}</Etiqueta>)}
          {item.atividades?.map((d) => <Etiqueta key={`a${d}`}>Sem descrição {brData(d)}</Etiqueta>)}
          {item.chamada?.map((d) => <Etiqueta key={`f${d}`}>Chamada {brData(d)}</Etiqueta>)}
          {item.habilidadesFora?.map((f) => <span key={`h${f.data}`} className="rounded-full bg-amber-50 px-2 py-0.5 text-xs text-alerta-texto" title="Aviso: não entra no total">Habilidade fora do plano {brData(f.data)} ({f.codigos.join(', ')})</span>)}
          {item.erroChamada && <span className="text-xs text-alerta-texto" title={item.erroChamada}>Chamada não lida</span>}
        </div>
      )}
    </div>
  );
}
const Etiqueta = ({ children }) => <span className="rounded-full bg-rose-50 px-2 py-0.5 text-xs text-pendente-forte">{children}</span>;

export { Detalhe };
