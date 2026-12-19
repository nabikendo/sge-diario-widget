import * as Suspenso from '@radix-ui/react-dropdown-menu';
import * as Contexto from '@radix-ui/react-context-menu';

/**
 * Menus do app (Radix): abrem com clique ou com o botão direito, navegam pelo teclado (setas, Enter, Esc)
 * e são anunciados como menu pelo leitor de tela. `itens` = [{ rotulo, atalho?, icone?, aoEscolher, desativado? }].
 */
const CAIXA = 'vidro-painel z-50 min-w-56 rounded-2xl p-1.5 text-sm shadow-2xl modal-entrar';
const ITEM = 'flex cursor-default items-center gap-2.5 rounded-xl px-3 py-2 outline-none select-none data-[highlighted]:bg-lavanda-clara data-[highlighted]:text-lavanda-texto data-[disabled]:opacity-40';

function Itens({ itens, Item }) {
  return itens.map(({ rotulo, atalho, icone: Icone, aoEscolher, desativado }) => (
    <Item key={rotulo} disabled={desativado} onSelect={aoEscolher} className={ITEM}>
      {Icone && <Icone size={16} className="shrink-0 text-tinta-suave" aria-hidden />}
      <span className="flex-1">{rotulo}</span>
      {atalho && <kbd className="font-sans text-xs text-tinta-suave">{atalho}</kbd>}
    </Item>
  ));
}

export function MenuSuspenso({ gatilho, itens, rotulo }) {
  return (
    <Suspenso.Root>
      <Suspenso.Trigger asChild aria-label={rotulo}>{gatilho}</Suspenso.Trigger>
      <Suspenso.Portal>
        <Suspenso.Content align="end" sideOffset={8} className={CAIXA}>
          <Itens itens={itens} Item={Suspenso.Item} />
        </Suspenso.Content>
      </Suspenso.Portal>
    </Suspenso.Root>
  );
}

export function MenuDeContexto({ children, itens }) {
  return (
    <Contexto.Root>
      <Contexto.Trigger asChild>{children}</Contexto.Trigger>
      <Contexto.Portal>
        <Contexto.Content className={CAIXA}>
          <Itens itens={itens} Item={Contexto.Item} />
        </Contexto.Content>
      </Contexto.Portal>
    </Contexto.Root>
  );
}
