import { useCallback, useRef, useState } from 'react';
import Painel from './Painel';

/**
 * Pergunta de confirmação na janela do app (no lugar do confirm() do navegador, que mostra "localhost" ou o
 * nome do Electron e não segue o tema). Uso: const [confirmar, caixa] = useConfirmar();
 * if (await confirmar({ titulo, texto, sim: 'Enviar' })) ...; e {caixa} em algum lugar da tela.
 */
export function useConfirmar() {
  const [pedido, setPedido] = useState(null);
  const resolver = useRef(null);
  const confirmar = useCallback((opcoes) => new Promise((ok) => { resolver.current = ok; setPedido(opcoes); }), []);
  const responder = (valor) => { resolver.current?.(valor); resolver.current = null; setPedido(null); };
  const caixa = pedido && (
    <Painel rotulo={pedido.titulo} lado="centro" aoFechar={() => responder(false)} className="w-[min(480px,100%)]">
      <h2 className="text-lg font-semibold">{pedido.titulo}</h2>
      {pedido.texto && <p className="mt-2 text-sm leading-relaxed text-tinta-suave">{pedido.texto}</p>}
      <div className="mt-6 flex justify-end gap-2">
        <button type="button" onClick={() => responder(false)} className="h-11 rounded-full px-5 text-sm font-medium text-tinta-suave hover:bg-tinta/5">
          {pedido.nao ?? 'Cancelar'}
        </button>
        <button type="button" autoFocus onClick={() => responder(true)}
          className={`h-11 rounded-full px-5 text-sm font-semibold text-[#fff] hover:opacity-90 ${pedido.perigo ? 'bg-pendente-forte' : 'bg-lavanda-solido'}`}>
          {pedido.sim ?? 'Continuar'}
        </button>
      </div>
    </Painel>
  );
  return [confirmar, caixa];
}

/* Versão global, para quem não é componente (ex.: hooks de dados): pedirConfirmacao({...}) e <CaixaDeConfirmacao /> no App. */
let mostrar = null;
export const pedirConfirmacao = (opcoes) => (mostrar ? mostrar(opcoes) : Promise.resolve(window.confirm(`${opcoes.titulo}\n\n${opcoes.texto ?? ''}`)));
export function CaixaDeConfirmacao() {
  const [confirmar, caixa] = useConfirmar();
  mostrar = confirmar;
  return caixa;
}
