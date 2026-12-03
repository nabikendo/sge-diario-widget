/*
 * sge_automacao.js — SGE Diário
 * Injetado no WebView do SGE 3.0 (Seduc-TO). Coloque em app/src/main/assets/.
 *
 * Regras:
 *  - Só clica em Salvar quando o app pede (p.salvar === true), e isso só acontece depois que o
 *    professor confirma o envio no app. Sem esse pedido, preenche e devolve o controle ao professor.
 *  - Nunca altera registro já existente (conteúdo ou chamada já salvos).
 *  - Toda resposta volta por window.SgeBridge.resultado(JSON) com o requestId recebido.
 *  - Se não houver ponte (teste no Chrome), a resposta vai para o console.
 */
(function () {
  'use strict';

  var VERSAO = 2;
  if (window.SgeAutomacao && window.SgeAutomacao.versao === VERSAO) return;

  var TEMPO_PADRAO = 20000;

  // ───────────── utilidades ─────────────

  function enviar(msg) {
    var texto = JSON.stringify(msg);
    try {
      if (window.SgeBridge && typeof window.SgeBridge.resultado === 'function') {
        window.SgeBridge.resultado(texto);
        return;
      }
    } catch (e) { /* cai no console */ }
    console.log('[SgeAutomacao]', texto);
  }

  function falha(codigo, mensagem, extra) {
    var e = new Error(mensagem);
    e.codigo = codigo;
    e.extra = extra || null;
    return e;
  }

  function dormir(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }

  async function esperar(condicao, descricao, tempo) {
    var limite = Date.now() + (tempo || TEMPO_PADRAO);
    while (Date.now() < limite) {
      var v = null;
      try { v = condicao(); } catch (e) { v = null; }
      if (v) return v;
      await dormir(200);
    }
    throw falha('tempo_esgotado', 'O SGE demorou demais para ' + descricao + '.');
  }

  /** Espera o jQuery terminar as chamadas AJAX em andamento. */
  function esperarAjax(tempo) {
    return esperar(function () {
      return !window.jQuery || window.jQuery.active === 0;
    }, 'responder', tempo);
  }

  function norm(s) {
    return String(s == null ? '' : s)
      .normalize('NFD').replace(/[̀-ͯ]/g, '')
      .replace(/\s+/g, ' ').trim().toLowerCase();
  }

  function visivel(el) { return !!el && el.getClientRects().length > 0; }

  function porId(id) { return document.getElementById(id); }

  /** Campo DENTRO do formulário de adição (a página tem ids repetidos, ex.: GradeEscolarId). */
  function campo(id) { return document.querySelector('#formAddConteudo #' + id); }

  /**
   * Campos da janela pelo rótulo (os ids ItemDoAgrupador_* mudam por série e componente).
   * Ordem no SGE: HABILIDADES, OUTROS, OBJETO DE CONHECIMENTO, OUTROS, ATIVIDADES/OBSERVAÇÕES.
   */
  function camposDoForm() {
    var r = {};
    var ultimo = null;
    Array.prototype.forEach.call(document.querySelectorAll('#formAddConteudo .parent-line'), function (linha) {
      var rotulo = norm((linha.querySelector('label') || {}).textContent);
      var el = linha.querySelector('select.item_agrupador, textarea.item_agrupador, select, textarea');
      if (!el || !el.id) return;
      if (rotulo.indexOf('habilidade') === 0) { r.habilidades = el; ultimo = 'hab'; }
      else if (rotulo.indexOf('objeto') === 0) { r.objetos = el; ultimo = 'obj'; }
      else if (rotulo.indexOf('atividade') === 0) { r.atividades = el; ultimo = null; }
      else if (rotulo.indexOf('outros') === 0) {
        if (ultimo === 'hab' && !r.habOutros) r.habOutros = el;
        else if (ultimo === 'obj' && !r.objOutros) r.objOutros = el;
      }
    });
    return r;
  }

  /** Espera a resposta AJAX de uma rota (ex.: 'POSTConteudo') e devolve o JSON do SGE. */
  function esperarResposta(trecho, tempo) {
    return new Promise(function (resolve, reject) {
      var jq = window.jQuery;
      if (!jq) { reject(falha('sem_jquery', 'O SGE não carregou por completo.')); return; }
      var timer = setTimeout(function () {
        jq(document).off('ajaxComplete', ao);
        reject(falha('sem_resposta_salvar', 'O SGE não respondeu ao salvar. Confira a tela do SGE.'));
      }, tempo || 40000);
      function ao(ev, xhr, opt) {
        if (!opt || !opt.url || String(opt.url).indexOf(trecho) === -1) return;
        clearTimeout(timer);
        jq(document).off('ajaxComplete', ao);
        var d = xhr && xhr.responseJSON;
        if (!d) { try { d = JSON.parse(xhr.responseText); } catch (e) { d = {}; } }
        resolve(d || {});
      }
      jq(document).on('ajaxComplete', ao);
    });
  }

  /** Abre uma tela do SGE pela navegação AJAX do próprio SGE e espera um elemento aparecer. */
  async function abrirTela(rota, pronta, descricao) {
    if (typeof window.CarregarPaginaAjaxComLoading !== 'function') {
      throw falha('pagina_errada', 'Abra a página inicial do SGE (perfil Servidor) e tente de novo.');
    }
    window.CarregarPaginaAjaxComLoading(rota);
    await dormir(600);
    await esperar(pronta, descricao, 30000);
    await esperarAjax(30000);
  }

  function opcoesValidas(sel) {
    return Array.prototype.filter.call(sel.options, function (o) { return o.value !== ''; });
  }

  function isoParaBr(iso) {
    var p = String(iso).split('-');
    return p[2] + '/' + p[1] + '/' + p[0];
  }

  function numOuNull(v) { return v == null ? null : Number(v); }

  function destacar(idSelect, cor) {
    var c = porId('s2id_' + idSelect);
    if (c) c.style.outline = cor ? '2px solid ' + cor : '';
  }

  // ───────────── campos ─────────────

  function definirTexto(id, valor) {
    var el = campo(id);
    if (!el) throw falha('campo_ausente', 'Campo ' + id + ' não encontrado na janela.');
    el.value = valor;
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
  }

  /** 1º pelo value conhecido; 2º texto exato; 3º texto sem acento/maiúscula (se único). */
  function acharOpcao(sel, item) {
    var ops = opcoesValidas(sel);
    if (item.sgeValue != null && item.sgeValue !== '') {
      var v = String(item.sgeValue);
      var porValor = ops.find(function (o) { return o.value === v; });
      if (porValor) return { opcao: porValor, via: 'value' };
    }
    var bruto = String(item.texto || '').trim();
    var exata = ops.find(function (o) { return o.text.trim() === bruto; });
    if (exata) return { opcao: exata, via: 'texto' };

    var alvo = norm(bruto);
    var iguais = ops.filter(function (o) { return norm(o.text) === alvo; });
    if (iguais.length === 1) return { opcao: iguais[0], via: 'texto_normalizado' };
    return null;
  }

  /** Até 5 opções parecidas, para o app mostrar ao professor. */
  function sugerir(sel, texto) {
    var palavras = norm(texto).split(' ').filter(function (p) { return p.length > 3; });
    return opcoesValidas(sel)
      .map(function (o) {
        var t = norm(o.text);
        var pontos = palavras.filter(function (p) { return t.indexOf(p) !== -1; }).length;
        return { texto: o.text.trim(), pontos: pontos };
      })
      .filter(function (x) { return x.pontos > 0; })
      .sort(function (a, b) { return b.pontos - a.pontos; })
      .slice(0, 5)
      .map(function (x) { return x.texto; });
  }

  /** Select2 só atualiza a tela via jQuery .val().trigger('change'). Suporta select múltiplo. */
  function aplicarSelect(sel, valor) {
    var jq = window.jQuery;
    var final = valor;
    if (sel.multiple) {
      var atuais = jq
        ? (jq(sel).val() || [])
        : opcoesValidas(sel).filter(function (o) { return o.selected; }).map(function (o) { return o.value; });
      if (atuais.indexOf(valor) === -1) atuais = atuais.concat([valor]);
      final = atuais;
    }
    if (jq) {
      jq(sel).val(final).trigger('change');
      return;
    }
    var lista = [].concat(final);
    Array.prototype.forEach.call(sel.options, function (o) { o.selected = lista.indexOf(o.value) !== -1; });
    sel.dispatchEvent(new Event('change', { bubbles: true }));
  }

  function preencherSelect(id, item, rotulo, rel) {
    if (!item || !item.texto) return;
    var sel = campo(id);
    if (!sel) throw falha('campo_ausente', 'Campo ' + rotulo + ' não encontrado na janela.');
    var achou = acharOpcao(sel, item);
    if (!achou) {
      rel.naoEncontrados.push(rotulo);
      rel.sugestoes[rotulo] = sugerir(sel, item.texto);
      destacar(id, '#ff3b30');            // vermelho: o professor escolhe à mão
      return;
    }
    aplicarSelect(sel, achou.opcao.value);
    destacar(id, '');
    rel.preenchidos.push(rotulo);
    rel.valores[rotulo] = { value: achou.opcao.value, texto: achou.opcao.text.trim(), via: achou.via };
  }

  // ───────────── mapa de registros ─────────────

  var RE_MAPA = /redirecionarAdicionarViaMapa\(\s*'(\d{4}-\d{2}-\d{2})'\s*,\s*(null|\d+)\s*,\s*(null|\d+)\s*,\s*(null|\d+)/;

  /** Aulas PENDENTES do mapa (só elas têm o botão de adicionar). */
  function aulasDoMapa() {
    var lista = [];
    var vistos = {};
    function adicionar(b) {
      var m = (b.getAttribute('onclick') || '').match(RE_MAPA);
      if (!m) return;
      var linha = b.closest('tr');
      var celula = linha && linha.querySelector('td');
      var a = {
        dataIso: m[1],
        horarioId: m[2] === 'null' ? null : m[2],
        horarioDiferencialId: m[3] === 'null' ? null : m[3],
        gradeEscolarId: m[4] === 'null' ? null : m[4],
        componente: celula ? celula.textContent.trim() : null
      };
      var k = [a.dataIso, a.horarioId, a.horarioDiferencialId, a.gradeEscolarId].join('|');
      if (!vistos[k]) { vistos[k] = true; lista.push(a); }
    }
    Array.prototype.forEach.call(document.querySelectorAll('[onclick*="redirecionarAdicionarViaMapa"]'), adicionar);
    // Os botões do mapa ficam dentro do data-content do dia (janela que só aparece ao passar o mouse).
    Array.prototype.forEach.call(document.querySelectorAll('[data-content*="redirecionarAdicionarViaMapa"]'), function (dia) {
      var doc = new DOMParser().parseFromString(dia.getAttribute('data-content'), 'text/html');
      Array.prototype.forEach.call(doc.querySelectorAll('[onclick*="redirecionarAdicionarViaMapa"]'), adicionar);
    });
    return lista;
  }

  function mesmaAula(a, b) {
    return a.dataIso === b.dataIso && a.horarioId === b.horarioId &&
      a.horarioDiferencialId === b.horarioDiferencialId && a.gradeEscolarId === b.gradeEscolarId;
  }

  // ───────────── salvamento (observado, não executado) ─────────────

  function observarSalvamento(requestId, aula) {
    var btn = campo('btnSalvar') || porId('btnSalvar');
    if (!btn || btn.getAttribute('data-sge-observando') === requestId) return;
    btn.setAttribute('data-sge-observando', requestId);

    btn.addEventListener('click', async function aoClicar() {
      btn.removeEventListener('click', aoClicar);
      try {
        await esperar(function () { return !visivel(porId('formAddConteudo')); }, 'salvar', 30000);
        await dormir(500);
        await esperarAjax(15000);
        // Confirma pelo mapa: a aula salva deixa de ter o botão de adicionar.
        var aindaPendente = aulasDoMapa().some(function (a) { return mesmaAula(a, aula); });
        enviar(aindaPendente
          ? { requestId: requestId, status: 'nao_confirmado', mensagem: 'A janela fechou, mas a aula ainda aparece pendente no mapa.' }
          : { requestId: requestId, status: 'salvo' });
      } catch (e) {
        enviar({ requestId: requestId, status: 'nao_salvo', codigo: 'validacao',
                 mensagem: 'A janela não fechou após Salvar. Veja o aviso do SGE.' });
        btn.removeAttribute('data-sge-observando');
        observarSalvamento(requestId, aula);   // continua observando o próximo clique
      }
    });
  }

  // ───────────── API: conteúdo ─────────────

  async function preencherConteudo(p) {
    var rel = { preenchidos: [], naoEncontrados: [], sugestoes: {}, valores: {}, avisos: [] };
    try {
      var naTurma = window.ConteudoEditar && porId('TurmaId') && String(porId('TurmaId').value) === String(p.turmaId) &&
        document.querySelector('.calendario');
      if (p.navegar && p.turmaId && !naTurma) {
        await abrirTela('/conteudo?tipoDeTurma=Escolarizacao&turmaId=' + encodeURIComponent(p.turmaId), function () {
          return window.ConteudoEditar && porId('TurmaId') && String(porId('TurmaId').value) === String(p.turmaId) &&
            document.querySelector('.calendario');
        }, 'abrir o Conteúdo Aplicado da turma');
      }
      if (!window.ConteudoEditar || typeof window.ConteudoEditar.redirecionarAdicionarViaMapa !== 'function') {
        throw falha('pagina_errada', 'Abra Conteúdo Aplicado da turma no SGE antes de enviar.');
      }

      var turmaPagina = porId('TurmaId');
      if (p.turmaId && turmaPagina && turmaPagina.value && String(turmaPagina.value) !== String(p.turmaId)) {
        throw falha('turma_errada', 'O SGE está em outra turma. Troque para a turma do rascunho.',
          { turmaNaPagina: turmaPagina.value });
      }

      var dataBr = isoParaBr(p.dataIso);
      var candidatas = aulasDoMapa().filter(function (a) {
        return a.dataIso === p.dataIso && String(a.gradeEscolarId) === String(p.gradeEscolarId);
      });
      if (p.horarioId) {
        candidatas = candidatas.filter(function (a) {
          return a.horarioId === String(p.horarioId) || a.horarioDiferencialId === String(p.horarioId);
        });
      }
      if (!candidatas.length) {
        throw falha('aula_nao_encontrada',
          'Não há aula pendente de ' + p.componente + ' em ' + dataBr +
          '. Confira o mês do mapa ou se ela já foi lançada.',
          { pendentesNoMapa: aulasDoMapa() });
      }
      var aula = candidatas[0];
      if (candidatas.length > 1) {
        rel.avisos.push('Há ' + candidatas.length + ' aulas pendentes nesse dia; foi aberta a primeira.');
      }

      // Abre a janela já na data/horário certos.
      var antigo = porId('formAddConteudo');
      if (antigo) antigo.setAttribute('data-sge-antigo', '1');
      var inicio = Date.now();
      window.ConteudoEditar.redirecionarAdicionarViaMapa(
        aula.dataIso, numOuNull(aula.horarioId), numOuNull(aula.horarioDiferencialId),
        numOuNull(aula.gradeEscolarId), null);

      await esperar(function () {
        var f = porId('formAddConteudo');
        if (!visivel(f)) return null;
        if (!f.hasAttribute('data-sge-antigo')) return f;             // formulário novo
        var ocioso = !window.jQuery || window.jQuery.active === 0;
        return (Date.now() - inicio > 3000 && ocioso) ? f : null;     // mesmo elemento reaproveitado
      }, 'abrir a janela Adicionar Conteúdo');
      await esperarAjax();

      // Segurança: não mexer em registro existente.
      var idRegistro = campo('Id');
      if (idRegistro && idRegistro.value && idRegistro.value !== '0') {
        throw falha('ja_existe', 'Essa aula já tem conteúdo (registro ' + idRegistro.value + '). Nada foi alterado.');
      }
      var dataNoForm = campo('DataAula');
      if (dataNoForm && dataNoForm.value && dataNoForm.value.trim() !== dataBr) {
        throw falha('data_divergente', 'A janela abriu em ' + dataNoForm.value + ', e não em ' + dataBr + '.');
      }

      // Componente: garante o GradeEscolarId do rascunho.
      var selGrade = campo('GradeEscolarId');
      if (selGrade && String(selGrade.value) !== String(p.gradeEscolarId)) {
        var opG = opcoesValidas(selGrade).find(function (o) { return o.value === String(p.gradeEscolarId); });
        if (!opG) {
          throw falha('componente_invalido',
            p.componente + ' não está disponível nessa aula.',
            { disponiveis: opcoesValidas(selGrade).map(function (o) { return { value: o.value, texto: o.text.trim() }; }) });
        }
        aplicarSelect(selGrade, opG.value);
        await dormir(300);
        await esperarAjax();
      }

      // Habilidades e objetos podem recarregar após o componente.
      var c = await esperar(function () {
        var x = camposDoForm();
        return x.objetos && opcoesValidas(x.objetos).length > 0 ? x : null;
      }, 'carregar os objetos de conhecimento');
      if (!c.atividades) throw falha('campo_ausente', 'Campo Atividades/Observações não encontrado na janela.');

      // Habilidade: a opção do SGE começa com "(CÓDIGO)". Sem ela na lista, o texto vai para o "Outros" das habilidades.
      if (p.habilidadeCodigo && c.habilidades) {
        var cod = norm(p.habilidadeCodigo);
        var opH = opcoesValidas(c.habilidades).find(function (o) { return norm(o.text).indexOf('(' + cod + ')') === 0; });
        if (opH) {
          aplicarSelect(c.habilidades, opH.value);
          rel.preenchidos.push('Habilidade');
          rel.valores['Habilidade'] = { value: opH.value, texto: opH.text.trim(), via: 'codigo' };
        } else if (c.habOutros && p.habilidadeTexto) {
          definirTexto(c.habOutros.id, p.habilidadeTexto);
          rel.preenchidos.push('Habilidade (em Outros)');
          rel.avisos.push('A habilidade ' + p.habilidadeCodigo + ' não está na lista do SGE; foi escrita em Outros.');
        } else {
          rel.naoEncontrados.push('Habilidade');
        }
      }
      preencherSelect(c.objetos.id, p.objetoUm, 'Objeto de conhecimento 1', rel);
      preencherSelect(c.objetos.id, p.objetoDois, 'Objeto de conhecimento 2', rel);
      if (p.outros && c.objOutros) {
        definirTexto(c.objOutros.id, p.outros);
        rel.preenchidos.push('Outros');
      }
      definirTexto(c.atividades.id, p.atividadesObs || '');
      rel.preenchidos.push('Atividades/Observações');

      // Envio pedido pelo professor no app: salva só se tudo foi preenchido.
      if (p.salvar && !rel.naoEncontrados.length) {
        var btnS = campo('btnSalvar') || porId('btnSalvar');
        if (!btnS) throw falha('campo_ausente', 'Botão Salvar não encontrado na janela.');
        var resposta = esperarResposta('POSTConteudo');
        btnS.click();
        var d = await resposta;
        if (d.success || d.sucesso) {
          await dormir(800);
          enviar({ requestId: p.requestId, status: 'salvo', mensagem: 'Conteúdo salvo no SGE.', aula: aula, avisos: rel.avisos });
        } else {
          enviar({ requestId: p.requestId, status: 'nao_salvo', codigo: 'validacao', aula: aula,
                   mensagem: 'O SGE não aceitou: ' + String(d.message || d.mensagem || d.Message || 'confira a janela do SGE.').replace(/<[^>]+>/g, ' ').trim() });
        }
        return;
      }

      observarSalvamento(p.requestId, aula);

      enviar({
        requestId: p.requestId,
        status: rel.naoEncontrados.length ? 'parcial' : 'ok',
        mensagem: rel.naoEncontrados.length
          ? 'Preenchido. Escolha no SGE: ' + rel.naoEncontrados.join(', ') + '. Depois toque em Salvar.'
          : 'Preenchido. Confira e toque em Salvar.',
        preenchidos: rel.preenchidos,
        naoEncontrados: rel.naoEncontrados,
        sugestoes: rel.sugestoes,
        avisos: rel.avisos,
        aula: aula,
        dados: { valores: rel.valores }
      });
    } catch (e) {
      enviar({
        requestId: p && p.requestId,
        status: 'erro',
        codigo: e.codigo || 'excecao',
        mensagem: e.message,
        preenchidos: rel.preenchidos,
        dados: e.extra
      });
    }
  }

  // ───────────── API: frequência ─────────────

  /** Abre a Frequência Diária da turma (se preciso) e escolhe a data. Devolve as colunas de aula do dia. */
  async function abrirChamada(p) {
    var dataBr = isoParaBr(p.dataIso);
    var hid = porId('TurmaId');
    var naTurma = porId('DataAula') && hid && String(hid.value) === String(p.turmaId) && typeof window.salveFrequencia === 'function';
    if (!naTurma) {
      await abrirTela('/frequenciadiaria/index/' + encodeURIComponent(p.turmaId), function () {
        var h = porId('TurmaId');
        return porId('DataAula') && h && String(h.value) === String(p.turmaId);
      }, 'abrir a Frequência Diária da turma');
    }
    var jq = window.jQuery;
    var campoData = porId('DataAula');
    if ((campoData.value || '').trim() !== dataBr || !porId('tableListaAlunos')) {
      var tabelaAntiga = porId('tableListaAlunos');
      if (tabelaAntiga) tabelaAntiga.setAttribute('data-sge-antiga', '1');
      if (jq) jq(campoData).val(dataBr).trigger('change'); else { campoData.value = dataBr; campoData.dispatchEvent(new Event('change', { bubbles: true })); }
      await dormir(800);
      await esperar(function () {
        var aviso = document.querySelector('.sweet-alert.visible, .swal2-popup, .bootbox.in');
        if (aviso && /nenhuma disciplina/i.test(aviso.textContent)) return 'sem_aula';
        var t = porId('tableListaAlunos');
        return t && !t.hasAttribute('data-sge-antiga') && t.querySelector('tbody tr[data-alunoturmaid]') ? 'ok' : null;
      }, 'carregar a lista de alunos', 30000).then(function (r) {
        if (r === 'sem_aula') {
          var ok = document.querySelector('.sweet-alert.visible button.confirm, .swal2-confirm, .bootbox.in .btn-primary');
          if (ok) ok.click();
          throw falha('sem_aula', 'O SGE não tem aula dessa turma em ' + dataBr + '. Confira a data.');
        }
      });
      await esperarAjax(30000);
    }
    var colunas = Array.prototype.map.call(document.querySelectorAll('#tableListaAlunos thead th[data-horarioid]'), function (th) {
      return { horarioId: th.getAttribute('data-horarioid'), titulo: th.textContent.replace(/\s+/g, ' ').trim() };
    });
    return colunas;
  }

  /** Lista de alunos (id da matrícula na turma, nº e nome) e as aulas do dia. Só leitura. */
  async function listarAlunos(p) {
    try {
      var colunas = await abrirChamada(p);
      var alunos = Array.prototype.map.call(document.querySelectorAll('#tableListaAlunos tbody tr[data-alunoturmaid]'), function (tr) {
        var tds = tr.querySelectorAll('td');
        return {
          id: tr.getAttribute('data-alunoturmaid'),
          numero: tds[0] ? tds[0].textContent.trim() : '',
          nome: tds[1] ? tds[1].textContent.replace(/\s+/g, ' ').trim() : '',
          ativo: !tr.querySelector('.ignorar, .ignorar-por-status-disciplina')
        };
      });
      enviar({ requestId: p.requestId, status: 'ok', dados: { alunos: alunos, aulas: colunas } });
    } catch (e) {
      enviar({ requestId: p && p.requestId, status: 'erro', codigo: e.codigo || 'excecao', mensagem: e.message });
    }
  }

  /**
   * Chamada: marca falta nos alunos indicados (os demais ficam presentes) em todas as aulas do componente no dia.
   * Não mexe em chamada já salva. Só salva quando p.salvar === true.
   */
  async function lancarFrequencia(p) {
    try {
      var colunas = await abrirChamada(p);
      var alvo = norm(p.componente || '');
      var aulas = colunas.filter(function (c) { return !alvo || norm(c.titulo).indexOf(alvo) === 0; });
      if (p.horarioId) aulas = colunas.filter(function (c) { return c.horarioId === String(p.horarioId); });
      if (!aulas.length) {
        throw falha('aula_nao_encontrada', 'Não há aula de ' + (p.componente || 'componente') + ' nessa data.',
          { aulasDoDia: colunas.map(function (c) { return c.titulo; }) });
      }
      var ids = aulas.map(function (a) { return a.horarioId; });
      var jaSalva = Array.prototype.some.call(document.querySelectorAll('#tableListaAlunos td.dadosAluno'), function (td) {
        return ids.indexOf(td.getAttribute('data-horarioid')) !== -1 && Number(td.getAttribute('data-frequenciaid') || 0) > 0;
      });
      if (jaSalva) throw falha('ja_existe', 'A chamada desse dia já está salva no SGE. Nada foi alterado.');

      var faltas = (p.faltas || []).map(String);
      var linhas = Array.prototype.slice.call(document.querySelectorAll('#tableListaAlunos tbody tr[data-alunoturmaid]'));
      var naTabela = linhas.map(function (tr) { return tr.getAttribute('data-alunoturmaid'); });
      var naoEncontrados = faltas.filter(function (id) { return naTabela.indexOf(id) === -1; });
      var marcadas = 0;
      linhas.forEach(function (tr) {
        var aluno = tr.getAttribute('data-alunoturmaid');
        var presente = faltas.indexOf(aluno) === -1;
        ids.forEach(function (h) {
          var cb = document.querySelector('#tableListaAlunos input.Presente_' + aluno + '_' + h);
          if (!cb || cb.disabled || cb.checked === presente) return;
          var rotulo = porId('chkPresente_' + aluno + '_' + h);
          if (rotulo) rotulo.click();                        // usa a troca do próprio SGE
          if (cb.checked !== presente) { cb.checked = presente; cb.dispatchEvent(new Event('change', { bubbles: true })); }
          if (!presente) marcadas++;
        });
      });
      if (naoEncontrados.length) {
        enviar({ requestId: p.requestId, status: 'parcial', naoEncontrados: naoEncontrados,
                 mensagem: naoEncontrados.length + ' aluno(s) da lista não estão na chamada do SGE. Confira antes de salvar.' });
        return;
      }
      if (p.salvar) {
        var btn = document.querySelector('#acoes button[onclick*="salveFrequencia"]') || porId('btn_salvar');
        if (!btn) throw falha('campo_ausente', 'Botão Salvar da chamada não encontrado.');
        var resposta = esperarResposta('SalvarFrequencia');
        btn.click();
        var d = await resposta;
        if (d.sucesso || d.success) {
          enviar({ requestId: p.requestId, status: 'salvo', mensagem: 'Chamada salva no SGE (' + faltas.length + ' falta(s)).' });
        } else {
          enviar({ requestId: p.requestId, status: 'nao_salvo', codigo: 'validacao',
                   mensagem: 'O SGE não aceitou: ' + String(d.message || d.mensagem || 'confira a tela do SGE.').replace(/<[^>]+>/g, ' ').trim() });
        }
        return;
      }
      enviar({ requestId: p.requestId, status: 'ok', mensagem: marcadas + ' falta(s) marcada(s). Confira e toque em Salvar.' });
    } catch (e) {
      enviar({ requestId: p && p.requestId, status: 'erro', codigo: e.codigo || 'excecao', mensagem: e.message, dados: e.extra });
    }
  }

  // ───────────── API: diagnóstico ─────────────

  /** Substitui o snippet do Console: devolve as opções dos selects da janela aberta. */
  function exportarOpcoes(requestId) {
    try {
      var form = porId('formAddConteudo');
      if (!visivel(form)) throw falha('janela_fechada', 'Abra a janela Adicionar Conteúdo Aplicado antes.');
      var campos = {};
      var c = camposDoForm();
      var lista = function (sel) { return opcoesValidas(sel).map(function (o) { return { value: o.value, texto: o.text.trim() }; }); };
      if (c.objetos) campos.objetos = lista(c.objetos);
      if (c.habilidades) campos.habilidades = lista(c.habilidades);
      if (campo('GradeEscolarId')) campos.GradeEscolarId = lista(campo('GradeEscolarId'));
      var grade = campo('GradeEscolarId');
      enviar({ requestId: requestId, status: 'ok', dados: { gradeEscolarId: grade ? grade.value : null, campos: campos } });
    } catch (e) {
      enviar({ requestId: requestId, status: 'erro', codigo: e.codigo || 'excecao', mensagem: e.message });
    }
  }

  /** Aulas pendentes do mapa, com o GradeEscolarId de cada componente. */
  function listarAulas(requestId) {
    var turma = porId('TurmaId');
    var sel = porId('TurmaContextoId');
    var chosen = document.querySelector('#s2id_TurmaContextoId .select2-chosen');
    var descricao = (sel && sel.selectedIndex >= 0 && sel.options[sel.selectedIndex])
      ? sel.options[sel.selectedIndex].text.trim()
      : (chosen ? chosen.textContent.trim() : null);
    if (!turma || !turma.value || !window.ConteudoEditar) {
      enviar({ requestId: requestId, status: 'erro', codigo: 'pagina_errada',
               mensagem: 'Abra Conteúdo Aplicado de uma turma no SGE (aba Mapa de Registros) e tente de novo.' });
      return;
    }
    enviar({
      requestId: requestId,
      status: 'ok',
      dados: { turmaId: turma.value, turmaDescricao: descricao, aulas: aulasDoMapa() }
    });
  }

  window.SgeAutomacao = {
    versao: VERSAO,
    preencherConteudo: function (p) { preencherConteudo(p); return 'iniciado'; },
    lancarFrequencia: function (p) { lancarFrequencia(p); return 'iniciado'; },
    listarAlunos: function (p) { listarAlunos(p); return 'iniciado'; },
    exportarOpcoes: function (id) { exportarOpcoes(id); return 'iniciado'; },
    listarAulas: function (id) { listarAulas(id); return 'iniciado'; }
  };
})();
