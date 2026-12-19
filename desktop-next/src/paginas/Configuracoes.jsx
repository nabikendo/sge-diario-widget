import { useEffect, useState } from 'react';
import { LogOut, Trash2, FolderOpen, Info, RefreshCw, RefreshCcw, Bell, Palette, CalendarDays, School, HardDrive, UserRound } from 'lucide-react';
import { sge } from '../lib/sge';
import { aplicarTema, aplicarPaleta, PALETAS } from '../lib/tema';
import { pedirConfirmacao } from '../components/Confirmacao';
import CentralDeAjuda from './Ajuda';
import { Grupo, Linha, Chave, Botao, CAMPO } from './controles';
import { BackupNuvem } from './BackupNuvem';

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
function textoAtualizacao(a) {
  if (!a) return 'O app procura versões novas sozinho e instala ao fechar.';
  return { procurando: 'Procurando versão nova…', baixando: `Baixando a versão ${a.versao}…`, pronta: `A versão ${a.versao} está pronta para instalar.`,
    atual: 'Você está na versão mais recente.', erro: a.mensagem, indisponivel: a.mensagem }[a.estado] ?? '';
}

export { textoAtualizacao };
