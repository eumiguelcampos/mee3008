/* Versão de uso real: telas, ajustes e estado do carro. Não há dado de exemplo: o que a central
   não informa aparece como "--". Nada é enviado ao carro. */
(function () {
  'use strict';
  const $ = s => document.querySelector(s), $$ = s => [...document.querySelectorAll(s)];

  const ICONES = {
    bt: '<path d="M7 7l10 10-5 4V3l5 4L7 17"/>',
    cfg: '<circle cx="12" cy="12" r="3.200"/><path d="M12 2v3M12 19v3M2 12h3M19 12h3M4.900 4.900L7 7M17 17l2.100 2.100M4.900 19.100L7 17M17 7l2.100-2.100"/><circle cx="12" cy="12" r="7"/>',
    apps: '<rect x="3" y="3" width="7" height="7" rx="1.500"/><rect x="14" y="3" width="7" height="7" rx="1.500"/><rect x="3" y="14" width="7" height="7" rx="1.500"/><rect x="14" y="14" width="7" height="7" rx="1.500"/>',
    seta: '<path d="M12 3l7 17-7-4-7 4z"/>',
    nota: '<path d="M9 18V5l11-2v13"/><circle cx="6.500" cy="18" r="2.500"/><circle cx="17.500" cy="16" r="2.500"/>',
    trip: '<path d="M5 21V5q0-2 2-2h5q2 0 2 2v16M3 21h13M7.500 6.500h4v4h-4zM14 10h2q1 0 1 1v6q0 2 1.500 2t1.500-2V8l-3-3"/>',
    carro: '<path d="M3 16v-4l2-5q1-2 3-2h8q2 0 3 2l2 5v4z"/><path d="M5 12h14M5 16v3M19 16v3"/><circle cx="7.500" cy="14" r=".6"/><circle cx="16.500" cy="14" r=".6"/>',
    pino: '<path d="M12 21s7-6.500 7-12a7 7 0 0 0-14 0c0 5.500 7 12 7 12z"/><circle cx="12" cy="9" r="2.500"/>',
    play: '<circle cx="12" cy="12" r="9"/><path d="M10 8.500l5.500 3.500-5.500 3.500z"/>',
    fone: '<path d="M6 3l3 5-2 2q2 5 7 7l2-2 5 3q-1 4-4 3C9 20 4 15 3 7q0-3 3-4z"/>',
    radio: '<rect x="3" y="9" width="18" height="11" rx="2"/><path d="M6 9l11-6"/><circle cx="8.500" cy="14.500" r="2.500"/><path d="M14 13h4M14 16h4"/>',
    camera: '<path d="M3 8h4l2-3h6l2 3h4v11H3z"/><circle cx="12" cy="13" r="3.500"/>',
    farol: '<path d="M11 5c-5 0-8 3.500-8 7s3 7 8 7z"/><path d="M14 8h7M14 12h7M14 16h7"/>',
    farolBaixo: '<path d="M11 5c-5 0-8 3.500-8 7s3 7 8 7z"/><path d="M14 8l7 2M14 12l7 2M14 16l7 2"/>',
    posicao: '<circle cx="8" cy="12" r="3"/><circle cx="16" cy="12" r="3"/><path d="M2 8l3 2M2 16l3-2M22 8l-3 2M22 16l-3-2"/>',
    porta: '<path d="M4 20V11l6-7h8v16z"/><path d="M7.500 11L11 7h4.500v4zM13 14h3"/>',
    freio: '<circle cx="12" cy="12" r="7"/><path d="M10 15.500v-7h2.500a2.200 2.200 0 0 1 0 4.400H10M3 5q-4 7 0 14M21 5q4 7 0 14"/>',
    motor: '<path d="M12 3v11M12 6h4M12 9h4"/><circle cx="12" cy="16" r="2.500"/><path d="M3 20q2-2 4.500 0t4.500 0 4.500 0 4.500 0"/>',
    ant: '<path d="M19 5L9 12l10 7zM6 5v14"/>', prox: '<path d="M5 5l10 7-10 7zM18 5v14"/>',
    toca: '<path d="M7 4l13 8-13 8z"/>', pausa: '<path d="M8 4v16M16 4v16"/>'
  };
  const svg = n => `<svg viewBox="0 0 24 24">${ICONES[n]}</svg>`;
  $$('[data-ico]').forEach(e => e.innerHTML = svg(e.dataset.ico));

  const estado = { farol: 'apagado', seta: null, alerta: false, freio: false, re: false, milha: false, mao: false, portas: {} };
  const dados = {};
  let unid = 'kml', vel = 0, emMovimento = false;
  const carro = { aplicar() {}, destacar() {} };      // js/fotos.js assume o desenho
  window.carro = carro;

  // ---------- navegação entre telas ----------
  function ir(nome) {
    $$('.secao').forEach(s => s.classList.toggle('ativa', s.id === 's-' + nome));
    $$('#dock button').forEach(b => b.classList.toggle('on', b.dataset.ir === nome));
    document.dispatchEvent(new CustomEvent('tela', { detail: nome }));
  }
  let tToast;
  function toast(msg) {
    const t = $('#toast'); t.textContent = msg; t.classList.add('on');
    clearTimeout(tToast); tToast = setTimeout(() => t.classList.remove('on'), 2600);
  }
  // os botões que abrem outro app (navegação e telefone) são tratados em js/apps.js
  $$('[data-ir]').forEach(b => b.addEventListener('click', () => {
    const destino = b.dataset.ir;
    if (!$('#s-' + destino)) return;
    ir($('.secao.ativa').id === 's-' + destino ? 'inicio' : destino);
  }));
  $('#hora').addEventListener('click', () => ir('inicio'));

  // ---------- dados do carro ----------
  const num = (v, casas) => v == null ? '--' : v.toLocaleString('pt-BR', { minimumFractionDigits: casas, maximumFractionDigits: casas });
  function pintarDados() {
    const consumo = v => !v ? '--' : num(unid === 'kml' ? 100 / v : v, 1);     // o carro informa em l/100 km
    const txt = {
      tripA: num(dados.tripA, 1), tripB: num(dados.tripB, 1), consumo: consumo(dados.consumoA), consumoB: consumo(dados.consumoB),
      velA: num(dados.velA, 0), velB: num(dados.velB, 0), autonomia: num(dados.autonomia, 0), odometro: num(dados.odometro, 0)
    };
    $$('[data-v]').forEach(e => {
      const k = e.dataset.v;
      e.textContent = k === 'unid' ? (unid === 'kml' ? 'km/l' : 'l/100 km') : txt[k];
    });
    $('#temp').textContent = (dados.temp == null ? '--' : dados.temp) + '°C';
  }

  const NOMES = { portaDE: 'Porta diant. esquerda', portaDD: 'Porta diant. direita', portaTE: 'Porta tras. esquerda', portaTD: 'Porta tras. direita' };
  function pintarEstado(conectado) {
    carro.aplicar(estado);
    const luzes = [];
    const luz = (ico, cor) => luzes.push(`<span class="${cor}">${svg(ico)}</span>`);
    if (estado.farol !== 'apagado') luz('farol', 'verde');
    $('#luzes-painel').innerHTML = luzes.join('');

    const abertas = Object.keys(NOMES).filter(k => estado.portas[k]);
    const aviso = abertas.length === 1 ? NOMES[abertas[0]] + ' aberta' : abertas.length ? abertas.length + ' portas abertas' : '';
    $('#aviso').textContent = aviso;
    $('#aviso').classList.toggle('on', !!aviso);

    const item = (id, texto, alerta) => {
      $(id + ' b').textContent = conectado ? texto : '--';
      $(id).classList.toggle('alerta', !!(conectado && alerta));
    };
    item('#i-farol', estado.farol === 'apagado' ? 'Desligados' : 'Ligados');
    item('#i-portas', abertas.length ? abertas.length + (abertas.length > 1 ? ' abertas' : ' aberta') : 'Fechadas', abertas.length);
    item('#i-temp', dados.temp == null ? '--' : dados.temp + ' °C');
    item('#i-vel', vel + ' km/h');
    $('#can-estado').textContent = conectado ? 'Lendo os dados do carro (somente leitura)' : 'Esperando os dados do carro';
  }

  // ---------- tema ----------
  let temaEscolhido = 'noite';
  function tema(v) {
    temaEscolhido = v || temaEscolhido;
    $('#tela').dataset.tema = temaEscolhido === 'auto' ? (estado.farol === 'apagado' ? 'dia' : 'noite') : temaEscolhido;
  }

  function velocidade(v) {
    vel = Math.max(0, Math.round(v));
    if (vel > 0 !== emMovimento) {
      emMovimento = vel > 0;
      $('#tela').classList.toggle('andando', emMovimento);
      document.dispatchEvent(new CustomEvent('movimento', { detail: emMovimento }));
    }
    document.dispatchEvent(new CustomEvent('velocidade', { detail: vel }));
  }

  function real(d) {
    const t = d.trip || {};
    Object.assign(dados, {
      tripA: t.tripA, tripB: t.tripB, consumoA: t.consumoA, consumoB: t.consumoB, velA: t.velA, velB: t.velB,
      autonomia: t.autonomia, odometro: d.odometro, temp: d.temp
    });
    estado.farol = d.farois || d.iluminacao ? 'baixo' : 'apagado';
    estado.portas = Object.assign({}, d.portas);
    velocidade(d.vel || 0);
    tema();
    pintarDados(); pintarEstado(!!d.conectado);
  }

  // ---------- ajustes salvos ----------
  const CHAVE = 'mee3008';
  let salvo = {};
  try { salvo = JSON.parse(localStorage.getItem(CHAVE)) || {}; } catch (e) { /* sem armazenamento */ }
  const guardar = (k, v) => { salvo[k] = v; try { localStorage.setItem(CHAVE, JSON.stringify(salvo)); } catch (e) { /* sem armazenamento */ } };
  function escolher(op, v) {
    $$(`[data-op="${op}"] button`).forEach(x => x.classList.toggle('on', x.dataset.val === v));
    if (op === 'tema') tema(v);
    if (op === 'unid') { unid = v; pintarDados(); }
    if (op === 'acab') $('#tela').dataset.acabamento = v;
    if (op === 'cor') { $('#tela').dataset.cor = v; document.dispatchEvent(new Event('cor')); }
  }
  $$('[data-op] button').forEach(b => b.addEventListener('click', () => {
    const op = b.parentElement.dataset.op;
    escolher(op, b.dataset.val); guardar(op, b.dataset.val);
  }));
  const brilho = v => $('#tela').style.filter = +v === 100 ? '' : `brightness(${v / 100})`;     // filtro custa caro: só quando muda
  document.addEventListener('contextmenu', e => e.preventDefault());
  document.addEventListener('dragstart', e => e.preventDefault());
  $('#brilho').addEventListener('input', e => { brilho(e.target.value); guardar('brilho', e.target.value); });
  ['tema', 'unid', 'acab', 'cor'].forEach(op => { if (salvo[op]) escolher(op, salvo[op]); });
  if (salvo.brilho) { $('#brilho').value = salvo.brilho; brilho(salvo.brilho); }

  // atalhos da barra de baixo (até 5)
  const TODOS = ['apps', 'nav', 'musica', 'trip', 'carro', 'fone'];
  const ROTULOS = { apps: 'Apps', nav: 'Navegação', musica: 'Música', trip: 'Trip/Consumo', carro: 'Carro', fone: 'Telefone' };
  const dock = Array.isArray(salvo.dock) && salvo.dock.length ? salvo.dock : TODOS.slice();
  if (!salvo.foneNaBarra) { if (dock.indexOf('fone') < 0) dock.push('fone'); guardar('foneNaBarra', 1); guardar('dock', dock); }
  const folha = document.createElement('div');
  folha.className = 'folha';
  folha.innerHTML = '<div class="painel"><div class="cab"><h2>ATALHOS (até 6)</h2><button data-fechar>Fechar</button></div><div class="opcoes"></div></div>';
  $('main').appendChild(folha);
  folha.addEventListener('click', e => { if (e.target === folha || e.target.closest('[data-fechar]')) folha.classList.remove('on'); });
  function aplicarDock() {
    TODOS.forEach(id => $(`#dock [data-ir="${id}"]`).hidden = dock.indexOf(id) < 0);
    [...folha.querySelectorAll('[data-item]')].forEach(b => b.classList.toggle('on', dock.indexOf(b.dataset.item) >= 0));
  }
  TODOS.forEach(id => {
    const b = document.createElement('button');
    b.textContent = ROTULOS[id]; b.dataset.item = id;
    b.onclick = () => {
      const i = dock.indexOf(id);
      if (i >= 0) { if (dock.length === 1) return toast('Deixe pelo menos um atalho'); dock.splice(i, 1); }
      else { if (dock.length >= 6) return toast('Tire um atalho antes de pôr outro'); dock.push(id); }
      dock.sort((a, c) => TODOS.indexOf(a) - TODOS.indexOf(c));
      guardar('dock', dock); aplicarDock();
    };
    folha.querySelector('.opcoes').appendChild(b);
  });
  $('[data-dock]').addEventListener('click', e => { e.preventDefault(); folha.classList.add('on'); });
  aplicarDock();

  // ---------- WebView 80: sem "gap" em flexbox ----------
  function temGapFlex() {
    const d = document.createElement('div');
    d.style.cssText = 'display:flex;flex-direction:column;row-gap:1px;position:absolute';
    d.append(document.createElement('div'), document.createElement('div'));
    document.body.appendChild(d);
    const ok = d.scrollHeight === 1;
    d.remove();
    return ok;
  }
  function imitarGap() {
    $$('body *').forEach(el => {
      const cs = getComputedStyle(el);
      let flex = cs.display === 'flex';
      if (!flex && el.matches('.secao')) flex = /^(s-trip|s-musica|s-carro|s-apps)$/.test(el.id);
      if (!flex) return;
      const col = cs.flexDirection.indexOf('column') === 0;
      const g = parseFloat(col ? cs.rowGap : cs.columnGap) || 0;
      if (!g) return;
      el.style.columnGap = el.style.rowGap = '0px';
      [...el.children].slice(1).forEach(f => { if (col) f.style.marginTop = g + 'px'; else f.style.marginLeft = g + 'px'; });
    });
  }
  addEventListener('load', () => { if (!temGapFlex()) imitarGap(); });

  // ---------- tamanho: 1024 de largura lógica, altura conforme a tela ----------
  // "margem" é para tela que corta as bordas: encolhe tudo por igual nos quatro lados
  function encaixar() {
    const m = +salvo.margem || 0, my = Math.round(m * innerHeight / innerWidth);
    const w = innerWidth - 2 * m, h = innerHeight - 2 * my, zoom = w / 1024, tela = $('#tela'), palco = $('#palco');
    tela.style.height = h / zoom + 'px';
    tela.style.transform = `scale(${zoom})`;
    palco.style.width = w + 'px';
    palco.style.height = h + 'px';
    palco.style.left = m + 'px';
    palco.style.top = my + 'px';
  }
  if (salvo.margem) $('#margem').value = salvo.margem;
  $('#margem').addEventListener('change', e => { guardar('margem', e.target.value); encaixar(); });
  addEventListener('resize', encaixar);
  document.addEventListener('visibilitychange', encaixar);
  [300, 1200, 3000].forEach(ms => setTimeout(encaixar, ms));

  const relogio = () => $('#hora').textContent = new Date().toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
  relogio(); setInterval(relogio, 10000);

  window.app = { ir, toast, svg, estado, carro, real, velocidade, andando: () => emMovimento, vel: () => vel };
  pintarDados(); pintarEstado(false);
  encaixar();
})();
