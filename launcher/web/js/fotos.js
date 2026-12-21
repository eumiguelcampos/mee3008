/* O carro é foto: um fundo único e PNGs transparentes empilhados, ligados pelo estado.
   Duas vistas: a foto em 3/4 (fechado, luzes dianteiras) e a vista de cima, usada quando há abertura
   ou luz traseira (freio e ré), que a foto em 3/4 não mostra. Camadas geradas por fotos/camadas.py e luzes.py. */
(function () {
  'use strict';
  const PECAS = { portaDE: 'porta-motorista', portaDD: 'porta-passageiro', portaTE: 'porta-traseira-esquerda',
    portaTD: 'porta-traseira-direita', capo: 'capo', malas: 'porta-malas' };
  const ORDEM = ['base', 'capo', 'porta-malas', 'porta-traseira-esquerda', 'porta-traseira-direita', 'porta-motorista',
    'porta-passageiro', 'retrovisor-motorista', 'retrovisor-passageiro'];
  const FACHOS = ['baixo', 'alto', 'milha'];
  const LUZES = { frente: ['lanterna', 'posicao', 'baixo', 'alto', 'milha', 'seta-e', 'seta-d'],
    cima: ['lanterna', 'posicao', 'baixo', 'alto', 'milha', 'freio', 'brake', 're', 'seta-e', 'seta-d', 'retro-e', 'retro-d'] };

  const tela = document.getElementById('tela');
  tela.classList.add('modo-fotos');
  const img = (classe, nome, arq) => `<img class="${classe}" data-${classe}="${nome}" src="fotos/${arq}.png" alt="">`;
  const vista = (v, corpo) => `<div class="vista ${v}">` + FACHOS.map(n => img('facho', n, `luz/facho-${n}-${v}`)).join('') +
    corpo + LUZES[v].map(n => img('luz', n, `luz/${n}-${v}`)).join('') + '</div>';
  const raiz = document.createElement('div');
  raiz.id = 'fotos';
  raiz.innerHTML = vista('frente', img('camada', 'base', 'angulo-fechado')) +
    vista('cima', ORDEM.map(n => img('camada', n, n)).join(''));
  document.getElementById('luzes-painel').before(raiz);

  function pintar(estado) {
    const p = estado.portas, abertas = Object.keys(PECAS).some(k => p[k]);
    const farol = estado.farol, aceso = farol !== 'apagado';
    const ligado = {
      posicao: aceso, lanterna: aceso && !estado.freio, baixo: farol === 'baixo' || farol === 'alto', alto: farol === 'alto',
      milha: !!estado.milha, freio: !!estado.freio, brake: !!estado.freio, re: !!estado.re,
      'seta-e': estado.alerta || estado.seta === 'esq', 'seta-d': estado.alerta || estado.seta === 'dir'
    };
    ligado['retro-e'] = ligado['seta-e']; ligado['retro-d'] = ligado['seta-d'];
    const cima = abertas || estado.freio || estado.re;
    tela.classList.toggle('aberto', abertas);
    raiz.classList.toggle('de-cima', !!cima);
    tela.classList.toggle('vista-cima', !!cima);
    const liga = (seletor, on) => raiz.querySelectorAll(seletor).forEach(e => e.classList.toggle('on', !!on));
    liga('[data-camada="base"]', true);
    Object.keys(PECAS).forEach(k => liga(`[data-camada="${PECAS[k]}"]`, p[k]));
    // o retrovisor faz parte da porta: o da base some quando ela abre, e a luz dele vai junto
    liga('[data-camada="retrovisor-motorista"]', !p.portaDE);
    liga('[data-camada="retrovisor-passageiro"]', !p.portaDD);
    Object.keys(ligado).forEach(n => liga(`[data-luz="${n}"]`, ligado[n]));
    FACHOS.forEach(n => liga(`[data-facho="${n}"]`, ligado[n]));
    raiz.querySelector('[data-luz="retro-e"]').classList.toggle('porta-aberta', !!p.portaDE);
    raiz.querySelector('[data-luz="retro-d"]').classList.toggle('porta-aberta', !!p.portaDD);
    raiz.querySelector('[data-luz="brake"]').classList.toggle('tampa-aberta', !!p.malas);
  }

  window.carro.aplicar = pintar;
  pintar(window.app.estado);

  // ---------- papel de parede (fica salvo no aparelho) ----------
  const PAPEIS = { piso: 'Piso', cobre: 'Cobre', grafite: 'Grafite', azul: 'Azul noite', vinho: 'Vinho', carbono: 'Carbono', estudio: 'Estúdio',
    garagem: 'Garagem', 'estrada-dia': 'Serra', 'estrada-noite': 'Estrada', cidade: 'Cidade' };
  const escolha = document.createElement('label');
  escolha.className = 'papeis';
  escolha.innerHTML = 'Papel de parede<span>' + Object.keys(PAPEIS).map(k =>
    `<button data-papel="${k}"><img src="fotos/papel/${k}-mini.jpg" alt="">${PAPEIS[k]}</button>`).join('') + '</span>';
  document.querySelector('.config').prepend(escolha);
  function papel(k) {
    if (!PAPEIS[k]) k = 'piso';
    tela.style.setProperty('--papel', `url("${new URL(`fotos/papel/${k}.jpg`, document.baseURI).href}")`);   // absoluto: o CSS resolveria a partir de css/
    escolha.querySelectorAll('button').forEach(b => b.classList.toggle('on', b.dataset.papel === k));
    return k;
  }
  escolha.addEventListener('click', e => {
    const b = e.target.closest('[data-papel]');
    e.preventDefault();                       // o <label> repetiria o toque no primeiro botão
    if (b) try { localStorage.setItem('mee3008-papel', papel(b.dataset.papel)); } catch (erro) { /* sem armazenamento */ }
  });
  let salvo = null;
  try { salvo = localStorage.getItem('mee3008-papel'); } catch (erro) { /* sem armazenamento */ }
  papel(salvo);
})();
