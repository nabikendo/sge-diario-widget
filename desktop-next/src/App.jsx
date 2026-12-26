import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { motion, useReducedMotion } from 'motion/react';
import { BarraLateral, BarraSuperior, SECOES_PROFESSOR, SECOES_ESCOLA } from './components/Layout';
import DetalheTurma from './components/DetalheTurma';
import SeletorBimestre from './components/SeletorBimestre';
import BuscaGlobal from './components/BuscaGlobal';
import { useConfirmar, CaixaDeConfirmacao } from './components/Confirmacao';
import { AcoesTurma } from './lib/acoesTurma';
import { visaoPeriodo, porProfessor, porTurma, porComponente } from '../electron/escolaVisao.mjs';
import { Semana } from './paginas/Semana';
import { Escola } from './paginas/Escola';
import { Boasvindas, Tutorial } from './paginas/Boasvindas';
import { Inicio, Turmas, Historico, Relatorios, Configuracoes } from './paginas/Paginas';
import { sge, modoExemplo, atalho } from './lib/sge';
import { MeuHorario } from './paginas/Complementos';
import { Lancar } from './paginas/Lancar';
import { Mural } from './paginas/Mural';

const saudacao = () => { const h = new Date().getHours(); return h < 12 ? 'Bom dia' : h < 18 ? 'Boa tarde' : 'Boa noite'; };
const SUBTITULOS = {
  semana: 'Aulas de hoje e de amanhã e o que falta registrar',
  turmas: 'Todas as suas turmas e componentes',
  horario: 'Seu quadro de horário no SGE',
  lancar: 'Conteúdo e chamada feitos aqui, enviados ao SGE quando você pedir',
  mural: 'Recados do Mural Informativo do SGE',
  frequencia: 'Presença e falta no mesmo dia',
  visao: 'Só consulta',
  direcao: 'Uma página com os indicadores, para imprimir',
  professores: 'Cada professor, com suas turmas e componentes',
  'turmas-escola': 'Cada turma, com seus componentes e professores',
  componentes: 'Cada componente, com seus professores e turmas',
  historico: 'Como as pendências evoluíram',
  relatorios: 'Exporte o Conteúdo Aplicado do bimestre',
  configuracoes: 'Preferências do app, por categoria',
};

export default function App() {
  const [painel, setPainel] = useState(null);
  const [progresso, setProgresso] = useState(null);
  const [sincronizando, setSincronizando] = useState(false);
  const [logado, setLogado] = useState(null);
  const [erro, setErro] = useState(null);
  const [busca, setBusca] = useState('');
  const [secao, setSecao] = useState(() => location.hash.slice(1) || '');  // #secao abre direto numa tela
  const [abertaChave, setAbertaChave] = useState(null);
  const [novidades, setNovidades] = useState(null); // versão nova que a pessoa ainda não viu (aviso depois de atualizar)
  const [lancarTurma, setLancarTurma] = useState(''); // turma escolhida pelo menu "Lançar aula" de um cartão
  const [perfil, setPerfil] = useState(null); // 'professor' | 'escola' | null (ainda não reconhecido)
  const perfilEscola = perfil === 'escola';
  const [intro, setIntro] = useState(null); // null = carregando; true = mostrar o tutorial
  const secoes = perfilEscola ? SECOES_ESCOLA : SECOES_PROFESSOR;
  const [atualizacao, setAtualizacao] = useState(null);
  const [periodoProf, setPeriodoProf] = useState(null);      // null = bimestre atual; 1..4 = consulta de outro bimestre
  const [painelPeriodo, setPainelPeriodo] = useState(null);
  const [lendoPeriodo, setLendoPeriodo] = useState(false);
  const [paleta, setPaleta] = useState(false);
  const [foco, setFoco] = useState(null);                    // Coordenação: abre o detalhe de um professor/turma/componente
  const [painelEscola, setPainelEscola] = useState(null);
  const [mural, setMural] = useState(null);
  const [, tique] = useState(0);
  const campoBusca = useRef(null);
  const conteudo = useRef(null);
  const reduzirMovimento = useReducedMotion();
  const acoes = useRef({}); // atalhos de teclado e do menu do Mac chamam as versões mais recentes destas funções

  // Assinaturas do motor (progresso, fim, sessão, erros) + cache salvo.
  useEffect(() => {
    sge.obterPainel().then((p) => p && setPainel(p));
    sge.obterMural?.().then(setMural);
    sge.obterPerfil().then((p) => p && setPerfil(p)); // o app abre já no último perfil conhecido
    sge.obterConfig().then((c) => {
      setIntro(!c.introVista);
      // Depois de atualizar, avisa uma vez e leva às novidades. Na primeira instalação não avisa (nada mudou para quem nunca viu).
      if (c.versao && c.versao !== 'exemplo') {
        try {
          const vista = localStorage.getItem('sgeVersaoVista');
          if (vista && vista !== c.versao) setNovidades(c.versao);
          localStorage.setItem('sgeVersaoVista', c.versao);
        } catch { /* sem armazenamento: não avisa */ }
      }
    });
    const desligar = [
      sge.aoProgresso((p) => { setSincronizando(true); setProgresso(p); setErro(null); }),
      sge.aoParcial?.((p) => { if (p) setPainel(p); }) ?? (() => {}),
      sge.aoConcluir((p) => { setPainel(p); setSincronizando(false); setProgresso(null); setLogado(true); }),
      sge.aoSessao(({ logado }) => { setLogado(logado); if (!logado) setSincronizando(false); }),
      sge.aoErro(({ mensagem }) => { setErro(mensagem); setSincronizando(false); }),
      sge.aoPerfil(({ escola }) => setPerfil(escola ? 'escola' : 'professor')),
      sge.aoFimSync(() => { setSincronizando(false); setProgresso(null); setLogado(true); }),
      sge.aoAtualizacao(setAtualizacao),
      sge.aoMural?.(setMural) ?? (() => {}),
      // "Apagar dados" avisa com a coordenação vazia: relê o Mural, que também foi apagado.
      sge.aoCoordenacao((c) => { if (!c) sge.obterMural?.().then(setMural); }),
      sge.aoAtalho?.((acao) => acoes.current[acao]?.()) ?? (() => {}),
    ];
    const relogio = setInterval(() => tique((n) => n + 1), 30_000); // atualiza "há X min"
    const noMac = /Mac/i.test(navigator.platform); // no Mac, Cmd+, e Cmd+R vêm do menu do app (main.js)
    const atalho = (e) => {
      const mod = e.ctrlKey || e.metaKey;
      if (mod && e.key.toLowerCase() === 'k') { e.preventDefault(); setPaleta(true); return; }
      if (mod && e.key === ',' && !noMac) { e.preventDefault(); acoes.current.configuracoes?.(); return; }
      if (mod && e.key.toLowerCase() === 'r' && !noMac) { e.preventDefault(); acoes.current[e.shiftKey ? 'rapida' : 'sincronizar']?.(); return; }
      if (e.key === '/' && !['INPUT', 'SELECT', 'TEXTAREA'].includes(document.activeElement?.tagName)) { e.preventDefault(); campoBusca.current?.focus(); } };
    window.addEventListener('keydown', atalho);
    return () => { desligar.forEach((f) => f()); clearInterval(relogio); window.removeEventListener('keydown', atalho); };
  }, []);

  // Coordenação não tem diário próprio: ao detectar o perfil Unidade escolar, a tela inicial é a da escola.
  // O app segue o perfil ativo no SGE: Servidor mostra as abas do professor; Unidade escolar, as da coordenação.
  useEffect(() => {
    if (secao !== 'configuracoes' && !secoes.some((x) => x.id === secao)) setSecao(secoes[0].id);
  }, [secoes, secao]);

  // Ao trocar de seção, volta ao topo.
  useEffect(() => { conteudo.current?.scrollTo({ top: 0 }); }, [secao]);

  const numeroAtual = painel?.bimestre?.numero ?? null;
  const consultando = periodoProf !== null && periodoProf !== numeroAtual && painelPeriodo?.periodo === periodoProf;
  const exibido = consultando ? painelPeriodo : painel; // o painel que as telas mostram
  const escolherPeriodo = async (n) => {
    if (n === numeroAtual) { setPeriodoProf(null); return; }
    setLendoPeriodo(true); setErro(null);
    const p = await sge.lerPeriodo(n);
    if (p) { setPainelPeriodo(p); setPeriodoProf(n); }
    setLendoPeriodo(false);
  };
  const turmas = useMemo(() => {
    const q = busca.trim().toLowerCase();
    const lista = exibido?.turmas ?? [];
    const filtradas = q ? lista.filter((t) => `${t.nome} ${t.disciplina} ${t.escola}`.toLowerCase().includes(q)) : lista;
    const peso = { pendente: 0, erro: 1, 'em-dia': 2 };
    return [...filtradas].sort((a, b) => peso[a.status] - peso[b.status] || (b.pendentes?.length ?? 0) - (a.pendentes?.length ?? 0) || a.nome.localeCompare(b.nome));
  }, [exibido, busca]);

  // Buscar leva para Turmas (onde o resultado aparece completo).
  const buscar = (texto) => { setBusca(texto); if (texto && !perfilEscola && !['home', 'turmas'].includes(secao)) setSecao('turmas');
    if (texto && perfilEscola && !['professores', 'turmas-escola', 'componentes'].includes(secao)) setSecao('professores'); };
  const sincronizar = async () => { setSincronizando(true); setErro(null); const p = await sge.sincronizar(); if (p) setPainel(p); setSincronizando(false); };
  const sincronizarRapido = async () => { setSincronizando(true); setErro(null); const p = await (sge.sincronizarRapido?.() ?? sge.sincronizar()); if (p) setPainel(p); setSincronizando(false); };
  acoes.current = {
    configuracoes: () => setSecao('configuracoes'),
    sincronizar: () => { if (!sincronizando && logado !== false) sincronizar(); },
    // Coordenação não tem verificação rápida: Shift+Ctrl/Cmd+R faz a leitura normal.
    rapida: () => { if (!sincronizando && logado !== false) (perfilEscola ? sincronizar : sincronizarRapido)(); },
    buscar: () => setPaleta(true),
    abrirSge: () => sge.abrirSge(),
    sair: () => sair(),
  };
  const concluirIntro = async () => { setIntro(false); await sge.salvarConfig({ introVista: true }); };
  // Coordenação: dados para a busca global.
  useEffect(() => {
    if (!perfilEscola) return undefined;
    const carregar = () => sge.obterCoordenacao().then((d) => setPainelEscola(d?.painel ?? null));
    carregar();
    return sge.aoCoordenacao(carregar);
  }, [perfilEscola]);
  const itensBusca = useMemo(() => {
    if (perfilEscola) {
      if (!painelEscola) return [];
      const v = visaoPeriodo(painelEscola, 'ano');
      return [
        ...porProfessor(v).filter((g) => g.id).map((g) => ({ tipo: 'professor', tipoRotulo: 'Professor', chave: g.chave, rotulo: g.rotulo, sub: `${g.total} pendências` })),
        ...v.turmas.map((t) => ({ tipo: 'turma', tipoRotulo: 'Turma', chave: t.id, rotulo: t.nome })),
        ...porComponente(v).map((g) => ({ tipo: 'componente', tipoRotulo: 'Componente', chave: g.chave, rotulo: g.rotulo, sub: `${g.total} pendências` })),
      ];
    }
    return (exibido?.turmas ?? []).map((t) => ({ tipo: 'turma-prof', tipoRotulo: 'Turma', chave: `${t.id}/${t.disciplina}`, rotulo: `Turma ${t.nome}`, sub: `${t.disciplina}${t.escola ? ` · ${t.escola}` : ''}`, turma: t }));
  }, [perfilEscola, painelEscola, exibido]);
  const escolherBusca = (x) => {
    if (perfilEscola) { setSecao(x.tipo === 'professor' ? 'professores' : x.tipo === 'turma' ? 'turmas-escola' : 'componentes'); setFoco({ tipo: x.tipo, chave: x.chave }); }
    else { setSecao('turmas'); setAberta(x.turma); }
  };
  const [confirmar, caixaConfirmacao] = useConfirmar();
  const sair = async () => {
    if (!(await confirmar({ titulo: 'Sair do SGE neste computador?', texto: 'Depois, clique em Entrar no SGE para usar outra conta e sincronizar de novo.', sim: 'Sair' }))) return;
    await sge.sairDoSge(); setLogado(false);
  };
  const lerMural = useCallback(() => sge.marcarMuralLido().then(setMural), []);
  const recadosNovos = (mural?.recados ?? []).filter((r) => !mural.lidos.includes(r.id)).length;
  const fecharDetalhe = useCallback(() => setAbertaChave(null), []);
  const setAberta = (t) => setAbertaChave(t ? `${t.id}/${t.disciplina}` : null);
  // O painel aberto acompanha a sincronização: sempre mostra a leitura mais recente da turma.
  const aberta = abertaChave ? (exibido?.turmas ?? []).find((t) => `${t.id}/${t.disciplina}` === abertaChave) ?? null : null;

  const titulo = secao === 'home' && !perfilEscola ? saudacao() : secoes.find((s) => s.id === secao)?.rotulo ?? 'Configurações';
  const hoje = new Date().toLocaleDateString('pt-BR', { weekday: 'long', day: 'numeric', month: 'long' });
  const subtitulo = secao === 'home' && !perfilEscola ? hoje.charAt(0).toUpperCase() + hoje.slice(1) : SUBTITULOS[secao];

  if (intro === null) return null;
  if (intro) return <Tutorial aoConcluir={concluirIntro} />;
  if (perfil === null && !painel && secao !== 'configuracoes') {
    return <Boasvindas logado={logado} progresso={progresso} aoEntrar={() => sge.entrar()} aoVerTutorial={() => setIntro(true)} />;
  }

  // Professor: abas em pílula no topo do conteúdo. Coordenação (mais seções): menu lateral.
  const acoesTurma = {
    abrirDetalhe: (t) => setAberta(t),
    abrirSge: (t) => sge.abrirSge(atalho(t, 0, t.pendentes ?? [])),
    lancar: (t) => { setLancarTurma(`${t.id}|${t.disciplina}`); setSecao('lancar'); },
  };
  return (
    <AcoesTurma.Provider value={acoesTurma}>
    <div className={`imprimir-raiz grid h-full grid-rows-[auto_1fr] gap-y-5 p-5 grid-cols-[208px_1fr] gap-x-5 pl-3`}>
      {caixaConfirmacao}
      <CaixaDeConfirmacao />
      {/* Seções no menu lateral nos dois perfis (como a barra lateral do Finder e do Ajustes). */}
      <div className="row-span-2"><BarraLateral ativa={secao} aoTrocar={setSecao} secoes={secoes} titulo={perfilEscola ? 'Escola' : 'Meu diário'}
        comNovidade={{ mural: recadosNovos ? `${recadosNovos} ${recadosNovos === 1 ? 'recado novo' : 'recados novos'}` : '' }} /></div>

      <BarraSuperior
        titulo={titulo} subtitulo={subtitulo}
        busca={busca} aoBuscar={buscar} refBusca={campoBusca} painel={painel} sincronizando={sincronizando} logado={logado}
        modoEscola={perfilEscola} aoSincronizar={sincronizar} aoSincronizarRapido={sincronizarRapido} aoEntrar={() => sge.entrar()} aoSair={sair} aoAbrirSge={() => sge.abrirSge()}
      />

      <main ref={conteudo} tabIndex={0} aria-label="Conteúdo" className="imprimir-main min-h-0 overflow-y-auto rounded-[20px] px-1 pt-1 pb-8">
        {modoExemplo && <p data-nao-imprimir className="mb-4 rounded-2xl bg-amber-100/70 px-4 py-2 text-sm text-amber-900">Modo de exemplo: dados fictícios (aberto fora do Electron).</p>}
        {erro && (
          <p role="alert" className="mb-4 flex items-center justify-between gap-4 rounded-2xl bg-rose-100/70 px-4 py-2 text-sm text-rose-900">
            {erro}
            {/perfil/i.test(erro) && <button type="button" onClick={() => sge.trocarPerfil(/é Servidor/i.test(erro) ? 'unidade' : 'servidor')} className="shrink-0 rounded-full bg-tinta px-4 py-1.5 font-semibold text-white">Trocar de perfil</button>}
          </p>
        )}
        {novidades && (
          <p role="status" className="mb-4 flex flex-wrap items-center justify-between gap-3 rounded-2xl bg-lavanda-clara px-4 py-3 text-sm text-tinta">
            O SGE Diário foi atualizado para a versão {novidades}.
            <span className="flex shrink-0 gap-2">
              <button type="button" onClick={() => { try { localStorage.setItem('sge:config-categoria', 'sobre'); } catch { /* ok */ } setNovidades(null); setSecao('configuracoes'); }} className="rounded-full bg-lavanda-solido px-4 py-1.5 font-semibold text-[#fff]">Ver novidades</button>
              <button type="button" onClick={() => setNovidades(null)} className="rounded-full px-3 py-1.5 font-medium text-tinta-suave hover:bg-tinta/5">Dispensar</button>
            </span>
          </p>
        )}
        {(atualizacao?.estado === 'baixando' || atualizacao?.estado === 'pronta') && (
          <p className="mb-4 flex items-center justify-between gap-4 rounded-2xl bg-lavanda-clara px-4 py-3 text-sm text-tinta">
            {atualizacao.estado === 'pronta' ? `A versão ${atualizacao.versao} está pronta. Ela é instalada ao fechar o app.` : `Baixando a versão ${atualizacao.versao}…`}
            {atualizacao.estado === 'pronta' && <button type="button" onClick={() => sge.instalarAtualizacao()} className="shrink-0 rounded-full bg-lavanda-solido px-4 py-1.5 font-semibold text-[#fff]">Reiniciar agora</button>}
          </p>
        )}
        {logado === false && (
          <p className="mb-4 flex items-center justify-between gap-4 rounded-2xl bg-white/70 px-4 py-3 text-sm">
            Entre no SGE para atualizar os dados. O app guarda só a sessão do SGE neste computador, nunca a sua senha.
            <button type="button" onClick={() => sge.entrar()} className="shrink-0 rounded-full bg-tinta px-4 py-1.5 font-semibold text-white">Entrar</button>
          </p>
        )}

        {/* Troca de tela com o motion; com "reduzir movimento" no sistema, aparece direto, sem animação. */}
        <motion.div key={secao} initial={reduzirMovimento ? false : { opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }}
          transition={{ duration: reduzirMovimento ? 0 : 0.28, ease: [0.2, 0.8, 0.2, 1] }}>
          {perfilEscola && secao !== 'configuracoes' && <Escola secao={secao} busca={busca} foco={foco} aoFocar={setFoco} perfilEscola={perfilEscola} sincronizando={sincronizando} aoAbrirSge={() => sge.abrirSge()} />}
          {!perfilEscola && ['home', 'turmas', 'relatorios'].includes(secao) && numeroAtual && (
            <SeletorBimestre atual={numeroAtual} escolhido={consultando ? periodoProf : numeroAtual} lendo={lendoPeriodo} aoEscolher={escolherPeriodo} />
          )}
          {!perfilEscola && secao === 'home' && <Inicio painel={exibido} turmas={turmas} progresso={progresso} sincronizando={sincronizando} aoAbrir={setAberta} />}
          {!perfilEscola && secao === 'semana' && <Semana painel={painel} aoAbrir={(a) => sge.abrirSge(a)} aoSincronizar={sincronizar} sincronizando={sincronizando} />}
          {!perfilEscola && secao === 'turmas' && <Turmas turmas={turmas} aoAbrir={setAberta} />}
          {!perfilEscola && secao === 'horario' && <MeuHorario painel={painel} aoSincronizar={sincronizar} sincronizando={sincronizando} />}
          {!perfilEscola && secao === 'lancar' && <Lancar key={lancarTurma} turmaInicial={lancarTurma} />}
          {!perfilEscola && secao === 'mural' && <Mural mural={mural} aoLer={lerMural} aoAbrirSge={() => sge.abrirSge()} aoSincronizar={sincronizar} sincronizando={sincronizando} />}
          {!perfilEscola && secao === 'historico' && <Historico />}
          {!perfilEscola && secao === 'relatorios' && <Relatorios painel={exibido} />}
          {secao === 'configuracoes' && <Configuracoes logado={logado} aoSair={sair} atualizacao={atualizacao} aoVerTutorial={() => setIntro(true)} />}
        </motion.div>
      </main>

      {paleta && <BuscaGlobal itens={itensBusca} aoEscolher={escolherBusca} aoFechar={() => setPaleta(false)} />}
      {aberta && <DetalheTurma turma={aberta} aoFechar={fecharDetalhe} aoAbrirSge={(a) => sge.abrirSge(a)} />}
    </div>
    </AcoesTurma.Provider>
  );
}
