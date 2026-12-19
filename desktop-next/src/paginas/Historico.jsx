import { useEffect, useMemo, useState } from 'react';
import { Trash2, TrendingDown, TrendingUp } from 'lucide-react';
import { referenciaSemanal, diferencas } from '../lib/comparacao.mjs';
import GraficoBarras from '../components/GraficoBarras';
import { sge } from '../lib/sge';
import { pedirConfirmacao } from '../components/Confirmacao';
import { Botao } from './controles';
import { Titulo } from './paginasComuns';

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
