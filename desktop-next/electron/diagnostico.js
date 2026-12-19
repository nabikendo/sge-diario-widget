'use strict';
/**
 * Texto de diagnóstico para pedir ajuda ("Copiar diagnóstico"): versão, sistema, perfil, o que foi lido e os erros.
 * Sem nomes de professores, de estudantes ou de turmas, sem datas de aulas e sem a sessão do SGE: dá para colar num e-mail
 * ou numa issue pública. Lógica pura (sem Electron) para testar.
 */

/** Tira de uma mensagem o que pode identificar alguém: e-mails, números longos (matrícula, CPF) e o que vier depois de ":" em nomes. */
function limpar(texto = '') {
  return String(texto)
    .replace(/[\w.+-]+@[\w-]+\.[\w.-]+/g, '[e-mail]')
    .replace(/\d{6,}/g, '[número]')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 110);
}

const sim = (v) => (v ? 'sim' : 'não');
const MODULOS = { conteudo: 'conteúdo', frequencia: 'chamada', planoAula: 'plano de aula', planoCurso: 'plano de curso', pei: 'PEI', atividades: 'aula sem descrição' };

/** Quantas vezes cada erro aparece nos módulos das turmas do painel do professor. */
function errosDoPainel(painel) {
  const conta = new Map();
  for (const t of painel?.turmas ?? []) {
    const erros = [t.erro && ['turma', t.erro], ...Object.entries(t.modulos ?? {}).map(([k, m]) => m?.erro && [MODULOS[k] ?? k, m.erro])].filter(Boolean);
    for (const [onde, msg] of erros) {
      const chave = `${onde}: ${limpar(msg).replace(/Componente não identificado:.*/i, 'Componente não identificado')}`;
      conta.set(chave, (conta.get(chave) ?? 0) + 1);
    }
  }
  return [...conta].sort((a, b) => b[1] - a[1]).slice(0, 8).map(([k, n]) => `  - ${k}${n > 1 ? ` (×${n})` : ''}`);
}

function quando(iso, agora) {
  if (!iso) return 'nunca';
  const min = Math.round((agora - Date.parse(iso)) / 60000);
  const rel = min < 1 ? 'agora' : min < 90 ? `há ${min} min` : min < 2880 ? `há ${Math.round(min / 60)} h` : `há ${Math.round(min / 1440)} dias`;
  return `${iso.slice(0, 16).replace('T', ' ')} (${rel})`;
}

function montarDiagnostico({ versao, sistema, electron, chrome, perfil, config = {}, painel = null, coordenacao = null, drive = null, agora = Date.now() }) {
  const l = [];
  l.push(`SGE Diário ${versao} · ${sistema}`);
  l.push(`Electron ${electron} · Chromium ${chrome}`);
  l.push(`Perfil: ${perfil === 'escola' ? 'Unidade escolar (coordenação)' : perfil === 'professor' ? 'Servidor (professor)' : 'ainda não reconhecido'}`);
  l.push('');
  if (painel) {
    const turmas = painel.turmas ?? [];
    const por = (s) => turmas.filter((t) => t.status === s).length;
    l.push(`Professor: última leitura ${quando(painel.atualizadoEm, agora)}${painel.rapida ? ' (verificação rápida)' : ''}`);
    l.push(`  ${turmas.length} turmas/componentes: ${por('pendente')} com pendência, ${por('em-dia')} em dia, ${por('erro')} não lidas`);
    const erros = errosDoPainel(painel);
    if (erros.length) { l.push('  Erros de leitura:'); l.push(...erros); }
  } else l.push('Professor: nada lido ainda');
  if (coordenacao) {
    l.push(`Coordenação: última leitura ${quando(coordenacao.atualizadoEm, agora)}`);
    l.push(`  ${coordenacao.professores?.length ?? 0} professores com pendência, ${coordenacao.semPendencia?.length ?? 0} em dia, ${coordenacao.turmas?.length ?? 0} turmas`);
    const comErro = (coordenacao.turmas ?? []).filter((t) => t.erro).length;
    if (comErro) l.push(`  ${comErro} turmas com erro de leitura`);
  }
  l.push('');
  l.push('Configurações:');
  l.push(`  sincronização a cada ${config.intervaloMin ? `${config.intervaloMin} min` : 'só manual'} · aparência ${config.tema ?? 'sistema'} · tema ${config.paleta ?? 'lavanda'}`);
  l.push(`  incluir: diversificada ${sim(config.incluirDiversificada)}, AEE ${sim(config.incluirAee)}, jornada ampliada ${sim(config.incluirAlternativa)}, projeto integrador ${sim(config.incluirProjetoIntegrador)}`);
  l.push(`  verificar: aulas sem descrição ${sim(config.verificarDescricao !== false)}, habilidades ${sim(config.conferirHabilidades !== false)}, todos os bimestres ${sim(config.verificarAnoTodo)}`);
  l.push(`  coordenação: chamada ${sim(config.coordChamada)}, planos ${sim(config.coordPlanos)}`);
  if (drive !== null) l.push(`  backup no Google Drive: ${sim(drive)}`);
  return l.join('\n');
}

module.exports = { montarDiagnostico, limpar };
