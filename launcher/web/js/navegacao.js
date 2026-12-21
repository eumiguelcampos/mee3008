/* Navegação própria: mapa OpenFreeMap (MapLibre), busca Nominatim, rota Valhalla. Precisa de internet e GPS.
   Os servidores são públicos e gratuitos, com limite de uso: por isso a busca só sai ao tocar em Buscar. */
(function () {
  'use strict';
  const app = window.app, $ = s => document.querySelector(s);
  const BUSCA = 'https://nominatim.openstreetmap.org/search', ROTAS = 'https://valhalla1.openstreetmap.de/route';
  const secao = $('#s-nav'), lista = $('#n-lista'), aviso = t => $('#n-aviso').textContent = t || '';
  let mapa, seta, eu = null, rota = null, seguindo = true, carregando = false, erroGps = '';

  // ---------- mapa ----------
  const rua = (id, classes, cor, fina, larga, minimo) => ({ id, type: 'line', source: 'osm', 'source-layer': 'transportation', minzoom: minimo || 0,
    filter: ['match', ['get', 'class'], classes, true, false], layout: { 'line-cap': 'round', 'line-join': 'round' },
    paint: { 'line-color': cor, 'line-width': ['interpolate', ['linear'], ['zoom'], 12, fina, 17, larga] } });
  const linha = c => ({ type: 'Feature', properties: {}, geometry: { type: 'LineString', coordinates: c } });
  const corDestaque = () => getComputedStyle($('#tela')).getPropertyValue('--cor').trim() || '#ff5a2a';
  const estilo = () => ({ version: 8, glyphs: 'https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf',
    sources: { osm: { type: 'vector', url: 'https://tiles.openfreemap.org/planet' }, rota: { type: 'geojson', data: linha(rota ? rota.pontos : []) } },
    layers: [
      { id: 'fundo', type: 'background', paint: { 'background-color': '#17191d' } },
      { id: 'agua', type: 'fill', source: 'osm', 'source-layer': 'water', paint: { 'fill-color': '#1d2c38' } },
      rua('locais', ['minor', 'service'], '#353a42', 1, 10, 12), rua('medias', ['secondary', 'tertiary'], '#474d57', 1.5, 14),
      rua('principais', ['motorway', 'trunk', 'primary'], '#5a606b', 2.5, 19),
      { id: 'rota', type: 'line', source: 'rota', layout: { 'line-cap': 'round', 'line-join': 'round' }, paint: { 'line-color': corDestaque(), 'line-width': 11 } },
      { id: 'nomes', type: 'symbol', source: 'osm', 'source-layer': 'transportation_name', minzoom: 13,
        layout: { 'symbol-placement': 'line', 'symbol-spacing': 500, 'text-field': ['get', 'name'], 'text-font': ['Noto Sans Regular'], 'text-size': 14 },
        paint: { 'text-color': '#c2c7cf', 'text-halo-color': '#17191d', 'text-halo-width': 1.5 } }
    ] });

  function carregar() {          // a biblioteca vai dentro do app; ruas, busca e rotas continuam pela internet
    if (mapa || carregando) return;
    carregando = true;
    aviso('Carregando o mapa…');
    const css = document.createElement('link'); css.rel = 'stylesheet'; css.href = 'lib/maplibre-gl.css';
    const js = document.createElement('script'); js.src = 'lib/maplibre-gl.js';
    js.onload = criar;
    js.onerror = () => { carregando = false; js.remove(); css.remove(); aviso('O mapa não carregou'); };
    document.head.append(css, js);
  }
  function criar() {
    try {
      mapa = new maplibregl.Map({ container: 'n-mapa', style: estilo(), center: eu ? [eu.lon, eu.lat] : [-43.2, -22.9],
        zoom: eu ? 16 : 10, pitch: 45, attributionControl: false });
    } catch (e) { carregando = false; aviso('O mapa não abriu nesta central: ' + e.message); return; }
    mapa.addControl(new maplibregl.AttributionControl({ compact: true }));
    const el = document.createElement('div');
    el.innerHTML = '<svg viewBox="0 0 40 44" width="40" height="44"><path d="M20 2l18 40-18-9-18 9z" fill="#fff" stroke="#000" stroke-width="2"/></svg>';
    seta = new maplibregl.Marker({ element: el, rotationAlignment: 'map' }).setLngLat(mapa.getCenter()).addTo(mapa);
    mapa.on('load', () => { aviso(erroGps); acompanhar(); });
    let testado = false;
    mapa.on('error', () => {          // ruas que não chegam: diz na tela e manda o erro de rede ao computador
      if (mapa.areTilesLoaded()) return;
      aviso('As ruas não carregaram. Confira a internet da central.');
      if (!testado && window.MeeAparelho && window.MeeAparelho.testarRede) { testado = true; window.MeeAparelho.testarRede(); }
    });
    mapa.on('dragstart', () => { seguindo = false; $('#n-centro').hidden = false; });
  }
  function acompanhar() {
    if (!mapa || !eu) return;
    seta.setLngLat([eu.lon, eu.lat]).setRotation(eu.rumo || 0);
    if (!seguindo) return;
    mapa.easeTo({ center: [eu.lon, eu.lat], bearing: eu.rumo === undefined ? mapa.getBearing() : eu.rumo,
      zoom: Math.max(mapa.getZoom(), 16), offset: [0, 90], duration: 900, easing: t => t });
  }
  $('#n-centro').onclick = () => { seguindo = true; $('#n-centro').hidden = true; acompanhar(); };

  // ---------- distâncias ----------
  const metros = (a, b) => {
    const k = Math.PI / 180, x = (b[0] - a[0]) * k * Math.cos((a[1] + b[1]) / 2 * k), y = (b[1] - a[1]) * k;
    return Math.sqrt(x * x + y * y) * 6371000;
  };
  function noTrecho(p, a, b) {          // distância de p ao trecho a-b e quanto do trecho já passou (0 a 1)
    const k = Math.cos(p[1] * Math.PI / 180), ax = (a[0] - p[0]) * k, ay = a[1] - p[1], dx = (b[0] - a[0]) * k, dy = b[1] - a[1];
    const t = Math.max(0, Math.min(1, -(ax * dx + ay * dy) / (dx * dx + dy * dy || 1)));
    return { d: Math.hypot(ax + t * dx, ay + t * dy) * 111195, t };
  }
  const dist = m => m < 950 ? Math.max(10, Math.round(m / 10) * 10) + ' m' : (m / 1000).toLocaleString('pt-BR', { maximumFractionDigits: 1 }) + ' km';

  // ---------- busca ----------
  $('#n-busca').addEventListener('submit', async e => {
    e.preventDefault();
    const texto = $('#n-destino').value.trim();
    $('#n-destino').blur();
    if (!texto) return mostrarRecentes();
    aviso('Buscando…');
    const perto = eu ? `&viewbox=${eu.lon - .6},${eu.lat + .6},${eu.lon + .6},${eu.lat - .6}` : '';
    try {
      const r = await fetch(`${BUSCA}?format=jsonv2&limit=6&countrycodes=br&accept-language=pt-BR&q=${encodeURIComponent(texto)}${perto}`);
      const achados = (await r.json()).map(x => ({ nome: x.display_name.split(',').slice(0, 4).join(','), lat: +x.lat, lon: +x.lon }));
      aviso(achados.length ? erroGps : 'Nada encontrado. Tente rua e cidade.');
      mostrar(achados);
    } catch (err) { aviso('Sem internet para buscar'); }
  });
  const recentes = () => { try { return JSON.parse(localStorage.getItem('mee3008.destinos')) || []; } catch (e) { return []; } };
  function mostrar(itens) {
    lista.innerHTML = '';
    itens.forEach(d => {
      const b = document.createElement('button');
      b.type = 'button';
      b.textContent = d.nome + (eu ? ' · ' + dist(metros([eu.lon, eu.lat], [d.lon, d.lat])) : '');
      b.onclick = () => { lista.hidden = true; tracar(d); };
      lista.appendChild(b);
    });
    lista.hidden = !itens.length;
  }
  const mostrarRecentes = () => mostrar(recentes());
  $('#n-destino').addEventListener('focus', () => { if (!$('#n-destino').value) mostrarRecentes(); });

  // ---------- rota ----------
  function decodificar(s) {            // polyline com 6 casas (Valhalla)
    const pontos = []; let i = 0, lat = 0, lon = 0;
    const num = () => { let r = 0, d = 0, b; do { b = s.charCodeAt(i++) - 63; r |= (b & 31) << d; d += 5; } while (b >= 32); return r & 1 ? ~(r >> 1) : r >> 1; };
    while (i < s.length) { lat += num(); lon += num(); pontos.push([lon / 1e6, lat / 1e6]); }
    return pontos;
  }
  async function tracar(destino) {
    if (!eu) return aviso('Esperando o GPS para saber de onde sair');
    aviso('Calculando a rota…');
    const de = { lat: eu.lat, lon: eu.lon };
    if (eu.rumo !== undefined && eu.vel > 8) de.heading = Math.round(eu.rumo);
    const pedido = { locations: [de, { lat: destino.lat, lon: destino.lon }], costing: 'auto', directions_options: { language: 'pt-BR', units: 'kilometers' } };
    try {
      const r = await (await fetch(ROTAS + '?json=' + encodeURIComponent(JSON.stringify(pedido)))).json();
      if (!r.trip) return aviso('Não achei caminho até lá');
      const perna = r.trip.legs[0], pontos = decodificar(perna.shape);
      const acumulado = [0];
      for (let i = 1; i < pontos.length; i++) acumulado.push(acumulado[i - 1] + metros(pontos[i - 1], pontos[i]));
      rota = { destino, pontos, acumulado, manobras: perna.maneuvers, tempo: r.trip.summary.time, i: 0, fora: 0, calculada: Date.now() };
      try { localStorage.setItem('mee3008.destinos', JSON.stringify([destino, ...recentes().filter(d => d.nome !== destino.nome)].slice(0, 5))); } catch (e) { /* sem armazenamento */ }
      if (mapa && mapa.getSource('rota')) mapa.getSource('rota').setData(linha(pontos));
      seguindo = true; $('#n-centro').hidden = true; $('#n-busca').hidden = true;
      aviso(''); guiar(); acompanhar();
    } catch (err) { aviso('Sem resposta do servidor de rotas'); }
  }
  function encerrar(msg) {
    rota = null;
    if (mapa && mapa.getSource('rota')) mapa.getSource('rota').setData(linha([]));
    $('#n-manobra').hidden = $('#n-ficha').hidden = true;
    $('#n-busca').hidden = false; $('#n-destino').value = '';
    aviso(msg || erroGps);
  }
  $('#n-parar').onclick = () => encerrar();

  // direção da seta pelo tipo de manobra do Valhalla
  const GIRO = { 9: 45, 10: 90, 11: 135, 12: 180, 13: 180, 14: -135, 15: -90, 16: -45, 18: 45, 19: -45, 20: 45, 21: -45, 23: 30, 24: -30 };
  const desenho = tipo => tipo === 26 || tipo === 27
    ? '<svg viewBox="0 0 24 24"><circle cx="12" cy="11" r="5"/><path d="M12 16v6M16 8l4-4M20 9V4h-5"/></svg>'
    : `<svg viewBox="0 0 24 24" style="transform:rotate(${GIRO[tipo] || 0}deg)"><path d="M12 21V4M5 11l7-7 7 7"/></svg>`;

  function guiar() {
    if (!rota || !eu) return;
    const p = [eu.lon, eu.lat], P = rota.pontos, procurar = (de, ate) => {
      let melhor = { d: 1e9, i: de, t: 0 };
      for (let i = Math.max(0, de); i < Math.min(P.length - 1, ate); i++) { const x = noTrecho(p, P[i], P[i + 1]); if (x.d < melhor.d) melhor = { d: x.d, i, t: x.t }; }
      return melhor;
    };
    let aqui = procurar(rota.i - 3, rota.i + 40);
    if (aqui.d > 60) aqui = procurar(0, P.length);
    rota.i = aqui.i;
    const feito = rota.acumulado[aqui.i] + aqui.t * (rota.acumulado[aqui.i + 1] - rota.acumulado[aqui.i] || 0);
    const total = rota.acumulado[P.length - 1], falta = total - feito;
    if (falta < 35) return encerrar('Você chegou');
    rota.fora = aqui.d > 60 ? rota.fora + 1 : 0;
    if (rota.fora >= 4 && Date.now() - rota.calculada > 15000) { rota.fora = 0; rota.calculada = Date.now(); return tracar(rota.destino); }
    const prox = rota.manobras.find(m => m.begin_shape_index > aqui.i) || rota.manobras[rota.manobras.length - 1];
    const ate = Math.max(0, rota.acumulado[prox.begin_shape_index] - feito);
    const caixa = $('#n-manobra'), span = caixa.querySelector('span'), chave = String(prox.type);
    if (span.dataset.tipo !== chave) { span.dataset.tipo = chave; span.innerHTML = desenho(prox.type); }
    caixa.querySelector('b').textContent = dist(ate);
    caixa.querySelector('small').textContent = prox.instruction;
    const resta = rota.tempo * falta / total, chega = new Date(Date.now() + resta * 1000);
    $('#n-ficha b').textContent = chega.toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
    $('#n-ficha small').textContent = Math.max(1, Math.round(resta / 60)) + ' min · ' + dist(falta);
    caixa.hidden = $('#n-ficha').hidden = false;
  }

  // ---------- posição ----------
  const ERROS = { permissao: 'Permita a localização para navegar', semsinal: 'Procurando o sinal do GPS…' };
  setInterval(() => {
    const nativo = window.MeeAparelho;
    if (!nativo || !nativo.gps || (!rota && !secao.classList.contains('ativa'))) return;
    let g; try { g = JSON.parse(nativo.gps()); } catch (e) { return; }
    const antes = erroGps;
    erroGps = g.erro ? ERROS[g.erro] || 'Sem GPS' : g.idade > 15 ? 'Sinal do GPS perdido' : '';
    if (erroGps !== antes) aviso(erroGps);
    if (g.erro) return;
    const primeira = !eu;
    if (g.rumo === undefined || g.vel < 4) g.rumo = eu ? eu.rumo : undefined;     // parado, o rumo do GPS gira à toa
    eu = g;
    if (primeira && mapa) mapa.jumpTo({ center: [g.lon, g.lat], zoom: 16 });
    acompanhar(); guiar();
  }, 1000);
  document.addEventListener('cor', () => { if (mapa && mapa.getLayer('rota')) mapa.setPaintProperty('rota', 'line-color', corDestaque()); });

  // ---------- modo do mapa: o nosso, ou a leitura das instruções do Google Maps ----------
  let modo = 'mee';
  try { modo = localStorage.getItem('mee3008.modoNav') || 'mee'; } catch (e) { /* sem armazenamento */ }
  const espelho = $('#n-espelho');
  function aplicarModo() {
    secao.classList.toggle('lendo', modo === 'maps');
    espelho.hidden = modo !== 'maps';
    document.querySelectorAll('[data-modo]').forEach(b => b.classList.toggle('on', b.dataset.modo === modo));
    if (modo === 'mee' && secao.classList.contains('ativa')) { carregar(); if (mapa) setTimeout(() => mapa.resize(), 50); }
  }
  document.querySelectorAll('[data-modo]').forEach(b => b.addEventListener('click', () => {
    modo = b.dataset.modo;
    try { localStorage.setItem('mee3008.modoNav', modo); } catch (e) { /* sem armazenamento */ }
    lista.hidden = true;
    aplicarModo();
  }));
  $('#n-abrir-maps').onclick = () => { if (!window.MeeAparelho || !window.MeeAparelho.abrir('com.google.android.apps.maps')) app.toast('Google Maps não está instalado'); };
  $('#n-permitir').onclick = () => { if (!window.MeeAparelho.ajuste('musica')) app.toast('Esta central não abre essa tela'); };
  setInterval(() => {
    const nativo = window.MeeAparelho;
    if (modo !== 'maps' || !secao.classList.contains('ativa') || !nativo || !nativo.maps) return;
    let m; try { m = JSON.parse(nativo.maps()); } catch (e) { return; }
    const img = espelho.querySelector('img');
    img.hidden = !m.seta;
    if (m.seta && img.getAttribute('src') !== m.seta) img.src = m.seta;
    espelho.querySelector('b').textContent = m.titulo || '';
    espelho.querySelector('h2').textContent = m.titulo ? m.texto || '' : m.permitido ? 'Sem rota no Maps' : 'Falta permitir a leitura';
    espelho.querySelector('small').textContent = m.titulo ? m.resumo || '' : m.permitido ? 'Abra o Maps, inicie a rota e volte aqui' : '';
    $('#n-permitir').hidden = !!m.permitido;
  }, 700);

  document.addEventListener('tela', e => {
    if (e.detail !== 'nav') { lista.hidden = true; return; }
    aplicarModo();
  });
  aplicarModo();
})();
