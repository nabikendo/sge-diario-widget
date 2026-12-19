import { porProfessor, porTurma, porComponente, casaBusca } from '../../../electron/escolaVisao.mjs';
import { Cartao, EmDia, Grade, comDesde, plural, resumoPorTipo } from './comuns';

/* ---------- Professores / Turmas / Componentes: cartões como os do professor ---------- */
function Professores({ e, busca, aoAbrir }) {
  const { visao } = e;
  const grupos = porProfessor(visao).filter((g) => casaBusca(g, busca));
  const max = Math.max(1, ...grupos.map((g) => g.total));
  return (
    <>
      <Grade vazio="Nenhum professor com pendência neste período.">
        {grupos.map((g, i) => <Cartao key={g.chave} indice={i} sobre={g.id ? 'Professor' : 'Sem professor no horário'} titulo={g.rotulo} total={g.total} max={max}
          chips={[plural(g.turmas.length, 'turma', 'turmas'), plural(g.componentes.length, 'componente', 'componentes')]} resumo={resumoPorTipo(g.itens)} aoAbrir={() => aoAbrir('professor', g.chave)} />)}
      </Grade>
      {visao.semPendencia?.length > 0 && !busca && <EmDia nomes={comDesde(visao)} rotulo="Professores em dia" />}
    </>
  );
}

function Turmas({ e, busca, aoAbrir }) {
  const { visao } = e;
  const comPend = porTurma(visao);
  const ids = new Set(comPend.map((g) => g.chave));
  const emDia = visao.turmas.filter((t) => !ids.has(t.id)).map((t) => t.nome).sort();
  const grupos = comPend.filter((g) => casaBusca(g, busca));
  const max = Math.max(1, ...grupos.map((g) => g.total));
  return (
    <>
      <Grade vazio="Nenhuma turma com pendência neste período.">
        {grupos.map((g, i) => <Cartao key={g.chave} indice={i} sobre="Turma" titulo={g.rotulo} total={g.total} max={max}
          chips={[plural(g.componentes.length, 'componente', 'componentes'), plural(g.professores.length, 'professor', 'professores')]} resumo={resumoPorTipo(g.itens)} aoAbrir={() => aoAbrir('turma', g.chave)} />)}
      </Grade>
      {emDia.length > 0 && !busca && <EmDia nomes={emDia} rotulo="Turmas em dia" />}
    </>
  );
}

function Componentes({ e, busca, aoAbrir }) {
  const grupos = porComponente(e.visao).filter((g) => casaBusca(g, busca));
  const max = Math.max(1, ...grupos.map((g) => g.total));
  return (
    <Grade vazio="Nenhum componente com pendência neste período.">
      {grupos.map((g, i) => <Cartao key={g.chave} indice={i} sobre="Componente" titulo={g.rotulo} total={g.total} max={max}
        chips={[plural(g.turmas.length, 'turma', 'turmas'), plural(g.professores.length, 'professor', 'professores')]} resumo={resumoPorTipo(g.itens)} aoAbrir={() => aoAbrir('componente', g.chave)} />)}
    </Grade>
  );
}

export { Professores, Turmas, Componentes };
