/* Ponte com a central (window.MeeAparelho): dados do carro, trip, música e ajustes. */
(function () {
  'use strict';
  const nativo = window.MeeAparelho;
  const $ = s => document.querySelector(s), $$ = s => [...document.querySelectorAll(s)], app = window.app;

  // download da versão nova: o Android chama isto com a porcentagem (-1 fecha)
  const barra = $('#baixando');
  window.baixando = (pct, texto) => {
    barra.hidden = pct < 0;
    barra.querySelector('b').textContent = texto;
    barra.querySelector('i').style.width = Math.max(0, pct) + '%';
  };
  if (!nativo) return;

  $$('.atualizar').forEach(b => b.addEventListener('click', () => {
    if (!nativo.atualizarTrip()) app.toast('Ligue a leitura da trip em Ajustes → Carro');
  }));
  let fonte = 'gps';
  try { fonte = localStorage.getItem('mee3008.velocidade') || 'gps'; } catch (e) { /* sem armazenamento */ }
  $('.carro-cfg').addEventListener('click', e => {
    const b = e.target.closest('button');
    if (!b) return;
    e.preventDefault();
    if (b.hasAttribute('data-diag-enviar')) { enviarDiagnostico(); app.toast('Diagnóstico enviado'); return; }
    if (b.dataset.fonte) {
      fonte = b.dataset.fonte;
      try { localStorage.setItem('mee3008.velocidade', fonte); } catch (err) { /* sem armazenamento */ }
      ultimo = '';
    }
    else if (b.dataset.home) nativo.home(b.dataset.home === '1');
    else if (b.dataset.botao) nativo.botao(b.dataset.botao === '1');
    else if (!nativo.ajuste(b.dataset.ajuste)) app.toast('Esta central não abre essa tela');
    ler();
  });
  $$('#s-musica [data-pacote]').forEach(b => b.addEventListener('click', () => {
    if (!nativo.abrir(b.dataset.pacote)) app.toast('Este app não está instalado');
  }));
  $('#m-permitir').addEventListener('click', () => { if (!nativo.ajuste('musica')) app.toast('Esta central não abre essa tela'); });
  $$('[data-mus]').forEach(b => b.addEventListener('click', () => { nativo.musicaComando(b.dataset.mus); setTimeout(ler, 300); }));

  const tempo = ms => { const s = Math.floor(ms / 1000); return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0'); };
  let escolhendo = false, atual = {};
  function mostrarFontes() {
    const tem = !!atual.titulo, lista = !tem || escolhendo;
    $('#s-musica .tocando').hidden = lista;
    $('#s-musica .vazio').hidden = !lista;
    $('#s-musica .vazio h2').textContent = tem ? 'FONTES' : 'NADA TOCANDO';
    $('#m-voltar').hidden = !tem;
  }
  $('#m-fontes').addEventListener('click', () => { escolhendo = true; mostrarFontes(); });
  $('#m-voltar').addEventListener('click', () => { escolhendo = false; mostrarFontes(); });
  document.addEventListener('tela', () => { escolhendo = false; mostrarFontes(); });
  $$('#s-musica [data-pacote]').forEach(b => b.addEventListener('click', () => { escolhendo = false; mostrarFontes(); }));
  const enviarDiagnostico = () => {
    const reservada = $('#s-fone.ativa, #s-nav.ativa, #s-msg.ativa, #s-arq.ativa') || !$('#chamando').hidden;
    nativo.medidas('tela=' + innerWidth + 'x' + innerHeight + ' agente=' + navigator.userAgent + (reservada ? ' semfoto' : ''));
  };

  // ---------- telefone ----------
  const telefone = () => { if (!nativo.abrir('com.nwd.android.phone')) app.toast('Telefone não está instalado'); };
  $('#f-abrir').addEventListener('click', telefone);
  $('#chamando').addEventListener('click', telefone);
  let guardando = false;
  $('#f-guardar').addEventListener('click', () => { nativo.recentes(!guardando); ler(); });
  function fone(d) {
    const c = d.chamada, quem = c ? c.nome || c.numero || 'Número desconhecido' : '';
    $('#f-atual small').textContent = c ? (c.saindo ? 'LIGANDO PARA' : 'LIGAÇÃO DE') : 'TELEFONE';
    $('#f-atual b').textContent = c ? quem : 'Nenhuma ligação';
    $('#f-atual i').textContent = c && c.nome ? c.numero || '' : '';
    $('#chamando').hidden = !c;
    $('#chamando').textContent = c ? (c.saindo ? 'Ligando para ' : 'Ligação: ') + quem : '';
    guardando = !!d.guardarRecentes;
    $('#f-guardar').textContent = guardando ? 'Apagar e parar de guardar' : 'Guardar chamadas recentes';
    const lista = $('#f-recentes');
    lista.textContent = '';
    (d.recentes || []).forEach(r => {
      const linha = document.createElement('div');
      linha.textContent = (r.nome || r.numero) + ' · ' + new Date(r.quando).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
      lista.appendChild(linha);
    });
  }
  if (nativo.temPc && nativo.temPc()) setTimeout(enviarDiagnostico, 45000);
  else { const b = $('[data-diag-enviar]'); if (b) b.closest('label').style.display = 'none'; }

  function musica(m) {
    atual = m;
    const tem = !!m.titulo;
    mostrarFontes();
    $$('#s-musica .grande-capa, #mini .capa').forEach(e => {
      e.style.backgroundImage = m.capa ? `url(${m.capa})` : '';
      e.style.backgroundSize = m.capa ? 'cover' : '';
      e.style.backgroundPosition = 'center';
    });
    $('#m-permitir').hidden = !!m.permitido;
    $('#mini').hidden = !(tem && m.tocando);
    $$('[data-mus=play]').forEach(b => b.innerHTML = app.svg(m.tocando ? 'pausa' : 'toca'));
    if (!tem) return;
    $('#m-fonte').textContent = m.fonte || '';
    $('#m-titulo').textContent = $('#mini b').textContent = m.titulo;
    $('#m-artista').textContent = $('#mini small').textContent = m.artista || '';
    $('.progresso').style.visibility = m.duracao > 0 ? '' : 'hidden';
    $('#m-barra').classList.add('sem-busca');
    $('#m-barra i').style.width = m.duracao > 0 ? Math.min(100, m.posicao / m.duracao * 100) + '%' : '0';
    $('#m-pos').textContent = tempo(m.posicao || 0);
    $('#m-dur').textContent = tempo(m.duracao || 0);
  }

  const marcar = (seletor, ligado, sim, nao) => {
    const b = $(seletor);
    b.textContent = ligado ? sim : nao;
    b.classList.toggle('on', !!ligado);
  };
  let ultimo = '', ultimaMusica = '';
  function ler() {
    let d, m;
    try { d = JSON.parse(nativo.carro()); m = JSON.parse(nativo.musica()); } catch (e) { return; }
    $$('[data-fonte]').forEach(b => b.classList.toggle('on', b.dataset.fonte === fonte));
    $$('[data-home]').forEach(b => b.classList.toggle('on', (b.dataset.home === '1') === (d.home !== false)));
    $$('[data-botao]').forEach(b => b.classList.toggle('on', (b.dataset.botao === '1') === !!d.botao));
    marcar('[data-ajuste=leitura]', d.leitura, 'Ligada', 'Desligada');
    marcar('[data-ajuste=sobrepor]', d.sobrepor, 'Permitido', 'Permitir');
    marcar('[data-ajuste=musica]', m.permitido, 'Permitido', 'Permitir');

    let agora = JSON.stringify(m);
    if (agora !== ultimaMusica) { ultimaMusica = agora; musica(m); }
    agora = JSON.stringify(d);
    if (agora === ultimo && fonte !== 'gps') return;
    ultimo = agora;
    const t = d.trip || {};
    $('#trip-lida').textContent = t.quando ? 'Lido do computador de bordo às ' + new Date(t.quando).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' })
      : 'Trip ainda não lida. Toque em Atualizar.';
    if (fonte === 'gps' && nativo.gps) {
      d.vel = 0;
      try { const g = JSON.parse(nativo.gps()); if (!g.erro && g.idade < 5 && g.vel > 3) d.vel = g.vel; } catch (e) { /* sem GPS */ }
    }
    app.real(d);
    fone(d);
  }
  ler(); setInterval(ler, 500);
})();
