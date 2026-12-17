/**
 * Tela ou bloco sem dados: diz o que está faltando, por que importa e dá um botão para resolver
 * (`writing.md › Provide clear next steps on any blank screens`). `acao` = { rotulo, aoClicar, desativado }.
 */
export default function EstadoVazio({ icone: Icone, titulo, texto, acao }) {
  return (
    <section className="vidro flex flex-col items-center gap-3 rounded-3xl px-6 py-12 text-center">
      {Icone && <span className="rounded-2xl bg-lavanda-clara p-3.5 text-lavanda-texto"><Icone size={28} aria-hidden /></span>}
      <h2 className="text-lg font-semibold">{titulo}</h2>
      {texto && <p className="max-w-md text-sm leading-relaxed text-tinta-suave">{texto}</p>}
      {acao && (
        <button type="button" onClick={acao.aoClicar} disabled={acao.desativado}
          className="mt-1 h-11 rounded-full bg-lavanda-solido px-6 text-sm font-semibold text-[#fff] transition hover:brightness-110 active:scale-[0.97] disabled:opacity-50">
          {acao.rotulo}
        </button>
      )}
    </section>
  );
}
