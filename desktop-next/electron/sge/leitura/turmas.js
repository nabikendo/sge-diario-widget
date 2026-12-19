'use strict';
/** Turmas, horário do professor e vínculos lidos do SGE. */
const cheerio = require('cheerio');
const P = require('../parsing');
const C = require('../complementos');

function criarLeituraTurmas(cliente, { incluir = new Set(), tiposSalvos = null } = {}) {
  let horarioFormPromessa = null;

  /** Formulário do horário do professor: reutilizado por perfil(), turmas(), quadroDaSemana() e vinculosDocente(). */
  function horarioForm() {
    if (!horarioFormPromessa) {
      horarioFormPromessa = cliente.requisicao('/horariodeauladoprofessor').catch((e) => {
        horarioFormPromessa = null;
        throw e;
      });
    }
    return horarioFormPromessa;
  }

  const semanaDe = (iso) => {
    const d = new Date(`${iso}T12:00:00`);
    d.setDate(d.getDate() - d.getDay());
    return P.hojeIso(d);
  };

  /** Aulas do professor num dia (quadro de horário com a data de referência). */
  // O quadro é semanal: hoje e amanhã na mesma semana usam uma consulta só.
  const quadros = new Map();
  function quadroDaSemana(iso) {
    const semana = semanaDe(iso);
    if (!quadros.has(semana)) {
      const p = (async () => {
        const { professor, tipo } = P.identidadeHorario(await horarioForm());
        return (await cliente.json('/HorarioDeAulaDoProfessor/QuadroHorarioProfessor', {
          dataReferencia: P.paraBr(iso), tipo, colaboradorId: professor, escolaId: '', turno: '', somenteConflitos: 'false',
        })).html;
      })();
      p.catch(() => quadros.delete(semana)); // falhou: a próxima chamada tenta de novo
      quadros.set(semana, p);
    }
    return quadros.get(semana);
  }

  /** Turmas do professor = quadro de horário × opções de turma (HTML ou fallback via janela oculta). */
  async function turmas(opcoesOuFallback = []) {
    const hojeIso = P.hojeIso();
    const [home, formResp] = await Promise.all([
      cliente.requisicao('/', {}, { ajax: false }),
      horarioForm(),
    ]);
    const { professor, tipo, perfilEscola } = P.identidadeHorario(formResp);
    const quadro = await cliente.json('/HorarioDeAulaDoProfessor/QuadroHorarioProfessor', {
      dataReferencia: P.paraBr(hojeIso), tipo, colaboradorId: professor, escolaId: '', turno: '', somenteConflitos: 'false',
    });
    // Reaproveita o quadro da semana atual já lido, evitando consulta duplicada em horarioSemana().
    quadros.set(semanaDe(hojeIso), Promise.resolve(quadro.html));
    let opcoes = P.opcoesTurma(home);
    if (!opcoes.length) {
      const daJanela = typeof opcoesOuFallback === 'function' ? await opcoesOuFallback() : opcoesOuFallback;
      opcoes = (daJanela ?? []).map((o) => ({ valor: o.v, desc: P.normalizar(o.d), escola: o.e, tipo: o.t }));
    }
    if (!opcoes.length) throw new Error('O SGE não listou as turmas na página inicial. Entre no SGE e tente sincronizar de novo.');
    const tipos = (await tiposDeTurma()) ?? tiposSalvos;
    return { perfilEscola, turmas: P.turmasDoQuadro(quadro.html, opcoes, incluir, tipos), tipos };
  }

  /**
   * Tipo de cada turma pelo cadastro do SGE (tela Turmas): AEE, Parte Diversificada, Jornada Ampliada (Alternativa) ou
   * Escolarização. Se o perfil não puder abrir essa tela, devolve null e vale o último mapa salvo ou a regra dos dígitos.
   */
  async function tiposDeTurma() {
    try {
      const m = P.tiposDeTurma(await cliente.requisicao('/turma/indexgrid', { page: '1', adicional: '{}', pageSize: '1000' }));
      return Object.keys(m).length ? m : null;
    } catch (e) {
      if (e.name === 'SessaoExpirada') throw e;
      return null;
    }
  }

  async function aulasDoDia(iso) {
    return P.aulasDoQuadro(await quadroDaSemana(iso), iso);
  }

  /* ---------- Coordenação (perfil Unidade escolar) ---------- */
  async function perfil() { return P.perfilAtivo(await horarioForm()); }

  async function professoresDaEscola() {
    const lista = P.professores(await horarioForm());
    if (!lista.length) throw new Error('O SGE não retornou a lista de professores do perfil Unidade escolar.');
    return lista;
  }

  async function vinculosDocente(professor, turmasEscola) {
    const formResp = await horarioForm();
    const form = cheerio.load(P.htmlDaResposta(formResp));
    const escola = (form('#EscolaId').attr('value') || form('#EscolaId option[selected]').attr('value') || '').trim();
    const q = await cliente.json('/HorarioDeAulaDoProfessor/QuadroHorarioProfessor', {
      dataReferencia: P.paraBr(P.hojeIso()), tipo: P.tipoHorario(formResp), colaboradorId: professor.id,
      escolaId: escola, turno: '', somenteConflitos: 'false',
    });
    return P.analisarVinculos(q.html, professor, turmasEscola);
  }

  /** Quadro de horário completo da semana (todas as aulas do professor). */
  async function horarioSemana() { return C.quadroSemana(await quadroDaSemana(P.hojeIso())); }

  return { turmas, aulasDoDia, perfil, professoresDaEscola, vinculosDocente, horarioSemana };
}

module.exports = { criarLeituraTurmas };
