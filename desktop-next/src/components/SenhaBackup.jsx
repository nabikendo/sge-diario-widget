import { useId, useState } from 'react';
import Painel from './Painel';

const SENHA_MINIMA = 8; // a mesma de electron/backupSenha.js e do Android

function Campo({ rotulo, valor, aoMudar, erro, ...props }) {
  const id = useId();
  return (
    <label className="mt-4 block text-sm text-tinta-suave">
      {rotulo}
      <input type="password" value={valor} onChange={(e) => aoMudar(e.target.value)} aria-invalid={Boolean(erro)} aria-describedby={erro ? id : undefined} {...props}
        className={`mt-1 h-10 w-full rounded-xl bg-white px-3 text-sm text-tinta ring-1 outline-none focus:ring-lavanda ${erro ? 'ring-rose-300' : 'ring-tinta/10'}`} />
      {erro && <span id={id} role="alert" className="mt-1 block text-pendente-forte">{erro}</span>}
    </label>
  );
}

function Caixa({ titulo, texto, acao, pronto, ocupado, aoEnviar, aoCancelar, children }) {
  return (
    <Painel rotulo={titulo} lado="centro" aoFechar={aoCancelar} className="w-[min(480px,100%)] overflow-y-auto">
      <form onSubmit={(e) => { e.preventDefault(); if (pronto && !ocupado) aoEnviar(); }}>
        <h2 className="text-lg font-semibold">{titulo}</h2>
        <p className="mt-2 text-sm leading-relaxed text-tinta-suave">{texto}</p>
        {children}
        <div className="mt-6 flex justify-end gap-2">
          <button type="button" onClick={aoCancelar} className="h-11 rounded-full px-5 text-sm font-medium text-tinta-suave hover:bg-tinta/5">Cancelar</button>
          <button type="submit" disabled={!pronto || ocupado} className="h-11 rounded-full bg-lavanda-solido px-5 text-sm font-semibold text-[#fff] hover:opacity-90 disabled:opacity-40">{ocupado ? 'Aguarde…' : acao}</button>
        </div>
      </form>
    </Painel>
  );
}

/** `troca`: já existe uma cópia com senha. */
export function CriarSenhaBackup({ troca, ocupado, erro, aoCriar, aoCancelar }) {
  const [senha, setSenha] = useState('');
  const [repetida, setRepetida] = useState('');
  const diferente = repetida.length > 0 && !senha.startsWith(repetida);
  return (
    <Caixa titulo={troca ? 'Criar outra senha para o backup' : 'Proteger o backup com senha'} acao="Enviar com senha" ocupado={ocupado}
      texto="Com senha, nem quem entrar na sua conta Google consegue ler a cópia. A que está no Drive será trocada pela deste computador, e os envios automáticos continuam."
      pronto={senha.length >= SENHA_MINIMA && senha === repetida} aoEnviar={() => aoCriar(senha)} aoCancelar={aoCancelar}>
      <Campo rotulo={`Senha (mín. ${SENHA_MINIMA} caracteres)`} valor={senha} aoMudar={setSenha} autoFocus autoComplete="new-password" />
      <Campo rotulo="Repita a senha" valor={repetida} aoMudar={setRepetida} erro={diferente ? 'As senhas não são iguais.' : ''} autoComplete="new-password" />
      <p className="mt-4 text-sm leading-relaxed">Guarde bem a senha. O app não consegue recuperá-la e, sem ela, a cópia não abre em outro computador.</p>
      {erro && <p role="alert" className="mt-3 text-sm text-pendente-forte">{erro}</p>}
    </Caixa>
  );
}

export function AbrirBackup({ ocupado, erro, aoAbrir, aoCancelar }) {
  const [senha, setSenha] = useState('');
  return (
    <Caixa titulo="Esta cópia tem senha" acao="Restaurar" ocupado={ocupado} pronto={senha.length > 0} aoEnviar={() => aoAbrir(senha)} aoCancelar={aoCancelar}
      texto="Digite a senha criada no computador que fez o backup. Os dados se juntam aos daqui, e este computador passa a usar a mesma senha.">
      <Campo rotulo="Senha do backup" valor={senha} aoMudar={setSenha} erro={erro} autoFocus autoComplete="current-password" />
    </Caixa>
  );
}
