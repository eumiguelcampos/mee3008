/* Centro "Carro na via": o carro visto de trás e de cima, com a via dos lados. Só as luzes (setas, farol, freio,
   ré) são SIMULADOS pelo Demo; no carro vêm da CAN. Carro recortado da foto (fotos/traseira.py);
   os estados são desenhados por cima, nas medidas da própria foto. */
(function () {
  'use strict';
  const app = window.app, tela = document.getElementById('tela');

  // um só ponto de fuga, no eixo do carro: bordas, divisas e feixes seguem a mesma perspectiva
  const EIXO = 512, FUGA = -330, meia = y => 170 * (y - FUGA) / 750;
  const x = (lado, y) => +(EIXO + lado * meia(y)).toFixed(1);
  const borda = lado => `<path class="borda" d="M${x(lado, -20) - 1.5} -20L${x(lado, -20) + 1.5} -20L${x(lado, 560) + 4.5} 560L${x(lado, 560) - 4.5} 560Z"/>`;
  const divisa = lado => `<path class="divisa" d="M${x(lado, -20)} -20L${x(lado, 560)} 560"/>`;

  // peças nas coordenadas da foto; as do lado direito são o espelho das da esquerda
  const ESPELHO = 1406;
  const espelhar = d => d.replace(/(\d+) (\d+)/g, (_, a, b) => `${ESPELHO - a} ${b}`);
  const peca = (nome, classe, ...ds) => `<g data-e="${nome}" class="${classe}">${ds.join('')}</g>`;
  const path = (d, classe) => `<path ${classe ? `class="${classe}" ` : ''}d="${d}"/>`;
  const lanterna = 'M375 1215L408 1300L482 1395L405 1382L338 1350L332 1305Z';
  const seta = 'M392 1302L468 1390L400 1374Z';

  // brilho redondo que some nas bordas; o mesmo desenho serve para lentes e para o chão
  const brilho = (id, cor) => `<radialGradient id="${id}"><stop offset="0" stop-color="${cor}" stop-opacity="1"/><stop offset=".4" stop-color="${cor}" stop-opacity=".45"/><stop offset="1" stop-color="${cor}" stop-opacity="0"/></radialGradient>`;
  const mancha = (id, cx, cy, rx, ry, extra) => `<ellipse cx="${cx}" cy="${cy}" rx="${rx}" ry="${ry}" fill="url(#${id})" ${extra || ''}/>`;
  const par = (id, x1, x2, cy, rx, ry, extra) => mancha(id, x1, cy, rx, ry, extra) + mancha(id, x2, cy, rx, ry, extra);

  const via = document.createElement('div');
  via.id = 'via-centro';
  via.innerHTML = `<svg class="marcas" viewBox="0 0 1024 600">
      <defs><linearGradient id="luz-farol" x1="0" y1="1" x2="0" y2="0"><stop offset="0" stop-color="#fff4d6" stop-opacity=".62"/><stop offset=".55" stop-color="#fff4d6" stop-opacity=".22"/><stop offset="1" stop-color="#fff4d6" stop-opacity="0"/></linearGradient>
        ${brilho('b-farol', '#fff3d0')}${brilho('b-freio', '#ff2a14')}${brilho('b-seta', '#ffa318')}${brilho('b-re', '#eef4ff')}</defs>
      <path class="asfalto" d="M${x(-1, -20)} -20H${x(1, -20)}L${x(1, 560)} 560H${x(-1, 560)}Z"/>
      ${borda(-1)}${borda(1)}${divisa(-3)}${divisa(3)}
      <g class="feixe baixo">${par('b-farol', 436, 588, 96, 62, 62)}<path d="M446 142L468 142L472 52L386 52Z"/><path d="M556 142L578 142L638 52L552 52Z"/></g>
      <g class="feixe alto">${par('b-farol', 424, 600, 70, 92, 92)}<path d="M446 142L468 142L484 -14L352 -14Z"/><path d="M556 142L578 142L672 -14L540 -14Z"/></g>
      ${peca('freio', 'chao', mancha('b-freio', 512, 430, 150, 52))}
      ${peca('lanterna', 'chao fraca', mancha('b-freio', 512, 432, 118, 38))}
      ${peca('re', 'chao', mancha('b-re', 512, 440, 120, 46))}
      ${peca('seta-e', 'chao pisca-luz', mancha('b-seta', 420, 372, 58, 70), mancha('b-seta', 424, 205, 40, 46))}
      ${peca('seta-d', 'chao pisca-luz', mancha('b-seta', 604, 372, 58, 70), mancha('b-seta', 600, 205, 40, 46))}
    </svg><div class="horizonte"></div>
    <div class="carro-tras"><img src="fotos/traseira.png" alt=""><svg viewBox="300 220 805 1390">
      <g class="farois">${par('b-farol', 462, 944, 292, 74, 56)}${par('b-farol', 462, 944, 292, 26, 18)}</g>
      ${peca('lanterna', 'lanterna', par('b-freio', 405, 1001, 1315, 105, 100), path(lanterna), path(espelhar(lanterna)))}
      ${peca('freio', 'freio', par('b-freio', 405, 1001, 1315, 170, 155), mancha('b-freio', 705, 1081, 140, 46), path(lanterna), path(espelhar(lanterna)), path('M628 1077H782V1086H628Z'),
        path('M374 1516L446 1538V1556L380 1534Z'), path(espelhar('M374 1516L446 1538V1556L380 1534Z')))}
      ${peca('re', 're', par('b-re', 362, 1044, 1338, 80, 60), par('b-re', 362, 1044, 1338, 30, 18))}
      ${peca('seta-e', 'seta', mancha('b-seta', 405, 1340, 115, 105), mancha('b-seta', 352, 508, 90, 55), path(seta))}
      ${peca('seta-d', 'seta', mancha('b-seta', 1001, 1340, 115, 105), mancha('b-seta', 1054, 508, 90, 55), path(espelhar(seta)))}
    </svg></div><div class="avisos esq"></div><div class="velocidade"><b>0</b><i>km/h</i></div>`;
  document.getElementById('fotos').before(via);
  const esq = via.querySelector('.avisos');

  function pintar(e) {
    via.dataset.seta = e.alerta ? 'alerta' : e.seta || '';
    via.dataset.farol = e.farol;
    const ligado = Object.assign({ lanterna: e.farol !== 'apagado' && !e.freio, freio: !!e.freio, re: !!e.re,
      'seta-e': e.alerta || e.seta === 'esq', 'seta-d': e.alerta || e.seta === 'dir' });
    via.querySelectorAll('[data-e]').forEach(g => g.classList.toggle('on', !!ligado[g.dataset.e]));
    const item = (texto, cor) => `<span class="${cor || ''}">${texto}</span>`;
    const farol = e.farol === 'apagado' ? '' : 'Faróis ligados';
    esq.innerHTML = (farol ? item(farol, e.farol === 'alto' ? 'azul' : 'verde') : '') + (e.milha ? item('Milha', 'verde') : '') +
      (e.freio ? item('Freio', 'vermelho') : '') + (e.re ? item('Ré') : '') + (e.mao ? item('Freio de mão', 'vermelho') : '');
  }
  const antes = window.carro.aplicar;
  window.carro.aplicar = e => { antes(e); pintar(e); };
  pintar(app.estado);

  // as faixas tracejadas correm conforme a velocidade; parado, ficam paradas
  const numero = via.querySelector('.velocidade b');
  const andar = v => {
    numero.textContent = v === null ? '--' : v;
    via.style.setProperty('--passo', v ? Math.max(.25, 24 / v) + 's' : '0s');
    via.classList.toggle('andando', !!v);
  };
  document.addEventListener('velocidade', e => andar(e.detail));
  andar(app.vel());
})();
