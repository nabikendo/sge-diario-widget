import { useState } from 'react';
import { Check, Copy, ExternalLink, LifeBuoy } from 'lucide-react';
import { sge } from '../lib/sge';
import notas from '../../../release/NOTAS.md?raw'; // as notas da versão, as mesmas da release no GitHub

const REPO = 'https://github.com/nabikendo/sge-diario-widget';
const noMac = typeof navigator !== 'undefined' && /Mac/i.test(navigator.platform);
const tecla = (t) => (noMac ? t.replace('Ctrl', '⌘').replace('Shift+', '⇧') : t);

/** Perguntas que uma pessoa nova faz. As respostas seguem as regras reais do app (README e Configurações). */
export const PERGUNTAS = [
  ['O app altera alguma coisa no SGE?', 'Ler as pendências nunca altera o SGE. Só o "Enviar ao SGE", em Lançar aula, salva, e sempre depois da sua confirmação. O app não digita nem guarda a sua senha: guarda só a sessão.'],
  ['Por que um número é diferente do que vejo no SGE?', 'Os números valem para a última sincronização. As aulas do dia contam desde a meia-noite. Nos PEIs só entram estudantes cursando. Feriados e dias sem aula entram em Configurações › Calendário escolar. Se continuar diferente, clique em Sincronizar para ler de novo.'],
  ['Uma turma não aparece. E agora?', 'Turmas da Parte Diversificada, de AEE e de Jornada Ampliada só entram se você ligar a opção em Configurações › Geral. O Projeto Integrador também tem a sua opção. Depois de ligar, sincronize.'],
  ['O que significam "Não lida", "Não verificado" e "estimado"?', '"Não lida" é uma turma que o app não conseguiu ler: o motivo aparece embaixo. "Não verificado" é um plano que não pôde ser conferido, também com o motivo. "Estimado" é uma contagem de planos feita pela periodicidade de um colega da mesma área, porque o professor ainda não cadastrou nenhum plano daquele tipo.'],
  ['O que é "Aula sem descrição"?', 'Uma aula com conteúdo registrado cujo campo Atividades/Observações (ou Descrição, no Projeto Integrador) está vazio ou tem menos de 4 letras. Dá para desligar em Configurações › Geral.'],
  ['O que é "Habilidade fora do plano"?', 'Um aviso, que não entra no total: a habilidade usada no conteúdo não está no plano de aula do mesmo período. Serve para você conferir se o plano e o diário falam da mesma coisa.'],
  ['A sessão do SGE expirou.', 'O app avisa e pede para entrar de novo. Clique em Entrar no SGE (ou em Trocar de conta, no topo, para usar outra) e faça o login na página do SGE.'],
  ['Onde ficam os meus dados?', 'Neste computador. O backup no Google Drive só acontece se você ligar, em Configurações › Conta e dados; ali também dá para protegê-lo com senha. Dá para apagar tudo no mesmo lugar. Nada é gravado no SGE.'],
  ['Como atualizo o app?', 'No Windows e no Linux, ele se atualiza sozinho e instala ao fechar. No Mac, baixe o .dmg novo na página de versões e substitua o app em Aplicativos.'],
];

const ATALHOS = [
  ['/', 'Ir para a busca'],
  ['Ctrl+K', 'Buscar turma, professor ou componente em todo o app'],
  ['Ctrl+,', 'Abrir as Configurações'],
  ['Ctrl+R', 'Sincronizar tudo agora'],
  ['Ctrl+Shift+R', 'Verificação rápida (só conteúdo e chamada)'],
  ['Esc', 'Fechar um painel, menu ou janela'],
  ['Botão direito', 'Num cartão de turma: abrir, ir ao SGE, lançar aula ou copiar o resumo'],
];

/** Markdown mínimo das notas da versão: "### título", "- item" e **negrito**. */
function Negrito({ texto }) {
  return texto.split(/(\*\*[^*]+\*\*)/g).map((p, i) => (p.startsWith('**') ? <b key={i} className="font-semibold text-tinta">{p.slice(2, -2)}</b> : p));
}
export function NotasDaVersao({ texto = notas }) {
  const linhas = texto.split('\n').map((l) => l.trimEnd()).filter(Boolean);
  const titulo = linhas.shift()?.replace(/^#+\s*/, '') ?? '';
  const blocos = [];
  for (const l of linhas) {
    if (l.startsWith('### ')) blocos.push({ h: l.slice(4), itens: [] });
    else if (l.startsWith('- ') || /^\s+- /.test(l)) (blocos[blocos.length - 1] ?? blocos[blocos.push({ h: '', itens: [] }) - 1]).itens.push({ t: l.replace(/^\s*- /, ''), sub: /^\s+- /.test(l) });
  }
  return (
    <div>
      <h3 className="font-semibold">{titulo}</h3>
      {blocos.map((b) => (
        <section key={b.h} className="mt-3">
          {b.h && <h4 className="text-xs font-semibold tracking-wide text-tinta-suave uppercase">{b.h}</h4>}
          <ul className="mt-1.5 space-y-1.5 text-sm leading-relaxed text-tinta-suave">
            {b.itens.map((i, k) => <li key={k} className={`flex gap-2 ${i.sub ? 'ml-5' : ''}`}><span aria-hidden className="mt-2 size-1 shrink-0 rounded-full bg-lavanda" /><span><Negrito texto={i.t} /></span></li>)}
          </ul>
        </section>
      ))}
    </div>
  );
}

/** Central de ajuda (Configurações › Sobre e ajuda): perguntas frequentes, atalhos, novidades e como pedir ajuda. */
export default function CentralDeAjuda() {
  const [copiado, setCopiado] = useState(false);
  const copiar = async () => {
    await navigator.clipboard.writeText(await sge.obterDiagnostico());
    setCopiado(true); setTimeout(() => setCopiado(false), 2500);
  };
  const abrir = (url) => window.open(url, '_blank', 'noopener');
  const Secao = ({ titulo, children }) => (
    <section className="mt-6">
      <h3 className="mb-2 px-0.5 text-xs font-semibold tracking-wide text-tinta-suave uppercase">{titulo}</h3>
      <div className="vidro divide-y divide-tinta/[0.07] overflow-hidden rounded-2xl">{children}</div>
    </section>
  );
  return (
    <div data-testid="central-de-ajuda">
      <Secao titulo="Perguntas frequentes">
        {PERGUNTAS.map(([p, r]) => (
          <details key={p} className="group px-4 py-3">
            <summary className="flex cursor-pointer list-none items-center justify-between gap-3 text-sm font-medium [&::-webkit-details-marker]:hidden">
              {p}<span aria-hidden className="text-tinta-suave transition group-open:rotate-45">+</span>
            </summary>
            <p className="mt-2 text-sm leading-relaxed text-tinta-suave">{r}</p>
          </details>
        ))}
      </Secao>
      <Secao titulo="Atalhos de teclado">
        <table className="w-full text-sm"><tbody className="divide-y divide-tinta/[0.07]">
          {ATALHOS.map(([k, d]) => (
            <tr key={k}><th scope="row" className="w-44 px-4 py-2.5 text-left font-normal"><kbd className="rounded-md bg-tinta/[0.06] px-2 py-0.5 font-sans text-xs">{tecla(k)}</kbd></th><td className="py-2.5 pr-4 text-tinta-suave">{d}</td></tr>
          ))}
        </tbody></table>
      </Secao>
      <Secao titulo="Novidades desta versão"><div className="px-4 py-4"><NotasDaVersao /></div></Secao>
      <Secao titulo="Precisa de ajuda?">
        <div className="flex flex-wrap items-center gap-2 px-4 py-4">
          <button type="button" onClick={copiar} className="flex h-10 items-center gap-2 rounded-full bg-lavanda-solido px-4 text-sm font-semibold text-[#fff] transition hover:brightness-110 active:scale-[0.97]">
            {copiado ? <><Check size={16} aria-hidden /> Copiado</> : <><Copy size={16} aria-hidden /> Copiar diagnóstico</>}
          </button>
          <button type="button" onClick={() => abrir(`${REPO}/issues/new`)} className="flex h-10 items-center gap-2 rounded-full bg-lavanda-clara px-4 text-sm font-semibold text-lavanda-texto transition hover:bg-lavanda-solido hover:text-[#fff]"><LifeBuoy size={16} aria-hidden /> Avisar de um problema</button>
          <button type="button" onClick={() => abrir(`${REPO}/blob/main/docs/ajuda.md`)} className="flex h-10 items-center gap-2 rounded-full px-4 text-sm font-medium text-tinta-suave ring-1 ring-tinta/10 transition hover:bg-tinta/[0.04]"><ExternalLink size={16} aria-hidden /> Primeiros passos</button>
        </div>
        <p className="px-4 pb-4 text-xs leading-relaxed text-tinta-suave">O diagnóstico traz a versão, o perfil, o que foi lido e os erros. Não tem nomes de professores, estudantes ou turmas, nem a sua sessão do SGE: pode colar num e-mail ou na página do problema.</p>
      </Secao>
    </div>
  );
}
