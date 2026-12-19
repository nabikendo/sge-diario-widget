import CartaoTurma from '../components/CartaoTurma';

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

export { GradeTurmas, Titulo, ordenar };
