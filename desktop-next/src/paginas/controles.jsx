import { createContext, useContext } from 'react';
import * as Interruptor from '@radix-ui/react-switch';

export const CAMPO = 'rounded-lg bg-white px-3 py-1.5 text-sm ring-1 ring-tinta/10 outline-none focus:ring-lavanda';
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
    <div className="flex items-center justify-between gap-6 px-4 py-3.5">
      <div><p className="font-medium">{titulo}</p>{texto && <p className="text-sm text-tinta-suave">{texto}</p>}</div>
      <div className="shrink-0">{children}</div>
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

export { Grupo, Linha, Chave, Botao };
