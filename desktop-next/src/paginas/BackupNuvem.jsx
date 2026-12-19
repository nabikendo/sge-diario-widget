import { useEffect, useState } from 'react';
import { Cloud, CloudUpload, CloudDownload, LogOut } from 'lucide-react';
import { sge } from '../lib/sge';
import { Grupo, Linha, Chave, Botao } from './controles';

/* ---------- Backup no Google Drive ---------- */
function BackupNuvem({ c, mudar }) {
  const [n, setN] = useState(null);
  const [ocupado, setOcupado] = useState(false);
  const [aviso, setAviso] = useState(null);
  useEffect(() => { sge.nuvemStatus().then(setN); }, []);
  const rodar = async (fn, ok) => {
    setOcupado(true); setAviso(null);
    const r = await fn();
    if (r?.ok === false) setAviso({ ok: false, texto: r.mensagem });
    else { setAviso(ok ? { ok: true, texto: ok(r) } : null); }
    setN(await sge.nuvemStatus());
    setOcupado(false);
  };
  if (!n) return null;
  const quando = n.ultimoBackup ? new Date(n.ultimoBackup).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' }) : 'ainda não enviado';
  return (
    <Grupo titulo="Backup no Google Drive">
      {!n.configurado ? (
        <Linha titulo="Indisponível nesta versão" texto="Esta instalação não traz a configuração do Google. Atualize o app." />
      ) : !n.conectado ? (
        <Linha titulo="Guarde uma cópia dos seus dados no seu Google Drive" texto="Painéis e históricos ficam numa pasta privada do app, que só ele enxerga. Sua senha do SGE nunca vai para lá. O login é feito no navegador.">
          <Botao icone={Cloud} disabled={ocupado} onClick={() => rodar(() => sge.nuvemEntrar(), () => 'Conectado ao Google Drive.')}>{ocupado ? 'Aguardando o navegador…' : 'Entrar com o Google'}</Botao>
        </Linha>
      ) : (
        <>
          <Linha titulo={`Conectado${n.email ? `: ${n.email}` : ''}`} texto={`Último backup: ${quando}.`}>
            <div className="flex flex-wrap justify-end gap-2">
              <Botao icone={CloudUpload} disabled={ocupado} onClick={() => rodar(() => sge.nuvemEnviar(), () => 'Backup enviado.')}>Enviar agora</Botao>
              <Botao icone={CloudDownload} disabled={ocupado} onClick={() => rodar(() => sge.nuvemRestaurar(), () => 'Dados restaurados e unidos aos deste computador.')}>Restaurar</Botao>
              <Botao icone={LogOut} perigo disabled={ocupado} onClick={() => rodar(() => sge.nuvemSair(), () => 'Desconectado do Google Drive.')}>Sair</Botao>
            </div>
          </Linha>
          <Linha titulo="Enviar automaticamente" texto="Depois de cada leitura do SGE (no máximo a cada 5 minutos).">
            <Chave ligada={c.nuvemAuto} aoMudar={(v) => mudar({ nuvemAuto: v })} />
          </Linha>
        </>
      )}
      {aviso && <p role="status" className={`mx-4 mb-3 rounded-2xl px-4 py-3 text-sm ${aviso.ok ? 'bg-emerald-50 text-emerald-900' : 'bg-rose-50 text-rose-900'}`}>{aviso.texto}</p>}
    </Grupo>
  );
}

export { BackupNuvem };
