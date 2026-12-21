/* Centro da tela inicial: veículo ou velocímetro.
   Automático muda para a tela de "andando" acima de 5 km/h e só volta à de "parado" depois de alguns segundos abaixo de 2. */
(function () {
  'use strict';
  const ENTRA = 5, SAI = 2, ESPERA = 4000, MAXIMO = 200, CHAVE = 'mee3008-centro';
  const tela = document.getElementById('tela'), app = window.app;

  // ---------- desenho: arco fino de velocidade e conta-giros menor no canto ----------
  const ponto = (cx, cy, r, g) => [cx + r * Math.cos(g * Math.PI / 180), cy + r * Math.sin(g * Math.PI / 180)].map(n => +n.toFixed(1));
  const arco = (cx, cy, r, de, ate) => `M${ponto(cx, cy, r, de)}A${r} ${r} 0 ${ate - de > 180 ? 1 : 0} 1 ${ponto(cx, cy, r, ate)}`;
  const risco = (cx, cy, g, r1, r2, classe) => `<path class="${classe}" d="M${ponto(cx, cy, r1, g)}L${ponto(cx, cy, r2, g)}"/>`;
  const texto = (xy, classe, t) => `<text class="${classe}" x="${xy[0]}" y="${xy[1]}">${t}</text>`;

  // velocidade: 240°, de 0 a 200
  const V = { x: 240, y: 232, r: 214, de: -210, ate: 30 };
  let marcasV = '';
  for (let v = 0; v <= MAXIMO; v += 5) {
    const g = V.de + (V.ate - V.de) * v / MAXIMO;
    marcasV += risco(V.x, V.y, g, V.r - 9, V.r - (v % 50 === 0 ? 21 : 14), v % 50 === 0 ? 'marca grande' : 'marca');
  }
  const velo = document.createElement('div');
  velo.id = 'velo';
  velo.innerHTML = `<svg class="vel" viewBox="0 0 480 372">
      <path class="trilho" d="${arco(V.x, V.y, V.r, V.de, V.ate)}"/><path class="nivel" d="${arco(V.x, V.y, V.r, V.de, V.ate)}" pathLength="100"/>${marcasV}
      <circle class="ponta" r="6"/>
      <text class="numero" x="240" y="250">0</text><text class="unidade" x="240" y="298">km/h</text>
      ${texto(ponto(V.x, V.y, V.r - 2, V.de).map((c, i) => c + (i ? 26 : 0)), 'escala', 0)}
      ${texto(ponto(V.x, V.y, V.r - 2, V.ate).map((c, i) => c + (i ? 26 : 0)), 'escala', MAXIMO)}
    </svg>`;
  document.getElementById('luzes-painel').before(velo);
  const numero = velo.querySelector('.numero'), nivel = velo.querySelector('.vel .nivel'), ponta = velo.querySelector('.ponta');

  let modo = 'auto', andando = false, espera = null;
  try { modo = localStorage.getItem(CHAVE) || 'auto'; } catch (e) { /* sem armazenamento */ }

  // porta, capô ou porta-malas abertos com o carro andando: aviso de perigo por cima de qualquer tela
  const NOMES = { portaDE: 'Porta diant. esquerda', portaDD: 'Porta diant. direita', portaTE: 'Porta tras. esquerda',
    portaTD: 'Porta tras. direita', capo: 'Capô', malas: 'Porta-malas' };
  const perigo = document.createElement('div');
  perigo.id = 'perigo';
  perigo.setAttribute('role', 'alert');
  perigo.innerHTML = '<svg viewBox="0 0 24 24"><path d="M12 3L22 21H2zM12 10v5M12 18h.01"/></svg><span><b>PERIGO</b><i></i></span>';
  tela.append(perigo);

  // no Automático a pessoa escolhe o que aparece parado e o que aparece andando
  const OPCOES = { parado: { veiculo: 'Veículo', via: 'Carro na via', nada: 'Nenhum' }, andando: { via: 'Carro na via', velo: 'Velocímetro' } };
  const auto = { parado: 'veiculo', andando: 'via' };
  try {
    const salvo = JSON.parse(localStorage.getItem(CHAVE + '-auto')) || {};
    Object.keys(auto).forEach(k => { if (OPCOES[k][salvo[k]]) auto[k] = salvo[k]; });
  } catch (e) { /* sem armazenamento */ }

  function aplicar() {
    const mostra = modo === 'auto' ? auto[andando ? 'andando' : 'parado'] : modo;
    const abertos = Object.keys(NOMES).filter(k => app.estado.portas[k]), aberto = abertos.length > 0;
    tela.classList.toggle('com-perigo', aberto && app.vel() > 0);
    perigo.querySelector('i').textContent = abertos.length > 1 ? abertos.length + ' aberturas · pare o carro' :
      aberto ? NOMES[abertos[0]] + (abertos[0] === 'capo' || abertos[0] === 'malas' ? ' aberto' : ' aberta') + ' · pare o carro' : '';
    // abertura mostra o carro: o velocímetro e a via saem até fechar
    tela.classList.toggle('centro-velo', !aberto && mostra === 'velo');
    tela.classList.toggle('sem-carro', mostra === 'nada');
    tela.classList.toggle('centro-via', !aberto && mostra === 'via');
  }
  function velocidade(v) {
    const fracao = Math.min(v || 0, MAXIMO) / MAXIMO;
    numero.textContent = v === null ? '--' : v;
    nivel.style.strokeDashoffset = 100 - 100 * fracao;
    const xy = ponto(V.x, V.y, V.r, V.de + (V.ate - V.de) * fracao);
    ponta.setAttribute('cx', xy[0]); ponta.setAttribute('cy', xy[1]);
    nivel.style.opacity = ponta.style.opacity = v ? 1 : 0;
    if (v !== null && v >= SAI) { clearTimeout(espera); espera = null; }
    if (v !== null && v > ENTRA) andando = true;
    else if (v !== null && v < SAI && andando && !espera) espera = setTimeout(() => { espera = null; andando = false; aplicar(); }, ESPERA);
    aplicar();
  }
  document.addEventListener('velocidade', e => velocidade(e.detail));
  const pintarCarro = window.carro.aplicar;
  window.carro.aplicar = e => { pintarCarro(e); aplicar(); };

  // ---------- ajuste ----------
  const escolha = document.createElement('label');
  escolha.className = 'centro';
  escolha.innerHTML = 'Centro da tela<span class="seg"><button data-centro="auto">Automático</button>' +
    '<button data-centro="veiculo">Veículo</button><button data-centro="velo">Velocímetro</button><button data-centro="via">Carro na via</button><button data-centro="nada">Nenhum</button></span>';
  const papeis = document.querySelector('.config .papeis');
  if (papeis) papeis.after(escolha); else document.querySelector('.config').prepend(escolha);
  const duas = document.createElement('label');
  duas.className = 'centro automatico';
  duas.innerHTML = Object.keys(OPCOES).map(k => `<span class="linha">${k === 'parado' ? 'Parado' : 'Andando'}<span class="seg">` +
    Object.keys(OPCOES[k]).map(v => `<button data-quando="${k}" data-mostra="${v}">${OPCOES[k][v]}</button>`).join('') + '</span></span>').join('');
  escolha.after(duas);
  const marcarAuto = () => duas.querySelectorAll('button').forEach(b => b.classList.toggle('on', auto[b.dataset.quando] === b.dataset.mostra));
  duas.addEventListener('click', e => {
    e.preventDefault();
    const b = e.target.closest('[data-quando]');
    if (!b) return;
    auto[b.dataset.quando] = b.dataset.mostra;
    marcarAuto();
    aplicar();
    try { localStorage.setItem(CHAVE + '-auto', JSON.stringify(auto)); } catch (erro) { /* sem armazenamento */ }
  });
  marcarAuto();

  function escolher(m) {
    modo = ['auto', 'veiculo', 'velo', 'via', 'nada'].indexOf(m) < 0 ? 'auto' : m;
    escolha.querySelectorAll('button').forEach(b => b.classList.toggle('on', b.dataset.centro === modo));
    duas.hidden = modo !== 'auto';
    aplicar();
  }
  escolha.addEventListener('click', e => {
    e.preventDefault();                       // o <label> repetiria o toque no primeiro botão
    const b = e.target.closest('[data-centro]');
    if (!b) return;
    escolher(b.dataset.centro);
    try { localStorage.setItem(CHAVE, modo); } catch (erro) { /* sem armazenamento */ }
  });

  escolher(modo);
  velocidade(app.vel());
})();
