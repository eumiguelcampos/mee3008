/* Navegação própria: mapa OpenFreeMap (MapLibre), busca Nominatim, rota Valhalla. Precisa de internet e GPS.
   Os servidores são públicos e gratuitos, com limite de uso: por isso a busca só sai ao tocar em Buscar. */
(function () {
  'use strict';
  const app = window.app, $ = s => document.querySelector(s);
  const BUSCA = 'https://nominatim.openstreetmap.org/search', ROTAS = 'https://valhalla1.openstreetmap.de/route';
  const secao = $('#s-nav'), aviso = t => $('#n-aviso').textContent = t || '';
  let mapa, seta, eu = null, rota = null, seguindo = true, carregando = false, erroGps = '';
  let destino = null, opcoes = [], sel = 0, parada = null, achados = null, salvandoEm = null, renomear = null, ajustando = false;

  // ---------- mapa ----------
  const rua = (id, classes, cor, fina, larga, minimo) => ({ id, type: 'line', source: 'osm', 'source-layer': 'transportation', minzoom: minimo || 0,
    filter: ['match', ['get', 'class'], classes, true, false], layout: { 'line-cap': 'round', 'line-join': 'round' },
    paint: { 'line-color': cor, 'line-width': ['interpolate', ['linear'], ['zoom'], 12, fina, 17, larga] } });
  const linha = c => ({ type: 'Feature', properties: {}, geometry: { type: 'LineString', coordinates: c } });
  const corDestaque = () => getComputedStyle($('#tela')).getPropertyValue('--cor').trim() || '#ff5a2a';
  const estilo = () => ({ version: 8, glyphs: 'https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf',
    sources: { osm: { type: 'vector', url: 'https://tiles.openfreemap.org/planet' }, rota: { type: 'geojson', data: desenhoRotas() } },
    layers: [
      { id: 'fundo', type: 'background', paint: { 'background-color': '#17191d' } },
      { id: 'agua', type: 'fill', source: 'osm', 'source-layer': 'water', paint: { 'fill-color': '#1d2c38' } },
      rua('locais', ['minor', 'service'], '#353a42', 1, 10, 12), rua('medias', ['secondary', 'tertiary'], '#474d57', 1.5, 14),
      rua('principais', ['motorway', 'trunk', 'primary'], '#5a606b', 2.5, 19),
      { id: 'rota', type: 'line', source: 'rota', layout: { 'line-cap': 'round', 'line-join': 'round' },
        paint: { 'line-color': ['case', ['get', 'sel'], corDestaque(), '#777c85'], 'line-width': ['case', ['get', 'sel'], 11, 7] } },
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
    mapa.on('click', 'rota', e => { if (!rota && opcoes.length) { sel = e.features[0].properties.i; pintar(); } });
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

  // ---------- guardado na central ----------
  const ler = (k, padrao) => { try { return JSON.parse(localStorage.getItem(k)) || padrao; } catch (e) { return padrao; } };
  const gravar = (k, v) => { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) { aviso('Memória cheia'); } };
  let lugares = ler('mee3008.lugares', [{ id: 'casa', nome: 'Casa', var: [] }, { id: 'trab', nome: 'Trabalho', var: [] }]);
  const prefs = ler('mee3008.rota', { modo: 'rapida', pedagio: false, terra: false, balsa: false });
  const salvar = () => gravar('mee3008.lugares', lugares);
  const esc = t => String(t).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]);
  const km = m => (m / 1000).toLocaleString('pt-BR', { maximumFractionDigits: m < 20000 ? 1 : 0 }) + ' km';
  const minutos = s => Math.max(1, Math.round(s / 60)) + ' min';

  // ---------- servidor de rotas ----------
  function decodificar(s) {            // polyline com 6 casas (Valhalla)
    const pontos = []; let i = 0, lat = 0, lon = 0;
    const num = () => { let r = 0, d = 0, b; do { b = s.charCodeAt(i++) - 63; r |= (b & 31) << d; d += 5; } while (b >= 32); return r & 1 ? ~(r >> 1) : r >> 1; };
    while (i < s.length) { lat += num(); lon += num(); pontos.push([lon / 1e6, lat / 1e6]); }
    return pontos;
  }
  async function valhalla(acao, pedido) {
    const r = await fetch(ROTAS.replace(/route$/, acao) + '?json=' + encodeURIComponent(JSON.stringify(pedido)));
    return r.json();
  }
  function custo() {
    const auto = {};
    if (prefs.modo === 'curta') auto.shortest = true;
    if (prefs.modo === 'equilibrada') auto.use_highways = .5;
    if (prefs.pedagio) auto.use_tolls = 0;
    if (prefs.terra) auto.exclude_unpaved = true;
    if (prefs.balsa) auto.use_ferry = 0;
    return { costing: 'auto', costing_options: { auto }, directions_options: { language: 'pt-BR', units: 'kilometers' } };
  }
  const medir = p => { const a = [0]; for (let i = 1; i < p.length; i++) a.push(a[i - 1] + metros(p[i - 1], p[i])); return a; };
  /** nome da rota: as vias em que mais se roda */
  function via(manobras) {
    const soma = {};
    manobras.forEach(m => (m.street_names || []).slice(0, 1).forEach(n => soma[n] = (soma[n] || 0) + (m.length || 0)));
    const t = Object.entries(soma).sort((a, b) => b[1] - a[1]);
    if (!t.length) return { nome: 'Rota', principal: '' };
    return { nome: 'via ' + t[0][0] + (t[1] && t[1][1] > t[0][1] * .45 ? ' + ' + t[1][0] : ''), principal: t[0][0] };
  }
  function montar(trip) {
    let pontos = [], manobras = [];
    trip.legs.forEach(perna => {
      const inicio = pontos.length;
      pontos = pontos.concat(decodificar(perna.shape));
      manobras = manobras.concat(perna.maneuvers.map(m => Object.assign({}, m, { begin_shape_index: m.begin_shape_index + inicio })));
    });
    return Object.assign({ pontos, manobras, tempo: trip.summary.time, metros: trip.summary.length * 1000, pedagio: !!trip.summary.has_toll }, via(manobras));
  }
  /** quanto do caminho "a" corre junto do caminho "b" (0 a 1) */
  function junto(a, b) {
    const alvo = b.filter((x, i) => !(i % 3) || i === b.length - 1);
    let n = 0, total = 0;
    for (let i = 0; i < a.length; i += Math.max(1, a.length / 60 | 0)) {
      total++;
      for (let k = 1; k < alvo.length; k++) if (noTrecho(a[i], alvo[k - 1], alvo[k]).d < 180) { n++; break; }
    }
    return total ? n / total : 0;
  }
  /** pontos sobre a via principal, para o motor não passar por ela de novo */
  function bloqueio(r) {
    const achado = [];
    r.manobras.forEach(m => {
      if ((m.street_names || [])[0] !== r.principal || m.end_shape_index === undefined) return;
      const fim = m.end_shape_index - m.begin_shape_index;
      [.25, .5, .75].forEach(f => { const p = r.pontos[m.begin_shape_index + Math.round(fim * f)]; if (p) achado.push({ lon: p[0], lat: p[1] }); });
    });
    return achado.slice(0, 12);
  }
  /** até três caminhos por corredores diferentes */
  async function caminhos(de, para, meio) {
    const locais = [de].concat(meio ? [{ lat: meio.lat, lon: meio.lon }] : [], [{ lat: para.lat, lon: para.lon }]);
    const base = Object.assign({ locations: locais }, custo());
    const lista = [];
    const juntar = r => {
      [r.trip].concat((r.alternates || []).map(a => a.trip)).filter(Boolean).forEach(trip => {
        const c = montar(trip);
        if (lista.length < 3 && (!lista.length || c.tempo < lista[0].tempo * 2) && lista.every(o => junto(c.pontos, o.pontos) < .65)) lista.push(c);
      });
    };
    juntar(await valhalla('route', meio ? base : Object.assign({ alternates: 2 }, base)));
    let fora = [];
    for (let k = 0; !meio && lista.length && lista.length < 3 && k < 3; k++) {
      fora = fora.concat(bloqueio(lista[Math.min(k, lista.length - 1)])).slice(0, 40);
      try { juntar(await valhalla('route', Object.assign({ exclude_locations: fora }, base))); } catch (e) { break; }
    }
    return lista;
  }
  const partida = () => {
    const de = { lat: eu.lat, lon: eu.lon };
    if (eu.rumo !== undefined && eu.vel > 8) de.heading = Math.round(eu.rumo);
    return de;
  };

  // ---------- desenho das rotas ----------
  function desenhoRotas() {
    const itens = rota ? [{ pontos: rota.pontos, sel: true, i: 0 }] : opcoes.map((o, i) => ({ pontos: o.pontos, sel: i === sel, i }));
    return { type: 'FeatureCollection', features: itens.sort((a, b) => a.sel - b.sel).map(o => ({ type: 'Feature', properties: { sel: o.sel, i: o.i },
      geometry: { type: 'LineString', coordinates: o.pontos } })) };
  }
  let marcos = [];
  function marcar() {
    if (!mapa || !window.maplibregl) return;
    marcos.forEach(m => m.remove());
    const ponto = (p, cor) => new maplibregl.Marker({ color: cor, scale: .8 }).setLngLat([p.lon, p.lat]).addTo(mapa);
    marcos = [];
    if (destino) marcos.push(ponto(destino, '#ffffff'));
    if (parada) marcos.push(ponto(parada, corDestaque()));
    const v = rota ? rota.variacao : opcoes[sel] && opcoes[sel].variacao;
    if (v) (v.paradas || []).forEach(p => marcos.push(ponto(p, '#ffb06a')));
  }

  // ---------- escolher destino ----------
  async function abrirDestino(d) {
    if (!eu) return aviso('Esperando o GPS');
    destino = d; rota = null; parada = null; achados = null; opcoes = []; sel = 0;
    aviso('Calculando…'); pintar();
    const lugar = lugares.find(l => l.id === d.id);
    const aprendidas = lugar ? (lugar.var || []).filter(v => metros([eu.lon, eu.lat], v.pontos[0]) < 3000)
      .map(v => Object.assign({}, v, { variacao: v, aprendida: true })) : [];
    try {
      opcoes = aprendidas.concat(await caminhos(partida(), d));
      const fixa = opcoes.findIndex(o => o.variacao && o.variacao.fixa);
      sel = fixa >= 0 ? fixa : 0;
      aviso(opcoes.length ? erroGps : 'Sem caminho');
    } catch (e) { opcoes = aprendidas; aviso('Sem servidor de rotas'); }
    pintar(); enquadrar();
  }
  function enquadrar() {
    if (!mapa || !opcoes.length || rota) return;
    const b = new maplibregl.LngLatBounds();
    opcoes.forEach(o => o.pontos.forEach(p => b.extend(p)));
    seguindo = false; $('#n-centro').hidden = false;
    mapa.fitBounds(b, { padding: { left: 420, right: 60, top: 80, bottom: 40 }, pitch: 0, bearing: 0, duration: 600 });
  }
  function comecar() {
    const o = opcoes[sel];
    if (!o) return;
    rota = Object.assign({}, o, { destino, acumulado: medir(o.pontos), i: 0, fora: 0, calculada: Date.now(), avisados: [] });
    gravar('mee3008.destinos', [destino, ...ler('mee3008.destinos', []).filter(d => d.nome !== destino.nome)].slice(0, 5));
    seguindo = true; $('#n-centro').hidden = true;
    pintar(); guiar(); acompanhar();
  }
  /** fora do caminho: recalcula; numa rota aprendida, leva de volta ao trajeto gravado */
  async function refazer() {
    const r = rota;
    try {
      if (r.aprendida) {
        const g = r.variacao.pontos, p = [eu.lon, eu.lat];
        let perto = 0, menor = 1e12;
        g.forEach((x, i) => { const d = metros(p, x); if (d < menor) { menor = d; perto = i; } });
        const acum = medir(g);
        let alvo = perto;
        while (alvo < g.length - 1 && acum[alvo] - acum[perto] < 400) alvo++;
        const volta = montar((await valhalla('route', Object.assign({ locations: [partida(), { lon: g[alvo][0], lat: g[alvo][1] }] }, custo()))).trip);
        if (rota !== r) return;
        r.pontos = volta.pontos.concat(g.slice(alvo));
        r.manobras = volta.manobras.filter(m => m.type < 4 || m.type > 6).concat((r.variacao.manobras || [])
          .filter(m => m.begin_shape_index >= alvo).map(m => Object.assign({}, m, { begin_shape_index: m.begin_shape_index - alvo + volta.pontos.length })));
        aviso('Voltando à rota');
      } else {
        const nova = (await caminhos(partida(), r.destino, parada))[0];
        if (rota !== r || !nova) return;
        Object.assign(r, nova);
      }
      r.acumulado = medir(r.pontos); r.i = 0; r.tempo = r.aprendida ? r.variacao.tempo : r.tempo;
      pintar();
    } catch (e) { aviso('Sem servidor de rotas'); }
  }
  function encerrar(msg) {
    rota = null; destino = null; parada = null; opcoes = []; achados = null;
    $('#n-manobra').hidden = true;
    $('#n-destino').value = '';
    aviso(msg || erroGps); pintar();
  }

  // ---------- categorias: ordenadas pelo desvio ----------
  const CATS = { Postos: 'amenity=fuel', Eletropostos: 'amenity=charging_station', Comida: 'amenity~"restaurant|fast_food"', 'Estac.': 'amenity=parking' };
  let categoria = null;
  async function procurar(nome) {
    if (categoria === nome) { categoria = null; return pintar(); }
    if (!eu) return aviso('Esperando o GPS');
    categoria = nome; achados = []; aviso('Buscando…'); pintar();
    const para = rota ? rota.destino : destino;
    let centros = [[eu.lon, eu.lat]];
    const caminho = rota ? rota.pontos.slice(rota.i) : opcoes[sel] ? opcoes[sel].pontos : [];
    if (caminho.length) centros = [0, .2, .4, .6, .85].map(f => caminho[Math.round((caminho.length - 1) * f)]);
    const filtro = centros.map(c => `nwr[${CATS[nome]}](around:${caminho.length ? 900 : 4000},${c[1].toFixed(5)},${c[0].toFixed(5)});`).join('');
    try {
      const r = await (await fetch('https://overpass-api.de/api/interpreter', { method: 'POST', body: new URLSearchParams({ data: `[out:json][timeout:20];(${filtro});out center 60;` }) })).json();
      let itens = r.elements.map(x => ({ nome: (x.tags && (x.tags.name || x.tags.brand || x.tags.operator)) || nome.replace(/s$/, ''),
        lat: x.lat || (x.center && x.center.lat), lon: x.lon || (x.center && x.center.lon) })).filter(x => x.lat);
      // no máximo 10 candidatos, espalhados pelo caminho, numa só conta de tempos
      const passo = Math.max(1, itens.length / 10);
      itens = itens.length > 10 ? Array.from({ length: 10 }, (_, i) => itens[Math.floor(i * passo)]) : itens;
      if (itens.length) {
        const locais = itens.map(x => ({ lat: x.lat, lon: x.lon })), aqui = { lat: eu.lat, lon: eu.lon };
        const fim = para ? { lat: para.lat, lon: para.lon } : null;
        const m = await valhalla('sources_to_targets', Object.assign({ sources: [aqui].concat(locais), targets: locais.concat(fim ? [fim] : []) }, custo()));
        const t = m.sources_to_targets, n = locais.length;
        const tempo = (i, j) => t[i] && t[i][j] && t[i][j].time != null ? t[i][j].time : Infinity;
        itens.forEach((x, i) => x.desvio = fim ? tempo(0, i) + tempo(i + 1, n) - tempo(0, n) : tempo(0, i));
        itens = itens.filter(x => isFinite(x.desvio)).sort((a, b) => a.desvio - b.desvio).slice(0, 6);
      }
      if (categoria !== nome) return;
      achados = itens.map(x => Object.assign(x, { comDestino: !!para }));
      aviso(achados.length ? erroGps : 'Nada no caminho');
    } catch (e) { aviso('A busca não respondeu'); }
    pintar();
  }
  async function escolherLocal(x) {
    categoria = null; achados = null; paradas = false;
    if (!destino) return abrirDestino(x);
    const guiando = !!rota;
    parada = x; aviso('Calculando…'); pintar();
    try {
      const nova = (await caminhos(partida(), destino, x))[0];
      if (!nova) return aviso('Sem caminho');
      opcoes = [nova]; sel = 0; aviso(erroGps);
      if (guiando) comecar(); else { pintar(); enquadrar(); }
    } catch (e) { aviso('Sem servidor de rotas'); }
  }

  // ---------- busca ----------
  async function geocodificar(texto) {
    const perto = eu ? `&viewbox=${eu.lon - .6},${eu.lat + .6},${eu.lon + .6},${eu.lat - .6}` : '';
    const r = await fetch(`${BUSCA}?format=jsonv2&limit=6&countrycodes=br&accept-language=pt-BR&q=${encodeURIComponent(texto)}${perto}`);
    return (await r.json()).map(x => ({ nome: x.display_name.split(',').slice(0, 3).join(','), lat: +x.lat, lon: +x.lon }));
  }
  let resultados = null;
  async function buscar(texto) {
    aviso('Buscando…'); categoria = null; achados = null;
    try {
      resultados = await geocodificar(texto);
      aviso(resultados.length ? erroGps : 'Nada encontrado');
    } catch (e) { aviso('Sem internet'); }
    pintar();
  }
  $('#n-busca').addEventListener('submit', e => {
    e.preventDefault();
    const texto = $('#n-destino').value.trim();
    $('#n-destino').blur();
    if (texto) buscar(texto);
  });
  $('#n-destino').addEventListener('focus', () => { if (!rota && !$('#n-destino').value) { resultados = ler('mee3008.destinos', []); pintar(); } });
  function usar(d) {
    resultados = null;
    if (salvandoEm) {                                   // a busca era para definir um favorito
      const l = lugares.find(x => x.id === salvandoEm);
      Object.assign(l, { lat: d.lat, lon: d.lon, var: [] });
      salvandoEm = null; salvar(); aviso(l.nome + ' salvo'); $('#n-destino').value = '';
      return pintar();
    }
    abrirDestino(d);
  }

  // ---------- painel ----------
  const botao = (atr, nome, det, cls) => `<button type="button" class="item ${cls || ''}" ${atr}><b>${esc(nome)}</b>${det || ''}</button>`;
  const acao = (a, nome, cls) => `<button type="button" data-a="${a}" class="${cls || ''}">${nome}</button>`;
  function conteudo() {
    if (ajustando) return [['rapida', 'Mais rápida'], ['curta', 'Mais curta'], ['equilibrada', 'Equilibrada']].map(([k, n]) => botao(`data-pref="${k}"`, n, '', prefs.modo === k ? 'sel' : '')).join('') +
      [['pedagio', 'Evitar pedágio'], ['terra', 'Evitar terra'], ['balsa', 'Evitar balsa']].map(([k, n]) => botao(`data-ev="${k}"`, n, '', prefs[k] ? 'sel' : '')).join('') + botao('data-a="opcoes"', 'Pronto');
    if (categoria) return botao('data-a="voltarcat"', '‹ Voltar') + (achados || []).map((x, i) =>
      botao(`data-local="${i}"`, x.nome, `<em>${x.comDestino ? '+' : ''}${x.desvio < 30 && x.comDestino ? '0 min' : minutos(x.desvio)}</em>`)).join('');
    if (resultados) return botao('data-a="voltar"', '‹ Voltar') + resultados.map((d, i) => botao(`data-res="${i}"`, d.nome, eu ? `<small>${dist(metros([eu.lon, eu.lat], [d.lon, d.lat]))}</small>` : '')).join('');
    if (rota) return '<div class="par"><div class="resta"><b></b><small></small></div>' +
      `<button type="button" data-a="paradas" class="menor">＋</button>${rota.aprendida ? acao('ponto', '●', 'menor') : ''}${acao('parar', '✕', 'menor')}</div>` +
      (parada ? botao('data-a="semparada"', '● ' + parada.nome, '<small>✕</small>') : '');
    if (destino) {
      const o = opcoes[sel], salvo = lugares.some(l => l.id === destino.id);
      return `<div class="par">${acao('voltar', '‹', 'menor')}<span>${esc(destino.nome)}</span>${salvo ? '' : acao('guardar', '★', 'menor')}</div>` +
        opcoes.map((x, i) => `<button type="button" class="rota ${i === sel ? 'sel' : ''}" data-op="${i}"><div><em>${minutos(x.tempo)}</em>` +
          (x.aprendida ? '<small class="apr">aprendida</small>' : x.pedagio ? '<small class="ped">pedágio</small>' : '') +
          `<span>${km(x.metros)}</span></div><b>${x.variacao && x.variacao.fixa ? '📌 ' : ''}${esc(x.nome)}</b></button>`).join('') +
        (o && o.aprendida ? `<div class="par">${acao('fixar', o.variacao.fixa ? 'Desafixar' : 'Fixar')}${acao('apagar', 'Apagar')}</div>` : '') +
        (parada ? botao('data-a="semparada"', '● ' + parada.nome, '<small>✕</small>') : '') + (o ? acao('ir', 'Iniciar', 'iniciar') : '');
    }
    return lugares.map(l => renomear === l.id
      ? `<div class="par"><input id="n-nome" maxlength="30" value="${esc(l.nome)}">${acao('nomeok', 'OK', 'menor')}</div>` +
        `<div class="par">${acao('aqui', 'Usar este local')}${acao('procurar', 'Buscar endereço')}${l.id === 'casa' || l.id === 'trab' ? '' : acao('excluir', 'Excluir')}</div>`
      : `<div class="par">${botao(`data-lugar="${l.id}"`, (l.id === 'casa' ? '⌂ ' : l.id === 'trab' ? '▣ ' : '★ ') + l.nome, l.lat ? '' : '<small>definir</small>')}` +
        `<button type="button" class="menor" data-editar="${l.id}" aria-label="Editar">✎</button></div>`).join('') + acao('opcoes', 'Opções');
  }
  let paradas = false;
  function pintar() {
    if (!rota) paradas = false;
    secao.classList.toggle('guiando', !!rota);
    secao.classList.toggle('paradas', paradas);
    secao.classList.toggle('pesquisando', !!(resultados || categoria || paradas));
    $('#n-painel').innerHTML = conteudo();
    $('#n-busca').hidden = !!(rota || destino || categoria || ajustando);
    $('#n-cats').innerHTML = Object.keys(CATS).map(c => `<button type="button" data-cat="${c}" class="${categoria === c ? 'on' : ''}">${c}</button>`).join('');
    if (mapa && mapa.getSource('rota')) mapa.getSource('rota').setData(desenhoRotas());
    marcar();
    if (rota) restante();
  }
  $('#n-cats').addEventListener('click', e => { const b = e.target.closest('[data-cat]'); if (b) procurar(b.dataset.cat); });
  $('#n-painel').addEventListener('click', e => {
    const b = e.target.closest('button');
    if (!b) return;
    const q = b.dataset, l = lugares.find(x => x.id === renomear);
    if (q.res !== undefined) return usar(resultados[+q.res]);
    if (q.local !== undefined) return escolherLocal(achados[+q.local]);
    if (q.lugar) {
      const x = lugares.find(y => y.id === q.lugar);
      if (x.lat) return abrirDestino(x);
      renomear = x.id;
    }
    if (q.editar) renomear = q.editar;
    if (q.op !== undefined) { sel = +q.op; }
    if (q.pref) prefs.modo = q.pref;
    if (q.ev) prefs[q.ev] = !prefs[q.ev];
    if (q.pref || q.ev) gravar('mee3008.rota', prefs);
    const a = q.a, o = opcoes[sel];
    if (a === 'opcoes') ajustando = !ajustando;
    if (a === 'voltarcat') { categoria = null; achados = null; }
    if (a === 'voltar') { resultados = null; salvandoEm = null; destino = null; parada = null; opcoes = []; }
    if (a === 'paradas') { paradas = !paradas; if (!paradas) { categoria = null; achados = null; } }
    if (a === 'ir') return comecar();
    if (a === 'parar') return encerrar();
    if (a === 'semparada') { parada = null; const d = destino; const g = !!rota; return abrirDestino(d).then(() => { if (g) comecar(); }); }
    if (a === 'guardar') {
      const novo = { id: 'l' + Date.now(), nome: destino.nome.split(',')[0].slice(0, 30), lat: destino.lat, lon: destino.lon, var: [] };
      lugares.push(novo); destino = novo; salvar(); aviso('Salvo');
    }
    if (l && (a === 'nomeok' || a === 'aqui' || a === 'procurar')) {
      l.nome = $('#n-nome').value.trim() || l.nome;
      if (a === 'aqui') { if (!eu) return aviso('Esperando o GPS'); Object.assign(l, { lat: eu.lat, lon: eu.lon, var: [] }); }
      if (a === 'procurar') { salvandoEm = l.id; setTimeout(() => $('#n-destino').focus(), 50); }
      renomear = null; salvar();
    }
    if (l && a === 'excluir') { lugares = lugares.filter(x => x !== l); renomear = null; salvar(); }
    if (a === 'fixar' && o) {
      const x = lugares.find(y => y.id === destino.id), vai = !o.variacao.fixa;
      x.var.forEach(v => v.fixa = false); o.variacao.fixa = vai; salvar();
    }
    if (a === 'apagar' && o) { const x = lugares.find(y => y.id === destino.id); x.var = x.var.filter(v => v !== o.variacao); opcoes.splice(sel, 1); sel = 0; salvar(); }
    if (a === 'ponto' && eu && rota) { (rota.variacao.paradas = rota.variacao.paradas || []).push({ lat: eu.lat, lon: eu.lon }); salvar(); aviso('Ponto salvo'); }
    pintar();
  });

  // ---------- aprender o caminho: só quando a chegada é num lugar salvo ----------
  let trilha = [], parado = 0, chegou = null;
  function registrar() {
    if (!eu || eu.idade > 10 || eu.acc > 60) return;
    const p = [+eu.lon.toFixed(6), +eu.lat.toFixed(6)], ultimo = trilha[trilha.length - 1];
    if (ultimo && Date.now() - parado > 600000) trilha = [];               // 10 min parado: é outra viagem
    if (!trilha.length || metros(trilha[trilha.length - 1], p) > 40) { trilha.push(p); parado = Date.now(); }
    if (trilha.length > 4000) trilha.shift();
    const lugar = lugares.find(l => l.lat && metros(p, [l.lon, l.lat]) < 120);
    if (!lugar) { chegou = null; return; }
    if (chegou === lugar.id) return;
    chegou = lugar.id;
    const feito = trilha; trilha = [p]; parado = Date.now();
    if (feito.length > 25 && medir(feito)[feito.length - 1] > 1500) aprender(lugar, feito);
  }
  async function aprender(lugar, feito) {
    lugar.var = lugar.var || [];
    const igual = lugar.var.find(v => metros(v.pontos[0], feito[0]) < 800 && junto(feito, v.pontos) > .8 && junto(v.pontos, feito) > .8);
    if (igual) { igual.usos++; salvar(); return; }
    const passo = Math.ceil(feito.length / 180);
    const forma = feito.filter((x, i) => !(i % passo) || i === feito.length - 1).map(x => ({ lon: x[0], lat: x[1] }));
    let v = null;
    try {
      const r = await valhalla('trace_route', { shape: forma, costing: 'auto', shape_match: 'map_snap', directions_options: { language: 'pt-BR', units: 'kilometers' } });
      v = montar(r.trip);
    } catch (e) {                                           // sem servidor: guarda os pontos como foram
      const m = medir(feito)[feito.length - 1];
      v = { pontos: feito, manobras: [], metros: m, tempo: m / 8, nome: 'Caminho gravado' };
    }
    lugar.var.push({ nome: v.nome, pontos: v.pontos, manobras: v.manobras.map(m => ({ type: m.type, instruction: m.instruction, begin_shape_index: m.begin_shape_index })),
      metros: v.metros, tempo: v.tempo, usos: 1, fixa: false, paradas: [] });
    while (lugar.var.length > 4) lugar.var.splice(lugar.var.findIndex(x => !x.fixa), 1);
    salvar();
  }

  // ---------- voz: ditado do Google na central; sem ele, abre o teclado (que tem o microfone) ----------
  const fala = t => { const f = $('#n-fala'); f.textContent = t || ''; f.hidden = !t; };
  const simples = t => t.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').trim();
  window.ditado = t => { fala('“' + t + '”'); setTimeout(fala, 3500); entender(t); };
  $('#n-mic').addEventListener('click', () => {
    const n = window.MeeAparelho;
    if (n && n.ditar && n.ditar()) return;
    if (rota) return fala('Ditado indisponível'), setTimeout(fala, 2500);
    destino = null; categoria = null; ajustando = false; pintar();
    $('#n-destino').value = ''; $('#n-destino').focus();
    fala('Use o microfone do teclado'); setTimeout(fala, 3500);
  });
  async function entender(texto) {
    const t = simples(texto).replace(/^(ir|vamos|me leva|leva|navegar|rota)\s+(pra|para|ate|ao|a)?\s*(o |a )?/, '');
    const cat = /posto|gasolina|combustivel/.test(t) ? 'Postos' : /eletroposto|carregador/.test(t) ? 'Eletropostos' : /comida|restaurante|lanch/.test(t) ? 'Comida' : /estacionamento/.test(t) ? 'Estac.' : null;
    if (cat) { categoria = null; return procurar(cat); }
    const lugar = lugares.find(l => l.lat && (t === simples(l.nome) || t.endsWith(' ' + simples(l.nome))));
    if (lugar) return abrirDestino(lugar);
    await buscar(t);
    if (resultados && resultados.length) usar(resultados[0]);
  }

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
    ((rota.variacao && rota.variacao.paradas) || []).forEach((x, k) => {
      if (!rota.avisados[k] && metros(p, [x.lon, x.lat]) < 300) { rota.avisados[k] = true; app.toast('Ponto salvo à frente'); }
    });
    rota.fora = aqui.d > 60 ? rota.fora + 1 : 0;
    if (rota.fora >= 4 && Date.now() - rota.calculada > 15000) { rota.fora = 0; rota.calculada = Date.now(); return refazer(); }
    rota.resta = rota.tempo * falta / total; rota.falta = falta; restante();
    const prox = rota.manobras.find(m => m.begin_shape_index > aqui.i) || rota.manobras[rota.manobras.length - 1];
    if (!prox) return;
    const ate = Math.max(0, rota.acumulado[prox.begin_shape_index] - feito);
    const caixa = $('#n-manobra'), span = caixa.querySelector('span'), chave = String(prox.type);
    if (span.dataset.tipo !== chave) { span.dataset.tipo = chave; span.innerHTML = desenho(prox.type); }
    caixa.querySelector('b').textContent = dist(ate);
    caixa.querySelector('small').textContent = prox.instruction;
    caixa.hidden = false;
  }
  function restante() {
    const caixa = $('#n-painel .resta');
    if (!caixa || !rota) return;
    const s = rota.resta || rota.tempo;
    caixa.querySelector('b').textContent = new Date(Date.now() + s * 1000).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
    caixa.querySelector('small').textContent = minutos(s) + ' · ' + dist(rota.falta || rota.metros);
  }

  // ---------- velocidade do carro e limite da via ----------
  let limite = 0, consultado = 0, ondeConsultou = null;
  async function limiteDaVia() {
    if (!secao.classList.contains('ativa') && !rota) return;
    const p = [eu.lon, eu.lat];
    if (Date.now() - consultado < 8000 || (ondeConsultou && metros(p, ondeConsultou) < 60)) return;
    consultado = Date.now(); ondeConsultou = p;
    const rastro = trilha.filter(x => metros(x, p) < 300).slice(-5).concat([p]);
    if (rastro.length < 2) return;
    try {             // o caminho recente diz em que pista se está (e não na paralela)
      const r = await valhalla('trace_attributes', { shape: rastro.map(x => ({ lon: x[0], lat: x[1] })), costing: 'auto', shape_match: 'map_snap',
        filters: { attributes: ['edge.speed_limit'], action: 'include' } });
      const ultima = r.edges && r.edges[r.edges.length - 1];
      limite = ultima && ultima.speed_limit > 0 && ultima.speed_limit < 200 ? Math.round(ultima.speed_limit) : 0;
    } catch (e) { limite = 0; }
    velocimetro();
  }
  function velocimetro() {
    const c = $('#n-vel'), v = Math.round(eu.vel || 0);
    c.hidden = false;
    c.querySelector('b').textContent = v;
    c.querySelector('.limite').textContent = limite || '';
    c.querySelector('.limite').hidden = !limite;
    c.classList.toggle('acima', !!limite && v > limite);
  }

  // ---------- posição ----------
  const ERROS = { permissao: 'Permita a localização para navegar', semsinal: 'Procurando o sinal do GPS…' };
  setInterval(() => {
    const nativo = window.MeeAparelho;
    if (!nativo || !nativo.gps) return;
    let g; try { g = JSON.parse(nativo.gps()); } catch (e) { return; }
    const antes = erroGps;
    erroGps = g.erro ? ERROS[g.erro] || 'Sem GPS' : g.idade > 15 ? 'Sinal do GPS perdido' : '';
    if (erroGps !== antes) aviso(erroGps);
    if (g.erro) return;
    const primeira = !eu;
    if (g.rumo === undefined || g.vel < 4) g.rumo = eu ? eu.rumo : undefined;     // parado, o rumo do GPS gira à toa
    eu = g;
    if (primeira && mapa) mapa.jumpTo({ center: [g.lon, g.lat], zoom: 16 });
    acompanhar(); guiar(); registrar(); velocimetro(); limiteDaVia();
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
    if (e.detail !== 'nav') return;
    pintar();
    aplicarModo();
  });
  pintar();
  aplicarModo();
})();
