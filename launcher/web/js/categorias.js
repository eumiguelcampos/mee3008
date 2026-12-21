/* Configurações em abas. Roda por último: os ajustes continuam onde cada módulo os criou,
   aqui só se mostra o grupo da aba aberta. */
(function () {
  'use strict';
  const tela = document.querySelector('#s-config'), config = tela.querySelector('.config');
  const ABAS = ['Aparência', 'Tela inicial', 'Apps', 'Carro', 'Sobre'];
  const onde = [
    ['.centro, [data-dock]', 'Tela inicial'],
    ['.sobre', 'Sobre'],
    ['.botoes-cfg', 'Apps'],
    ['[data-op=unid], .carro-cfg', 'Carro']
  ];
  const itens = [...config.children];
  itens.forEach(el => {
    const par = onde.find(([s]) => el.matches(s) || el.querySelector(s));
    el.dataset.cat = par ? par[1] : 'Aparência';          // ajuste novo sem categoria cai aqui
  });
  const barra = document.createElement('div');
  barra.className = 'categorias';
  barra.innerHTML = ABAS.map(a => `<button data-aba="${a}">${a}</button>`).join('');
  tela.prepend(barra);
  function abrir(aba) {
    barra.querySelectorAll('button').forEach(b => b.classList.toggle('on', b.dataset.aba === aba));
    itens.forEach(el => { el.hidden = el.dataset.cat !== aba; });
    tela.scrollTop = 0;
  }
  barra.addEventListener('click', e => { const b = e.target.closest('[data-aba]'); if (b) abrir(b.dataset.aba); });
  abrir(ABAS[0]);
})();
